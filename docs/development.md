# Developing Ferb

Building, testing and tuning. The [README](../README.md) has the first build; [how-it-works.md](how-it-works.md) has the design.

## Tasks

```sh
mise run test           # unit and contract tests (see Testing), about 11 s
mise run build          # the debug APK
mise run check-offline  # fails if the APK has the INTERNET permission or networking calls in native code
mise run device-test    # on the phone: loads the bundled model, swaps tools
mise run run            # install and launch on the connected phone
mise run send-over-tailscale my-phone   # or send the APK with Taildrop
mise run tool-check     # the tools against the real model, on the desktop (tuning only)
mise run bench          # other models on the same requests (tuning only)
mise run emu:start      # the test emulator (shared with Ferb Link), for when the phone isn't on adb; emu:stop
mise run rc:check       # a release candidate on the emulator, then rc:check phone after the phone checklist
mise run analyze        # the smoke build's bundle through Google's Android CLI: DEX size, R8's metrics, new keep-rule warnings
```

The test emulator (`scripts/emu.sh`) is one on the laptop, whichever project starts it (two can run it out of memory): it holds `/tmp/android-emulator.lock` for its whole life, shared with Ferb Link and other projects (Aligner Trackr), so its exit or a crash frees it. A start refuses while another emulator holds it, and says whose from `/tmp/android-emulator.owner` and how to stop it; `EMU_LOCK_WAIT=<seconds>` waits that long instead. If the emulator on 5554 was started by another project (Aligner Trackr also runs an AVD named `ferb-test` there), `emu:start` says so and uses it.

