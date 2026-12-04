# comp1337

comp1337 provides inline code completions in JetBrains
IDEs from a fill-in-the-middle (FIM) model running on your own machine.
Suggestions render as ghost text and accept with Tab. Your code never
leaves the machine: completions only ever go to a loopback server.

## Two ways to run the model

### Managed mode (default)

comp1337 downloads and runs the model server itself:

1. On first use it shows a notification with **Download** and
   **Use my own server (advanced)**. Nothing is downloaded until you
   click Download (or **Download** next to a model in the settings).
2. It fetches a pinned llama.cpp `llama-server` build (release `b12370`,
   26 to 38 MB) from GitHub and the chosen model from Hugging Face, and
   refuses either unless its size and SHA-256 match the pin. It fetches
   each file in 16 MiB pieces over 8 connections at once, since one
   connection to Hugging Face's CDN can be stuck at a fraction of the
   line's speed; a piece that stalls for 15 s is fetched again. It asks
   GitHub or Hugging Face once where the file is (they redirect to their
   CDNs) and fetches every piece from there, so a download costs those
   sites one request, not one per piece. Files land
   under the IDE system folder, in `comp1337/`, under content-addressed
   names. After each install it deletes server builds and models that no
   current pin uses (older plugin versions' files, cancelled downloads);
   models of the other current choices stay, so switching back is free.
3. It starts `llama-server` on a free loopback port, waits for
   `/health`, and stops it when the IDE exits. A server that fails to
   start is reported once (with the tail of its log) and not retried
   until you click **Try Again** in the settings, change the settings
   or reinstall.

The server is locked down so other users and processes on the machine,
and web pages in your browser, cannot use it or watch your code go by:

- Every start gets a fresh random 256-bit API key. comp1337 hands it to
  `llama-server` in the `LLAMA_API_KEY` environment variable, not on
  the command line (which every user can read in the process list), and
  sends it as a Bearer token. Requests without it get HTTP 401; only
  `/health` stays open.
- `--no-slots` turns off `/slots`, which would show the prompts being
  processed; `--no-webui` turns off the built-in chat page.
- `--cors-origins localhost` refuses cross-origin requests, so no web
  page can reach the server through your browser.
- Inherited `LLAMA_*` environment variables are dropped before the
  start, since `llama-server` reads most options from them; others
  (such as GPU device selection) pass through.

| Model | Download | Notes |
| --- | --- | --- |
| Qwen2.5-Coder 0.5B | 531 MB | fine on CPU |
| Qwen2.5-Coder 1.5B | 1.6 GB | default, about 3 GB VRAM |
| Qwen2.5-Coder 7B | 8.1 GB | about 10 GB VRAM |

All are base (FIM-capable) Q8_0 GGUFs from `ggml-org`, Apache 2.0.

**Disk space:** the settings page lists every model with where it is
saved and a **Remove...** button, and **Remove All Downloads...** stops
the server and removes it and every model (your history stays). Each
asks "Are you sure" first. Uninstalling the plugin does not delete the
downloads, so remove them first, or delete the `comp1337` folder in
the IDE system folder by hand.
Qwen2.5-Coder 3B is left out because of its research-only license.

Builds exist for Linux and Windows (x64 and arm64, Vulkan) and macOS
(Apple silicon and Intel, Metal). The Vulkan builds fall back to their
bundled CPU backends when no Vulkan device is present. Turn off "Use the
GPU" to force CPU.

### External mode

**For advanced users** who already run their own model server. If you
only want completions, use managed mode: it needs no setup.

Setup:

1. Start a server on this machine with a **base** (FIM-capable, not
   instruct or chat) coder model, such as a Qwen2.5-Coder base model.
2. In **Settings | Tools | comp1337**, open **External Server
   (Advanced)** at the bottom, tick **Use my own server instead of the
   models above**, and fill in the fields:

   | Server | Backend | Endpoint | Model | FIM template |
   | --- | --- | --- | --- | --- |
   | LM Studio | `openai` | `http://127.0.0.1:1234/v1` | id from `GET /v1/models` | matches the model |
   | Ollama | `openai` | `http://127.0.0.1:11434/v1` | id from `GET /v1/models` | matches the model |
   | llama-server | `llamacpp` | `http://127.0.0.1:8080` (no `/v1`) | not used | not used |

   Use the port your server actually listens on.
3. If the server requires an API token (for example `llama-server
   --api-key`), enter it under **API token**.
4. Click **Apply** and type in an editor. The status bar shows ● after
   an answer, or ⚠ with the reason in its tooltip. Failures also show a
   notice with a link back to this guide.

What comp1337 sends:

- `openai` backend: `POST {endpoint}/completions` with a raw FIM prompt
  in the chosen template and its stop tokens.
- `llamacpp` backend: `POST {endpoint}/infill` with `input_prefix` /
  `input_suffix` and `cache_prompt` for KV-cache reuse; llama-server
  uses the model's own FIM tokens.

Only `localhost`, numeric `127.x.x.x` and loopback IPv6 such as `[::1]`
are accepted; other host names are refused without a DNS lookup.

The API token is sent as `Authorization: Bearer <token>` with every
request. It is kept in the IDE's password storage (the system keychain
by default), not in the settings files. A server that answers HTTP 401
gets a notice pointing at that field.

