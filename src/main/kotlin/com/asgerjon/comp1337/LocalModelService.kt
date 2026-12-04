package com.asgerjon.comp1337

import com.intellij.ide.BrowserUtil
import com.intellij.notification.NotificationAction
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.application.PathManager
import com.intellij.openapi.application.readAction
import com.intellij.openapi.command.undo.UndoManager
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.event.DocumentEvent
import com.intellij.openapi.editor.event.DocumentListener
import com.intellij.openapi.options.ShowSettingsUtil
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.util.TextRange
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import java.net.http.HttpClient
import java.nio.file.Path
import java.time.Duration
import java.time.Instant

/**
 * IDE glue: wires the engine, the HTTP client and the managed-mode
 * runtime together, runs blocking calls on the IO dispatcher (where
 * cancellation interrupts them), shows notices as balloons with their
 * fix actions, and stops the managed server when the IDE shuts down.
 * All decisions live in the classes it wires.
 */
@Service(Service.Level.APP)
class LocalModelService(private val scope: CoroutineScope) : Disposable {
  /** Where downloads, the log and the history live. */
  val root: Path = PathManager.getSystemDir().resolve("comp1337")

  /** What the status bar widget shows. */
  val status: StatusBoard = StatusBoard()

  /** Accepted and undone suggestions: the history shown to the model. */
  val feedback: FeedbackLog = FeedbackLog(
    root.resolve("history.jsonl"),
    root.resolve("training-data.jsonl"),
  ) { Instant.now().toString() }

  private val ledger =
    FeedbackLedger(feedback) { System.currentTimeMillis() }

  private val library = HistoryLibrary()

  // Each HttpClient runs its own threads until shut down in dispose.
  private val downloads = HttpClient.newBuilder()
    .followRedirects(HttpClient.Redirect.NORMAL)
    .connectTimeout(Duration.ofSeconds(10))
    .build()

  private val probes = HttpClient.newBuilder()
    .version(HttpClient.Version.HTTP_1_1)
    .connectTimeout(Duration.ofSeconds(1))
    .build()

  private val client = ModelClient(WARMUP_TIMEOUT_MS)

  private val installer = Installer(
    root,
    Downloader(downloads, DOWNLOAD_CONNECTIONS, PIECE_BYTES, STALL_MS),
  )

  private val supervisor = ServerSupervisor(
    OsProcessLauncher(STOP_GRACE_MS),
    HttpHealthProbe(probes),
    LoopbackPorts,
    SecureKeys,
    System.getenv(),
    { System.currentTimeMillis() },
    { Thread.sleep(it) },
    installer.logFile,
    STARTUP_TIMEOUT_MS,
    status,
  )

  val runtime: ManagedRuntime = ManagedRuntime(
    System.getProperty("os.name"),
    System.getProperty("os.arch"),
    ServerBuild::of,
    ManagedModel::artifact,
    installer,
    supervisor,
  ) { System.currentTimeMillis() }

  /** The external server's API token, from the IDE password storage. */
  val externalToken: TokenCache = TokenCache(PasswordSafeTokenStore)

  // Runs on the IO dispatcher (see model), so the keychain read is fine.
  private val backend = RoutingBackend(client, runtime) {
    it.withApiKey(externalToken.get())
  }

  private val model = object : CompletionModel {
    override suspend fun complete(
      prompt: Prompt,
      config: CompletionConfig,
    ): Completion? = runInterruptible(Dispatchers.IO) {
      backend.complete(prompt, config)
    }

    override suspend fun warmupOnce(
      prompt: Prompt,
      config: CompletionConfig,
    ): Boolean = runInterruptible(Dispatchers.IO) {
      backend.warmupOnce(prompt, config)
    }
  }

  val engine: CompletionEngine = CompletionEngine(
    model,
    { config -> library.files(feedback.accepted(), config.historyBudget) },
    HealthTracker(TIMEOUT_NOTICE_THRESHOLD),
    ::show,
    { delay(it) },
    status,
  ) { System.currentTimeMillis() }

