# Summary of the valid runs of editorbench/sample.sh (jq -s -r -f summary.jq runs.jsonl).
def median: sort as $s | ($s | length) as $n | if $n == 0 then null elif $n % 2 == 1 then $s[($n - 1) / 2] else ($s[$n / 2 - 1] + $s[$n / 2]) / 2 end;
def r1: . * 10 | round / 10;
[.[] | select(.valid)] as $v
| if ($v | length) == 0 then "no valid run" else
    ($v | map(.fling_frames) | add) as $f | ($v | map(.fling_janky_frames) | add) as $k
    | "runs=\($v | length)  jank per run=\($v | map(.jank_pct) | join(","))  median=\($v | map(.jank_pct) | median)  max=\($v | map(.jank_pct) | max)  pooled=\(if $f == 0 then 0 else 100 * $k / $f | r1 end)  (janky \($k) of \($f) fling frames)  fling frames per run=\($v | map(.fling_frames) | join(","))  load per run=\($v | map(.load_start) | join(","))"
  end
