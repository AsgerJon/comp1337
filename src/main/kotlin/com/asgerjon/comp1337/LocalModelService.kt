package com.asgerjon.comp1337

import com.intellij.notification.NotificationAction
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.PathManager
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.options.ShowSettingsUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import java.net.http.HttpClient
import java.time.Duration

/**
 * IDE glue: wires the engine, the HTTP client and the managed-mode
 * runtime together, runs blocking calls on the IO dispatcher (where
 * cancellation interrupts them), shows notices as balloons with their
 * fix actions, and stops the managed server when the IDE shuts down.
 * All decisions live in the classes it wires.
 */
@Service(Service.Level.APP)
class LocalModelService(private val scope: CoroutineScope) : Disposable {
  private val installer = Installer(
    PathManager.getSystemDir().resolve("comp1337"),
    Downloader(
      HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.NORMAL)
        .connectTimeout(Duration.ofSeconds(10))
        .build()
    ),
  )

  private val supervisor = ServerSupervisor(
    OsProcessLauncher(STOP_GRACE_MS),
    HttpHealthProbe(
      HttpClient.newBuilder()
        .version(HttpClient.Version.HTTP_1_1)
        .connectTimeout(Duration.ofSeconds(1))
        .build()
    ),
    LoopbackPorts,
    { System.currentTimeMillis() },
    { Thread.sleep(it) },
    installer.logFile,
    STARTUP_TIMEOUT_MS,
  )

  val runtime: ManagedRuntime = ManagedRuntime(
    System.getProperty("os.name"),
    System.getProperty("os.arch"),
    ServerBuild::of,
    ManagedModel::artifact,
    installer,
    supervisor,
  )

  private val backend =
    RoutingBackend(ModelClient(WARMUP_TIMEOUT_MS), runtime)

  private val model = object : CompletionModel {
    override suspend fun complete(
      prefix: String,
      suffix: String,
      config: CompletionConfig,
    ): String? = runInterruptible(Dispatchers.IO) {
      backend.complete(prefix, suffix, config)
    }

    override suspend fun warmupOnce(config: CompletionConfig): Boolean =
      runInterruptible(Dispatchers.IO) { backend.warmupOnce(config) }
  }

  val engine: CompletionEngine = CompletionEngine(
    model,
    HealthTracker(TIMEOUT_NOTICE_THRESHOLD),
    ::show,
  ) { delay(it) }

  /** Re-arms managed startup after the settings changed. */
  fun settingsChanged() {
    supervisor.reset()
  }

  /** Starts (or retries) the model in the background. */
  fun warmupInBackground() {
    scope.launch { engine.warmup(service<Comp1337Settings>().state) }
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
    if (notice.fix == Fix.INSTALL_MANAGED) {
      notification.addAction(
        NotificationAction.createSimpleExpiring("Download") { install() }
      )
      notification.addAction(
        NotificationAction.createSimpleExpiring("Use my own server") {
          service<Comp1337Settings>().state.mode = ServerMode.EXTERNAL.id
          settingsChanged()
          ShowSettingsUtil.getInstance()
            .showSettingsDialog(null, Comp1337Configurable::class.java)
        }
      )
    }
    notification.notify(null)
  }

  override fun dispose() {
    supervisor.stop()
  }

  companion object {
    const val NOTIFICATION_GROUP: String = "comp1337"
    private const val WARMUP_TIMEOUT_MS = 30_000
    private const val TIMEOUT_NOTICE_THRESHOLD = 5
    private const val STARTUP_TIMEOUT_MS = 180_000L
    private const val STOP_GRACE_MS = 5_000L
  }
}
