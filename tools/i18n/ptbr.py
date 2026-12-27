#!/usr/bin/env python3
"""Prepares the pt-BR tables (core/protocol/.../i18n/ptbr/). Standard library only.

  ptbr.py list [module]                every tr()/trn() key of a module's table, with its uses
  ptbr.py fill --web DIR [--pt area=FILE] [--conflicts OUT]
                                       take the web's Portuguese for keys that have none
  ptbr.py work <module> [--web DIR] [--pt area=FILE] [-o FILE]
                                       editable JSON for a translator: fill "pt", then apply
  ptbr.py apply <json>                 write that module's Kotlin table
  ptbr.py check [module]               exit 1 on any failure

A module is written feature/chat or feature-chat.

Which table owns a key used by several modules: the first of those modules in MODULE_ORDER
(core/protocol, core/reducer, core/net, core/data, core/designsystem, the features by name, app).
A key has exactly one entry; an entry in another table is a failure, and fill / apply move it.

--web is a web worktree (lib/i18n/en/*.ts, lib/i18n/locales/pt-BR/*.json). --pt replaces one
area's Portuguese file. In a work file, "pt": "" leaves the table as it is and "pt": null removes
the entry. The banned words are ptbr-banned.json, the machine list of the web glossary § 6.
"""
import argparse
import collections
import json
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import check_extraction as ce  # noqa: E402

MODULE_ORDER = sorted(ce.MODULES, key=lambda m: (
    ["core/protocol", "core/reducer", "core/net", "core/data", "core/designsystem", "feature", "app"]
    .index(m if not m.startswith("feature/") else "feature"), m))
TABLES = {  # module -> (file and function suffix)
    "app": "App", "core/protocol": "Protocol", "core/reducer": "Reducer", "core/net": "Net",
    "core/data": "Data", "core/designsystem": "Designsystem", "feature/auth": "Auth",
    "feature/chat": "Chat", "feature/files": "Files", "feature/office": "Office",
    "feature/overview": "Overview", "feature/scheduled": "Scheduled", "feature/settings": "Settings",
    "feature/setup": "Setup", "feature/shell": "Shell", "feature/sidebar": "Sidebar",
}
TABLE_DIR = ce.I18N_DIR + "ptbr/"
PER_FUNCTION = 400
HERE = os.path.dirname(os.path.abspath(__file__))
PLACEHOLDER = re.compile(r"\{([A-Za-z_]\w*)\}")
FORMAT_ARG = re.compile(r"%(?:\d+\$)?[-#+ 0,(]*\d*(?:\.\d+)?[sdifxXc](?![A-Za-z])")


class Key(collections.namedtuple("Key", "one other ctx")):
    """A text key has other None; its English is `one`."""

    @property
    def plural(self):
        return self.other is not None

    def order(self):
        return (self.plural, self.one, self.other or "", self.ctx or "")


# ---- reading Kotlin ----------------------------------------------------------

ESCAPES = {"t": "\t", "b": "\b", "n": "\n", "r": "\r"}


def unescape(raw):
    def one(m):
        e = m.group(1)
        return chr(int(e[1:], 16)) if len(e) > 1 else ESCAPES.get(e, e)

    return re.sub(r"\\(u[0-9a-fA-F]{4}|.)", one, raw, flags=re.S)


def literal(src, tokens, start, end):
    """The string the compiler sees for "a" or "a" + "b" in [start, end), else None."""
    if not ce.literal_chain(tokens, start, end):
        return None
    out = []
    for t in tokens[start:end:2]:
        raw = "".join(p[1] for p in t.parts)
        out.append(raw if src.startswith('"""', t.start) else unescape(raw))
    return "".join(out)


def nested(tokens):
    """The token list and every ${} list inside it."""
    yield tokens
    for t in tokens:
        if t.kind == "str":
            for part in t.parts:
                if part[0] == "e":
                    yield from nested(part[1])


