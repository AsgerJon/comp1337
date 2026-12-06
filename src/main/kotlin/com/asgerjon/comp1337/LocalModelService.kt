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
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.util.TextRange
import com.intellij.util.concurrency.AppExecutorUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import java.net.http.HttpClient
import java.nio.file.Path
import java.time.Duration
import java.time.Instant
import java.util.concurrent.atomic.AtomicReference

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

  init {
    // Everything comp1337 does comes through this service, so this also
    // covers a comp1337 that was installed without restarting the IDE.
    service<UninstallWatch>()
  }

  /** What the status bar widget and the settings page show. */
  val status: StatusBoard = StatusBoard()

  init {
    // A pause lasts across restarts. Only this and [pause] show it,
    // never a request: one may have started before a pause was over.
    if (paused()) status.pause(CompletionEngine.PAUSED)
  }

  // Pause, resume and retry take turns here, off the UI thread: stopping
  // llama-server can take seconds.
  private val control = AppExecutorUtil
    .createBoundedApplicationPoolExecutor("Comp1337 control", 1)

  /** The one download that may run at a time; see [install]. */
  private val slot = DownloadSlot()

  /** Accepted and undone suggestions: the history shown to the model. */
  val feedback: FeedbackLog = FeedbackLog(
    root.resolve("history.jsonl"),
    root.resolve("training-data.jsonl"),
  ) { Instant.now().toString() }

  private val ledger =
    FeedbackLedger(feedback) { System.currentTimeMillis() }

  private val library = HistoryLibrary()

  /** The acceptance that a next piece of its suggestion would join. */
  private val chain = AtomicReference<AcceptChain?>()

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
    Downloader(downloads, DOWNLOAD_CONNECTIONS, PIECE_BYTES, STALL_MS) {
      System.currentTimeMillis()
    },
  )

  private val supervisor = ServerSupervisor(
    OsProcessLauncher(STOP_GRACE_MS),
    HttpHealthProbe(probes, PROBE_TIMEOUT_MS),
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
    { supervisor.stops() },
  ) { System.currentTimeMillis() }

  /**
   * Called after a suggestion, or a word or a line of one, was inserted
   * into [document] at [range]. What [EntryCut] keeps of that, one
   * line at most, becomes an entry: a range marker follows it, an Undo
   * that removes or changes it records it as undone at once, and
   * otherwise it is checked once the keep time has passed. Typing
   * right after it is not part of it.
   *
   * [session] is the request the suggestion answered. A piece right
   * behind the last piece of the same suggestion and on the same line
   * joins it, so a line taken in pieces is one entry, not several.
   * [word] says that the word key took the piece; those only count if
   * the settings say so.
   */
  fun accepted(
    document: Document,
    range: TextRange,
    fileName: String,
    project: Project,
    session: Any,
    word: Boolean,
  ) {
    val config = try {
      CompletionConfig.from(settings())
    } catch (e: Comp1337Exception) {
      show(Notice(e.reason, true, e.fix))
      return
    }
    if (!config.recordFeedback) return
    if (word && !config.recordWords) return
    val text = document.immutableCharSequence
    val start = joined(session, document, range)
    val end =
      start + EntryCut.length(text.subSequence(start, range.endOffset))
    if (end == start) return
    val marker = document.createRangeMarker(start, end)
    marker.isGreedyToLeft = false
    marker.isGreedyToRight = false
    val keepMs = config.keepSeconds * 1_000L
    val current = {
      if (marker.isValid) document.getText(marker.textRange) else null
    }
    val entry = ledger.accepted(
      text,
      start,
      end,
      fileName,
      config.modelName,
      keepMs,
      current,
    )
    val watch = Disposer.newDisposable("comp1337 accepted suggestion")
    Disposer.register(this, watch)
    val link = AcceptChain(session, document, marker, entry, current, watch)
    chain.set(link)
    Disposer.register(watch) { chain.compareAndSet(link, null) }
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

  /**
   * Where the acceptance that ends with [range] starts. That is the
   * start of [range], unless it continues the acceptance before it:
   * the same suggestion, right behind it in the same document and on
   * the same line, with that one still waiting and still as it was
   * inserted. Then that one is withdrawn and its start is the answer.
   */
  private fun joined(
    session: Any,
    document: Document,
    range: TextRange,
  ): Int {
    val last = chain.getAndSet(null) ?: return range.startOffset
    val continues = last.session === session &&
      last.document === document &&
      last.marker.isValid &&
      last.marker.endOffset == range.startOffset &&
      last.current() == last.entry.suggestion &&
      EntryCut.goesOn(document.getText(range))
    if (!continues || !ledger.withdraw(last.entry)) return range.startOffset
    val start = last.marker.startOffset
    Disposer.dispose(last.watch)
    return start
  }

  private fun record(block: () -> Any) {
    try {
      block()
    } catch (e: Comp1337Exception) {
      show(Notice(e.reason, true, e.fix))
    }
  }

  private fun settings(): Comp1337Settings.State =
    service<Comp1337Settings>().state

  /** Whether the settings say to use an external server. */
  fun external(): Boolean = settings().mode == ServerMode.EXTERNAL.id

  /** The managed model the settings select, or null if they are off. */
  fun selected(): ManagedModel? =
    ManagedModel.entries.firstOrNull { it.id == settings().managedModel }

  /** Whether the user paused comp1337. */
  fun paused(): Boolean = !settings().enabled

  /**
   * Pauses at once and until [resume], across restarts: nothing is asked
   * and the managed llama-server is stopped, which frees its memory.
   */
  fun pause() {
    service<Comp1337Settings>().update { it.enabled = false }
    status.pause(CompletionEngine.PAUSED)
    control.execute { supervisor.hold() }
  }

  /** Ends a pause and starts the model again. */
  fun resume() {
    service<Comp1337Settings>().update { it.enabled = true }
    status.resume(StatusKind.STARTING, "Resuming")
    control.execute {
      supervisor.release()
      restart()
    }
  }

  /** Tries again after a problem, or after the settings changed. */
  fun retry() {
    control.execute {
      supervisor.reset()
      restart()
    }
  }

  /** Applies changed settings: the model starts with them right away. */
  fun settingsChanged() {
    retry()
  }

  /**
   * Like [settingsChanged] when the external server's API token changed
   * too: [token] is stored first, on the same thread and in that order,
   * so the model does not start with the old one.
   */
  fun settingsChanged(token: String) {
    control.execute {
      record { externalToken.set(token) }
      supervisor.reset()
      restart()
    }
  }

  private fun restart() {
    client.rearm()
    warmupInBackground()
  }

  /** Starts the model in the background, if it is not running yet. */
  fun warmupInBackground() {
    scope.launch {
      engine.warmup(settings()) { null }
    }
  }

  /**
   * Asks for a suggestion at [caret] in [text], debounced like typing in
   * an editor, and hands it to [done] on the UI thread. Cancel the
   * returned job when the text changes again. Nothing is recorded.
   */
  fun trySuggest(text: String, caret: Int, done: (String) -> Unit): Job =
    scope.launch {
      val read: suspend (CompletionConfig) -> CaretWindow? = {
        CaretWindow.around(text, caret, it)
      }
      val suggestion = engine.suggest(settings(), false, read) { it }
      ApplicationManager.getApplication()
        .invokeLater({ done(suggestion) }, ModalityState.any())
    }

  /**
   * How many kept suggestions the model is shown right now, or null if
   * the settings or the history cannot be read.
   */
  fun shownToModel(): Int? = try {
    val config = CompletionConfig.from(settings())
    if (config.useHistory) {
      library.files(feedback.accepted(), config.historyBudget).size
    } else {
      0
    }
  } catch (e: Comp1337Exception) {
    null
  }

  /**
   * Runs [work] on a pooled thread, then [done] on the UI thread with
   * the reason it failed, or null if it did not.
   */
  private fun offUi(work: () -> Unit, done: (String?) -> Unit) {
    val app = ApplicationManager.getApplication()
    app.executeOnPooledThread {
      val problem = try {
        work()
        null
      } catch (e: Comp1337Exception) {
        e.reason
      }
      app.invokeLater({ done(problem) }, ModalityState.any())
    }
  }

  /**
   * Deletes [model]'s file, stopping llama-server first if it runs that
   * model, then tells [done] what went wrong, if anything.
   */
  fun remove(model: ManagedModel, done: (String?) -> Unit) {
    val work = {
      runtime.remove(model)
      if (model == selected()) needsDownload("${model.title} was removed")
    }
    offUi(work, done)
  }

  /**
   * Stops llama-server and deletes every download, then tells [done]
   * what went wrong, if anything.
   */
  fun deleteDownloads(done: (String?) -> Unit) {
    val work = {
      runtime.deleteDownloads()
      needsDownload("The downloads were removed")
    }
    offUi(work, done)
  }

  /** Says that managed mode now waits for a download, if it is in use. */
  private fun needsDownload(why: String) {
    if (settings().mode != ServerMode.MANAGED.id) return
    status.show(StatusKind.NEEDS_DOWNLOAD, why)
  }

  /**
   * Downloads llama-server and [model], with progress and cancel. Only
   * one download runs at a time: the slot is taken here, before the
   * task is queued, so a second click cannot start a second one.
   */
  fun install(model: ManagedModel) {
    if (!slot.take(model)) {
      show(
        Notice(
          "A download is already running. Wait for it, or cancel it " +
            "first.",
          true,
          null,
        )
      )
      return
    }
    InstallTask(this, model).queue()
  }

  /** Downloads what the settings select, as the notices offer. */
  fun install() {
    val config = try {
      CompletionConfig.from(settings())
    } catch (e: Comp1337Exception) {
      show(Notice(e.reason, true, e.fix))
      return
    }
    install(config.managedModel)
  }

  /** Says that the download that has the slot runs under [indicator]. */
  internal fun installing(indicator: ProgressIndicator) {
    slot.cancelWith { indicator.cancel() }
  }

  /** Says that the download that had the slot is over. */
  internal fun installed() {
    slot.free()
  }

  /** Cancels the download, also one that has not got going yet. */
  fun cancelInstall() {
    slot.cancel()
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
          "Use an external server (advanced)"
        ) {
          service<Comp1337Settings>().update {
            it.mode = ServerMode.EXTERNAL.id
          }
          settingsChanged()
          ShowSettingsUtil.getInstance()
            .showSettingsDialog(null, Comp1337Configurable::class.java)
        }
      )
    }
    val external = settings().mode == ServerMode.EXTERNAL.id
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
    // A hold, not a stop: a request that is still starting a server,
    // or that comes after this, starts none.
    supervisor.hold()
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
    private const val PROBE_TIMEOUT_MS = 1_000L
    private const val JUDGE_SLACK_MS = 100L

    // Hugging Face's CDN gave 1 to 50 MB/s per connection in one test;
    // eight 16 MiB pieces at a time got about 90 MB/s in all.
    private const val DOWNLOAD_CONNECTIONS = 8
    private const val PIECE_BYTES = 16L shl 20
    private const val STALL_MS = 15_000L
  }
}