External mode is only as locked down as the server you run: comp1337
keeps your code on loopback, but whether other users, processes or web
pages can use the server is up to its own settings. Managed mode is
locked down for you (see above).

| Template | Models | Prompt shape |
| --- | --- | --- |
| `qwen` | Qwen2.5-Coder, Qwen3-Coder | `<\|fim_prefix\|>P<\|fim_suffix\|>S<\|fim_middle\|>` |
| `starcoder2` | StarCoder2 | `<fim_prefix>P<fim_suffix>S<fim_middle>` |
| `codellama` | Code Llama | `<PRE> P <SUF>S <MID>` |
| `deepseek` | DeepSeek-Coder | `<｜fim▁begin｜>P<｜fim▁hole｜>S<｜fim▁end｜>` |
| `codestral` | Codestral | `[SUFFIX]S[PREFIX]P` |

Use a base (non-instruct) model for true FIM.

## Your history in every prompt

comp1337 shows the model the suggestions you accepted, so completions
lean toward how you write code. No training: the history is part of
the prompt, and llama-server caches it.

**What is recorded.** Only suggestions, never what you type yourself:

- **Accepted**, and still exactly as inserted when the keep time
  (30 s by default) ends: kept, and shown to the model.
- **Undone** with Undo: recorded as undone, never shown to the model (a
  code model imitates what it sees, so showing it would backfire).
- **Edited or deleted by hand** within the keep time: not recorded.

Each entry is one JSON line in `history.jsonl` in the IDE system
folder, under `comp1337/`: the time, file, model, up to 1500 characters
before the suggestion, the suggestion, and up to 500 after it. Nothing
leaves the machine.

**How it is shown.** The accepted suggestions, each with up to 300
characters before and 100 after, go in front of every prompt as files of
a repository, the format Qwen2.5-Coder was trained on (llama-server's
`input_extra` in managed mode; written into the prompt for the `qwen`
template in external mode). Oldest first, so a new accept is appended
and only that one file costs processing; everything before it stays in
llama-server's prompt cache. When the library outgrows its budget it is
reset to the newest history that fills three quarters of it, so the one
full re-read this costs is rare. The startup warmup builds the cache.

Managed mode gives the 0.5B and 1.5B models their full 32k-token context
(16k for 7B), and the history budget (60,000 characters by default) is
capped to what fits. Without a GPU, keep the budget small: a long
prompt slows every answer on a CPU.

**Teaching it yourself.** Settings | Tools | comp1337 says how much
history there is and how much of it the model is shown, and lists every
entry, newest first. From there you can:

- **View and Edit...** an entry (or double-click it): the code before,
  the suggestion and the code after, and whether it counts as kept.
  Turn a suggestion into what you would have written and the model
  sees that instead.
- **Delete...** the selected entries, or **Delete All...**.
- **Export...** the whole history to a file, and **Import...** such a
  file, for example from another machine. Imported entries are added
  after yours, as the newest; entries you already have are skipped. A
  file with a line that is not a history entry is refused as a whole.

The file format is the one described above: one JSON object per line
with the string fields `time`, `label` (`accepted` or `undone`),
`file`, `model`, `before`, `suggestion` and `after`.

## How completions work

- Implements the IntelliJ Platform inline completion extension point
  (`com.intellij.inline.completion.provider`), registered first: the
  IDE asks providers in order and takes the first willing one, so
  otherwise JetBrains' bundled Full Line completion would answer every
  request. Pause comp1337 in its settings to get Full Line back.
- Typing triggers a request after a short debounce; the explicit
  "show inline completion" action triggers one immediately. Every newer
  keystroke cancels the request in flight, which aborts the HTTP exchange.
- llama-server gets half the request timeout as `t_max_predict_ms`:
  once it has generated that long and finished a line, it stops and
  returns what it has, so a slow answer still gives you the current
  line instead of a timeout. External servers have no such limit.
- The answer is pruned before display:
  - if the server stopped at the token limit, the unfinished last line
    is dropped;
  - the IDE parses the file as it would read with the suggestion
    inserted, and the suggestion is cut where the innermost named
    element around the caret (function, class) ends, so finishing the
    current function never runs on into the next one;
  - mid-line it is cut to one line, and text that repeats what already
    follows the caret is dropped.
