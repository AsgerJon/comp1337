package com.asgerjon.comp1337

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.components.service
import com.intellij.openapi.options.Configurable
import com.intellij.openapi.options.ConfigurationException
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.ui.DialogPanel
import com.intellij.openapi.ui.Messages
import com.intellij.ui.components.JBPasswordField
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.bindIntText
import com.intellij.ui.dsl.builder.bindItem
import com.intellij.ui.dsl.builder.bindSelected
import com.intellij.ui.dsl.builder.bindText
import com.intellij.ui.dsl.builder.panel
import com.intellij.ui.dsl.builder.toNullableProperty
import javax.swing.JComponent

/**
 * IDE glue: the Settings > Tools > comp1337 page. The API token is not
 * a persisted setting: it is read from and written to the IDE password
 * storage on a pooled thread, since that storage blocks.
 */
class Comp1337Configurable : Configurable {
  private var panel: DialogPanel? = null

  private val tokenField = JBPasswordField()

  /** The stored token as last loaded or applied; null while loading. */
  private var savedToken: String? = null

  override fun getDisplayName(): String = "comp1337"

  override fun createComponent(): JComponent {
    val s = service<Comp1337Settings>().state
    var modeBox: ComboBox<String>? = null
    val created = panel {
      row {
        checkBox("Enable local inline completions")
          .bindSelected(s::enabled)
      }
      group("Server") {
        row("Mode:") {
          modeBox = comboBox(ServerMode.ids)
            .bindItem(s::mode.toNullableProperty())
            .comment(ServerMode.entries.joinToString("<br>") { it.label })
            .component
        }
      }
      group("Managed llama-server") {
        row("Model:") {
          comboBox(ManagedModel.ids)
            .bindItem(s::managedModel.toNullableProperty())
            .comment(
              ManagedModel.entries.joinToString("<br>") {
                "${it.id}: ${it.label}"
              }
            )
        }
        row {
          checkBox("Use the GPU (Vulkan, or Metal on macOS)")
            .bindSelected(s::useGpu)
        }
        row {
          button("Download now") {
            service<LocalModelService>().install()
          }.comment(
            "Fetches llama-server ${ServerBuild.RELEASE} from github.com " +
              "and the model from huggingface.co, checks SHA-256, and " +
              "stores them in the IDE system folder. Apply first if you " +
              "changed the model."
          )
        }
        row {
          val service = service<LocalModelService>()
          val size = label(downloaded(service.runtime.downloadedBytes()))
            .component
          button("Delete downloaded files") {
            val sure = Messages.showYesNoDialog(
              "Stop llama-server and delete the downloaded server and " +
                "models? Managed mode offers the download again on the " +
                "next completion. Your history is kept.",
              "comp1337",
              Messages.getQuestionIcon(),
            )
            if (sure == Messages.YES) {
              service.deleteDownloads {
                size.text = downloaded(service.runtime.downloadedBytes())
              }
            }
          }.comment(
            "Stored in ${service.root}. Uninstalling the plugin does " +
              "not delete them; use this button first."
          )
        }
      }
      group("External server (advanced)") {
        row {
          text(
            "For advanced users who run their own model server; managed " +
              "mode needs no setup. These fields are only used when Mode " +
              "is external."
          )
        }
        row {
          browserLink(
            "How to set up external mode",
            ServerMode.EXTERNAL_GUIDE,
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
              val external = modeBox?.item == ServerMode.EXTERNAL.id
              if (!external) return@validationOnApply null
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
              "Only if your server requires one. Sent as " +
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
      }
      group("Your history") {
        row {
          checkBox("Record accepted suggestions")
            .bindSelected(s::recordFeedback)
            .comment(
              "Only suggestions are recorded, never what you type. " +
                "Accepted and untouched after the keep time: kept. " +
                "Undone with Undo: recorded as undone. Edited or deleted " +
                "by hand: not recorded. Stored only on this machine."
            )
        }
        row("Keep time (s):") {
          intTextField(CompletionConfig.KEEP_SECONDS_RANGE)
            .bindIntText(s::keepSeconds)
        }
        row {
          checkBox("Show the model my accepted suggestions")
            .bindSelected(s::useHistory)
            .comment(
              "The newest accepted suggestions go in front of every " +
                "prompt as files of a repository, so completions lean " +
                "toward how you write. Cached by llama-server: it costs " +
                "a few seconds at startup on a GPU, little per keystroke."
            )
        }
        row("History (characters):") {
          intTextField(CompletionConfig.HISTORY_CHARS_RANGE)
            .bindIntText(s::historyChars)
            .comment(
              "Capped to what fits the managed model's context. Without " +
                "a GPU, keep this small: a long prompt slows every answer."
            )
        }
        row {
          val feedback = service<LocalModelService>().feedback
          val counts = try {
            "${feedback.count(FeedbackLabel.ACCEPTED)} accepted, " +
              "${feedback.count(FeedbackLabel.UNDONE)} undone"
          } catch (e: Comp1337Exception) {
            e.reason
          }
          val status = label(counts).component
          button("Delete history") {
            feedback.forget()
            status.text = "0 accepted, 0 undone"
          }
        }
      }
      group("Requests") {
        row("Max tokens:") {
          intTextField(CompletionConfig.MAX_TOKENS_RANGE)
            .bindIntText(s::maxTokens)
        }
        row("Prefix chars before caret:") {
          intTextField(CompletionConfig.PREFIX_CHARS_RANGE)
            .bindIntText(s::prefixChars)
        }
        row("Suffix chars after caret:") {
          intTextField(CompletionConfig.SUFFIX_CHARS_RANGE)
            .bindIntText(s::suffixChars)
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
    panel = created
    return created
  }

  private fun downloaded(bytes: Long): String =
    "Downloaded files: ${(bytes + MB - 1) / MB} MB"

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
    if (tokenModified()) {
      val token = typedToken()
      CompletionConfig.apiKeyProblem(token)?.let {
        throw ConfigurationException(it)
      }
      savedToken = token
      val tokens = service<LocalModelService>().externalToken
      ApplicationManager.getApplication().executeOnPooledThread {
        tokens.set(token)
      }
    }
    current.apply()
    service<LocalModelService>().settingsChanged()
  }

  override fun reset() {
    panel?.reset()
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
    panel = null
  }

  private companion object {
    const val MB = 1_000_000L
  }
}
