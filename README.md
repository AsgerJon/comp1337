# comp1337

comp1337 ("comp elite") provides inline code completions in JetBrains
IDEs from a fill-in-the-middle (FIM) model running on your own machine.
Suggestions render as ghost text and accept with Tab. Nothing leaves the
machine: endpoints that are not loopback are refused.

## How it works

- Implements the IntelliJ Platform inline completion extension point
  (`com.intellij.inline.completion.provider`).
- Typing triggers a request after a short debounce; the explicit
  "show inline completion" action triggers one immediately. Every newer
  keystroke cancels the request in flight, which aborts the HTTP exchange.
- The text around the caret (windowed by prefix / suffix chars) goes to a
  local server:
  - **LM Studio / Ollama** (`backend = openai`):
    `POST {endpoint}/completions` with a raw FIM prompt in the chosen
    template and its stop tokens.
  - **llama.cpp `llama-server`** (`backend = llamacpp`):
    `POST {endpoint}/infill` with `input_prefix` / `input_suffix` and
    `cache_prompt` for KV-cache reuse. The server builds the FIM prompt.
- The answer is cleaned before display: mid-line it is cut to one line,
  and text that repeats what already follows the caret is dropped.
- Failures are reported, not swallowed: a bad setting, an unreachable
  server, an HTTP error or a run of timeouts shows one notification per
  distinct problem, and another when the server recovers.
- A startup activity warms the model once per IDE session.

## FIM templates (`openai` backend)

| Id | Models | Prompt shape |
| --- | --- | --- |
| `qwen` | Qwen2.5-Coder, Qwen3-Coder | `<\|fim_prefix\|>P<\|fim_suffix\|>S<\|fim_middle\|>` |
| `starcoder2` | StarCoder2 | `<fim_prefix>P<fim_suffix>S<fim_middle>` |
| `codellama` | Code Llama | `<PRE> P <SUF>S <MID>` |
| `deepseek` | DeepSeek-Coder | `<｜fim▁begin｜>P<｜fim▁hole｜>S<｜fim▁end｜>` |
| `codestral` | Codestral | `[SUFFIX]S[PREFIX]P` |

Use a base (non-instruct) model for true FIM.

## Recommended setup (RTX 5060, 8 GB VRAM)

Qwen2.5-Coder-1.5B, Q4_K_M GGUF (base variant) in LM Studio 0.3.15 or
newer. About 1 GB of VRAM, leaving room for the KV cache; 64 tokens land
well under a second on GPU.

1. In LM Studio, download the model and load it with GPU offload at 100%
   and context 4096.
2. Run `lms server start`. It binds `127.0.0.1:1234` by default; keep
   "Serve on Local Network" off.
3. Run `curl http://127.0.0.1:1234/v1/models` and copy the exact model id.
4. In the IDE, open Settings | Tools | comp1337 and set endpoint
   `http://127.0.0.1:1234/v1`, backend `openai`, the model id from step 3
   and FIM template `qwen`.

Smoke-test the FIM path without the IDE:

```bash
curl http://127.0.0.1:1234/v1/completions \
  -H 'Content-Type: application/json' -d '{
  "model": "<id-from-/v1/models>",
  "prompt": "<|fim_prefix|>def add(a, b):\n    return <|fim_suffix|>\n<|fim_middle|>",
  "max_tokens": 16, "temperature": 0, "stream": false,
  "stop": ["<|endoftext|>", "<|file_sep|>", "<|fim_prefix|>"]
}'
```

## Settings

| Setting | Default | Range | Meaning |
| --- | --- | --- | --- |
| Enabled | true | | master switch |
| Backend | `openai` | `openai`, `llamacpp` | HTTP dialect |
| Endpoint | `http://127.0.0.1:1234/v1` | loopback only | server base URL |
| Model | `qwen2.5-coder-1.5b` | required for `openai` | id from `/v1/models` |
| FIM template | `qwen` | see above | `openai` only |
| Max tokens | 64 | 1 to 1024 | generation budget |
| Prefix chars | 4000 | 0 to 64000 | text before the caret |
| Suffix chars | 1000 | 0 to 64000 | text after the caret |
| Timeout (ms) | 1500 | 100 to 60000 | slower answers are dropped |
| Debounce (ms) | 100 | 0 to 2000 | pause after typing |

Accepted endpoint hosts are `localhost`, numeric `127.x.x.x` and loopback
IPv6 such as `[::1]`. Other host names are refused without a DNS lookup.

## Compatibility

Supports IntelliJ Platform 2026.1 (build 261) and later, in any IDE, since
it depends only on `com.intellij.modules.platform`. It is compiled against
PyCharm 2026.1, and the Plugin Verifier checks it against 2026.1, 2026.2
and 2026.3.

## Build and test

Needs JDK 21. The first build downloads PyCharm 2026.1 (several GB) as
the compile target.

```bash
./gradlew check          # tests, coverage gate, mutation gate
./gradlew runIde         # sandboxed IDE with the plugin installed
./gradlew buildPlugin    # plugin zip in build/distributions
./gradlew verifyPlugin   # Plugin Verifier against supported IDEs
```

`check` fails unless both gates pass:

- **JaCoCo**: 100% line and branch coverage of every class except the
  four IDE adapters (`LocalCompletionProvider`, `LocalModelService`,
  `Comp1337Configurable`, `WarmupStartupActivity`). Those only connect
  platform types to the measured classes and need a running IDE.
- **PIT** (`STRONGER` mutators): 100% mutation score over the same
  classes. To keep that honest for Kotlin:
  - Main sources compile without Kotlin's null-check intrinsics, since a
    check that Kotlin callers can never trip is a mutant no test can kill.
  - The engine tests run twice, with collaborators that suspend and
    with ones that answer immediately, so both paths of every
    suspension point are exercised.
  - `pitest-kotlin-filter` drops exactly one provably equivalent mutant
    per suspend function: the `throwOnFailure` call on entry to its
    state machine, before anything can have failed.

Reports land in `build/reports/jacoco` and `build/reports/pitest`.

## Publishing

`./gradlew signPlugin publishPlugin` reads `CERTIFICATE_CHAIN`,
`PRIVATE_KEY`, `PRIVATE_KEY_PASSWORD` and `PUBLISH_TOKEN` from the
environment.

The name: Mayday, from the French *venez m'aider* ("come help me"), for
when cloud Copilot is too slow.