- The status bar shows what comp1337 is doing: `comp1337 ●` ready,
  `…` thinking or starting llama-server, `↓` needs download or
  downloading, `⚠` error or timeouts, `○` paused. The tooltip has the
  detail (the exact error, the server's port, how long the last
  suggestion took, or "nothing to suggest here" when the model answered
  with nothing usable); a click opens the settings.
- Failures are reported, not swallowed: a bad setting, an unreachable
  server, an HTTP error or a run of timeouts shows one notification per
  distinct problem, and another when the server recovers.
- A startup activity warms the model (and in managed mode starts the
  server) once per IDE session, with the code around the caret of the
  editor you have open, so the GPU kernels and the prompt cache are
  ready where you start typing.
- For the first minute after llama-server starts, managed requests get
  three times the timeout while it warms up.

## The settings page

**Settings | Tools | comp1337** has three parts, and two folded away:

- **Models**, at the top: for each managed model whether it is
  downloaded, where it is (or will be) saved, and a button to download,
  cancel or remove it. The radio buttons pick the model to run. Greyed
  out in external mode.
- **Status**: in large type what comp1337 is doing right now (Running,
  Starting, Paused, Downloading, Waiting for a download, Running
  slowly, Problem) with the reason under it.
  - **Pause** stops asking the model and stops llama-server, which
    frees its memory, at once and until you click **Resume**, also
    across IDE restarts.
  - **Try it**: a small editor where you type and comp1337 suggests
    the rest in grey, as in a real editor; Tab accepts. Nothing typed
    there is recorded.
- **Your History**: see "Teaching it yourself" above.
- **External Server (Advanced)** and **Fine Tuning (Advanced)**: your
  own server, and the numbers in the table below.

Downloading, removing, pausing and the history buttons act at once;
everything else waits for **Apply**.

## Settings

| Setting | Default | Range | Meaning |
| --- | --- | --- | --- |
| Paused | false | | the Pause and Resume button |
| Use my own server | false | | external mode instead of managed |
| Managed model | `qwen2.5-coder-1.5b` | see above | managed only |
| Use the GPU | true | | managed only; `-ngl 999` or `0` |
| Record accepted suggestions | true | | build the history |
| Keep time (s) | 30 | 1 to 600 | wait before judging an accept |
| Show the model my accepted suggestions | true | | history in prompts |
| History (characters) | 60000 | 1000 to 300000 | capped to the context |
| Backend | `openai` | `openai`, `llamacpp` | external only |
| Endpoint | `http://127.0.0.1:1234/v1` | loopback only | external only |
| Model | `qwen2.5-coder-1.5b` | required for `openai` | external only |
| API token | empty | visible ASCII, no spaces | external only, in the keychain |
| FIM template | `qwen` | see above | external `openai` only |
| Max tokens | 64 | 1 to 1024 | generation budget |
| Prefix chars | 4000 | 0 to 64000 | text before the caret |
| Suffix chars | 1000 | 0 to 64000 | text after the caret |
| Timeout (ms) | 1500 | 100 to 60000 | slower answers are dropped |
| Debounce (ms) | 100 | 0 to 2000 | pause after typing |

## Compatibility

Tested by hand on **PyCharm 2026.1.4 Community Edition**, and nothing
else.

It declares support for IntelliJ Platform 2026.1 (build 261) and every
later version, in any IDE, since it depends only on
`com.intellij.modules.platform`. It is compiled against PyCharm 2026.1,
and the Plugin Verifier finds no API problems against 2026.1, 2026.2
and 2026.3, so other versions are expected to work. Nobody has checked,
and nobody plans to.

So, in the words of a certain San Francisco police inspector: you've
got to ask yourself one question: "Do I feel lucky?" Well, do ya, punk?

## License and disclaimer

comp1337 is licensed by its developer under the Apache License 2.0
(see `LICENSE`). JetBrains is not a party to this license.

This is made available as is, with no promise of any functionality or
of being fit for any purpose. By using this plugin, you accept that you
alone are responsible for any damages, perceived or realized, that you
may experience, with no regard for what part comp1337 may have played.

The comp1337 plugin is a random word generator that uses a random
predictor to predict what you might wish to write. It makes *no*
attempt to provide true or correct guesses. It aims only at guessing
what you are trying to write, not what you *should* be writing.

## LIMITATION OF LIABILITY

