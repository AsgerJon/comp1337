# Change log

What users of comp1337 will notice, newest version first. A version
goes out three times: as `-devN` on the Marketplace's `dev` channel, as
`-rcN` on its `rc` channel, and then as the release on the stable
channel. Only releases are listed here. How to install a development
version is in the README, under
[Development versions](README.md#development-versions).

## 0.3.1 (not released yet)

### Added

- **Qwen2.5-Coder 14B** as a fourth model to download, 16 GB, for
  graphics cards with about 20 GB of memory. It is the largest
  Qwen2.5-Coder on llama.cpp's own list of models for
  fill-in-the-middle, and Apache 2.0 like the others. Like the 7B it
  gets a window of 16k tokens, so that its cache fits next to its
  weights.

## 0.3.0 - 2026-12-06

The first feature update. The settings page is new from top to bottom,
comp1337 can be paused, models are downloaded and removed one by one,
your history can be seen and managed, a suggestion can be accepted a
line at a time, and downloads use eight connections instead of one.
The README describes all of it under
[The settings page](README.md#the-settings-page).

### Added

- **A new settings page** (Settings | Tools | comp1337) in three parts,
  Models, Status and Fine Tuning. Fine Tuning has your history and,
  folded away under Advanced, the numbers. The settings for an
  external server are folded away at the bottom.
- **Models, one line each.** Every managed model shows whether it is
  downloaded and the full path where its file is, or will be, saved.
  The path can be selected and copied, and **Open folder** shows the
  file in the file manager. Radio buttons pick the model to run. The
  list is greyed out in external mode.
- **Download, Cancel and Remove per model.** Each line has its own
  button. A download can be cancelled from the settings page.
  **Remove...** deletes one model after an "Are you sure", and stops
  llama-server only if it is running that model. Before, the only
  choice was to delete every download.
- **The status in plain words.** One large coloured word, Running,
  Starting, Downloading, Waiting for a download, Running slowly,
  Problem or Paused, with the reason under it and the button that
  fits: Download with its size, Try Again, Pause or Resume.
- **Pause and Resume.** Pause stops all requests and stops
  llama-server at once, which frees its memory and the graphics card.
  It lasts across IDE restarts until you resume.
- **Try Again.** After a problem, such as llama-server failing to
  start, one click tries again. Before, a failed start was only
  retried after a settings change or a reinstall.
- **Try it.** An editor on the settings page, twelve lines with line
  numbers: type, see the suggestion in grey, accept it with Tab, as in
  a real editor. It is set apart by a frame of black and yellow tape
  and the colours of a building site, the same under every theme.
  Nothing typed or accepted there leaves a record.
- **A key for the rest of the line.** Ctrl+Alt+Right accepts a
  suggestion up to the end of its current line. Tab for the whole
  suggestion and Ctrl+Right for its next word were the IDE's keys
  already and work with comp1337; the README has the table. The Try it
  field takes all three.
- **Your history as a list of records.** A record is what is saved
  of one accepted suggestion: its context, which is the code in front
  of it, and the accepted text. The page says how many records are
  kept and undone, how much disk they take and how many the model is
  shown right now, and lists every record with its time, file, result
  and accepted suggestion.
- **View and edit a record.** Its context, the accepted suggestion
  and the code after it, all three editable, and whether the record
  counts as kept. Turn a suggestion into what you would have written,
  and the model is shown that instead.
- **Delete single records**, not only the whole history.
- **Import and export the records**, to move them to another machine
  or to seed the history with examples written by hand. Import adds
  records as the newest, skips those you already have, and refuses a
  file as a whole if any line in it is not a record.
- **Record suggestions that were accepted one word at a time**, a
  box under Fine Tuning that is off at first. Ticked, the words
  accepted with the word key on one line are one record, together
  with the rest of that line if it is accepted right after them.
  Unticked, the word key leaves no record.
- **Downloads in pieces over 8 connections.** Files are fetched as
  16 MiB pieces over up to 8 connections at once, since one connection
  to a content network can be stuck far below the line's speed. In one
  test a single connection to Hugging Face gave between 1 and 50 MB/s
  and eight together about 90 MB/s. A piece that stalls for 15 seconds
  or breaks off is fetched again, up to 4 times. GitHub and Hugging
  Face are asked once per download where the file is; the pieces come
  from their content networks.
- **A question when comp1337 is uninstalled**: whether llama-server
  and the downloaded models are to be deleted too. Keeping them is the
  default, so a comp1337 that is installed again needs no new
  download. Your history and your settings stay either way.
- **This change log**, and a README that starts with Getting started
  and describes every part of the settings page.

### Changed

- **A record is one line.** Of each accepted suggestion one line at
  most is recorded: Tab leaves a record of the first line of what it
  inserted, and a line key of the line it took, so three lines taken
  with it are three records. Records stay small and alike, so more of
  them fit in a request, and a change to a later line of a suggestion
  no longer costs you the record of its first line. Before, only Tab
  was recorded, with everything it inserted as one record. Records
  from 0.2.0 stay as they are.
- **One set of words in the settings.** A suggestion is accepted or
  rejected, the code in front of it is its context, and what is saved
  of an accepted suggestion is a record. No label speaks in the first
  person any more. Among the numbers, Prefix chars is now Context
  (characters) and Suffix chars is Code after the caret (characters).
- **Pause replaces the Enable box.** If you had comp1337 turned off,
  it now shows as Paused, and Resume turns it on. Turning it off used
  to leave llama-server running until the IDE closed; pausing stops
  it.
- **External mode is a tick box**, "Use an external server instead
  of the models above", under External Server (Advanced), in place of
  the Mode list. Your choice carries over.
- **The numbers are under Advanced in Fine Tuning**: keep time,
  History (characters), max tokens, context, code after the caret,
  timeout and debounce, in one place under your history.
- **Apply starts the model at once** with the new settings and warms
  it up, so the status shows right away whether they work. Before,
  they took effect with the next keystroke.
- **Delete downloaded files is now Remove All Downloads...**, next to
  the Remove button of each model. Both ask first.
- **The settings page follows what happens** while it is open:
  download progress, a cancelled or failed download, the model
  starting once its download is done, and new records.
- **Cancelling a download** takes effect within a fraction of a
  second, also on a stalled connection.
- **A downloaded file is checked as a whole** against its pinned
  SHA-256 once all pieces are there, before it is put in place.
- **Sizes read in the unit that fits**: the 0.5B model is listed as
  531 MB, not 0.5 GB.
- **Status bar**: `○` now means paused, not off, and the tooltip words
  follow the settings page.
- **Three boxes were renamed**: Use the graphics card, Record
  accepted suggestions, Show kept records to the model.

### Fixed

- **An endpoint of `127.` with nothing after the dot was accepted as
  this machine.** It is not an address: Java treats it as a host name
  and asks DNS for it. On a network whose DNS answers made-up names,
  completions could have been sent off the machine. It is now refused
  like every other host name. Reaching it took typing exactly that as
  the endpoint in external mode; the new fuzz tests found it.
- An endpoint with an IPv6 address that names a network interface the
  machine does not have, such as `[::1%eth9]`, made comp1337 fail with
  an internal error instead of refusing the endpoint.
- Clicking **Apply** while llama-server was still loading a model
  froze the settings dialog until loading had finished or failed.

Race conditions, where the outcome depended on which of two threads
got there first. They were found by a review of everything that two
threads share, and each fix has a test that needs no luck to fail:

- **llama-server could outlive the IDE, or run from deleted files.**
  If the IDE was closed, or a model removed, at the moment a server
  was being started, the stop found nothing to stop yet and the server
  came up anyway. Every stop is now counted; a start that finds the
  count changed stops its own server, and no server is started from
  files while they are being deleted. This was in 0.2.0 as well.
- **Pause and Resume while the model was loading could end in
  "Problem: llama-server exited with code 143".** The request that was
  waiting for the model took the stopped server for a failed start and
  remembered it. A server that was stopped on purpose is no longer a
  failed start, and a request that runs into a pause or a removal ends
  quietly, with no notice.
- **A llama-server that would not exit could be left running**, if the
  thread stopping it was interrupted while it waited: the forced kill
  was skipped. It now kills at once in that case. Also in 0.2.0.
- **The status could stay on Starting or Thinking** while the model
  was running fine. A cancelled request put back the status it had
  found, even when something newer had been reported since. It now
  puts it back only if nothing has.
- **Two quick clicks on Download could start two downloads**, the
  second one by itself when the first was done, and **Cancel** could
  then stop the wrong one. Which download may run is decided at the
  click now, not when its task gets going, and Cancel always reaches
  the one that was decided on, even before it has started.
- **A new API token could be used too late.** Apply saved the token on
  one thread and restarted the model on another, so the first request
  could still carry the old token and come back as "HTTP 401". The
  token is saved first now, in the same queue as the restart.
- **Resume could leave the status on Paused** while completions ran,
  if a request that had started during the pause reported in after
  it. Only Pause itself shows Paused now.
- **In the Try it field, a suggestion could appear where the caret
  had been.** An answer for a place the caret has left is dropped.
- **A request made during Apply could use settings that were half
  old and half new**, such as the new backend with the old endpoint,
  and fail with a notice. Apply wrote the settings one field at a time
  while requests on other threads read them. The settings page now
  edits a copy, and Apply publishes it in one step, as Pause and
  Resume do with theirs: a request reads the settings from before the
  change or from after it.
- **With two requests under way at once, the status bar could show
  the model as idle while the newer one was still asking**, or not,
  depending on which of them was over first. A cancelled request put
  back the status from before both, and a late answer to the older one
  took the place of the newer one's Thinking. The status now tells
  requests apart: it shows the newest one that is still under way, and
  what a request reports when it is over is shown once no newer one
  is. Whichever is over first, the status is the same.

### Internal

- The settings page is in a new `ui` package of thin classes; what it
  shows and decides (download states, the pause, history changes,
  wording) is in classes under the same gates as before: 100% line
  and branch coverage, and no surviving mutant.
- **Builds made by hand name themselves.** Built with
  `-Pdev=<label>`, the plugin is a development build of the version
  in work, `0.3.0-dev70+3c01b9a` for example, and Settings | Plugins
  shows that. The version in work is the one this change log names as
  not released yet. Before, such a build called itself by the last
  release. Builds from the release buttons already carried their
  `-dev0` or `-rc0`.
- **No test depends on the speed of the machine.** A test of the
  download failed one release run on a busy machine although the code
  was right: it took for granted that two requests had been sent
  before a third came back. Every test that worked by a margin of
  time, such as a server that stalls for seconds against a client that
  gives up after some hundred milliseconds, is rewritten. What is to
  hang, hangs until the test lets it go; what must happen in an order
  is made to; and the time by which a piece of a download counts as
  stalled is a clock that the tests move themselves. For that, the
  download measures the wait for an answer by the same clock as the
  wait for bytes, where it used to leave the first to the HTTP
  client's timer. The tests were then run repeatedly on one core
  shared with eight busy loops.
- **Fuzz tests.** Sixteen tests throw 2,000 stupid inputs each, and
  1.5 million in a long run, at everything a user, a file or a model
  server can reach: settings, endpoints, tokens, server replies,
  history files, the code around the caret. The rule they check:
  whatever comes in, the answer is a result or a notice, never an
  internal error, and the history file stays whole. Their first runs
  found the two endpoint bugs above.
- The history file is rewritten through a sibling file that replaces
  it in one step, so a crash leaves the old history.

## 0.2.0 - 2026-12-04

The first release on the JetBrains Marketplace, after `0.2.0-dev0` and
`0.2.0-rc0` on 2026-11-30. Everything since 0.1.0:

### Added

- **Managed mode**, the default: after one click comp1337 downloads a
  pinned llama.cpp `llama-server` build and a pinned Qwen2.5-Coder
  model (0.5B, 1.5B or 7B), checks both against SHA-256 hashes, runs
  the server on loopback and stops it when the IDE exits. For Linux,
  Windows and macOS, on the graphics card (Vulkan or Metal) or the
  CPU.
- **A locked-down managed server**: a fresh random API key for every
  start, handed over by environment variable and not on the command
  line; `/slots`, the web UI and cross-origin requests turned off;
  inherited `LLAMA_*` variables dropped.
- **Your history in every prompt**: suggestions you accept and keep
  are stored on your machine and shown to the model in front of every
  request, so it leans toward how you write. No training. Undone
  suggestions are recorded but never shown. Managed models get their
  full context for it (32k tokens; 16k for 7B).
- **A status bar indicator**: ready, thinking, downloading or failing,
  with the reason in its tooltip.
- **Suggestions that stop where they should**: cut at the end of the
  function around the caret, using the IDE's own parser; a line cut
  off by the token limit is dropped; text that repeats what follows
  the caret is trimmed.
- **The current line instead of a timeout**: llama-server gets half
  the timeout as its limit and returns what it has by then.
- **A warm start**: the model is warmed up when the IDE starts, with
  the code around your caret, and requests get three times the timeout
  for the first minute after a start.
- **An API token for external mode**, sent as a Bearer token and kept
  in the IDE's password storage. External mode is marked as advanced,
  with a setup guide linked from the settings and from its error
  notices.
- **FIM templates** for Qwen, StarCoder2, Code Llama, DeepSeek and
  Codestral.
- **Download clean-up**: files of older pins are deleted after each
  install, and the settings have a Delete downloaded files button.
- **A plugin icon**: the crystal ball that sees your next line, in a
  beret and an orange tie.
- **A disclaimer, a limitation of liability and a license notice.**

### Changed

- comp1337 registers as the first inline completion provider, so
  JetBrains' bundled Full Line completion no longer answers in its
  place.
- Typing is debounced, and a newer keystroke cancels the request in
  flight.
- Only loopback endpoints are accepted, and every setting is checked.
- Each distinct failure is reported once, and so is the recovery,
  instead of failing silently.
- Installing, updating and uninstalling always restart the IDE, so
  nothing of an old copy stays running.

### Fixed

- The prompt was split one character before the caret.

## 0.1.0

The first version, written by Mistral on 2026-11-27 and never
published: ghost-text completions from a model server you run yourself
on loopback (LM Studio, Ollama or llama-server), a settings page and a
warm-up at startup.
