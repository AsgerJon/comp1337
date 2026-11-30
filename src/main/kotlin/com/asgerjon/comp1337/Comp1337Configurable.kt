package com.asgerjon.comp1337

import com.intellij.openapi.components.service
import com.intellij.openapi.options.Configurable
import com.intellij.openapi.options.ConfigurationException
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.ui.DialogPanel
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.bindIntText
import com.intellij.ui.dsl.builder.bindItem
import com.intellij.ui.dsl.builder.bindSelected
import com.intellij.ui.dsl.builder.bindText
import com.intellij.ui.dsl.builder.panel
import com.intellij.ui.dsl.builder.toNullableProperty
import javax.swing.JComponent

/** IDE glue: the Settings > Tools > comp1337 page. */
class Comp1337Configurable : Configurable {
  private var panel: DialogPanel? = null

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
      }
      group("External server") {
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
      group("Learn my style") {
        row {
          checkBox("Show the model suggestions I kept")
            .bindSelected(s::learnStyle)
            .comment(
              "Each accepted suggestion is checked again after the keep " +
                "time: still there (or changed a little) counts as kept. " +
                "Kept ones most like the code at the caret go into the " +
                "prompt as examples. Stored only on this machine."
            )
        }
        row("Examples per prompt:") {
          intTextField(CompletionConfig.STYLE_EXAMPLES_RANGE)
            .bindIntText(s::styleExamples)
        }
        row("Keep time (s):") {
          intTextField(CompletionConfig.STYLE_KEEP_SECONDS_RANGE)
            .bindIntText(s::styleKeepSeconds)
        }
        row {
          val memory = service<LocalModelService>().memory
          val kept = try {
            "${memory.countKept()} suggestions kept so far"
          } catch (e: Comp1337Exception) {
            e.reason
          }
          val status = label(kept).component
          button("Forget learned style") {
            memory.forget()
            status.text = "0 suggestions kept so far"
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

  override fun isModified(): Boolean = panel?.isModified() == true

  override fun apply() {
    val current = panel ?: return
    val errors = current.validateAll()
    if (errors.isNotEmpty()) {
      throw ConfigurationException(errors.joinToString("\n") { it.message })
    }
    current.apply()
    service<LocalModelService>().settingsChanged()
  }

  override fun reset() {
    panel?.reset()
  }

  override fun disposeUIResources() {
    panel = null
  }
}
