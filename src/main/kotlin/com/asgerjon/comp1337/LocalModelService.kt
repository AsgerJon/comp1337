package com.asgerjon.comp1337

import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.components.Service
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runInterruptible

/**
 * IDE glue: owns the single [CompletionEngine] for the application,
 * runs the blocking [ModelClient] on the IO dispatcher (cancellation
 * interrupts it, which aborts the HTTP exchange), and shows notices as
 * balloons. All decisions live in the engine and the client.
 */
@Service(Service.Level.APP)
class LocalModelService {
  private val client = ModelClient(WARMUP_TIMEOUT_MS)

  private val model = object : CompletionModel {
    override suspend fun complete(
      prefix: String,
      suffix: String,
      config: CompletionConfig,
    ): String? = runInterruptible(Dispatchers.IO) {
      client.complete(prefix, suffix, config)
    }

    override suspend fun warmupOnce(config: CompletionConfig): Boolean =
      runInterruptible(Dispatchers.IO) { client.warmupOnce(config) }
  }

  val engine: CompletionEngine = CompletionEngine(
    model,
    HealthTracker(TIMEOUT_NOTICE_THRESHOLD),
    ::show,
  ) { delay(it) }

  private fun show(notice: Notice) {
    val type = if (notice.isProblem) {
      NotificationType.WARNING
    } else {
      NotificationType.INFORMATION
    }
    NotificationGroupManager.getInstance()
      .getNotificationGroup(NOTIFICATION_GROUP)
      .createNotification("comp1337", notice.message, type)
      .notify(null)
  }

  companion object {
    const val NOTIFICATION_GROUP: String = "comp1337"
    private const val WARMUP_TIMEOUT_MS = 30_000
    private const val TIMEOUT_NOTICE_THRESHOLD = 5
  }
}
