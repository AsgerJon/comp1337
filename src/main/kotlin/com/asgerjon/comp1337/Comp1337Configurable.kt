package com.asgerjon.comp1337

import com.asgerjon.comp1337.ui.HistorySection
import com.asgerjon.comp1337.ui.ModelsSection
import com.asgerjon.comp1337.ui.StatusSection
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.components.service
import com.intellij.openapi.options.Configurable
import com.intellij.openapi.options.ConfigurationException
import com.intellij.openapi.ui.DialogPanel
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBPasswordField
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.bindIntText
import com.intellij.ui.dsl.builder.bindItem
import com.intellij.ui.dsl.builder.bindSelected
import com.intellij.ui.dsl.builder.bindText
import com.intellij.ui.dsl.builder.panel
import com.intellij.ui.dsl.builder.toNullableProperty
import javax.swing.JComponent
import javax.swing.Timer

/**
 * IDE glue: the Settings > Tools > comp1337 page. From the top: the
 * models, the status with a field to try it in, and Fine Tuning, which
 * is the history and, folded away under Advanced, the numbers. Last
 * and folded away too, the settings of an external server. The models,
 * the status and the history are in the ui package; this class puts
 * the page together and applies it.
 *
 * Downloading, removing, pausing and the history buttons act at once;
 * everything else is a change to a copy of the settings and waits for
 * Apply, which publishes the copy. The API token is not a persisted
 * setting: it is read from the IDE password storage on a pooled thread
 * and written to it by the service, since that storage blocks.
 */
class Comp1337Configurable : Configurable {
  private var panel: DialogPanel? = null

  /** What the page edits; see [createComponent]. */
  private var draft = Comp1337Settings.State()

  private val tokenField = JBPasswordField()

  /** The stored token as last loaded or applied; null while loading. */
  private var savedToken: String? = null

  private var models: ModelsSection? = null
  private var status: StatusSection? = null
  private var history: HistorySection? = null
  private var timer: Timer? = null

  override fun getDisplayName(): String = "comp1337"

