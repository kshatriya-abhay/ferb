# Agents

Instructions for coding agents working in this repository. People are welcome to follow them too.

## Code principles

Follow the code principles of [pstack](https://github.com/cursor/plugins/tree/main/pstack). If your agent has pstack installed, read a principle's own skill before you apply it. Each line below says, in short, what the principle asks for.

**Core**
- **Laziness Protocol:** make the smallest change that solves the problem, and prefer deleting code to adding layers.
- **Foundational Thinking:** get the types and data structures right before writing logic, so the logic that follows is obvious.
- **Redesign from First Principles:** fit a new requirement in as if the design had been built for it from the start.
- **Attack the Premise:** when two fixes built on the same assumption fail, test the assumption itself before trying a third.
- **Subtract Before You Add:** remove dead code first, then build on what's left.
- **Minimize Reader Load:** keep the path from a question to its answer short: fewer layers, fewer one-caller wrappers, less mutable state.
- **Outcome-Oriented Execution:** in a planned rewrite, head straight for the target design instead of keeping throwaway in-between states.
- **Experience First:** when scope or UX is traded off, choose what's better for the user over what's easier to build.
- **Exhaust the Design Space:** for a decision with no precedent here, try two or three designs side by side before choosing.
- **Build the Lever:** for non-trivial work, write the script or tool that does or checks it, so a reviewer can run it again.

**Architecture**
- **Model the Domain:** put the domain in one structure (a state machine, a typed model, a table) rather than in conditionals spread across files.
- **Boundary Discipline:** validate and handle errors where data comes in (the model's replies, other apps, files, the command line); trust it inside.
- **Type System Discipline:** make illegal states impossible to write, and parse outside data into types at the boundary.
- **Make Operations Idempotent:** a command run twice, or rerun after a crash, ends in the same state.
- **Migrate Callers Then Delete Legacy APIs:** move every caller to a new API and delete the old one in the same change.
- **Separate Before Serializing Shared State:** when two actors could write the same thing, remove the sharing before adding a lock.

**Verification**
- **Prove It Works:** before calling something done, check the real thing (run it, read the value, read the diff), not a proxy such as "it compiles".
- **Fix Root Causes:** trace a symptom back to where things first went wrong and fix it there; a guard is a fix only when the state it guards is legitimate.
- **Sequence Work into Verifiable Units:** split work into small steps that each end in a check, and check each before the next.
- **Test Behavior, Not Implementation:** test what callers can observe, so a test fails when behaviour breaks and not when internals move.
- **Explain the Number:** before trusting a measurement, find what limits it and rule out that it measured something else.

**Delegation and meta**
- **Guard the Context Window:** hand bulky reading to helpers and keep only summaries.
- **Never Block on the Human:** go ahead with reversible work and show the result, within this project's rules on what needs asking first.
- **Encode Lessons in Structure:** when the same correction comes up twice, turn it into a test, lint or script instead of more prose.

## How they apply here

- **Bugs and risks.** Call something a bug only when a run proves it: a test, a script or a reproduction that shows the wrong result. Until then it's a risk, with what would prove it.
- **Fixes start from a failing test.** Write a test that fails for the reason the bug report gives, see it fail, then fix the code and see it pass. Keep the test.
- **Refactors pin behaviour first.** Before restructuring code, make sure tests cover what it does now, and keep them passing through the change without editing them.

## This project's rules

These come first where they and the principles above differ.

A private Android assistant: requests go to Cactus's Needle 3, bundled in the APK and run on the phone through the prebuilt Needle engine; the app runs the tool calls it returns. The app has no INTERNET permission, and must never get one (`mise run check-offline`). It takes typed and spoken requests, has configurable tools, and can be set as the phone's digital assistant app (an `ACTION_ASSIST` activity). Work on Gemini Nano previews (AICore beta or experimental builds) stays out of this repository.

### Tools
When adding or changing a tool's schema or default keywords (`Tool.keywords`), run `mise run tool-check` (and `tool-check default`) and add requests for it to `tool-check/requests.txt`, including near misses. These are model evaluations, the third tier in Testing: run them for changes like these, not per change. Requests are routed to the tools whose keywords they contain (`ToolRouter`; users can change each tool's), so a tool's keywords decide whether Needle 3 ever sees it. Set its default bar from the per-tool table the scorer prints. Needle 3's choices depend heavily on the descriptions; keep what was learned in comments next to the schema.

### Testing
- After every change, run `mise run test`: unit and contract tests, about 11 s, with no model, server or phone. Add unit tests at the component that changed.
- Contract tests replay Ferb Link's example requests and results (`app/src/test/resources/ferb-link-contract/v1`). When Ferb Link changes them, run `mise run link:contract-sync`.
- Model evaluations (`mise run tool-check`, `mise run bench`, `tool-check/laptop.py`) are only for tuning the tool config (see Tools), not per change.
- The smoke test in `docs/development.md` (Testing) is run by hand on the phone, only before a release.
- A release is published only after the exact signed APK passes `mise run rc:check` on the emulator (upgrade from the last release with its data, fresh install, cross-version, an empty crash buffer) and `rc:check phone`, with the user confirming the phone checklist. `release:publish` refuses it without a passing `.rc` record. See `docs/development.md` (Release candidates).
- Agents drive the test emulator's UI with Google's Android CLI through `scripts/rc-ui.py` (`has`, `tap`, `wait`, `type`, `key`, `shot`), as rc:check does, and analyze builds with `mise run analyze`; every call passes `--no-metrics`, and the CLI's version is pinned (docs/development.md, Android CLI). Never the phone.
- Build with `./gradlew --no-daemon`, as the mise tasks do. Never run `./gradlew --stop`: it stops Ferb Link's builds too.

### Credits
When adding a model, library or tool, credit it in the same commit: in the Credits section of `README.md` if the app ships it, otherwise in `docs/development.md` (Credits: tools for tuning, not shipped).

### Docs
- [README.md](README.md): what Ferb is, and Build from source.
- [docs/development.md](docs/development.md): the tasks, the test emulator, and the release steps, including the release-candidate check.
- [docs/how-it-works.md](docs/how-it-works.md): how a request becomes a tool call.
- [PRIVACY.md](PRIVACY.md): what may leave the phone. A change must keep it true.
- [CHANGELOG.md](CHANGELOG.md): every release's notes.