Gradle runs with `--no-daemon` and compiles Kotlin in-process, so no daemon stays behind (a model server on the same computer, such as Ferb Link's, keeps its memory). Don't run `./gradlew --stop`: it stops every Gradle build on the computer.

## Releases

Releases are built and signed on the maintainer's computer with one release key, which Ferb Link's releases share: Ferb Link answers only a Ferb signed with the same key. Nothing secret is in the repo, Gradle, a file or a log.

```sh
mise run release           # build, sign, check: dist/ferb-<versionName>.apk and its .sha256
mise run release:publish   # the maintainer only: create the GitHub release v<versionName>
```

`mise run release` (`scripts/release.sh`):
1. Builds the release APK unsigned (Gradle never sees the key).
2. Aligns it, and signs it with `apksigner`, which reads the passwords from the environment, not its command line.
3. Checks the signing certificate against `release-cert.sha256`, the committed SHA-256 of the release certificate. It's public, and Ferb Link's repo holds the same line.
4. Runs `scripts/check-offline.sh` on the signed APK, and `scripts/check-release.sh`: every class created by name (ML Kit's component registrars, the manifest's components, androidx.startup initializers, and ServiceLoader implementations when the code uses ServiceLoader) must still be public, with a public no-argument constructor, after R8. Without it Gemini Nano's status check threw, and release 0.1 said Gemini Nano can't run. CI checks the same on the smoke build (`mise run smoke`).
5. Writes the APK and its checksum to `dist/` (git-ignored).

On the very first release there's no `release-cert.sha256` yet: the task writes it, then stops so it can be checked and committed.

Signing settings, from the environment or asked for (the password without echo):

| Variable | |
|---|---|
| `FERB_RELEASE_KEYSTORE` | the keystore; default `~/.android/keystores/release-key-abhay.jks` |
| `FERB_RELEASE_KEY_ALIAS` | the key's alias |
| `FERB_RELEASE_STORE_PASSWORD` | the keystore's password |
| `FERB_RELEASE_KEY_PASSWORD` | the key's password, only when it isn't the keystore's |
| `FERB_RELEASE_CERT_FILE` | for tests with a throwaway key only: another file in place of `release-cert.sha256` |

`mise run release:publish` (`scripts/publish.sh`) runs only at a terminal, from a clean tree that matches `origin/main`. It checks the APK's certificate and checksum, and refuses a version that's already released. It asks for the version to be typed before `gh release create`. Raise `versionName` (and `versionCode`) in `app/build.gradle.kts` for each release. A `versionName` with a `-` (`0.3-beta.1`) is published as a GitHub pre-release, not marked Latest: the README's download link and rc:check's upgrade baseline (`gh release view` with no tag, GitHub's latest full release) stay on the last stable release. Its `versionCode` must still be above the stable before it and below the stable after, so both upgrade; to check an upgrade from a beta, run rc:check with `FROM_APK` and `FROM_TAG`.

Before publishing, run the smoke test below on a phone: the release build is shrunk by R8, which debug builds aren't.

### Release candidates

The APK `mise run release` made is the release candidate: the exact file that gets published. `release:publish` refuses it unless `dist/ferb-<version>.rc` says it passed (`scripts/rc-verify.sh`, tested by `RcVerifyTest`): a record for that APK's SHA-256, file, version and build commit (`dist/ferb-<version>.commit`), with `upgrade`, `fresh`, `cross` and `phone` all `pass`. Ferb Link's releases use the same record and rules. Ferb Link 0.2 shipped a crash on upgrade from 0.1 because its checks only ever ran on fresh installs; this is the check that would have caught it.

1. `mise run rc:check` (`scripts/rc-check.sh`), on the test emulator only: `emulator-5554`, AVD `ferb-test`, Android 36 x86_64 with ARM translation for Ferb's arm64 libraries (`scripts/emu.sh`, shared with Ferb Link; it refuses a serial that isn't an emulator). It downloads the last published Ferb and Ferb Link from GitHub, checked against their `.sha256` and `release-cert.sha256`, and runs:
   - **upgrade:** the last Ferb, through setup, given a notes folder, Notes and Reminders turned on, a list and a reminder made by requests; then the candidate installed over it (`install -r`). The data must still be there, the chat must start empty (0.2 kept none), and every exported activity and screen must open from a cold start with that data in place.
   - **fresh:** the candidate alone, through setup, the same data, the same screens; the chat must come back after a cold start (from 0.2.1).
   - **cross:** the last Ferb Link beside the candidate. Ferb's Ferb Link page must get an answer, and Ferb Link must log Ferb's call.
   Every run needs an empty crash buffer for both apps. It writes the record with `phone=pending`. Requests take 10–30 s under the ARM translation; the whole check takes about 15 minutes.
2. On the phone, the checklist below, by hand.
3. `mise run rc:check phone`, at a terminal: it shows the APK's SHA-256, and records your "pass" or "fail …" in the record.

**Release candidate on the phone.** With the published Ferb installed and in use (its data, Ferb Link paired):
1. `adb install -r dist/ferb-<version>.apk` over it: no uninstall, so the data stays.
2. Open Ferb: the chat, with no crash. Settings → Ferb Link says Connected (with the computer on).
3. Notes: your lists and notes are there. Reminders: your reminders are there.
4. Type "turn on the flashlight": the torch comes on. Turn it off.
5. Hold the power button and say "set a timer for one minute": the sheet listens and the timer starts. Cancel it.
6. Force-stop Ferb in its app info and open it again: no crash.
7. `adb logcat -d -b crash` shows nothing from `dev.abhay.assistant`.

## Testing

CI (`.github/workflows/ci.yml`) runs `mise run test` and `mise run check-offline` on every push to main and every pull request, with no secrets, signing or phone.

Four tiers, cheapest first:

1. **Unit tests** (`mise run test`, every change): the bulk, with no model, server or phone.
   - Routing and keywords; the time and length readers; Verdict and the bars; LinkPolicy.
   - App and contact matching; NeedleReply parsing; the tool schemas.
   - What a transcription leads to (`VoiceOutcome`).
   - `SpokenRequestsTest` keeps what the audio bench found, at the component that handles it.
   - The dates resolver (`ResolveTest`): every line of `tool-check/times.txt` (150 requests, fixed "now"s) resolves to its expected value from its gold structure; `TimeArgsTest` checks the override, the grounding and the asks.
   - Who answers and the path it records (`AnswerFlowTest`), with fakes for Ferb Link and Needle 3.
   - Device tests (`scripts/device-check.sh`, `QUIET=1` for a phone in use; take the lock, set `ANDROID_SERIAL`): the test phone is a Pixel 11 (Android 17, USB) from 2026-10-18, all four quiet checks passing. On it Needle 3 loads in 68 ms, sets up 5 tools in 0.44 s, and re-initialises with one tool and answers in 215–276 ms. A phone restored from a backup may get Ferb's permissions back on install (the Pixel did), so the tool pages' permission cards won't show there.
2. **Contract tests** (in `mise run test` too): Ferb's side of the link to Ferb Link, replayed from Ferb Link's example requests and results.
   - Status, check, complete, transcribe, wake, each error kind, and an older Ferb Link.
   - Ferb Link owns the fixtures ([contract/v1](https://github.com/kshatriya-abhay/ferb-link/tree/main/contract/v1)); Ferb keeps a copy in `app/src/test/resources/ferb-link-contract/v1` (with `SOURCE`, the commit it came from).
   - `mise run link:contract-sync` updates the copy, and `link:contract-check` says whether it's current. Both need `../ferb-link` (or `$FERB_LINK`); neither repo needs the other to build or test.
3. **Model evaluations**, only when tuning the tool config (schemas, descriptions, keywords, bars, the prompt), never per change:
   - `mise run tool-check` (Needle 3, `tool-check/requests.txt`) and `mise run bench` (local models, plus `suite.txt`).
   - `tool-check/laptop.py` runs Ferb's routing and reading with Ferb Link's own code against the laptop's model server. Take `/tmp/ferb-validate.lock` first.
     `laptop.py --decide` measures Jev (TypeSafe, through Ferb Link) as a second opinion where Needle 3 is unsure. Each call costs money: Ferb Link's harness keeps a ledger with a cap; use `--dry-run` first, and `--replies` to score a kept run again for free.
     `tool-check/jev.py --switch [--multi]` measures "Use Jev to select the tool" in every mode (Jev picks the tool, the answering model gets only it) against each mode without Jev. It keeps replies by request text and sends only the missing ones (same ledger, `--dry-run`, `--replies`).
   - **Hindi and Hinglish** (`# @hi`, at the end of `requests.txt` and `suite.txt`) are for the computer's model only: neither Needle 3 nor Jev understands Hindi. `tool-check`, the Needle 3 runs in `bench`, `laptop.py --decide` and `jev.py`'s Phone and Jev scores skip them (`tool-check/lines.py --skip hi`); `bench`'s other models and `laptop.py` keep them, scored apart.
   - Scored results go in `tool-check/results`.
4. **Smoke test**, by hand on the phone before an install-worthy release, not per change. It runs the release build (R8) as its own app, `dev.abhay.assistant.smoke` ("Ferb smoke"), signed with the debug key: it installs beside Ferb without touching Ferb's data, and a debug Ferb Link answers it (same key). It never uses the release keystore. First `mise run check-offline`, `mise run device-test` and `mise run smoke`, then, under `/tmp/ferb-validate.lock`, `adb install -r app/build/outputs/apk/smoke/app-smoke.apk` and open Ferb smoke:
   1. Setup: five pages. On Notes folder, pick the vault's folder (or Not now: Lists then say "Pick a notes folder"). On Choose your preferred model, Gemini Nano is picked where it can run (the button says Download if it still needs it). On Choose Ferb's tools, turn on each row: Android asks for contacts, the calendar and notifications, and Lists opens the folder picker; each row stays on once allowed. Deny one twice: it says Not allowed, then Open settings. All tools opens Settings → Tools; Back returns to that page. Skip the assistant page: Ferb stays the assistant.
   2. Settings → Open-source licences → Apache-2.0: the text wraps to the screen. Settings → Privacy opens.
   3. Type "Turn on the flashlight": the torch comes on (Needle 3, native code).
   4. Say "kal subah 7 baje alarm laga do": "Heard: …", then an alarm for 7:00 tomorrow, asked or run (Gemini Nano speech and rewrite, the date gate). Delete the alarm afterwards.
   5. Advanced → Audio processing → Whistle, say "set a timer for one minute": the timer starts.
   6. Type "remind me in 2 minutes to stretch": the reminder fires as a notification, and Snooze and Done work.
   7. Type "Text Priya I'm running late": "Shall I do this?" (messages always ask); Not now.
   8. Advanced → Prompt rewrite → Ferb Link (Gemma 4), type "torch band karo": the torch goes off, with a laptop icon and its time. Switch off "Answer Ferb's requests" in Ferb Link and type it again: Needle 3 answers, with "On phone · turned off". Switch it back on.
   9. `adb logcat -d -b crash` and `adb logcat -d | grep -E "ClassNotFound|NoSuchMethod|NoSuchField|JSONException"` show nothing from `dev.abhay.assistant.smoke`.

   Ferb smoke keeps its own reminders and settings; remove it from the phone's app info when done.


## Tuning the tools: `mise run tool-check`

Needle 3's choices and confidence depend heavily on the tool descriptions. `mise run tool-check [all|default] [routed|fallback|unrouted]` runs Cactus's Linux build of the same engine on the desktop, with the app's own tool JSON, default keywords and bars (exported by a unit test), against `tool-check/requests.txt`: 238 requests with the right tool **and arguments**, including near misses that talk about a tool without asking for it (scored by `tool-check/score.py`, which reads times and durations the way the app does). `routed` (the default) routes each request as the app does (`tool-check/route.py`); `fallback` also checks every tool, five at a time, when the mentioned ones give no call (the removed setting); `unrouted` gives every tool to every request. The scorer ends with a table per tool: the confidence of its right calls, of its wrong calls that get past the checks, and the bar that would hold those back. With the default tools, routed (2026-10-10): 178 of 238 right, 69 of 92 calls run without asking, 2 wrong calls would (both open a harmless settings page). Lessons from it are in the comments in `Tools.kt` and `CalendarTools.kt`:
- a timer's length as text ("2 hours", parsed by the app) beats a number of seconds, which the model got confidently wrong ("2 hours" → 120 s at 0.82), and separate fields, which turned "10 minutes" into 10 h 10 min;
- an alarm time as text ("8:00 AM", parsed by the app) beats hour and minute fields, which turned "alarms at 8 and 9 am" into one alarm at 08:09;
- "wi-fi" rather than "wifi" in the enum;
- a photo/video choice was picked backwards about half the time, so the camera tool has none;
- Needle 3 doesn't know today's date and makes dates up ("Friday at 8 pm" → a Thursday), so the calendar tools read days and times from the request themselves.

## Comparing models

`mise run bench [model|all] [all|default] [routed|unrouted]` runs models on `tool-check/requests.txt` plus `tool-check/suite.txt`: 201 more requests in categories (plain, casual, Indian English and Hinglish, typos, numbers in words, two actions at once, context, near misses, unrelated), which the bars aren't tuned on. `needle3` runs as tool-check does; the models in `tool-check/models.txt` (pinned GGUF files) run on the desktop's CPU through llama.cpp's server (`tool-check/bench.py`), with the same tool JSON and routing and one short system prompt. The same scorer reports each category, and, since other models have no confidence score like Needle 3's, how many right and wrong calls would run at one bar for all tools, on three stand-ins: the probability of the weakest token a model writes, of its first token (whether to call a tool at all), and their mean. With `all` (the default) it runs every model and writes a table, `tool-check/results/summary-*.txt` (`tool-check/compare.py`). Answers are kept per model in `tool-check/results/*.jsonl`, by tool set and request, so only what's new runs: added requests, or the requests routed to a tool whose schema changed. Delete a model's file to run it afresh.

## Android CLI

Google's [Android CLI](https://developer.android.com/tools/agents/android-cli) (`android`) drives the test emulator's UI and analyzes builds. It isn't used to build, install on the phone, or start the emulator: those stay mise, Gradle and `scripts/emu.sh`.

- **Version:** pinned in `scripts/android-cli.version` (1.1.17205650). Another version runs, with a warning: its commands may have changed. Re-pin only after `mise run rc:check` and the UI scripts pass on the new one.
- **Updates:** the CLI checks for a newer release on its own (it stamps `~/.android/cli/last_update_check`) but doesn't install it: only `android update`, or upgrading the package it was installed from, changes the version (1.1.16919734 became 1.1.17123800, and then 1.1.17205650, through package upgrades on 2026-12-07 and 2026-12-14). Google documents no switch for the check, so there's nothing to turn off; the scripts' version warning is what notices a change.
- **Usage data:** every call passes `--no-metrics`, the documented opt-out (`scripts/android-cli.sh`, `scripts/rc-ui.py`). `~/.androidrc` isn't documented to cover it, so the scripts don't rely on it.
- **The UI:** `scripts/rc-ui.py` (rc:check's helper, and screenshots for validation) reads the screen with `android layout` and taps with `android input tap` selectors (`text=…`, `desc=…`), types with `android input text`, and presses keys with `android input key`; `shot` is `android screen capture`. A selector matches any text containing its own, whatever the case, and can't hold a comma, so a text with a comma or contained in another label on screen is tapped at its centre with adb instead. The first `android layout` installs the CLI's layout instrumentation server on the emulator.
- **Analysis:** `mise run analyze` (`scripts/analyze.sh`) runs `android analyze` on the smoke build's app bundle (only the bundle carries R8's metadata), prints the DEX size and R8's shrinking, optimization and obfuscation, and fails on a keep-rule finding or warning not in `scripts/analyze-baseline.json` (empty: version 1.1 reports none for Ferb; `mise run analyze update` rewrites it). It reports no permissions, so check-offline stays the network guard. Its first run downloads an "optimization pack" from Google (about 63 MB, in `~/.android/cli/packs`). Not on CI, which has no android CLI.
- **Not used in scripts:** `android update`, delta install (`android install`, `android run`), remote devices, and `signals`.

## Credits (tools for tuning, not shipped)

Used on the computer for tuning and comparing; none of it is in the app. What the app ships with is in the [README's Credits](../README.md#credits).

| Project | Licence | Used for |
|---|---|---|
| [Needle engine](https://github.com/cactus-compute/needle) by Cactus Compute | Apache-2.0 | Its Linux build runs `tool-check` |
| [Zig](https://ziglang.org) (via the `ziglang` Python package) | MIT | Builds the desktop `tool-check` against libc++ |
| [llama.cpp](https://github.com/ggml-org/llama.cpp) | MIT | Runs other models for `mise run bench` |
| [FunctionGemma 270M](https://huggingface.co/google/functiongemma-270m-it) by Google (GGUF by Unsloth) | Gemma terms | Compared in `mise run bench` |
| [Gemma 4 E2B](https://huggingface.co/google/gemma-4-E2B-it) by Google (GGUF by Unsloth) | Apache-2.0 | Compared in `mise run bench` |
| [LFM2.5-350M, LFM2.5-1.2B](https://huggingface.co/LiquidAI) by Liquid AI | LFM Open License | Compared in `mise run bench` |
| [Qwen3.5-0.8B, Qwen3.5-2B](https://huggingface.co/Qwen) by Alibaba (GGUF by Unsloth) | Apache-2.0 | Compared in `mise run bench` |
| [Hammer2.1-0.5b](https://huggingface.co/MadeAgents/Hammer2.1-0.5b) by MadeAgents (GGUF by mradermacher) | CC-BY-NC-4.0 | Compared in `mise run bench` |
| [ICU4J](https://github.com/unicode-org/icu) by the Unicode Consortium | Unicode-3.0 | Stands in for Android's ICU in the content mapping's unit tests |
| [pstack](https://github.com/cursor/plugins/tree/main/pstack) by Lauren Tan | MIT | The code principles agents follow here ([AGENTS.md](../AGENTS.md)) |
| [Android CLI](https://developer.android.com/tools/agents/android-cli) by Google | [Android SDK Terms of Service and License Agreement](https://developer.android.com/studio/terms), shown on its first run; usage data off (`--no-metrics`) | Drives the test emulator's UI for rc:check and validation, and `mise run analyze` |
| [KSP](https://github.com/google/ksp) by Google, with ML Kit's `genai-schema-compiler` | Apache-2.0 (KSP); ML Kit Terms | Writes the schema of Gemini Nano's typed rewrite (`HCommand`) at build time; nothing of it runs in the app |
