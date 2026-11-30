#!/usr/bin/env bash
# Interleaved editor/control pairs on one device: editor, control, editor, control, ... (a fresh process and Gradle each).
#   editorbench/pairs.sh [pairs] [serial]      (run from the repo root, inside ONE heavy-lock unit; see run.sh for the prerequisites)
# Per run: host load (uptime 1-min), the JSON line, and its own evidence directory (XML, logcat, screencaps, reason.txt when it failed).
# Output dir: ${EDITORBENCH_OUT:-/var/tmp/editorbench-pairs}: <pair>-<target>.json/.log, <pair>-<target>/, runs.jsonl, table.txt.
set -uo pipefail
n="${1:-4}"; serial="${2:-${ANDROID_SERIAL:-}}"
out="${EDITORBENCH_OUT:-/var/tmp/editorbench-pairs}"; mkdir -p "$out"
here="$(cd "$(dirname "$0")" && pwd)"
: > "$out/runs.jsonl"
for i in $(seq 1 "$n"); do
  for target in editor control; do
    load="$(uptime | sed 's/.*load average: *//; s/, .*//')"
    echo "== pair $i of $n, $target, load $load, $(date +%T)"
    tag="$i-$target"
    if EDITORBENCH_TARGET="$target" EDITORBENCH_SHOTS="$out/$tag" "$here/run.sh" ${serial:+"$serial"} > "$out/$tag.json" 2> "$out/$tag.log"; then
      jq -c --argjson pair "$i" --arg load "$load" --arg t "$target" '. + {pair: $pair, target: $t, load_start: $load, valid: true}' "$out/$tag.json" >> "$out/runs.jsonl"
    else
      reason="$(cat "$out/$tag/reason.txt" 2>/dev/null || echo "no reason recorded (see $tag.log)")"
      echo "   $tag INVALID: $reason"
      jq -nc --argjson pair "$i" --arg load "$load" --arg t "$target" --arg reason "$reason" '{pair: $pair, target: $t, load_start: $load, valid: false, reason: $reason}' >> "$out/runs.jsonl"
    fi
    uptime | sed 's/^/   uptime after: /'
  done
done
{
  echo "pair target load valid frames jank% scrolled total_p50/p90 ui_p50/p90 render_p50/p90 swap_p50"
  jq -r 'if .valid then [.pair, .target, .load_start, "yes", .stages.frames, .stages.jank_pct, .fling_scroll_lines,
      "\(.stages.total_p50_ms)/\(.stages.total_p90_ms)", "\(.stages.ui_p50_ms)/\(.stages.ui_p90_ms)", "\(.stages.render_p50_ms)/\(.stages.render_p90_ms)", .stages.swap_p50_ms] | @tsv
    else [.pair, .target, .load_start, "NO (INVALID: \(.reason))"] | @tsv end' "$out/runs.jsonl"
  echo "--- pooled per target (valid runs, janky frames over frames):"
  jq -s -r '[.[] | select(.valid)] | group_by(.target)[] | "\(.[0].target): runs=\(length) jank per run=\(map(.stages.jank_pct) | join(","))  pooled=\((map(.stages.janky) | add) as $k | (map(.stages.frames) | add) as $f | if $f == 0 then 0 else (1000 * $k / $f | round / 10) end)% (janky \(map(.stages.janky) | add) of \(map(.stages.frames) | add))"' "$out/runs.jsonl"
} | tee "$out/table.txt"