def calls(src):
    """(Key or None, line) of every tr / trn / serverSent / serverStatus call."""
    for tokens in nested(ce.lex(src)):
        for i in range(len(tokens)):
            if ce.is_server_sent(tokens, i):
                args = ce.call_args(tokens, i + 1)
                text = literal(src, tokens, *args[0]) if len(args) == 1 else None
                yield (None if text is None else Key(text, None, ce.SERVER_MARKERS[tokens[i].value])), tokens[i].line
                continue
            if not ce.is_tr_call(tokens, i):
                continue
            templates, ctx, _ = ce.tr_parts(tokens, i)
            texts = [literal(src, tokens, a, b) for a, b in templates]
            context = None
            if ctx and [t.value for t in tokens[ctx[0]:ctx[1]]] != ["null"]:
                context = literal(src, tokens, *ctx)
                if context is None:
                    texts.append(None)
            wanted = 1 if tokens[i].value == "tr" else 2
            if len(templates) != wanted or None in texts:
                yield None, tokens[i].line
            else:
                yield Key(texts[0], texts[1] if wanted == 2 else None, context), tokens[i].line


def scan(root):
    """({key: [(module, path, line)]}, [calls with no literal key])."""
    uses, bad = collections.defaultdict(list), []
    for module in MODULE_ORDER:
        paths = []
        for folder, _, files in os.walk(os.path.join(root, module, "src", "main")):
            paths += [os.path.join(folder, f) for f in files if f.endswith(".kt")]
        for path in sorted(paths):
            rel = os.path.relpath(path, root).replace(os.sep, "/")
            if rel.startswith(ce.I18N_DIR):
                continue
            with open(path, encoding="utf-8") as f:
                for key, line in calls(f.read()):
                    if key is None:
                        bad.append("%s:%d" % (rel, line))
                    else:
                        uses[key].append((module, rel, line))
    return dict(uses), bad


def owned(uses, module):
    """The keys whose table is `module`'s: uses are collected in MODULE_ORDER."""
    return sorted((k for k, u in uses.items() if u[0][0] == module), key=Key.order)


# ---- tables ------------------------------------------------------------------

def table_path(root, module):
    return os.path.join(root, TABLE_DIR, "PtBr%s.kt" % TABLES[module])


def parse_table(src):
    """[(Key, value)]: value is a str, or {"zero", "one", "other"} for a plural."""
    tokens, out = ce.lex(src), []
    for i, t in enumerate(tokens):
        if not (ce.is_id(tokens, i, "text", "plural") and ce.is_p(tokens, i + 1, "(")) \
                or ce.is_id(tokens, i - 1, "fun") or ce.is_p(tokens, i - 1, "."):
            continue
        names = ["en", "pt", "ctx"] if t.value == "text" else ["one", "other", "ptOne", "ptOther", "ptZero", "ctx"]
        values = {}
        for position, (start, end) in enumerate(ce.call_args(tokens, i + 1)):
            name = None
            if ce.is_id(tokens, start) and ce.is_p(tokens, start + 1, "="):
                name, start = tokens[start].value, start + 2
            value = literal(src, tokens, start, end)
            if value is None and [x.value for x in tokens[start:end]] != ["null"]:
                raise ValueError("table line %d: not a literal" % t.line)
            values[name or names[position]] = value
        if t.value == "text":
            out.append((Key(values["en"], None, values.get("ctx")), values["pt"]))
        else:
            out.append((Key(values["one"], values["other"], values.get("ctx")),
                        {"zero": values.get("ptZero") or "", "one": values["ptOne"], "other": values["ptOther"]}))
    return out


def read_tables(root):
    """{module: {key: value}}."""
    out = {}
    for module in MODULE_ORDER:
        with open(table_path(root, module), encoding="utf-8") as f:
            out[module] = dict(parse_table(f.read()))
    return out


def quote(text):
    out = []
    for c in text:
        if c in '\\"$':
            out.append("\\" + c)
        elif c in "\n\t\r":
            out.append({"\n": "\\n", "\t": "\\t", "\r": "\\r"}[c])
        elif ord(c) < 32 or c in "\u2028\u2029\u00a0\u202f\ufeff":
            out.append("\\u%04x" % ord(c))
        else:
            out.append(c)
    return '"%s"' % "".join(out)


