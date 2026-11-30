#!/usr/bin/env bash
# Rerun the file editor measurement on a connected device/emulator and print one JSON line (GH #312).
#   editorbench/run.sh [serial]            (run from the repo root; ANDROID_SERIAL is honoured)
#   EDITORBENCH_TARGET=control editorbench/run.sh   measures a plain list of text rows over the same file with the same driver, stimulus and
#                                          frame accounting instead of the editor (default: editor). The JSON line has "target" and a
#                                          "stages" object: per-frame FrameMetrics split of the fling window (total, UI = input + animation +
#                                          layout/measure + draw, render = sync + command issue + swap, swap alone: p50/p90, jank %, gap).
# Prerequisites: `adb` on PATH and ONE booted device or emulator (adb shell getprop sys.boot_completed = 1). Gradle runs
# in the caller's shared heavy lock: call this script from inside ONE heavy-lock unit, never wrap it in another heavy-lock.
# Definitions (the owner's bar, as the spike measured it), in a NON-debuggable build (`benchmark` build type):
#   first_editable_ms = from the start of the file read (FileEditorState.open(), the fake client returns a generated ~5 MiB
#                       file at once) to the END of the first frame after the tap that focuses the editor (cold = fresh
#                       process; first_editable_warm_ms = the same file opened again).
#   typing_p50_ms     = synthetic KeyEvent dispatched on the UI thread -> end of the next frame (FrameMetrics
#                       INTENDED_VSYNC_TIMESTAMP + TOTAL_DURATION), 50 keys in a mid-document block, 40 ms apart.
#   jank_pct          = share of frames over 20 ms (TOTAL_DURATION) during a max-velocity fling: with the keyboard hidden, swipes
#                       inside the editor list's real rectangle (85 % -> 15 % of it, every ~250 ms) for 6 s. The run FAILS (non-zero,
#                       message) when the first visible line moved by less than half of ViewConfiguration.scaledMaximumFlingVelocity
#                       x 6 s (in lines), so a document that did not scroll never yields a number. fling_first_line_before/after,
#                       fling_scroll_lines and fling_threshold_lines are in the JSON line.
#   mid typing        = the caret is placed at the middle line (mid_line); the run FAILS unless all 60 typed characters landed there.
#   jank_1667_typing_scroll_pct = the older figure: frames over one display interval (16.7 ms) while typing and flinging.
# No test-sync call sits inside a timed window. Host load (uptime 1-min) is recorded before the run.
# Per-run evidence: the instrumentation XML, the full logcat and reason.txt (why a failed run failed) go under ${EDITORBENCH_SHOTS}.
# Screencaps (after the fling, after the middle typing) are taken by this script when the test logs `SHOT <name>`, into
# ${EDITORBENCH_SHOTS:-/var/tmp/editorbench-shots} as <name>.png (outside every timed window; the test waits 2.5 s for each).
set -euo pipefail
if ! command -v adb >/dev/null 2>&1; then echo "editorbench/run.sh: adb is not on PATH (add Android/Sdk/platform-tools)" >&2; exit 2; fi
serial="${1:-${ANDROID_SERIAL:-}}"
[ -n "$serial" ] && export ANDROID_SERIAL="$serial"
adbq() { adb ${serial:+-s "$serial"} "$@"; }
if [ "$(adbq shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" != 1 ]; then
  echo "editorbench/run.sh: no booted device${serial:+ with serial $serial} (start the emulator and wait for sys.boot_completed=1)" >&2; exit 2
fi
target="${EDITORBENCH_TARGET:-editor}"
adblog=/tmp/adb.$(id -u).log
kills_before="$(grep -c 'killed by remote request' "$adblog" 2>/dev/null || true)"
load="$(uptime | sed 's/.*load average: *//; s/, .*//')"
adbq logcat -c || true
shots="${EDITORBENCH_SHOTS:-/var/tmp/editorbench-shots}"; mkdir -p "$shots"
fifo="$(mktemp -u)"; mkfifo "$fifo"
adbq logcat -v brief -s EDITORBENCH:I > "$fifo" &
logcat_pid=$!
( while read -r line; do
    case "$line" in *"SHOT "*) n="${line##*SHOT }"; n="${n%%[[:space:]]*}"; adbq exec-out screencap -p > "$shots/$n.png" ;; esac
  done < "$fifo" ) &
reader_pid=$!
cleanup() { kill "$logcat_pid" "$reader_pid" 2>/dev/null || true; rm -f "$fifo"; }
trap cleanup EXIT
rc=0
./gradlew :editorbench:connectedBenchmarkAndroidTest -Pandroid.testInstrumentationRunnerArguments.hostLoad="$load" -Pandroid.testInstrumentationRunnerArguments.target="$target" \
  -Dorg.gradle.jvmargs='-Xmx6g' --max-workers=2 --no-daemon >&2 || rc=$?
sleep 1
adbq logcat -d -s EDITORBENCH:I | grep -E 'FLING |"target"' | tail -4 >&2 || true
# Keep this run's own evidence (the next run overwrites the module's results).
mkdir -p "$shots/androidTest-results"
find editorbench/build/outputs/androidTest-results -name '*.xml' -exec cp {} "$shots/androidTest-results/" \; 2>/dev/null || true
adbq logcat -d > "$shots/logcat.txt" 2>/dev/null || true
if [ "$rc" -ne 0 ]; then
  kills_after="$(grep -c 'killed by remote request' "$adblog" 2>/dev/null || true)"
  if [ "${kills_after:-0}" -gt "${kills_before:-0}" ]; then reason="the adb server was killed by an outside program during the run (adb log: killed by remote request)"
  else
    reason="$(grep -h -o -m1 'message="[^"]*"' "$shots"/androidTest-results/*.xml 2>/dev/null | head -1 | cut -c1-400)"
    [ -n "$reason" ] || reason="$(grep -h -m1 -E 'FAILED|INSTRUMENTATION_FAILED|Exception|did not' "$shots/logcat.txt" 2>/dev/null | head -1 | cut -c1-400)"
    [ -n "$reason" ] || reason="no failure message found; see logcat.txt and the Gradle output (exit $rc)"
  fi
  echo "$reason" > "$shots/reason.txt"
  echo "editorbench/run.sh: the measurement run FAILED (exit $rc): $reason" >&2; exit "$rc"
fi
adbq logcat -d -s EDITORBENCH:I | grep -o '{"target".*}' | tail -1