**TO THE MAXIMUM EXTENT PERMITTED BY APPLICABLE LAW, IN NO EVENT WILL
THE DEVELOPER OR ANY CONTRIBUTOR OF COMP1337 BE LIABLE TO YOU OR TO ANY
THIRD PARTY FOR ANY DAMAGES WHATSOEVER, WHETHER DIRECT, INDIRECT,
INCIDENTAL, SPECIAL, EXEMPLARY OR CONSEQUENTIAL (INCLUDING, BUT NOT
LIMITED TO, LOSS OF DATA, LOSS OF WORK, LOST PROFITS, BUSINESS
INTERRUPTION, OR DAMAGE TO HARDWARE OR SOFTWARE), HOWEVER CAUSED AND ON
ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY OR TORT
(INCLUDING NEGLIGENCE), ARISING IN ANY WAY OUT OF THE USE OF, OR THE
INABILITY TO USE, THIS PLUGIN, ITS SUGGESTIONS, OR THE SERVER AND MODELS
IT DOWNLOADS AND RUNS, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH
DAMAGES. COMP1337 IS FREE OF CHARGE, AND THE TOTAL LIABILITY OF ITS
DEVELOPER AND CONTRIBUTORS IS ZERO (0).**

## Build and test

Needs JDK 21. The first build downloads PyCharm 2026.1 (several GB) as
the compile target.

```bash
./gradlew check          # tests, coverage gate, mutation gate
./gradlew runIde         # sandboxed IDE with the plugin installed
./gradlew buildPlugin    # plugin zip in build/distributions
./gradlew verifyPlugin   # Plugin Verifier against supported IDEs
```

CI (GitHub Actions, started by hand only: Actions, pick the workflow,
Run workflow, pick the branch): `build.yml` runs `check`, `buildPlugin`
and `verifyPlugin` on Linux. `platforms.yml` runs the unit tests and
the managed smoke test (below) on Windows x64 and on macOS for both
Apple silicon and Intel, which the build machine cannot cover; failed
tests show as annotations on the run.

`check` fails unless both gates pass:

- **JaCoCo**: 100% line and branch coverage of every class except the
  six IDE adapters (`LocalCompletionProvider`, `LocalModelService`,
  `Comp1337Configurable`, `WarmupStartupActivity`, `InstallTask`,
  `AcceptedSuggestionHandler`). Those only connect platform types to the
  measured classes and need a running IDE.
- **PIT** (`STRONGER` mutators): 100% mutation score over the same
  classes. To keep that honest for Kotlin:
  - Main sources compile without Kotlin's null-check intrinsics, since a
    check that Kotlin callers can never trip is a mutant no test can kill.
  - The engine tests run twice, with collaborators that suspend and
    with ones that answer immediately, so both paths of every
    suspension point are exercised.
  - `pitest-kotlin-filter` drops two kinds of unkillable mutant: the
    `throwOnFailure` call on entry to a suspend function's state machine
    (nothing can have failed yet), and the `closeFinally` call of
    Kotlin's `use {}` (skipping it only leaks a file descriptor, which a
    test on Linux cannot observe).

`ManagedSmokeTest` runs the real thing: it downloads the pinned
llama-server and 0.5B model, starts the server, checks a completion
and checks that a request without the API key is refused. It needs
network and about 600 MB, so it only runs with
`COMP1337_SMOKE=1 ./gradlew test --tests '*ManagedSmokeTest'`.

Reports land in `build/reports/jacoco` and `build/reports/pitest`.

## Releasing

Releases are cut by nine buttons under GitHub Actions, the same release
machinery as worktoy: `micro-dev`, `micro-rc`, `micro-lts`, and the
same for `minor` and `major`. Each runs by hand only, from `main`
alone. A press tests everything (`check`, the Plugin Verifier and the
Windows and macOS smoke tests), stamps the version into
`build.gradle.kts`, builds the plugin, uploads it to the JetBrains
Marketplace and cuts a GitHub release with the zip attached:

| Kind | Version | Marketplace channel | GitHub |
| --- | --- | --- | --- |
| dev | `X.Y.Z-devN` | `dev` | pre-release |
| rc | `X.Y.Z-rcN` | `rc` | pre-release |
| lts | `X.Y.Z` | default (stable) | release |

`bin/release_tooling/VERSION` holds the state that decides which
presses are accepted and which version each one publishes; its header
explains the rules. In short: a dev cycle, then at least one release
candidate, then the lts release. The first press of a cycle, and each
rc0 and lts press, runs only when its `bin/release_tooling/<button>.safety`
file reads `ALLOW` in the commit the button is pressed on; every press
locks all safeties back to `STOP`. A refused press says why and lists
the presses accepted instead. The tooling's tests run with
`python -B -m unittest discover -s tests -t .` in `bin/release_tooling`.

Uploading needs a JetBrains Marketplace token in the repository secret
`PUBLISH_TOKEN`. The very first upload of a plugin must be made by hand
on the Marketplace website: press with the Marketplace box unticked and
upload the zip from the GitHub release.