def entry(key, value):
    if not key.plural:
        args = [quote(key.one), quote(value)]
    else:
        args = [quote(key.one), quote(key.other), quote(value["one"]), quote(value["other"])]
        if value["zero"]:
            args.append("ptZero = " + quote(value["zero"]))
    if key.ctx is not None:
        args.append("ctx = " + quote(key.ctx))
    return "    %s(%s)\n" % ("plural" if key.plural else "text", ", ".join(args))


def render(module, entries):
    name = "ptBr" + TABLES[module]
    head = ("package com.tether.app.protocol.i18n.ptbr\n\nimport com.tether.app.protocol.i18n.PtTable\n\n"
            "/** pt-BR entries for %s. Keep each function at 400 entries or fewer (JVM method size). */\n" % module)
    lines = [entry(k, entries[k]) for k in sorted(entries, key=Key.order)]
    if len(lines) <= PER_FUNCTION:
        return head + "internal fun PtTable.%s() {\n%s}\n" % (name, "".join(lines))
    chunks = [lines[i:i + PER_FUNCTION] for i in range(0, len(lines), PER_FUNCTION)]
    out = head + "internal fun PtTable.%s() {\n%s}\n" % (
        name, "".join("    %s%d()\n" % (name, n + 1) for n in range(len(chunks))))
    return out + "".join("\nprivate fun PtTable.%s%d() {\n%s}\n" % (name, n + 1, "".join(c))
                         for n, c in enumerate(chunks))


def write_table(root, module, entries):
    path, text = table_path(root, module), render(module, entries)
    with open(path, encoding="utf-8") as f:
        if f.read() == text:
            return
    with open(path, "w", encoding="utf-8") as f:
        f.write(text)


def rehome(tables, uses):
    """Each used key into its owner's table; unused entries go."""
    out = {module: {} for module in MODULE_ORDER}
    for module in MODULE_ORDER:
        for key, value in tables[module].items():
            if key in uses:
                owner = uses[key][0][0]
                if module == owner or key not in out[owner]:
                    out[owner][key] = value
    return out


# ---- checks ------------------------------------------------------------------

def banned_words():
    with open(os.path.join(HERE, "ptbr-banned.json"), encoding="utf-8") as f:
        # Python's re has no \p{L}.
        return [(re.compile(r"(?<!\w)(?:%s)(?!\w)" % b["p"].replace("\\p{L}", r"[^\W\d_]"), re.I), b)
                for b in json.load(f)]


def edges(text):
    return (re.match(r"\s*", text).group(), re.search(r"\s*\Z", text).group())


def faults(key, value, bans):
    """What is wrong with one translation."""
    english = [key.one, key.other] if key.plural else [key.one]
    forms = value if key.plural else {"pt": value}
    out = []
    names = set().union(*(set(PLACEHOLDER.findall(e)) for e in english))
    for form, pt in forms.items():
        label = "%s: " % form if key.plural else ""
        if not pt or not pt.strip():
            # A blank English (a separator) may stay blank.
            if not (pt and not english[0].strip()):
                out.append(label + "no text")
                continue
        source = key.one if key.plural and form == "one" else english[-1]
        found = set(PLACEHOLDER.findall(pt))
        if key.plural:
            required = names - {"n"}
            if form == "other" and "n" in PLACEHOLDER.findall(key.other):
                required = required | {"n"}
            allowed = names | {"n"}
        else:
            required = allowed = names
        if required - found or found - allowed:
            out.append(label + "placeholders: missing %s, extra %s" % (
                sorted(required - found) or "-", sorted(found - allowed) or "-"))
        if sorted(FORMAT_ARG.findall(source)) != sorted(FORMAT_ARG.findall(pt)):
            out.append(label + "format arguments differ")
        if edges(source) != edges(pt):
            out.append(label + "edge spaces differ")
        # Backticked text, URL paths (/api/auth/session) and file names (a.json) are literal (§ 6).
        plain = PLACEHOLDER.sub(" ", re.sub(r"`[^`]*`|(?<![\w/])/[a-z][\w./-]*|(?<![\w-])[\w-]+\.json\b", " ", pt))
        for pattern, ban in bans:
            if pattern.search(plain):
                out.append(label + 'banned /%s/, use "%s"' % (ban["p"], ban["use"]))
    return out


def complete(key, value):
    return value is not None and (not key.plural or all(value.get(f) for f in ("zero", "one", "other")))


