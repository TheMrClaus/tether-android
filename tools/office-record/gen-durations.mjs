// Usage: node gen-durations.mjs <web-repo> > web-vectors-format.jsonl
// The two console duration formatters the office view injects (components/overview/overview-format.ts), run by the web's own code over an
// edge-case grid (no web test exercises them directly), written as record.sh's vector lines (fn "format.<name>").
import path from "node:path";
import { pathToFileURL } from "node:url";
const web = path.resolve(process.argv[2]);
const { formatDuration, describeDuration } = await import(pathToFileURL(path.join(web, "components/overview/overview-format.ts")).href);
const MIN = 60_000, H = 60 * MIN, D = 24 * H;
const grid = [-5, 0, 1, 59_999, MIN, MIN + 1, 2 * MIN, 59 * MIN, 59 * MIN + 59_999, H, H + 59_999, H + MIN, 2 * H + 14 * MIN, 2 * H, 23 * H, 23 * H + 59 * MIN, D - 1, D, D + 5 * H, 3 * D, 3 * D + 23 * H, 400 * D, 12 * H, 12 * H + 30 * MIN];
const special = [{ v: Number.NaN, a: { $n: "NaN" } }, { v: Infinity, a: { $n: "Infinity" } }, { v: -Infinity, a: { $n: "-Infinity" } }];
for (const fn of [formatDuration, describeDuration]) {
  for (const ms of grid) console.log(JSON.stringify({ fn: `format.${fn.name}`, test: "grid", args: [ms], res: fn(ms) }));
  for (const s of special) console.log(JSON.stringify({ fn: `format.${fn.name}`, test: "grid", args: [s.a], res: fn(s.v) }));
}
