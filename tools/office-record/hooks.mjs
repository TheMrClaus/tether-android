import fs from "node:fs";
import { fileURLToPath } from "node:url";
const WRAP = /\/lib\/office-(model|room|workspaces|fit|engine|walk|view)\.ts$/;
const here = new URL("./recorder.mjs", import.meta.url).href;
export async function resolve(specifier, context, next) {
  if (specifier === "node:test") return { url: "rec-shim:test", shortCircuit: true };
  const r = await next(specifier, context);
  if (WRAP.test(r.url) && context.parentURL && context.parentURL.includes("/tests/")) {
    return { url: "rec-proxy:" + r.url, shortCircuit: true };
  }
  return r;
}
export async function load(url, context, next) {
  if (url === "rec-shim:test") {
    return { format: "module", shortCircuit: true, source: `import { shim } from ${JSON.stringify(here)}; const t = shim.test; export default t; export const test = t, it = t, describe = shim.describe, before = shim.noop, after = shim.noop, beforeEach = shim.noop, afterEach = shim.noop;` };
  }
  if (url.startsWith("rec-proxy:")) {
    const real = url.slice("rec-proxy:".length);
    const src = fs.readFileSync(fileURLToPath(real), "utf8");
    const names = new Set([...src.matchAll(/^export (?:async )?(?:const|function|let) ([A-Za-z0-9_]+)/gm)].map((m) => m[1]));
    const mod = /office-([a-z]+)\.ts$/.exec(real)[1];
    let code = `import * as real from ${JSON.stringify(real)}; import { wrap } from ${JSON.stringify(here)};\n`;
    for (const n of names) code += `export const ${n} = typeof real.${n} === "function" ? wrap(${JSON.stringify(mod + "." + n)}, real.${n}) : real.${n};\n`;
    return { format: "module", shortCircuit: true, source: code };
  }
  return next(url, context);
}