  /**
   * Called after a suggestion was inserted into [document] at [range]:
   * follows that text with a range marker, records it as undone the
   * moment an Undo removes or changes it, and otherwise checks it once
   * the keep time has passed. Typing right after it is not part of it.
   */
  fun accepted(
    document: Document,
    range: TextRange,
    fileName: String,
    project: Project,
  ) {
    val config = try {
      CompletionConfig.from(service<Comp1337Settings>().state)
    } catch (e: Comp1337Exception) {
      show(Notice(e.reason, true, e.fix))
      return
    }
    if (!config.recordFeedback) return
    val marker = document.createRangeMarker(range)
    marker.isGreedyToLeft = false
    marker.isGreedyToRight = false
    val keepMs = config.keepSeconds * 1_000L
    val current = {
      if (marker.isValid) document.getText(marker.textRange) else null
    }
    val entry = ledger.accepted(
      document.immutableCharSequence,
      range.startOffset,
      range.endOffset,
      fileName,
      config.modelName,
      keepMs,
      current,
    )
    val watch = Disposer.newDisposable("comp1337 accepted suggestion")
    Disposer.register(this, watch)
    document.addDocumentListener(
      object : DocumentListener {
        override fun documentChanged(event: DocumentEvent) {
          if (!UndoManager.getInstance(project).isUndoInProgress) return
          if (current() == entry.suggestion) return
          record { ledger.undone(entry) }
          Disposer.dispose(watch)
        }
      },
      watch,
    )
    scope.launch {
      delay(keepMs + JUDGE_SLACK_MS)
      Disposer.dispose(watch)
      readAction { record { ledger.judgeDue() } }
    }
  }

  private fun record(block: () -> Any) {
    try {
      block()
    } catch (e: Comp1337Exception) {
      show(Notice(e.reason, true, e.fix))
    }
  }

  /** Re-arms managed startup after the settings changed. */
  fun settingsChanged() {
    supervisor.reset()
  }

  /** Starts (or retries) the model in the background. */
  fun warmupInBackground() {
    scope.launch {
      engine.warmup(service<Comp1337Settings>().state) { null }
    }
  }

  /**
   * Stops llama-server and deletes the downloads on a pooled thread (the
   * server takes a moment to stop), then runs [done] on the UI thread.
   */
  fun deleteDownloads(done: () -> Unit) {
    val app = ApplicationManager.getApplication()
    app.executeOnPooledThread {
      try {
        val freed = runtime.deleteDownloads()
        status.show(StatusKind.NEEDS_DOWNLOAD, "Downloaded files deleted")
        show(
          Notice(
            "Deleted ${(freed + MB - 1) / MB} MB of downloaded files.",
            false,
            null,
          )
        )
      } catch (e: Comp1337Exception) {
        show(Notice(e.reason, true, e.fix))
      }
      app.invokeLater(done, ModalityState.any())
    }
  }

  /** Downloads what managed mode needs, with progress and cancel. */
  fun install() {
    val config = try {
      CompletionConfig.from(service<Comp1337Settings>().state)
    } catch (e: Comp1337Exception) {
      show(Notice(e.reason, true, e.fix))
      return
    }
    InstallTask(this, config).queue()
  }

  internal fun show(notice: Notice) {
    val type = if (notice.isProblem) {
      NotificationType.WARNING
    } else {
      NotificationType.INFORMATION
    }
    val notification = NotificationGroupManager.getInstance()
      .getNotificationGroup(NOTIFICATION_GROUP)
      .createNotification("comp1337", notice.message, type)
    if (notice.fix == Fix.DELETE_FEEDBACK) {
      notification.addAction(
        NotificationAction.createSimpleExpiring("Delete history") {
          feedback.forget()
        }
      )
    }
    if (notice.fix == Fix.INSTALL_MANAGED) {
      notification.addAction(
        NotificationAction.createSimpleExpiring("Download") { install() }
      )
      notification.addAction(
        NotificationAction.createSimpleExpiring(
          "Use my own server (advanced)"
        ) {
          service<Comp1337Settings>().state.mode = ServerMode.EXTERNAL.id
          settingsChanged()
          ShowSettingsUtil.getInstance()
            .showSettingsDialog(null, Comp1337Configurable::class.java)
        }
      )
    }
    val external = service<Comp1337Settings>().state.mode ==
      ServerMode.EXTERNAL.id
    if (notice.isProblem && external) {
      notification.addAction(
        NotificationAction.createSimpleExpiring("External mode guide") {
          BrowserUtil.browse(ServerMode.EXTERNAL_GUIDE)
        }
      )
    }
    notification.notify(null)
  }

  /**
   * Stops llama-server and the HTTP clients' threads, so nothing of the
   * plugin outlives the IDE session or an uninstall.
   */
  override fun dispose() {
    supervisor.stop()
    client.close()
    downloads.shutdownNow()
    probes.shutdownNow()
  }

  companion object {
    const val NOTIFICATION_GROUP: String = "comp1337"
    private const val WARMUP_TIMEOUT_MS = 30_000
    private const val TIMEOUT_NOTICE_THRESHOLD = 5
    private const val STARTUP_TIMEOUT_MS = 180_000L
    private const val STOP_GRACE_MS = 5_000L
    private const val JUDGE_SLACK_MS = 100L
    private const val MB = 1_000_000L

    // Hugging Face's CDN gave 1 to 50 MB/s per connection in one test;
    // eight 16 MiB pieces at a time got about 90 MB/s in all.
    private const val DOWNLOAD_CONNECTIONS = 8
    private const val PIECE_BYTES = 16L shl 20
    private const val STALL_MS = 15_000L
  }
}
