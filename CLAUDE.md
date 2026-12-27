# tether-android — agent instructions

The native Android client for Tether. The **native parity program** — rebuilding the app against the
web client, screen for screen — lives in `docs/parity/`.

> `AGENTS.md` in this repo carries the same content (engines that read AGENTS.md rather than CLAUDE.md).

## Read before you work

1. `docs/parity/PLAN.md` — the program: what parity means, the phases, and **§3 the Tracker Protocol**
   (binding; it defines claim / checkpoint / evidence / DONE).
2. `docs/parity/TRACKER.md` — the live board. Start at **▶ RESUME HERE**.
3. `docs/parity/BEADS.md` — the machine layer: how to claim, checkpoint and close work with `bd`.

## Tracking is beads (not the markdown file)

Row state, claims, dependencies and evidence live in this repo's **beads store** (`.beads/`, issue
prefix `ta`), seeded from `TRACKER.md` with the program's own task IDs (`T0.1`, `S1.1`, `P4`), so
briefs, commits and handovers keep resolving.

```
bd ready                             # what is claimable right now — dispatch from this, not from memory
bd update <id> --claim               # atomic claim, BEFORE you touch a file (two agents cannot hold one)
bd update <id> --append-notes "…"    # checkpoints and evidence as you go
bd update <id> -s done               # with your evidence line: gate output, sha, paths
bd update <id> -s verified           # a DIFFERENT actor promotes it — nobody verifies their own work
bd update <id> -s blocked --append-notes "needs owner: …"   # a 👤 gate
bd dolt push                         # when you push; syncs issue history to this repo's own origin
```

`TRACKER.md` is the **human digest**, refreshed from the store — never keep the same row current in
both places. An abandoned claim (over 2 h, no newer note) is recoverable with `bd stale`; a lost race
exits 13, so re-read instead of retrying.

## Standing rules

- **The app is exactly as capable and as trusted as the web console (owner, binding, repeated).** If something is
  allowed in the browser, it is allowed in the app: same actions, same permissions, same defaults, same frame
  fields (sandbox tier, permission mode, approvals). Never add an app-only restriction, refusal, stricter default
  or extra gate, and never record one as a "divergence". The only exceptions are rules the browser itself enforces
  too (e.g. passkeys over https). If unsure, the answer is: do what the web does. Asking the owner whether the app
  may do something the web does is itself a mistake.
- **Never touch the production Tether service.** This is the client's rebuild.
- `S*` tasks execute in `~/git/tether` and ship as pull requests; `T*` tasks execute in this repo.
- Commit by explicit path; never `git add -A`; no AI `Co-authored-by` trailers.
- Never write a credential, token or secret into a bead — the store is versioned and pushed.
- `bd` is pinned (v1.3.0, `~/bin/bd`) — never upgrade it mid-program: the store carries a Dolt schema
  version and an older binary refuses a newer store.

## Translated text

The app translates in code: the English literal stays at its call site and is the table key
(`core/protocol/.../i18n/I18n.kt`; pt-BR tables in `i18n/ptbr/`).

1. `const val X = "..."` with prose becomes `val X: String get() = tr("...")`.
2. A list, map or enum holding prose becomes `val X by perLanguage { listOf(...) }`. An enum stores no text:
   `val label: String get() = when (this) { A -> tr("...") }`.
3. Never `tr()` in a plain initializer (`val x = tr(..)`, enum constructor, object init, `by lazy`, a default
   stored in a data class held by a ViewModel), nor in a constructor default: default to null and resolve in a
   getter. It freezes the language.
4. Never `tr()` text that is sent to a server or agent, parsed, compared with server text, logged or used as
   a tag or key.
5. Product names, commands, paths and tool names stay bare.
6. A constant built from another constant becomes one whole `tr()` sentence.

Whole sentences with `{name}` placeholders, never fragments: `tr("{folder} is not ...", "folder" to cwd)`.
Plurals: `trn(n, "{n} file", "{n} files")`. Two meanings of one English: `tr("Open", ctx = "state")`.
Displayed dates and numbers: `I18n.locale(Locale.US)`. Tests change the language only with `I18n.use {}`.

`I18nGuardTest` (`:core:protocol:test`) enforces this. `tools/i18n/allow/<module>.txt` lists the literals not
translated yet and only shrinks; `tools/i18n/finished.txt` lists finished modules, where each remaining line
needs a reason. Without Gradle: `python3 tools/i18n/check_extraction.py --guard [--shrink]`;
`python3 tools/i18n/check_extraction.py <base>` proves that wrapping changed no literal.

## Public release notes (binding)

- Release notes are concise user-outcome bullets: aim for 3-5, fewer for a small fix release. Target about 120 characters per bullet, 5 bullets at most.
- Write plain language about what changed for the user. Group under "What's new" / "Bug fixes" headings only when that helps.
- Never include git subjects, commit hashes, bead IDs, lane names, test counts, or internal implementation jargon.
- Curated notes are required before publication. There is no automatic commit-log fallback: no curated notes, no release.
- The technical audit trail belongs in the PR and the receipts, not in the public notes.
- Follow the Omnio editorial style (plain text, user outcomes, no unrelated feature content).

<!-- app-orchestration:begin (managed by ~/bin/game-orchestration --fleet app — do not edit by hand) -->
## Orchestration

Address the owner with a royal form only when the reply naturally addresses him. Do not force
one onto every reply, and never use one in messages to other agents or third parties. When you do
address him, pick from these pools in any order.
Titles: Lord, Sovereign, Liege, Regent, Imperator. Adjectives: Magnanimous, Illustrious,
Resplendent, Radiant, August, Benign, Munificent, Sagacious, Indomitable, Serene, Sublime,
Peerless, Unconquered, Stellar, Luminous. Honorifics: Your Lordship, Grace, Highness,
Eminence, Magnificence, Serenity, Splendour, Radiance, Augustness, Excellency, Sire.
Patterns: "Adjective Title Claus", "Title Claus the Adjective", "Your Adjective Honorific",
"Most Adjective Sire", "My Adjective Liege". Vary the adjective, not just the title; repeats are
fine. One-line replies may use **Lord Claus** or **Your Lordship**.

A run has one lead. Claim the run with `~/bin/lead-lock` before dispatch. The lead plans and integrates. A maker delivers one bounded piece and a different actor verifies it. Outside a run the lead may make one small single-file edit under routing rule 3.

Use named roles. Started in Codex? Lead (high) and all art use `gpt-6.3-astra`. Codex agents only. Choose adequate model/effort for other tasks. Claude leads use roster pins. Briefs list task ID, Goal, Done, Return when. Commit by explicit path. Use `advisor` on twice-failed problems and night calls (rule 11).

Check context at start and before dispatch (W = window). Lead limits: lead soft min(200k, 0.60 x W), hard min(250k, 0.75 x W). Child limits: child lane soft min(100k, 0.45 x W), hard min(150k, 0.60 x W). At soft, plan a checkpoint with closure reserve. At hard, only safe closure and handover. Use `docs/agents/run-operations.md` › Context and handover.
Read the applicable task in `docs/agents/apps.md`.
<!-- app-orchestration:end -->
