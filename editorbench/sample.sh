#!/usr/bin/env bash
# Run the editor measurement N times (default 5, a fresh app process and a fresh Gradle each) and print one table.
#   editorbench/sample.sh [runs] [serial]      (run from the repo root, inside ONE heavy-lock unit; see run.sh for the prerequisites)
# Per run: host load (uptime 1-min), the run.sh JSON line, screencaps. A run that does not scroll the document FAILS in run.sh and
# is listed as INVALID (never dropped silently). A run under 300 fling frames is kept and flagged "LOW". Pooled jank is
# the sum of janky fling frames over the sum of fling frames of the valid runs; median and max are over the per-run jank_pct.
# Output dir: ${EDITORBENCH_OUT:-/var/tmp/editorbench-sample} (run<N>.json, run<N>.log, run<N>/*.png, table.txt).
set -uo pipefail
n="${1:-5}"; serial="${2:-${ANDROID_SERIAL:-}}"
out="${EDITORBENCH_OUT:-/var/tmp/editorbench-sample}"; mkdir -p "$out"
here="$(cd "$(dirname "$0")" && pwd)"
: > "$out/runs.jsonl"
for i in $(seq 1 "$n"); do
  load="$(uptime | sed 's/.*load average: *//; s/, .*//')"
  echo "== run $i of $n, load $load, $(date +%T)"
  if EDITORBENCH_SHOTS="$out/run$i" "$here/run.sh" ${serial:+"$serial"} > "$out/run$i.json" 2> "$out/run$i.log"; then
    jq -c --argjson run "$i" --arg load "$load" '. + {run: $run, load_start: $load, valid: true}' "$out/run$i.json" >> "$out/runs.jsonl"
  else
    reason="$(cat "$out/run$i/reason.txt" 2>/dev/null || echo "no reason recorded (see run$i.log)")"
    echo "   run $i INVALID: $reason"
    jq -nc --argjson run "$i" --arg load "$load" --arg reason "$reason" '{run: $run, load_start: $load, valid: false, reason: $reason}' >> "$out/runs.jsonl"
  fi
  uptime | sed 's/^/   uptime after: /'
done
{
  echo "run  load   valid  fling_frames  janky  jank_pct  first->after (lines)  threshold  typing_p50  mid_line  landed  flag"
  jq -r '. as $r | if .valid then [.run, .load_start, "yes", .fling_frames, .fling_janky_frames, .jank_pct,
      "\(.fling_first_line_before)->\(.fling_first_line_after) (\(.fling_scroll_lines))", .fling_threshold_lines, .typing_p50_ms, .mid_line, .mid_chars_landed,
      (if .fling_frames < 300 then "LOW (<300 fling frames)" else "" end)] | @tsv
    else [.run, .load_start, "NO (INVALID: \(.reason // "no reason recorded"))"] | @tsv end' "$out/runs.jsonl"
  echo "--- valid runs only:"
  jq -s -r -f "$here/summary.jq" "$out/runs.jsonl"
} | tee "$out/table.txt"