def show(key):
    text = json.dumps(key.one, ensure_ascii=False)
    if key.plural:
        text += " / " + json.dumps(key.other, ensure_ascii=False)
    return text + (" [ctx %s]" % key.ctx if key.ctx is not None else "")


def check(root, only=None, out=print):
    uses, bad = scan(root)
    tables, bans = read_tables(root), banned_words()
    failures, totals = 0, [0, 0, 0]
    for why in bad:
        out("FAIL %s: tr() without a literal key" % why)
        failures += 1
    for module in MODULE_ORDER:
        if only and module != only:
            continue
        table, keys = tables[module], owned(uses, module)
        problems, same, long, filled = [], [], [], 0
        for key in keys:
            value = table.get(key)
            if value is None:
                problems.append("missing %s" % show(key))
                continue
            wrong = faults(key, value, bans)
            problems += ["%s: %s" % (show(key), w) for w in wrong]
            filled += complete(key, value)
            for english, pt in ([(key.one, value["one"]), (key.other, value["other"])]
                                if key.plural else [(key.one, value)]):
                bare = PLACEHOLDER.sub("", english)
                if english == pt and re.search(r"[A-Za-z]{3}", bare):
                    same.append(english)
                size = len(PLACEHOLDER.sub("", pt))
                if 0 < len(bare) <= 24 and size > max(14, len(bare) * 1.6):
                    long.append("%d->%d %s" % (len(bare), size, json.dumps(pt, ensure_ascii=False)))
        for key in sorted(table, key=Key.order):
            if key not in uses:
                problems.append("not used any more %s" % show(key))
            elif uses[key][0][0] != module:
                problems.append("belongs in %s: %s" % (uses[key][0][0], show(key)))
        for p in problems:
            out("FAIL %s: %s" % (module, p))
        for label, items in (("same as English", same), ("long", long)):
            for item in items:
                out("note %s: %s: %s" % (module, label, item))
        out("%s: total %d, filled %d, open %d, %d failure(s), %d same as English, %d long" % (
            module, len(keys), filled, len(keys) - filled, len(problems), len(same), len(long)))
        failures += len(problems)
        totals = [a + b for a, b in zip(totals, (len(keys), filled, len(keys) - filled))]
    if not only:
        out("all: total %d, filled %d, open %d, %d failure(s)" % (*totals, failures))
    return 1 if failures else 0


# ---- the web catalogue -------------------------------------------------------

def icu_end(text, start):
    """Index of the brace closing the one at start."""
    depth = 0
    for i in range(start, len(text)):
        depth += {"{": 1, "}": -1}.get(text[i], 0)
        if depth == 0:
            return i
    return -1


def icu_branches(body):
    out, i = {}, 0
    head = re.compile(r"\s*(=\d+|\w+)\s*\{")
    while True:
        m = head.match(body, i)
        if not m:
            return out if not body[i:].strip() else None
        end = icu_end(body, m.end() - 1)
        if end < 0:
            return None
        out[m.group(1)] = body[m.end():end]
        i = end + 1


def icu_forms(message):
    """{None: text} or {"=0"?, "one", "other": text} with plain {name}s; None if not comparable."""
    if re.search(r"'[{}<#]|</?\w+>", message):
        return None
    message = message.replace("''", "'")
    message = re.sub(r"\{\s*(\w+)\s*,\s*(?:number|date|time)\b[^{}]*\}", r"{\1}", message)
    m = re.search(r"\{\s*(\w+)\s*,\s*plural\s*,", message)
    if not m:
        forms = {None: message}
    else:
        end = icu_end(message, m.start())
        branches = icu_branches(message[m.end():end]) if end > 0 else None
        if not branches or not {"one", "other"} <= set(branches) or set(branches) - {"=0", "one", "other"}:
            return None
        forms = {k: message[:m.start()] + v.replace("#", "{%s}" % m.group(1)) + message[end + 1:]
                 for k, v in branches.items()}
    if any(re.search(r"\{[^{}]*[,{]", v) for v in forms.values()):
        return None
    return forms


def blank(text):
    return PLACEHOLDER.sub("{}", text)


