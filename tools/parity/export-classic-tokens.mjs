#!/usr/bin/env node
// ta-hcps: the CLASSIC token set (web Settings > Appearance > "Liquid Glass" off,
// <html data-visual-style="classic">), written to parity-corpus/tokens/design-tokens-classic.json.
//
//   node tools/parity/export-classic-tokens.mjs <tether-checkout> [ref]     (ref: default v0.2.40)
//
// The web's own scripts/export-design-tokens.mjs models only `data-theme`, so it cannot export
// classic. This runs that exporter's parser and cascade, taken from <ref>, with one change: the root
// element also carries data-visual-style="classic". app/liquid-glass.css is added to its CSS files,
// last as app/layout.tsx imports it (it holds classic's --contact / --tint-rgb resets; its glass
// rules are behind `:not(...)`, which the matcher never matches). It only reads the checkout
// (`git show`); nothing is written there.
import { execFileSync } from "node:child_process";
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";

const [repo, ref = "v0.2.40"] = process.argv.slice(2);
if (!repo) throw new Error("usage: export-classic-tokens.mjs <tether-checkout> [ref]");

const CSS_FILES = ["app/tokens.css", "app/globals.css", "app/studio.css", "app/liquid-glass.css"];
const EXPORTER = "scripts/export-design-tokens.mjs";
const git = (...args) => execFileSync("git", ["-C", repo, ...args], { encoding: "utf8", maxBuffer: 64 * 1024 * 1024 });

const tmp = mkdtempSync(join(tmpdir(), "classic-tokens-"));
try {
  for (const file of [...CSS_FILES, EXPORTER, "lib/theme-mode.ts", "lib/protocol.ts"]) {
    let text = git("show", `${ref}:${file}`);
    if (file === EXPORTER) {
      const needle = 'if (attr !== "data-theme") return false;';
      if (!text.includes(needle)) throw new Error("the exporter's attribute matcher changed; update this script");
      text = text.replace(needle, `if (attr === "data-visual-style") return !op || (op === "=" && (dq ?? sq ?? rawVal) === "classic");\n  ${needle}`);
    }
    mkdirSync(dirname(join(tmp, file)), { recursive: true });
    writeFileSync(join(tmp, file), text);
  }
  const load = (file) => import(pathToFileURL(join(tmp, file)).href);
  const { parseCss, resolveSkin, stableStringify, SKIN_MAP } = await load(EXPORTER);
  const { CLASSIC_THEME_COLORS, CLASSIC_RAIL_THEME_COLORS } = await load("lib/theme-mode.ts");

  const rules = [];
  for (const file of CSS_FILES) parseCss(git("show", `${ref}:${file}`), rules);
  const skins = {};
  for (const [mode, skin] of Object.entries(SKIN_MAP)) {
    const { tokens } = resolveSkin(rules, skin);
    skins[skin] = {
      mode,
      tokens,
      chrome: {
        graphite: tokens["--graphite"]?.resolved ?? null,
        themeColor: CLASSIC_THEME_COLORS[skin],
        railThemeColor: CLASSIC_RAIL_THEME_COLORS[skin],
      },
    };
  }
  const out = resolve(dirname(fileURLToPath(import.meta.url)), "../../parity-corpus/tokens/design-tokens-classic.json");
  writeFileSync(out, stableStringify({
    tag: ref,
    tetherSha: git("rev-parse", "--short=8", `${ref}^{commit}`).trim(),
    generatedBy: "tools/parity/export-classic-tokens.mjs",
    sources: CSS_FILES,
    skinMap: SKIN_MAP,
    skins,
  }));
  console.log(`wrote ${out}`);
} finally {
  rmSync(tmp, { recursive: true, force: true });
}
