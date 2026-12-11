#!/usr/bin/env bash
# Checks a release candidate, dist/ferb-<version>.apk (the signed APK release.sh made), on the test
# emulator, never a phone, and writes its record dist/ferb-<version>.rc, which publish.sh requires
# (scripts/rc-verify.sh). `mise run rc:check`; then, after the checklist on the phone in
# docs/development.md, `mise run rc:check phone` records the user's answer. Ferb Link's
# release/rc-check.sh does the same for Ferb Link, with the same record, locks and emulator.
#
# Three runs on the test emulator (scripts/emu.sh), with neither app installed at the start, each
# ending with Ferb alive and nothing for either app in the crash buffer:
#   upgrade: the last published release, set up and given data through its own screens (setup, a
#            notes folder, tools turned on, a list and a reminder made by requests), then this APK
#            installed over it (install -r), the data checked, and each screen cold-started;
#   fresh:   this APK alone, through setup, given the same data, then each screen cold-started;
#   cross:   Ferb Link's last published release beside this APK: Ferb's Ferb Link page must get an
#            answer, and Ferb Link must log Ferb's call.
# The emulator runs Ferb's arm64 libraries under its ARM translation, so requests take 10-30 s.
#
# Overrides, for trying the script itself: RC_APK (default dist/…), FROM_APK and CROSS_APK (default:
# downloaded from the last GitHub releases; FROM_TAG names an overridden FROM_APK), RC_OUT (default dist/…rc).
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/.." && pwd)
cd "$ROOT"
fail() { echo "rc:check: $*" >&2; exit 1; }

NAME=ferb
PKG=dev.abhay.assistant
LINK_PKG=dev.abhay.ferblink
REPO=kshatriya-abhay/ferb
LINK_REPO=kshatriya-abhay/ferb-link
SDK=${ANDROID_HOME:-$HOME/Android/Sdk}; SDK=${SDK/#\~/$HOME}
export ANDROID_HOME=$SDK
IMAGE="system-images;android-36;google_apis;x86_64"
SERIAL=emulator-5554  # scripts/emu.sh's
UI="$ROOT/scripts/rc-ui.py"  # the emulator's UI, through Google's Android CLI (scripts/android-cli.sh)
. "$ROOT/scripts/android-cli.sh"
TOOLS=$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)
CERT_FILE=$ROOT/release-cert.sha256
VERSION=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts)
RC_APK=${RC_APK:-dist/$NAME-$VERSION.apk}
[ -f "$RC_APK" ] || fail "No $RC_APK: mise run release first"
# The version is the APK's own, not the tree's.
VERSION=$("$TOOLS/aapt2" dump badging "$RC_APK" | sed -n "s/^package: .*versionName='\([^']*\)'.*/\1/p")
RC_OUT=${RC_OUT:-dist/$NAME-$VERSION.rc}

cert() { # the APK's signing certificate, as in release-cert.sha256
  "$TOOLS/apksigner" verify --print-certs "$1" | sed -n 's/^.*[Ss]igner.* certificate SHA-256 digest: *//p' | tr -d ':' | tr 'A-F' 'a-f' | sort -u
}

# --- rc:check phone: the user's answer to the phone checklist, for the APK the record is for. ---
if [ "${1:-}" = phone ]; then
  [ -t 0 ] && [ -t 1 ] || fail "Run this yourself, in a terminal: it records your answer."
  [ -f "$RC_OUT" ] || fail "No $RC_OUT: run mise run rc:check first"
  SHA=$(sha256sum "$RC_APK" | cut -d' ' -f1)
  [ "$(sed -n 's/^sha256=//p' "$RC_OUT")" = "$SHA" ] || fail "$RC_OUT is for another APK: run mise run rc:check again"
  echo "The phone checklist for $RC_APK (sha256 $SHA) is in docs/development.md, \"Release candidate on the phone\"."
  read -rp 'Type "pass", or "fail" and what went wrong: ' ANSWER
  case "$ANSWER" in
    pass) PHONE="pass $(date -Iseconds)" ;;
    fail*) PHONE="fail $(date -Iseconds) ${ANSWER#fail}" ;;
    *) fail "Nothing recorded: the answer starts with pass or fail." ;;
  esac
  RESULT=fail
  if grep -qx 'upgrade=pass.*' "$RC_OUT" && grep -qx 'fresh=pass.*' "$RC_OUT" && grep -qx 'cross=pass.*' "$RC_OUT" && [ "${PHONE%% *}" = pass ]; then RESULT=pass; fi
  sed -i "s|^phone=.*|phone=$PHONE|; s|^result=.*|result=$RESULT|" "$RC_OUT"
  echo "Recorded: phone=$PHONE, result=$RESULT ($RC_OUT)."
  exit 0
