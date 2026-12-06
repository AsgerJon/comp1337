# comp1337

comp1337 provides inline code completions in JetBrains
IDEs from a fill-in-the-middle (FIM) model running on your own machine.
Suggestions render as ghost text and accept with Tab, or a word or a
line at a time (see [Keys](#keys)). Your code never leaves the machine:
completions only ever go to a loopback server.

What changed in each version is in [CHANGELOG.md](CHANGELOG.md).

## Contents

- [Getting started](#getting-started)
- [Keys](#keys)
- [The settings page](#the-settings-page)
  - [Models](#models)
  - [Status](#status)
  - [Pause and Resume](#pause-and-resume)
  - [Try it](#try-it)
  - [Fine Tuning](#fine-tuning)
  - [External Server](#external-server)
- [Two ways to run the model](#two-ways-to-run-the-model)
  - [Managed mode](#managed-mode-default)
  - [How downloads work](#how-downloads-work)
  - [Uninstalling](#uninstalling)
  - [External mode](#external-mode)
- [Your history in every prompt](#your-history-in-every-prompt)
- [How completions work](#how-completions-work)
- [Settings](#settings)
- [Development versions](#development-versions)
- [Compatibility](#compatibility)
- [License and disclaimer](#license-and-disclaimer)
- [Build and test](#build-and-test)
- [Releasing](#releasing)

## Getting started

1. Install **comp1337** from **Settings | Plugins | Marketplace**, and
   restart the IDE if it asks.
2. Open **Settings | Tools | comp1337**. The Status block says
   **Waiting for a download** and has a **Download 1.7 GB** button: the
   default model, Qwen2.5-Coder 1.5B, and llama-server, the program
   that runs it. Nothing is downloaded before you click. (A notice in
   the IDE offers the same download.)
3. The model's line under Models counts up. When the download has been
   checked and put in place, Status goes to **Starting** and then to
   **Running**.
4. Type in the **Try it** field on the same page, or in any editor. A
   suggestion appears in grey; **Tab** accepts it.

No account, no key and no configuration are needed. On a machine
without a graphics card, use Qwen2.5-Coder 0.5B instead: click
**Download** on its line, select it and click **Apply**.

## Keys

A suggestion can be taken whole or a piece at a time:

| Key | Takes | Its name in Settings \| Keymap |
| --- | --- | --- |
| **Tab** | the whole suggestion | Insert Inline Proposal |
| **Ctrl+Right** (Option+Right on macOS) | its next word | Insert Inline Proposal's Word |
| **Ctrl+Alt+Right** | the rest of its current line | Accept the Rest of the Suggested Line |
| **End** | the same | Insert Inline Proposal's Line |

- Tab, the word key and End are the IDE's own and work for every
  inline completion. The word key is whatever moves the caret to the
  next word in your keymap, and End whatever moves it to the end of
  the line. **Ctrl+Alt+Right is the one comp1337 adds**, under
  Plugins | comp1337 in the keymap settings.
- After a piece is taken, the rest of the suggestion stays in grey, so
  you can go on: three words, then the rest of the line, then Tab for
  what is left. No new request is made for that.
- Taking a line includes its line end, so the caret lands at the start
  of the next suggested line.
- While no suggestion is showing, every key does what it always did:
  Ctrl+Alt+Right goes forward in your navigation history, Ctrl+Right
  moves the caret a word.
- Some desktops take Ctrl+Alt with the arrow keys for themselves
  (GNOME switches workspaces with them), and then the IDE never sees
  the key. Give the action another key in **Settings | Keymap**; every
  key in the table can be changed there.
- The [Try it](#try-it) field in the settings takes the same keys.

**What each key leaves in your history.** An accepted suggestion
leaves a [record](#your-history-in-every-prompt), and a record is never
more than one line, whichever key accepted it:

- **Tab** leaves a record of the first line of what it inserted.
- **A line key** leaves a record of the line it took, so three presses
  are three records.
- **The word key** leaves nothing, unless you tick **Record suggestions
  that were accepted one word at a time** under Fine Tuning. Then the
  words accepted on one line are one record, together with the rest of
  that line if it is accepted right after them.

What you type yourself is never part of a record.

## The settings page

Everything is on one page, **Settings | Tools | comp1337**; a click on
`comp1337` in the status bar opens it. From the top it has
**Models**, **Status** and **Fine Tuning**, and, folded away at the
bottom, **External Server (Advanced)**.

The page has two kinds of controls:

- **Buttons act at once.** Download, Cancel, Remove, Pause, Resume,
  Try Again and the history buttons do their work when you click them.
  They do not wait for Apply, and closing the dialog with Cancel does
  not undo them.
- **Choices wait for Apply.** The selected model, the graphics card
  box, the three boxes under the history list and everything under
  Advanced and under External Server take effect when you click
  **Apply** or **OK**. The model is then started with the new settings
  right away, so the Status block tells you whether they work.

The page keeps itself current while it is open: download progress, the
status and the history list all follow what happens.

### Models

The models comp1337 can download and run for you, one line each:

| The line says | Meaning | Its button |
| --- | --- | --- |
| Not downloaded | not on this machine | **Download** |
| 312 of 1646 MB, with a bar | being downloaded now | **Cancel** |
| Downloaded | on this machine | **Remove...** |
| Downloaded, in use | on this machine, and the one comp1337 runs | **Remove...** |

- **Where it is saved.** Under each model is the full path of its
  file, or "Will be saved to" and the path before it is downloaded.
  You can select and copy it. **Open folder** shows a downloaded file
  in your file manager.
- **Download** fetches that model at once, whichever model is
  selected, and llama-server with it if that is not here yet. The
  numbers on the line count both. See
  [How downloads work](#how-downloads-work).
- **Cancel** stops the download within a fraction of a second and
  leaves nothing half-written behind. A cancelled download starts from
  the beginning next time.
- **Remove...** asks "Are you sure", then deletes that model's file
  and nothing else. If llama-server is running that model, it is
  stopped first. You can download the model again later.
- **Remove All Downloads...** asks, then stops llama-server and
  deletes it and every model. Your history and the server log stay.
- **One thing at a time.** While a download runs, the other Download
  and Remove buttons are greyed out until it is done or cancelled.
- **The radio buttons** pick the model to run. Like every choice, the
  pick takes effect on Apply. Picking a model that is not downloaded
  is fine: Status then says Waiting for a download and offers it.
- **Use the graphics card** runs the model on the GPU (Vulkan, or
  Metal on macOS). Untick it to force the CPU.
- The last line says whether **llama-server** itself is downloaded. It
  comes with the first model and is shared by all of them.

In external mode the whole block is greyed out and says so: your own
server decides which model runs. Models you downloaded stay on disk.

Downloads live in the IDE system folder, under `comp1337/`, not in
the plugin. When you uninstall comp1337 it asks whether they are to be
deleted too; see [Uninstalling](#uninstalling).

### Status

One word in large type says what comp1337 is doing right now, with the
reason in plain words under it:

| Status | What it means | What you can do |
| --- | --- | --- |
| **Running** (green) | The model is loaded and answers. Under it: how long the last suggestion took, or that there was nothing to suggest. | **Pause** |
| **Starting** (blue) | llama-server is loading the model, which takes a few seconds, or nothing has asked for a suggestion yet. | Wait, or **Pause** |
| **Downloading** (blue) | The selected model is being downloaded; suggestions begin by themselves when it is done. | Wait, or **Cancel** on the model's line |
| **Waiting for a download** (amber) | The selected model, or llama-server, is not on this machine. Nothing is downloaded without a click. | **Download**, with the size on the button |
| **Running slowly** (amber) | The last request got no answer within the timeout. | Raise the timeout, pick a smaller model, or turn the graphics card on |
| **Problem** (red) | Something failed. Under it is the exact reason: the end of llama-server's log and where the log is, an HTTP error, an unreachable server, a setting out of range. | Fix the cause, then **Try Again** |
| **Paused** | You paused comp1337. Under it: whether the model is ready to start again. | **Resume** |

- **Try Again** starts over after a problem: it forgets the failed
  start and starts and warms up the model again. Before 0.3.0 a failed
  start was only retried after a settings change or a reinstall.
- A download of a model that is *not* the selected one does not change
  the status: the selected model keeps running meanwhile, and the
  download shows on its own line.
- The status bar shows the same status as a symbol: `comp1337 ●`
  running, `…` starting or thinking, `↓` waiting for a download or
  downloading, `⚠` slow or a problem, `○` paused. Its tooltip has the
  reason.

### Pause and Resume

**Pause** is the on and off switch; there is no separate Enable box.

- It works at once: no more requests are made, and llama-server is
  stopped, which frees its memory and the graphics card. In external
  mode nothing more is sent to your server.
- It lasts until you click **Resume**, also across IDE restarts. A
  paused comp1337 does not start the model when the IDE starts.
- While paused, comp1337 steps aside, so JetBrains' own Full Line
  completion answers again if you have it.
- A download that is running continues.
- **Resume** starts llama-server again and warms the model up: Status
  goes to Starting, then Running.

### Try it

An editor in the Status block, twelve lines tall, with line numbers.
Type in it and, after the same short pause as in a real editor,
comp1337 shows its suggestion in grey at the caret. **Tab** accepts
it, and the [keys](#keys) for the next word and the rest of the line
work as in a real editor; typing on or moving the caret dismisses it.

It is dressed as a building site so that it cannot be mistaken for
anything else on the page: a frame of black and yellow tape, a yellow
strip for the line numbers, and yellow text on asphalt with keywords
in orange. It looks the same under every theme of the IDE.

- It asks the same model with the same settings and the same history
  as a real editor, so it is the quick way to see whether comp1337
  works, to compare models, and to see what a setting does. It uses
  the settings as applied, so click **Apply** first if you changed any.
- **Nothing typed or accepted there leaves a record** in your history.
- One difference from a real editor: there the suggestion is cut where
  the function around the caret ends, which needs a real file. In the
  Try it field it is not, so a suggestion can run longer.
- While comp1337 is paused, downloading or failing, the field shows no
  suggestions; the status above it says why.

### Fine Tuning

Everything that shapes what comp1337 suggests to you: your history,
which is the records of the suggestions you accepted, and, folded away
under **Advanced**, the numbers.

comp1337 learns from the suggestions you accept. An accepted
suggestion leaves a **record**: its context, which is the code in
front of it, and the first line of what was accepted. The newest kept
records are shown to the model in front of every request, so it leans
toward how you write. How that works, and exactly what a record holds,
is in [Your history in every prompt](#your-history-in-every-prompt).
This part of the page is where you see and manage the records.

- **How many there are**, in one line, for example
  `Records: 412 kept, 37 undone, 1.3 MB on disk. The model is shown
  the newest 96 kept.` The model is shown as many of the newest kept
  records as fit the history size under Advanced.
- **The list** has every record, newest first: when, in which file,
  whether it was kept or undone, and the accepted suggestion.

| Button | What it does |
| --- | --- |
| **View and Edit...** | Opens the selected record (so does a double-click): its context, the accepted suggestion, the code after it, and a box for whether the record counts as kept. **Save** puts your version in its place; the time, file and model stay. |
| **Delete...** | Asks, then deletes the selected records. Select several with Shift or Ctrl. |
| **Import...** | Adds the records of a file that Export wrote. |
| **Export...** | Writes every record, kept and undone, to a file you choose. |
| **Delete All...** | Asks, then deletes every record. |

Ways to teach comp1337 with it:

- **Delete** records you do not want copied. A suggestion you accepted
  but would not write that way again keeps showing the model that
  style until its record is gone.
- **Edit** a record into what you would have written. The model is
  shown your version from the next request on.
- **Untick Kept** in the record's window to keep a record on file
  without showing it to the model.
- **Export** on one machine and **Import** on another to take your
  style with you, or to share a team's.
- **Write a file by hand** and import it, to start with examples of
  your style before you have accepted anything. The format is under
  [Your history in every prompt](#your-history-in-every-prompt).

Import is careful:

- Imported records are added after yours, in the file's order, as the
  newest. When not everything fits in a request, the newest are the
  ones the model is shown.
- A record you already have, the same in every field, is skipped, so
  importing the same file twice changes nothing.
- If any line of the file is not a record, the whole file is refused
  with the number of that line, and your history is not touched.

Three boxes under the list, all waiting for Apply:

- **Record accepted suggestions.** Off: no new records are made. The
  records already there stay and are still shown to the model.
- **Show kept records to the model.** Off: the records stay on disk,
  and new ones are still made if the first box is on, but they are
  left out of requests.
- **Record suggestions that were accepted one word at a time.** Off,
  as it is at first: only suggestions accepted with Tab or a line key
  leave a record. On: the words accepted on one line leave one record
  together. It is greyed while the first box is off.

If the history file cannot be read, this part says why in place of the
numbers, and **Delete All...** starts a fresh one.

**Advanced**, under the boxes and folded away until you click its
title, has the numbers: how long an accepted suggestion must stay
untouched for its record to be kept, how many characters of records
go in front of a request, how long a suggestion may be, how much
context and how much code after the caret is sent, the request
timeout and the typing pause. They wait for Apply. The defaults and
ranges are under [Settings](#settings).

### External Server

The last part of the page, folded away until you click its title,
**External Server (Advanced)**. Tick **Use an external server instead
of the models above** to make comp1337 talk to a model server you run
yourself, and fill in its address. See
[External mode](#external-mode). It opens by itself when external mode
is on.

## Two ways to run the model

### Managed mode (default)

comp1337 downloads and runs the model server itself:

1. On first use it shows a notification with **Download** and
   **Use an external server (advanced)**. Nothing is downloaded until
   you click Download, there or in the settings.
2. It fetches a pinned llama.cpp `llama-server` build (release `b12370`,
   13 to 38 MB) from GitHub and the chosen model from Hugging Face, and
   refuses either unless it matches the pinned SHA-256; see
   [How downloads work](#how-downloads-work). Files land under the IDE
   system folder, in `comp1337/`, under content-addressed names. After
   each install it deletes server builds and models that no current
   pin uses (older plugin versions' files, cancelled downloads); models
   of the other current choices stay, so switching back is free.
3. It starts `llama-server` on a free loopback port, waits for
   `/health`, and stops it when the IDE exits or you pause. A server
   that fails to start is reported once (with the tail of its log) and
   not retried until you click **Try Again** in the settings, change
   the settings or reinstall.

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
| Qwen2.5-Coder 14B | 16 GB | about 20 GB VRAM |

All are base (FIM-capable) Q8_0 GGUFs from `ggml-org`, Apache 2.0.

Qwen2.5-Coder 3B is left out because of its research-only license.

Builds exist for Linux and Windows (x64 and arm64, Vulkan) and macOS
(Apple silicon and Intel, Metal). The Vulkan builds fall back to their
bundled CPU backends when no Vulkan device is present. Untick **Use
the graphics card** to force the CPU.

### How downloads work

A download starts when you click **Download**, on a model's line, in
the Status block or in the first-use notice, and at no other time.

1. **llama-server first, if it is not here yet**, then the model.
   The server archive is unpacked and then deleted.
2. **One question, then pieces.** comp1337 asks GitHub or Hugging Face
   once where the file is (they redirect to their content networks)
   and then fetches the file from there in pieces of 16 MiB, over up
   to 8 connections at once. One connection to such a network can be
   stuck at a fraction of the line's speed: in one test a single
   connection to Hugging Face gave between 1 and 50 MB/s, and eight
   together about 90 MB/s. Before 0.3.0 comp1337 used one connection.
3. **A slow piece only holds up itself.** Each connection takes the
   next piece when it has finished one. A piece whose connection
   delivers nothing for 15 seconds is dropped and fetched again, and
   so is one that breaks off or meets a server error. After 4 tries
   of the same piece the download fails with the reason. If the
   address of the file expires meanwhile (they are signed and
   short-lived), it is looked up again.
4. **Nothing unchecked is ever used.** The pieces go into a file
   ending in `.partial`. When all are there, the SHA-256 of the whole
   file is compared with the one pinned in the plugin, and only a
   match is renamed into place. Anything else is deleted and
   reported.
5. **Cancel** takes effect within a fraction of a second and removes
   the partial file. Downloads do not resume: the next one starts from
   the beginning.

Progress shows on the model's line in the settings, in the IDE's own
background task bar (which also has a cancel button), and, for the
selected model, in the Status block and the status bar. Only one
download runs at a time.

### Uninstalling

The downloads are not inside the plugin, so they outlast it. When you
uninstall comp1337 under **Settings | Plugins**, it says how much disk
llama-server and the models take and asks what to do with them:

- **Keep Downloads** is the default, and closing the question means
  the same. A comp1337 that is installed again finds them and needs
  no new download.
- **Delete Downloads** stops llama-server and deletes it and every
  model.

The question comes at an uninstall only: not when comp1337 is disabled
or replaced by another version, and not when nothing is downloaded.
Your history and your settings are not touched either way. If the
history is to go too, use **Delete All...** under Fine Tuning before
you uninstall.

### External mode

**For advanced users** who already run their own model server. If you
only want completions, use managed mode: it needs no setup.

Setup:

1. Start a server on this machine with a **base** (FIM-capable, not
   instruct or chat) coder model, such as a Qwen2.5-Coder base model.
2. In **Settings | Tools | comp1337**, open **External Server
   (Advanced)** at the bottom, tick **Use an external server instead
   of the models above**, and fill in the fields:

   | Server | Backend | Endpoint | Model | FIM template |
   | --- | --- | --- | --- | --- |
   | LM Studio | `openai` | `http://127.0.0.1:1234/v1` | id from `GET /v1/models` | matches the model |
   | Ollama | `openai` | `http://127.0.0.1:11434/v1` | id from `GET /v1/models` | matches the model |
   | llama-server | `llamacpp` | `http://127.0.0.1:8080` (no `/v1`) | not used | not used |

   Use the port your server actually listens on.
3. If the server requires an API token (for example `llama-server
   --api-key`), enter it under **API token**.
4. Click **Apply** and type in the **Try it** field on the same page,
   or in an editor. The Status block says **Running** after an answer,
   or **Problem** with the reason under it; the status bar shows the
   same as ● or ⚠. Failures also show a notice with a link back to
   this guide.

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
lean toward how you write code. No training: the records are part of
the prompt, and llama-server caches them.

**The words used here and in the settings.**

- **Suggestion**: any completion that comp1337 shows.
  - **Accepted**: the part of a suggestion you took, whether a word
    with the word key, a line with a line key, or all of it with Tab.
  - **Rejected**: a suggestion you ignored. Nothing is recorded of
    those.
- **Context**: the code in front of a suggestion.
- **Record**: what is saved of one accepted suggestion, its context
  and the accepted text. A record is **kept** or **undone**, as
  described below.
- **History**: all your records together, in one file.

**What is recorded.** Only accepted suggestions, never what you type
yourself, and of each one line at most:

- **Tab** inserts the whole suggestion, and its first line becomes the
  record. If the suggestion starts with a line end, that is its first
  line with text in it.
- **A line key** leaves a record of the line it took. Take three lines
  with it and you have three records.
- **The word key** leaves no record, unless **Record suggestions that
  were accepted one word at a time** is ticked. Then the words
  accepted one after the other on one line are one record, and the
  rest of that line joins it if it is accepted right after them. Text
  you typed yourself between two pieces is in no record.

Why one line: records stay small and alike, so more of them fit in a
request, and the code after a record still shows the model how it
went on. It also means that a change to a later line of a suggestion
does not cost you the record of its first line.

What then happens to the record:

- **Still exactly as inserted** when the keep time (30 s by default)
  ends: kept, and shown to the model.
- **Undone** with Undo: marked undone, never shown to the model (a
  code model imitates what it sees, so showing it would backfire).
- **Edited or deleted by hand** within the keep time: dropped.

Records made by 0.2.0 can hold several lines. They stay as they are
and are shown to the model as before.

Each record is one JSON line in `history.jsonl` in the IDE system
folder, under `comp1337/`: the time, file, model, up to 1500 characters
of context, the accepted suggestion, and up to 500 characters of the
code after it. Nothing leaves the machine.

**How much context.** The context of a request and the context in a
record are separate amounts:

| Where | In front of the suggestion | After it |
| --- | --- | --- |
| A request to the model | up to 4000 characters (Context under Advanced) | up to 1000 (Code after the caret) |
| A record on disk | up to 1500 characters | up to 500 |
| A record shown to the model | the last 300 of those | the first 100 |

**How it is shown.** The kept records, each with up to 300 characters
of its context and 100 of the code after it, go in front of every
prompt as files of
a repository, the format Qwen2.5-Coder was trained on (llama-server's
`input_extra` in managed mode; written into the prompt for the `qwen`
template in external mode). Oldest first, so a new accept is appended
and only that one file costs processing; everything before it stays in
llama-server's prompt cache. When the library outgrows its budget it is
reset to the newest records that fill three quarters of it, so the one
full re-read this costs is rare. The startup warmup builds the cache.

Managed mode gives the 0.5B and 1.5B models their full window of 32k
tokens (16k for 7B and 14B), and the history budget (60,000 characters by
default) is capped to what fits. Without a GPU, keep the budget small: a long
prompt slows every answer on a CPU.

**The file.** One JSON object per line, each with seven string fields:

```json
{"time":"2026-12-04T09:03:19.163Z","label":"accepted","file":"tokenizer.py","model":"qwen2.5-coder-1.5b","before":"def split_lines(text):\n  ","suggestion":"return text.splitlines()","after":"\n"}
```

`before` is the context, `suggestion` the accepted suggestion and
`after` the code after it. `label` is `accepted` (kept) or `undone`.
`time` is when it was recorded; any text is allowed there, which helps
when you write records by hand. `file` is shown in the list; for the
model only its ending matters, since it is shown each record as a file
with that ending. **Export...** in the
settings writes this format and **Import...** reads it; see
[Fine Tuning](#fine-tuning) for those and for editing and deleting.
comp1337 rewrites the file through a copy that replaces it in one
step, so a crash in the middle leaves the old history.

**When a change takes effect.** Editing, deleting or importing changes
what the model is shown from the next request on. Because the history
is the start of every prompt, llama-server has to read it again from
the first changed record, once, which can make that one request slow.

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

## Settings

Every setting, where it is on the page, and what it accepts. Pause
and Resume act at once; every other setting waits for Apply, as
described under [The settings page](#the-settings-page).

| Setting | Where | Default | Range | Meaning |
| --- | --- | --- | --- | --- |
| Pause or Resume | Status | running | | on and off; survives restarts |
| Selected model | Models | Qwen2.5-Coder 1.5B | the four models | managed only |
| Use the graphics card | Models | on | | managed only; `-ngl 999` or `0` |
| Record accepted suggestions | Fine Tuning | on | | make records |
| Record suggestions that were accepted one word at a time | Fine Tuning | off | | the word key leaves records too |
| Show kept records to the model | Fine Tuning | on | | records in prompts |
| Use an external server | External Server | off | | external mode instead of managed |
| Backend | External Server | `openai` | `openai`, `llamacpp` | external only |
| Endpoint | External Server | `http://127.0.0.1:1234/v1` | loopback only | external only |
| Model | External Server | `qwen2.5-coder-1.5b` | required for `openai` | external only |
| API token | External Server | empty | visible ASCII, no spaces | external only, in the keychain |
| FIM template | External Server | `qwen` | see above | external `openai` only |
| Keep time (s) | Fine Tuning, Advanced | 30 | 1 to 600 | wait before a record is kept |
| History (characters) | Fine Tuning, Advanced | 60000 | 1000 to 300000 | records in a request; capped to what the model can read |
| Max tokens | Fine Tuning, Advanced | 64 | 1 to 1024 | generation budget |
| Context (characters) | Fine Tuning, Advanced | 4000 | 0 to 64000 | code in front of the caret |
| Code after the caret (characters) | Fine Tuning, Advanced | 1000 | 0 to 64000 | code behind the caret |
| Timeout (ms) | Fine Tuning, Advanced | 1500 | 100 to 60000 | slower answers are dropped |
| Debounce (ms) | Fine Tuning, Advanced | 100 | 0 to 2000 | pause after typing |

## Development versions

Before a release, comp1337 goes out as development versions
(`0.3.0-dev0`, `0.3.0-dev1` and so on) and then as release candidates
(`0.3.0-rc0` and so on). They are for trying what comes next, so
expect rough edges. There are two ways to get one:

- **From its Marketplace channel.** In **Settings | Plugins**, open
  the gear menu, choose **Manage Plugin Repositories...** and add
  `https://plugins.jetbrains.com/plugins/dev/36621` for development
  versions, or `https://plugins.jetbrains.com/plugins/rc/36621` for
  release candidates. The IDE then offers the newest version on that
  channel as an update. A repository you add takes precedence over
  the stable channel, so remove it again when you want only releases.
- **From GitHub.** Every version is on the
  [releases page](https://github.com/AsgerJon/comp1337/releases) with
  its zip. Install it with **Install Plugin from Disk...** in the same
  gear menu.

**Settings | Plugins** shows which version is installed. Installing
one version over another does not touch your downloads, your history
or your settings.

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

A build made by hand is a development build and says so. Pass
`-Pdev=<label>` and the version becomes the version in work, `-dev`
and the label:

```bash
./gradlew buildPlugin \
  -Pdev=$(git rev-list --count HEAD)+$(git rev-parse --short HEAD)
# build/distributions/comp1337-0.3.0-dev70+3c01b9a.zip
```

**Settings | Plugins** shows that version, so a build can be told from
a release and from another build, and the IDE does not offer the last
release as an update to it. The version in work is the one that the
first version heading of `CHANGELOG.md` names as not released yet,
`## 0.3.0 (not released yet)` for example. If that heading names a
released version, a build with `-Pdev` stops and says so: start the
section for the next version first. The release buttons need no label:
they stamp the version they publish, `0.3.0-dev0` for example, and the
IDE shows that.

CI (GitHub Actions, started by hand only: Actions, pick the workflow,
Run workflow, pick the branch): `build.yml` runs `check`, `buildPlugin`
and `verifyPlugin` on Linux. `platforms.yml` runs the unit tests and
the managed smoke test (below) on Windows x64 and on macOS for both
Apple silicon and Intel, which the build machine cannot cover; failed
tests show as annotations on the run.

`check` fails unless both gates pass:

- **JaCoCo**: 100% line and branch coverage of every class except the
  IDE glue: the classes listed as `ideGlue` in `build.gradle.kts`,
  among them the whole `ui` package, which is the settings page. Those
  only connect platform types to the measured classes and need a
  running IDE; what they show and decide is in measured classes.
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

`FuzzTest` throws stupid input at everything a user, a file or a
model server can reach: wild settings, endpoints, tokens, server
replies, history files, edits to the history, and code around the
caret. Each of its sixteen tests tries 2,000 inputs from a fixed seed,
so every run is the same and a failure can be run again; it names the
case and spells out the input. The rule: whatever comes in, the answer
is a result or a `Comp1337Exception` (which the IDE shows as a
notice), never another exception; an accepted endpoint can only reach
this machine; and the history file can always be read again. It needs
no network. A longer hunt, with any number of inputs per test:
`COMP1337_FUZZ=100000 ./gradlew test --tests '*FuzzTest'`. The fuzz
tests are left out of the mutation run, where they would take hours.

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

Before the first dev press of a version:

1. `CHANGELOG.md` has a section for the version, saying what users
   will notice.
2. `changeNotes` in `build.gradle.kts` has the short form of that
   section. The Marketplace shows it as "What's New".
3. This README describes the new behaviour.

After the lts press, put the release date on the version's heading in
`CHANGELOG.md`. Work on the next version then starts with a new
heading there, `## X.Y.Z (not released yet)`, which is also what names
its development builds.

Uploading needs a JetBrains Marketplace token in the repository secret
`PUBLISH_TOKEN`. The very first upload of a plugin must be made by hand
on the Marketplace website: press with the Marketplace box unticked and
upload the zip from the GitHub release.
