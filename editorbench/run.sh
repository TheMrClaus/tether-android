#!/usr/bin/env bash
# Rerun the file editor measurement on a connected device/emulator and print one JSON line (GH #312).
#   editorbench/run.sh [serial]            (run from the repo root; ANDROID_SERIAL is honoured)
# Prerequisites: `adb` on PATH and ONE booted device or emulator (adb shell getprop sys.boot_completed = 1). Gradle runs
# in the caller's shared heavy lock: call this script from inside ONE heavy-lock unit, never wrap it in another heavy-lock.
# Definitions (the owner's bar, as the spike measured it), in a NON-debuggable build (`benchmark` build type):
#   first_editable_ms = from the start of the file read (FileEditorState.open(), the fake client returns a generated ~5 MiB
#                       file at once) to the END of the first frame after the tap that focuses the editor (cold = fresh
#                       process; first_editable_warm_ms = the same file opened again).
#   typing_p50_ms     = synthetic KeyEvent dispatched on the UI thread -> end of the next frame (FrameMetrics
#                       INTENDED_VSYNC_TIMESTAMP + TOTAL_DURATION), 50 keys in a mid-document block, 40 ms apart.
#   jank_pct          = share of frames over 20 ms (TOTAL_DURATION) during a max-velocity fling (full-speed swipes for 6 s).
#   jank_1667_typing_scroll_pct = the older figure: frames over one display interval (16.7 ms) while typing and flinging.
# No test-sync call sits inside a timed window. Host load (uptime 1-min) is recorded before the run.
set -euo pipefail
if ! command -v adb >/dev/null 2>&1; then echo "editorbench/run.sh: adb is not on PATH (add Android/Sdk/platform-tools)" >&2; exit 2; fi
serial="${1:-${ANDROID_SERIAL:-}}"
[ -n "$serial" ] && export ANDROID_SERIAL="$serial"
adbq() { adb ${serial:+-s "$serial"} "$@"; }
if [ "$(adbq shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" != 1 ]; then
  echo "editorbench/run.sh: no booted device${serial:+ with serial $serial} (start the emulator and wait for sys.boot_completed=1)" >&2; exit 2
fi
load="$(uptime | sed 's/.*load average: *//; s/, .*//')"
adbq logcat -c || true
./gradlew :editorbench:connectedBenchmarkAndroidTest -Pandroid.testInstrumentationRunnerArguments.hostLoad="$load" \
  -Dorg.gradle.jvmargs='-Xmx6g' --max-workers=2 --no-daemon
adbq logcat -d -s EDITORBENCH:I | grep -o '{.*}' | tail -1