  override fun createComponent(): JComponent {
    // The page edits a copy. Apply publishes it in one step, so no
    // request reads settings that are half old and half new.
    val s = service<Comp1337Settings>().state.copy()
    draft = s
    val service = service<LocalModelService>()
    val external =
      JBCheckBox("Use an external server instead of the models above")
    val modelsPart = ModelsSection(service, s) { external.isSelected }
    val statusPart = StatusSection(service)
    val historyPart = HistorySection(service, s)
    val created = panel {
      modelsPart.build(this)
      statusPart.build(this)
      group("Fine Tuning") {
        historyPart.build(this)
        collapsibleGroup("Advanced") {
          row("Keep time (s):") {
            intTextField(CompletionConfig.KEEP_SECONDS_RANGE)
              .bindIntText(s::keepSeconds)
              .comment(
                "How long an accepted suggestion must stay untouched " +
                  "for its record to be kept."
              )
          }
          row("History (characters):") {
            intTextField(CompletionConfig.HISTORY_CHARS_RANGE)
              .bindIntText(s::historyChars)
              .comment(
                "How many characters of kept records go in front of " +
                  "every request, capped to what fits the model. " +
                  "Without a graphics card, keep this small: a long " +
                  "prompt slows every answer."
              )
          }
          row("Max tokens:") {
            intTextField(CompletionConfig.MAX_TOKENS_RANGE)
              .bindIntText(s::maxTokens)
          }
          row("Context (characters):") {
            intTextField(CompletionConfig.PREFIX_CHARS_RANGE)
              .bindIntText(s::prefixChars)
              .comment(
                "How much of the code in front of the caret the model " +
                  "is given as the context of a suggestion."
              )
          }
          row("Code after the caret (characters):") {
            intTextField(CompletionConfig.SUFFIX_CHARS_RANGE)
              .bindIntText(s::suffixChars)
              .comment(
                "How much of the code behind the caret the model is " +
                  "given, so that a suggestion fits what follows."
              )
          }
          row("Request timeout (ms):") {
            intTextField(CompletionConfig.TIMEOUT_MS_RANGE)
              .bindIntText(s::timeoutMs)
          }
          row("Typing debounce (ms):") {
            intTextField(CompletionConfig.DEBOUNCE_MS_RANGE)
              .bindIntText(s::debounceMs)
          }
        }
      }
      collapsibleGroup("External Server (Advanced)") {
        row {
          text(
            "For advanced users who run a model server of their " +
              "own, such as LM Studio, Ollama or llama-server. The " +
              "models above need no setup."
          )
        }
        row {
          browserLink(
            "How to set up external mode",
            ServerMode.EXTERNAL_GUIDE,
          )
        }
        row {
          cell(external).bindSelected(
            { s.mode == ServerMode.EXTERNAL.id },
            {
              s.mode = if (it) {
                ServerMode.EXTERNAL.id
              } else {
                ServerMode.MANAGED.id
              }
            },
          )
        }
        row("Backend:") {
          comboBox(Backend.ids)
            .bindItem(s::backend.toNullableProperty())
            .comment(Backend.entries.joinToString("<br>") { it.label })
        }
        row("Endpoint:") {
          textField()
            .bindText(s::endpoint)
            .align(AlignX.FILL)
            .comment("Loopback only, e.g. http://127.0.0.1:1234/v1")
            .validationOnApply {
              if (!external.isSelected) return@validationOnApply null
              CompletionConfig.endpointProblem(it.text)?.let(::error)
            }
        }
        row("Model:") {
          textField()
            .bindText(s::model)
            .align(AlignX.FILL)
            .comment("Exact id from GET /v1/models (openai backend)")
        }
        row("API token:") {
          cell(tokenField)
            .align(AlignX.FILL)
            .comment(
              "Only if the server requires one. Sent as " +
                "\"Authorization: Bearer &lt;token&gt;\" with every " +
                "request. Kept in the IDE password storage, not in the " +
                "settings files."
            )
        }
        row("FIM template:") {
          comboBox(FimTemplate.ids)
            .bindItem(s::fimTemplate.toNullableProperty())
            .comment(
              "openai backend only; llama-server picks its own. " +
                FimTemplate.entries.joinToString(", ") {
                  "${it.id} = ${it.label}"
                }
            )
        }
      }.expanded = s.mode == ServerMode.EXTERNAL.id
    }
    panel = created
    models = modelsPart
    status = statusPart
    history = historyPart
    val ticking = Timer(REFRESH_MS) { refresh() }
    ticking.start()
    timer = ticking
    // From the welcome screen no project has started the model yet.
    service.warmupInBackground()
    return created
  }

  private fun refresh() {
    models?.refresh()
    status?.refresh()
    history?.refresh()
  }

  override fun isModified(): Boolean =
    panel?.isModified() == true || tokenModified()

  private fun typedToken(): String = String(tokenField.password).trim()

  private fun tokenModified(): Boolean {
    val saved = savedToken ?: return false
    return typedToken() != saved
  }

  override fun apply() {
    val current = panel ?: return
    val errors = current.validateAll()
    if (errors.isNotEmpty()) {
      throw ConfigurationException(errors.joinToString("\n") { it.message })
    }
    val changedToken = if (tokenModified()) typedToken() else null
    if (changedToken != null) {
      CompletionConfig.apiKeyProblem(changedToken)?.let {
        throw ConfigurationException(it)
      }
      savedToken = changedToken
    }
    current.apply()
    service<Comp1337Settings>().update { it.takePage(draft) }
    // The token is stored before the model starts with the settings.
    val service = service<LocalModelService>()
    if (changedToken != null) {
      service.settingsChanged(changedToken)
    } else {
      service.settingsChanged()
    }
    refresh()
  }

  override fun reset() {
    draft.takePage(service<Comp1337Settings>().state)
    panel?.reset()
    refresh()
    savedToken = null
    tokenField.isEnabled = false
    val tokens = service<LocalModelService>().externalToken
    val app = ApplicationManager.getApplication()
    app.executeOnPooledThread {
      val loaded = tokens.get()
      app.invokeLater(
        {
          savedToken = loaded
          tokenField.text = loaded
          tokenField.isEnabled = true
        },
        ModalityState.any(),
      )
    }
  }

  override fun disposeUIResources() {
    timer?.stop()
    timer = null
    status?.close()
    status = null
    models = null
    history = null
    panel = null
  }

  private companion object {
    const val REFRESH_MS = 300
  }
}