fi

# One rc:check at a time on the shared emulator (Ferb Link's too); emu.sh stop waits for this lock.
exec 8>>/tmp/ferb-rc-emulator.lock
flock -n 8 || fail "An rc:check is using the emulator (Ferb Link's?)."

WORK=$(mktemp -d)
STARTED=
cleanup() {
  # Stopped only if this run started it; one already running for other work stays.
  [ -z "$STARTED" ] || { exec 8>&-; scripts/emu.sh stop >/dev/null 2>&1 || true; }
  rm -rf "$WORK"
}
trap cleanup EXIT

# The last published releases, checked against their .sha256 and the release certificate.
release_apk() { # repo name: path of the latest release's APK
  local dir="$WORK/$2"; mkdir -p "$dir"
  gh release download -R "$1" --pattern "$2-*.apk" --pattern "$2-*.apk.sha256" -D "$dir" >/dev/null
  local apk; apk=$(ls "$dir"/*.apk | head -1)
  (cd "$dir" && sha256sum -c --quiet "$(basename "$apk").sha256") || fail "$apk doesn't match its .sha256"
  [ "$(cert "$apk")" = "$(tr -d '[:space:]' < "$CERT_FILE")" ] || fail "$apk isn't signed with the release key"
  echo "$apk"
}
FROM_TAG=${FROM_TAG:-$(gh release view -R "$REPO" --json tagName -q .tagName)}
FROM_APK=${FROM_APK:-$(release_apk "$REPO" "$NAME")}
CROSS_TAG=$(gh release view -R "$LINK_REPO" --json tagName -q .tagName)
CROSS_APK=${CROSS_APK:-$(release_apk "$LINK_REPO" ferb-link)}
[ -n "${RC_APK_UNSIGNED_OK:-}" ] || [ "$(cert "$RC_APK")" = "$(tr -d '[:space:]' < "$CERT_FILE")" ] ||
  fail "$RC_APK isn't signed with the release key"

android_cli_check || fail "rc:check drives the emulator with the android CLI"
# --- The emulator (scripts/emu.sh: headless, the bench lock held, refused beside a loaded model). ---
scripts/emu.sh serial >/dev/null || { scripts/emu.sh start >/dev/null; STARTED=1; }
[ "$(scripts/emu.sh serial)" = "$SERIAL" ] || fail "No emulator at $SERIAL"
a() { adb -s "$SERIAL" "$@"; }
[ "$(a shell 'getprop ro.kernel.qemu; getprop ro.boot.qemu' | tr -d '\r' | grep -c '^1$' || true)" -ge 1 ] || fail "$SERIAL isn't an emulator: refusing"
a shell input keyevent KEYCODE_WAKEUP; a shell wm dismiss-keyguard >/dev/null 2>&1 || true
# Neither app from an earlier run (this is the emulator: never the phone), and no clock left ringing.
a uninstall "$PKG" >/dev/null 2>&1 || true
a uninstall "$LINK_PKG" >/dev/null 2>&1 || true
a shell am force-stop com.google.android.deskclock
EMULATOR="$IMAGE $(a shell getprop ro.build.fingerprint | tr -d '\r') abis=$(a shell getprop ro.product.cpu.abilist | tr -d '\r')"
FOLDER=FerbRC
a shell rm -rf "/sdcard/Documents/$FOLDER"; a shell mkdir -p "/sdcard/Documents/$FOLDER"

# --- Steps, each echoing a problem and returning 1 on failure. ---
ui() { python3 "$UI" "$SERIAL" "$@"; }
waitlong() { # TEXT SECONDS: rc-ui's wait, longer (requests run under ARM translation)
  local i; for i in $(seq $(( ${2:-60} / 20 ))); do ui wait "$1" && return 0; done; return 1
}
crashed() { a logcat -b crash -d | grep -E "Process: ($PKG|$LINK_PKG)\b" -A3 | head -8; }
alive() { a shell pidof "$1" >/dev/null; }
cold() { # Ferb from a cold start, with whatever it has saved
  a shell am force-stop "$PKG"
  a shell am start -W -n "$PKG/.MainActivity" >/dev/null
  sleep 5
  alive "$PKG" || { echo "Ferb isn't running 5 s after a cold start"; return 1; }
}
chat() { # the chat, from wherever Ferb is
  local i; for i in 1 2 3 4 5; do ui has "Ask me to do something" && return 0; ui key back; sleep 1; done
  cold && ui has "Ask me to do something" || { echo "No chat screen"; return 1; }
}
setup() { # setup's pages, as a first start shows them: the model, the tools, the assistant
  ui wait "Start" || { echo "No setup on a first start"; return 1; }
  ui tap "Start"
  ui tap "Needle + Whistle" || { echo "No model choice in setup"; return 1; }
  ui tap "Next"
  # From 0.2.1, the notes folder's page (folder() picks one later, in Providers).
  if ui has "Pick folder"; then ui tap "Not now"; fi
  ui tap "Next"
  ui tap "Done" || { echo "No Done on setup's last page"; return 1; }
  ui wait "Ask me to do something" || { echo "No chat after setup"; return 1; }
}
tool_on() { # NAME: turns the tool on in Settings → Tools, unless it's on (then Use this tool's tap would turn it off)
  chat || return 1
  ui tap "Settings" && ui tap "Tools" && ui tap "$1" || { echo "No $1 in Settings → Tools"; return 1; }
  ui tap "Use this tool"
  ui has "Unsaved changes" && ui tap "Save"
}
folder() { # the notes folder and Android's picker: in Settings → Providers from 0.2.1, on the Notes tool's page before
  chat || return 1
  ui tap "Settings" || { echo "No Settings"; return 1; }
  if ui tap "Providers"; then
    ui tap "Pick" || ui tap "Change" || { echo "No folder row in Settings → Providers"; return 1; }
    ui wait "USE THIS FOLDER" || { echo "No folder picker from Providers"; return 1; }
  else
    tool_on Notes || return 1
    ui tap "Pick" || ui tap "Change" || { echo "No folder row on the Notes tool's page"; return 1; }
    if ! ui wait "USE THIS FOLDER"; then
      # The tool was on already, and the tap turned it off: on again, then pick.
      ui key back; sleep 1; tool_on Notes; ui tap "Pick" || true
    fi
  fi
  ui tap "Documents" && ui tap "$FOLDER" && ui tap "USE THIS FOLDER" && ui tap "ALLOW" ||
    { echo "Couldn't pick the notes folder"; return 1; }
  ui wait "$FOLDER" || { echo "The notes folder wasn't kept"; return 1; }
}
ask() { # REQUEST REPLY: typed in the chat; REPLY must show (Ferb asks to turn a tool on: "Turn on")
  chat || return 1
  ui tap "Ask me to do something"
  ui type "$1" || { echo "Couldn't type \"$1\""; return 1; }
  ui tap "Send" || { echo "No Send"; return 1; }
  # Up to 2 minutes: the first request loads Needle 3 under ARM translation, and a busy laptop
  # slows it (an upgrade run missed "Added milk" at ~1 minute on 2026-12-11; 4 reruns took 10 s).
  local end=$(( $(date +%s) + 120 ))
  while [ "$(date +%s)" -lt "$end" ]; do
    ui has "$2" && return 0
    if ui has "Turn on"; then ui tap "Turn on"; fi
    if ui has "Do it"; then ui tap "Do it"; fi
    sleep 5
  done
  # What the screen said instead, so a miss explains itself.
  echo "No \"$2\" after \"$1\"; the screen: $(screen_text | cut -c1-300)"; return 1
}
screen_text() { # the visible texts, joined
  android_cli layout --flat --device="$SERIAL" 2>/dev/null |
    python3 -c '
import json, sys
def texts(n):
    if isinstance(n, list): return [t for c in n for t in texts(c)]
    if not isinstance(n, dict): return []
    own = [n["text"]] if n.get("text") and n.get("package", "") != "com.android.systemui" else []
    return own + texts(n.get("content", []))
print(" | ".join(t for w in json.load(sys.stdin) if w.get("package") != "com.android.systemui" for t in texts(w)))' 2>/dev/null
}
seed() { # data, through the app's own screens and requests
  a shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS
  setup || return 1
  folder || return 1
  tool_on Reminders || return 1
  # Lists on first: off (as in 0.2), "add eggs to my shopping list" reached every tool, and 0.2's
  # Needle 3 made it a note. On, a list request reaches only the three list tools, and 0.2's
  # tool-check answered this one with add_to_list (0.48, tool-check/results/needle3.jsonl at v0.2);
  # below its bar it asks, and ask answers Do it. The phone's build may make it two calls ("Added
  # milk to Shopping", then eggs), so the reply is read up to "Added milk", and kept() looks for milk.
  tool_on Lists || return 1
  ask "add milk and eggs to the shopping list" "Added milk" || return 1
  ask "remind me to stretch tomorrow at 10am" "I'll remind you" || return 1
}
history() { # the chat kept through a cold start (none before 0.2.1)
  [ "$VERSION" = 0.2 ] && return 0
  cold || return 1
  chat || return 1
  ui has "add milk and eggs to the shopping list" && ui has "Today" || { echo "The chat wasn't kept through a cold start"; return 1; }
}
clean() { # the first start after an upgrade from a Ferb that kept no chat: an empty one
  chat || return 1
  if ui has "Today" || ui has "add milk and eggs to the shopping list"; then echo "A chat showed after the upgrade"; return 1; fi
}
kept() { # the data, after the upgrade
  chat || return 1
  ui tap "Notes" || { echo "No Notes on the chat (the notes folder was lost?)"; return 1; }
  ui wait "Shopping" || { echo "The Shopping list is gone"; return 1; }
  a shell cat "/sdcard/Documents/$FOLDER/Shopping.md" | grep -q "milk" || { echo "The Shopping list lost its items"; return 1; }
  ui tap "Reminders"
  ui wait "Stretch" || { echo "The reminder is gone"; return 1; }
}
launch_all() { # every exported activity: the front door, and the assistant's sheet (its intent)
  a shell am force-stop "$PKG"
  a shell am start -W -n "$PKG/.MainActivity" >/dev/null; sleep 3
  alive "$PKG" || { echo "Ferb died after starting MainActivity"; return 1; }
  a shell am start -W -a android.intent.action.ASSIST -n "$PKG/.AssistActivity" >/dev/null; sleep 3
  alive "$PKG" || { echo "Ferb died after starting AssistActivity"; return 1; }
  # From the shell the sheet must show its box, not listen (review P2-156).
  ui has "Ask me to do something" || { echo "The assistant's sheet showed no box"; return 1; }
  ui key back
}
new_reminder() {
  ui tap "New reminder" && return 0
  # 0.2's button had no name in the accessibility tree (fixed in 590eb5a): by its place, for that
  # baseline only, with adb (no selector can name it).
  [ "$VERSION" = 0.2 ] || return 1
  local size w h; size=$(a shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1); w=${size%x*}; h=${size#*x}
  a shell input tap $(( w * 77 / 100 )) $(( h * 925 / 1000 )); sleep 2
}
# Each screen from a cold start, with the saved state in place: TAPS…, then the text it must show.
SCREENS=(
  "Settings|Tools"
  "Settings Providers|Clock"
  "Settings Tools|Alarms"
  "Settings Tools Reminders|Use this tool"
  "Settings Tools Reminders Keywords|remind me"
  "Settings|Ferb Link"
  "Settings Advanced|How Ferb understands you"
  "Settings Open-source_licences|Needle 3"
  "Settings Privacy|What stays on your phone"
  "Notes|Shopping"
  "Notes Reminders|Stretch"
  "Notes Reminders new_reminder|Title"
)
screens() {
  local seen=0 entry taps want t missing=
  for entry in "${SCREENS[@]}"; do
    taps=${entry%|*}; want=${entry#*|}
    cold || return 1
    local ok=1
    for t in $taps; do
      if [ "$t" = new_reminder ]; then new_reminder || { ok=0; break; }
      else ui tap "${t//_/ }" || { ok=0; break; }; fi
    done
    if [ "$ok" = 1 ] && ui wait "$want"; then seen=$((seen + 1)); else missing+="${missing:+, }$taps → $want"; fi
    alive "$PKG" || { echo "Ferb died on $taps ($seen/${#SCREENS[@]} seen)"; return 1; }
  done
  # Setup again, last: it shows its pages until they're skipped.
  cold || return 1
  if ui tap "Settings" && ui tap "Run setup again" && ui wait "Skip"; then seen=$((seen + 1)); ui tap "Skip"; else missing+="${missing:+, }setup again"; fi
  local listed=$(( ${#SCREENS[@]} + 1 ))
  alive "$PKG" || { echo "Ferb died in setup ($seen/$listed seen)"; return 1; }
  [ "$seen" = "$listed" ] || { echo "$seen/$listed screens reached; not: $missing"; return 1; }
  echo "$seen/$listed screens"
}
run() { # run STEP: "pass <detail>" or "fail <problem>" (the step's last line), with the crash buffer checked
  local all st=0 out c
  a logcat -b all -c
  all=$("$@" 2>&1) || st=$?
  out=$(printf '%s\n' "$all" | tail -1)
  c=$(crashed)
  if [ -n "$c" ]; then echo "fail crash: $(echo "$c" | tr '\n' ' ' | cut -c1-200)"
  elif [ "$st" = 0 ]; then echo "pass $out"
  else echo "fail $out"; fi
}

upgrade() {
  a install "$FROM_APK" >/dev/null || { echo "Couldn't install $FROM_TAG"; return 1; }
  cold || return 1
  seed || return 1
  a logcat -b all -c
  a install -r "$RC_APK" >/dev/null || { echo "install -r failed"; return 1; }
  launch_all || return 1
  clean || return 1
  kept || return 1
  screens
}
fresh() {
  a uninstall "$PKG" >/dev/null 2>&1 || true
  a shell rm -rf "/sdcard/Documents/$FOLDER/*"
  a install "$RC_APK" >/dev/null || { echo "Couldn't install"; return 1; }
  cold || return 1
  seed || return 1
  history || return 1
  launch_all || return 1
  screens
}
cross() { # Ferb Link's last release answering this Ferb, on Ferb's Ferb Link page
  a install "$CROSS_APK" >/dev/null 2>"$WORK/cross.err" || { echo "Couldn't install Ferb Link $CROSS_TAG: $(tr '\n' ' ' < "$WORK/cross.err" | cut -c1-120)"; return 1; }
  cold || return 1
  ui tap "Settings" && ui tap "Ferb Link" || { echo "No Ferb Link row in Settings"; return 1; }
  ui gone "Checking Ferb Link" || { echo "Ferb's status call never finished"; return 1; }
  local bad ok seen=
  for bad in "Ferb Link isn't installed" "Install Ferb and Ferb Link from the same place" "Versions differ" "Ferb Link failed"; do
    if ui has "$bad"; then echo "Ferb says: $bad"; return 1; fi
  done
  for ok in "Your computer doesn't answer" "Connected" "Not connected" "Turned off"; do
    if ui has "$ok"; then seen=$ok; break; fi
  done
  [ -n "$seen" ] || { echo "Ferb's Ferb Link page shows no status Ferb knows"; return 1; }
  a logcat -d -s FerbLink:I | grep -q "from $PKG" || { echo "No call from Ferb in Ferb Link's log"; return 1; }
  alive "$PKG" || { echo "Ferb isn't running"; return 1; }
  echo "Ferb Link $CROSS_TAG answered: $seen"
}

echo "Checking $RC_APK on $SERIAL ($EMULATOR)."
UPGRADE=$(run upgrade); echo "upgrade: $UPGRADE"
FRESH=$(run fresh); echo "fresh: $FRESH"
CROSS=$(run cross); echo "cross: $CROSS"
CROSS_SHA=$(sha256sum "$CROSS_APK" | cut -d' ' -f1)
a shell am force-stop com.google.android.deskclock
a shell rm -rf "/sdcard/Documents/$FOLDER"
RESULT=fail  # the phone's checklist is still to do

mkdir -p "$(dirname "$RC_OUT")"
cat > "$RC_OUT" <<EOF
name=$NAME
version=$VERSION
apk=$(basename "$RC_APK")
sha256=$(sha256sum "$RC_APK" | cut -d' ' -f1)
commit=$(cat "${RC_APK%.apk}.commit" 2>/dev/null || echo unknown)
date=$(date -Iseconds)
emulator=$EMULATOR
upgrade_from=$FROM_TAG $(sha256sum "$FROM_APK" | cut -d' ' -f1)
upgrade=$UPGRADE
fresh=$FRESH
cross=${CROSS%% *} ferb-link $CROSS_TAG $CROSS_SHA ${CROSS#* }
phone=pending
result=$RESULT
EOF
echo "Wrote $RC_OUT."
case "$UPGRADE$FRESH$CROSS" in
  *fail*) fail "The emulator runs failed (above); fix them before the phone." ;;
  *) echo "Next: the checklist on the phone (docs/development.md), then mise run rc:check phone." ;;
esac
