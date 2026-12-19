import fs from "node:fs";
const out = process.env.OFFICE_REC_OUT;
const seen = new Set();
let current = "";
let depth = 0;
const stats = { vectors: 0, dup: 0, big: 0, unser: 0 };
function ser(v, top = false) {
  if (v === undefined) return top ? { $u: 1 } : null;
  if (typeof v === "function") throw new Error("fn");
  if (typeof v === "number") return Number.isFinite(v) ? v : { $n: String(v) };
  if (v === null || typeof v !== "object") return v;
  if (v instanceof Map) return { $map: [...v].map(([k, x]) => [ser(k), ser(x)]) };
  if (v instanceof Set) return { $set: [...v].map((x) => ser(x)) };
  if (ArrayBuffer.isView(v)) return [...v];
  if (Array.isArray(v)) return v.map((x) => ser(x));
  const o = {};
  for (const [k, x] of Object.entries(v)) if (x !== undefined) o[k] = ser(x);
  return o;
}
function record(fn, args, res, thrown) {
  try {
    const a = args.map((x) => ser(x, true));
    const r = thrown ? { $throw: String(thrown.message ?? thrown) } : ser(res, true);
    const line = JSON.stringify({ fn, test: current, args: a, res: r });
    const key = fn + "|" + JSON.stringify(a);
    if (seen.has(key)) { stats.dup++; return; }
    if (line.length > 400_000) { stats.big++; return; }
    seen.add(key);
    stats.vectors++;
    fs.appendFileSync(out, line + "\n");
  } catch { stats.unser++; }
}
export function wrap(name, f) {
  return function (...args) {
    let pre;
    try { pre = args.map((x) => JSON.stringify(ser(x, true))); } catch { return f.apply(this, args); }
    let res, thrown;
    try { res = f.apply(this, args); } catch (e) { thrown = e; }
    if (depth === 0 && pre) {
      depth++;
      try { record(name, pre.map((s) => JSON.parse(s)).map((x) => x), res, thrown); } finally { depth--; }
    }
    if (thrown) throw thrown;
    return res;
  };
}
// record() re-serialises args: use the pre-call snapshot so a mutating function is recorded with its input
const queue = [];
function ctxFor(name) {
  const c = { name, skip() {}, todo() {}, diagnostic() {}, plan() {}, test: (n, o, f) => run(n, o, f) };
  return c;
}
async function run(name, o, f) {
  if (typeof o === "function") f = o;
  if (typeof f !== "function") return;
  const prev = current; current = name;
  try { await f(ctxFor(name)); } catch (e) { process.stderr.write(`[rec] test failed: ${name}: ${e?.message}\n`); }
  current = prev;
}
function test(name, o, f) { queue.push(() => run(name, o, f)); }
function describe(name, o, f) { if (typeof o === "function") f = o; if (typeof f === "function") f(); }
export const shim = { test, describe, noop() {} };
let drained = false;
process.on("beforeExit", async () => {
  if (drained) return;
  drained = true;
  for (let i = 0; i < queue.length; i++) await queue[i]();
  process.stderr.write(`[rec] ${JSON.stringify(stats)}\n`);
});