def load_web(web, overrides=()):
    """[(web key, English, Portuguese)] for every web key that has both."""
    replaced = dict(o.split("=", 1) for o in overrides)
    out, folder = [], os.path.join(web, "lib", "i18n")
    for name in sorted(os.listdir(os.path.join(folder, "en"))):
        if not name.endswith(".ts"):
            continue
        area = name[:-3]
        with open(replaced.get(area, os.path.join(folder, "locales", "pt-BR", area + ".json")), encoding="utf-8") as f:
            portuguese = json.load(f)
        with open(os.path.join(folder, "en", name), encoding="utf-8") as f:
            for m in re.finditer(r'^\s*"([^"]+)":\s*("(?:[^"\\]|\\.)*")\s*,?', f.read(), re.M):
                key, english = m.group(1), json.loads(m.group(2).replace("\\'", "'"))
                if portuguese.get(key, "").strip():
                    out.append((key, english, portuguese[key]))
    return out


def index_web(entries):
    """{blanked English (a str, or a (one, other) pair): [(web key, en forms, pt forms, raw en, raw pt)]}."""
    out = collections.defaultdict(list)
    for key, english, portuguese in entries:
        en, pt = icu_forms(english), icu_forms(portuguese)
        if en is None or pt is None:
            continue
        if None in en:
            index = blank(en[None])
        else:
            index = (blank(en["one"]), blank(en["other"]))
        out[index].append((key, en, pt, english, portuguese))
    return out


def rename(android, web):
    """{web name: android name} from two lists of English forms, or None when it would be a guess."""
    a = [PLACEHOLDER.findall(t) for t in android]
    w = [PLACEHOLDER.findall(t) for t in web]
    names_a, names_w = set().union(*a), set().union(*w)
    if a == w:
        return {n: n for n in names_a}
    if len(names_a) == 1 and len(names_w) == 1:
        return {names_w.pop(): names_a.pop()}
    return None


def candidates(key, web):
    """[(web key, raw en, raw pt, value or None)] for one Android key."""
    index = (blank(key.one), blank(key.other)) if key.plural else blank(key.one)
    out = []
    for web_key, en, pt, raw_en, raw_pt in web.get(index, []):
        if key.plural:
            names = rename([key.one, key.other], [en["one"], en["other"]])
        else:
            names = rename([key.one], [en[None]])
        value = None
        if names is not None:
            def move(text):
                unknown = set(PLACEHOLDER.findall(text)) - set(names)
                return None if unknown else PLACEHOLDER.sub(lambda m: "{%s}" % names[m.group(1)], text)

            if key.plural and {"one", "other"} <= set(pt):
                value = {"zero": move(pt["=0"]) if "=0" in pt else "",
                         "one": move(pt["one"]), "other": move(pt["other"])}
                if None in value.values():
                    value = None
            elif not key.plural and None in pt:
                value = move(pt[None])
        out.append((web_key, raw_en, raw_pt, value))
    return out


def shape(raw):
    """A web Portuguese with names erased, to tell two different texts from two namings."""
    return re.sub(r"\{\s*\w+\s*,\s*plural\s*,", "{,plural,", blank(raw))


def pick(key, found, bans):
    """(value, None) to fill, or (None, why it stays open)."""
    if not found:
        return None, "not on the web"
    if len({shape(f[2]) for f in found}) > 1:
        return None, "conflict"
    values = [f[3] for f in found if f[3] is not None]
    if not values:
        return None, "placeholders not mappable"
    if any(v != values[0] for v in values):
        return None, "conflict"
    if key.ctx is not None:
        return None, "has ctx"
    if not complete(key, values[0]):
        return None, "plural without =0 on the web"
    if faults(key, values[0], bans):
        return None, "web text fails check"
    return values[0], None


def fill(root, web, overrides=(), out=print):
    uses, _ = scan(root)
    tables, bans = rehome(read_tables(root), uses), banned_words()
    index = index_web(load_web(web, overrides))
    conflicts, why_open = [], collections.defaultdict(collections.Counter)
    for module in MODULE_ORDER:
        added = 0
        for key in owned(uses, module):
            if key in tables[module]:
                continue
            found = candidates(key, index)
            value, why = pick(key, found, bans)
            if why is None:
                tables[module][key] = value
                added += 1
            else:
                why_open[module][why] += 1
                if why != "not on the web":
                    conflicts.append({"module": module, "why": why, "en": show(key),
                                      "web": [{"key": f[0], "en": f[1], "pt": f[2]} for f in found]})
        write_table(root, module, tables[module])
        out("%s: total %d, filled %d (%d new), open %s" % (
            module, len(owned(uses, module)), len(tables[module]), added, dict(why_open[module]) or 0))
    return conflicts


