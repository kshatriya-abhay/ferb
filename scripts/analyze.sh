#!/usr/bin/env bash
# Google's Android CLI on the smoke build's app bundle (R8, as released): its DEX size and R8's
# metrics, and a check that no keep-rule finding or warning appears that isn't in
# scripts/analyze-baseline.json (empty: android CLI 1.1 reports none for Ferb). The bundle, not the
# APK: only it carries R8's own metadata. Not a network guard: check-offline stays that.
# `mise run analyze`; `mise run analyze update` writes the baseline.
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/.." && pwd)
cd "$ROOT"
. scripts/android-cli.sh
android_cli_check
./gradlew --no-daemon -q :app:bundleSmoke
AAB=app/build/outputs/bundle/smoke/app-smoke.aab
echo "$AAB: $(stat -c %s "$AAB") bytes"
android_cli analyze --format=json "$AAB" | python3 scripts/analyze.py scripts/analyze-baseline.json ${1:+--update}
