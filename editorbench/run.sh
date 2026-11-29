#!/usr/bin/env bash
# Rerun the file editor measurement on a connected device/emulator and print one JSON line (GH #312).
#   editorbench/run.sh [serial]            (run from the repo root; ANDROID_SERIAL is honoured)
# First editable = ms from FileEditorState.open() (fake client returns a generated ~5 MiB file at once) to the first
# keystroke accepted in the first block and idle (cold, fresh process; also warm = same file opened again). Typing =
# per-key ms from performTextInput to Compose idle after it (100 keys at the top, 50 mid-document after scrolling).
# Jank % = share of frames over one display interval (FrameMetrics TOTAL_DURATION) during typing and scrolling.
# Host load (uptime 1-min) is recorded before the run. Gradle runs under the shared heavy lock by the caller.
set -euo pipefail
serial="${1:-${ANDROID_SERIAL:-}}"
[ -n "$serial" ] && export ANDROID_SERIAL="$serial"
load="$(uptime | sed 's/.*load average: *//; s/, .*//')"
adb ${serial:+-s "$serial"} logcat -c || true
./gradlew :editorbench:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.hostLoad="$load" \
  -Dorg.gradle.jvmargs='-Xmx6g' --max-workers=2 --no-daemon
adb ${serial:+-s "$serial"} logcat -d -s EDITORBENCH:I | grep -o '{.*}' | tail -1