# ---- work files --------------------------------------------------------------

def work(root, module, web=None, overrides=()):
    uses, _ = scan(root)
    table = rehome(read_tables(root), uses)[module]
    index = index_web(load_web(web, overrides)) if web else {}
    entries = []
    for key in owned(uses, module):
        e = {"one": key.one, "other": key.other} if key.plural else {"en": key.one}
        e["ctx"] = key.ctx
        e["uses"] = ["%s:%d" % (path, line) for _, path, line in uses[key]]
        found = candidates(key, index) if web else []
        if found:
            e["web"] = [{"key": f[0], "en": f[1], "pt": f[2]} for f in found]
        e["pt"] = table.get(key, {"zero": "", "one": "", "other": ""} if key.plural else "")
        entries.append(e)
    return {"module": module, "entries": entries}


def apply(root, data, out=print):
    uses, _ = scan(root)
    tables = rehome(read_tables(root), uses)
    module = module_name(data["module"])
    table = tables[module]
    for e in data["entries"]:
        key = Key(e["en"], None, e.get("ctx")) if "en" in e else Key(e["one"], e["other"], e.get("ctx"))
        if key not in uses or uses[key][0][0] != module:
            out("skipped, not a key of %s: %s" % (module, show(key)))
            continue
        pt = e.get("pt", "")
        if pt is None:
            table.pop(key, None)
        elif key.plural:
            value = {f: pt.get(f) or "" for f in ("zero", "one", "other")}
            if value["one"] and value["other"]:
                table[key] = value
            elif any(value.values()):
                out("skipped, a plural needs one and other: %s" % show(key))
        elif pt != "":
            table[key] = pt
    for name in MODULE_ORDER:  # rehome may have moved entries between tables
        write_table(root, name, tables[name])


def module_name(text):
    for module in MODULE_ORDER:
        if text in (module, ce.module_id(module)):
            return module
    raise SystemExit("no module " + text)


def main(argv, root=ce.ROOT):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = parser.add_subparsers(dest="command", required=True)
    for name in ("list", "check"):
        sub.add_parser(name).add_argument("module", nargs="?", type=module_name)
    p = sub.add_parser("fill")
    p.add_argument("--web", required=True)
    p.add_argument("--conflicts")
    w = sub.add_parser("work")
    w.add_argument("module", type=module_name)
    w.add_argument("--web")
    w.add_argument("-o", "--output")
    for s in (p, w):
        s.add_argument("--pt", action="append", default=[], metavar="area=FILE")
    sub.add_parser("apply").add_argument("json")
    args = parser.parse_args(argv)

    if args.command == "list":
        uses, bad = scan(root)
        for module in [args.module] if args.module else MODULE_ORDER:
            keys = owned(uses, module)
            print("== %s: %d key(s)" % (module, len(keys)))
            for key in keys:
                print(show(key))
                for _, path, line in uses[key]:
                    print("    %s:%d" % (path, line))
        for where in bad:
            print("no literal key: " + where)
        return 1 if bad else 0
    if args.command == "check":
        return check(root, args.module)
    if args.command == "fill":
        conflicts = fill(root, args.web, args.pt)
        if args.conflicts:
            with open(args.conflicts, "w", encoding="utf-8") as f:
                json.dump(conflicts, f, ensure_ascii=False, indent=2)
        return 0
    if args.command == "work":
        text = json.dumps(work(root, args.module, args.web, args.pt), ensure_ascii=False, indent=2) + "\n"
        if args.output:
            with open(args.output, "w", encoding="utf-8") as f:
                f.write(text)
        else:
            sys.stdout.write(text)
        return 0
    with open(args.json, encoding="utf-8") as f:
        data = json.load(f)
    apply(root, data)
    return check(root, module_name(data["module"]))


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
