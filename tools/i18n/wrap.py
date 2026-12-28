#!/usr/bin/env python3
"""Wraps the plain UI literals of Kotlin files in tr().

  wrap.py <file.kt>... [--dry-run]

Wraps a prose literal that is the value of Text(..), of a label/title/text/contentDescription/
placeholder/hint argument, of a return, `->` branch, expression body, local value, if/else or ?:.
"$x" and "${..}" become {name} placeholders, `const val X = "prose"` becomes a getter, the import
is added. Every other prose literal is printed as `left` with file:line and the reason.

It cannot know what is sent, parsed or compared: read the diff. Plurals and sentences built from
parts are left for a person (trn, one whole sentence per case). Then prove the result with
`check_extraction.py <base> --worktree` (0 differences).
"""
import os
import re
import sys

import check_extraction as ce

IMPORT = "import com.tether.app.protocol.i18n.tr"
KEY_NAMES = {"tag", "testTag", "key", "id", "route", "type", "kind", "code", "pattern", "regex", "name"}
COMPARING = {
    "equals", "contains", "startsWith", "endsWith", "removePrefix", "removeSuffix", "removeSurrounding",
    "split", "replace", "indexOf", "lastIndexOf", "substringAfter", "substringBefore", "Regex", "matches",
}
LOGGING = {"println", "print", "error", "require", "check", "requireNotNull", "checkNotNull", "TODO",
           "assert", "log", "warn"}
KEYED = {"testTag", "getString", "putString", "getStringExtra", "putExtra", "get", "getValue", "put",
         "getBoolean", "optString", "rememberSaveable"}
ONE_WORD = re.compile(r"(?<![A-Za-z])[A-Z][a-z]+(?![A-Za-z])")


def text_of(token):
    return "\0".join(p[1] for p in token.parts if p[0] == "t")


def enclosing(tokens):
    """For each token, the indexes of the brackets open around it, outermost first."""
    stack, out = [], []
    for i, t in enumerate(tokens):
        if t.kind == "p" and t.value in (")", "]", "}") and stack:
            stack.pop()
        out.append(tuple(stack))
        if t.kind == "p" and t.value in ("(", "[", "{"):
            stack.append(i)
    return out


def opening(tokens, close):
    depth = 0
    for k in range(close, -1, -1):
        if tokens[k].kind == "p" and tokens[k].value in (")", "]", "}"):
            depth += 1
        elif tokens[k].kind == "p" and tokens[k].value in ("(", "[", "{"):
            depth -= 1
            if depth == 0:
                return k
    return 0


def callee(tokens, bracket):
    """The name called with the `(` or trailing `{` at bracket, or None."""
    k = bracket - 1
    if ce.is_p(tokens, bracket, "{") and ce.is_p(tokens, k, ")"):
        k = opening(tokens, k) - 1
    if ce.is_p(tokens, k, ">"):
        while k > 0 and not ce.is_p(tokens, k, "<"):
            k -= 1
        k -= 1
    return tokens[k].value if ce.is_id(tokens, k) else None


def condition_of_when(tokens, last):
    k = last + 1
    while ce.is_p(tokens, k, ",") and k + 1 < len(tokens) and tokens[k + 1].kind in ("str", "id"):
        k += 2
    return ce.is_p(tokens, k, "->")


def context_refusal(tokens, around, first, last):
    """Why the literal chain [first, last] must stay bare, or None."""
    for bracket in around[first]:
        name = callee(tokens, bracket)
        k = bracket - 1
        while ce.is_id(tokens, k) or ce.is_p(tokens, k, ".") or ce.is_p(tokens, k, ":"):
            k -= 1
        if ce.is_p(tokens, bracket, "(") and ce.is_p(tokens, k, "@"):
            return "annotation argument"
        if ce.is_id(tokens, bracket - 2, "Log") or ce.is_id(tokens, bracket - 3, "Log"):
            return "log text"
        if name and (name in LOGGING or name.endswith(("Exception", "Error"))):
            return "log or exception text (%s)" % name
        if name in ("ofPattern", "SimpleDateFormat"):
            return "date pattern: by hand"
    if any(ce.is_id(tokens, k, "throw") for k in range(max(0, first - 4), first)):
        return "exception text"
    before, after = first - 1, last + 1
    if any(ce.is_p(tokens, k, op) for k in (before, after) for op in ("==", "!=")) \
            or ce.is_id(tokens, before, "in") or ce.is_id(tokens, after, "in"):
        return "comparison"
    if condition_of_when(tokens, last):
        return "`when` condition"
    if ce.is_id(tokens, after, "to"):
        return "key of a pair"
    if ce.is_p(tokens, after, "]") or ce.is_p(tokens, before, "["):
        return "index key"
    if ce.is_p(tokens, after, ".") or ce.is_p(tokens, after, "?."):
        return "a call on the literal (regex, format, ...): by eye"
    if around[first]:
        name = callee(tokens, around[first][-1])
        if name in COMPARING:
            return "compared or parsed (%s)" % name
        if name in KEYED:
            return "tag or key (%s)" % name
    if ce.is_p(tokens, before, "+") or ce.is_p(tokens, after, "+"):
        return "joined with code: write one whole sentence"
    return None


def position_refusal(tokens, around, first):
    """None when the literal stands where a UI value stands."""
    k = first - 1
    inner = around[first][-1] if around[first] else None
    call = callee(tokens, inner) if inner is not None and ce.is_p(tokens, inner, "(") else None
    if ce.is_p(tokens, k, "(") or ce.is_p(tokens, k, ","):
        if call == "Text" and k == inner:
            return None
        if ce.is_p(tokens, k, "(") and ce.is_id(tokens, k - 1, "if", "when"):
            return "operand of a condition"
        return "positional argument of %s(): by eye" % (call or "?")
    if ce.is_p(tokens, k, "="):
        named = ce.is_id(tokens, k - 1) and (ce.is_p(tokens, k - 2, "(") or ce.is_p(tokens, k - 2, ","))
        if ce.is_id(tokens, k - 1) and tokens[k - 1].value in KEY_NAMES:
            return "value of `%s`: tag or key" % tokens[k - 1].value
        if named and call is not None and tokens[k - 1].value not in ce.ARGUMENT_NAMES:
            return "argument `%s =` of %s(): by eye" % (tokens[k - 1].value, call)
        return None
    if ce.is_p(tokens, k, "->") or ce.is_p(tokens, k, "?:") or ce.is_p(tokens, k, "{"):
        return None
    if ce.is_id(tokens, k, "return", "else"):
        return None
    if ce.is_id(tokens, k) and ce.is_p(tokens, k - 1, "@") and ce.is_id(tokens, k - 2, "return"):
        return None
    if ce.is_p(tokens, k, ")") and ce.is_id(tokens, opening(tokens, k) - 1, "if"):
        return None
    return "not a recognised value position: by eye"


def placeholder_name(part_tokens):
    """The last name outside brackets: a.b.count -> count, label(x) -> label."""
    depth, name = 0, None
    for t in part_tokens:
        if t.kind == "p" and t.value in ("(", "[", "{"):
            depth += 1
        elif t.kind == "p" and t.value in (")", "]", "}"):
            depth -= 1
        elif depth == 0 and t.kind == "id" and re.match(r"[A-Za-z_]", t.value) and t.value not in ("this", "it"):
            name = t.value
    return name or "value"


def simple(part_tokens):
    depth, previous = 0, None
    for t in part_tokens:
        if t.kind == "p" and t.value in ("(", "[", "{"):
            depth += 1
        elif t.kind == "p" and t.value in (")", "]", "}"):
            depth -= 1
        elif depth == 0:
            if t.kind == "p" and t.value not in (".", "?.", "!"):
                return False
            if t.kind == "id" and previous == "id":
                return False
        previous = t.kind
    return True


def has_words_inside(token):
    """A string literal with a letter inside one of the ${} of token: a fragment of the sentence."""
    for kind, value in token.parts:
        if kind == "e":
            for t in value:
                if t.kind == "str" and (re.search(r"[A-Za-z]", text_of(t)) or has_words_inside(t)):
                    return True
    return False


def templated(src, chain):
    """The chain's source with {name} placeholders, and the `"name" to expr` arguments."""
    names, args = {}, []

    def name_for(part_tokens):
        expr = src[part_tokens[0].start:part_tokens[-1].end]
        if expr not in names:
            base = placeholder_name(part_tokens)
            name, n = base, 2
            while name == "ctx" or name in names.values():
                name, n = "%s%d" % (base, n), n + 1
            names[expr] = name
            args.append('"%s" to %s' % (name, expr if simple(part_tokens) else "(%s)" % expr))
        return names[expr]

    pieces, at = [], chain[0].start
    for token in chain:
        quote = '"""' if src.startswith('"""', token.start) else '"'
        body = "".join(p[1] if p[0] == "t" else "{%s}" % name_for(p[1]) for p in token.parts)
        pieces.append(src[at:token.start] + quote + body + quote)
        at = token.end
    return "".join(pieces), args


def wrapped(src, chain):
    template, args = templated(src, chain)
    return "tr(%s)" % ", ".join([template] + args)


def owner_of(tokens, around, i):
    """The object or class that holds tokens[i] (a companion answers to its class), or None."""
    for bracket in reversed(around[i]):
        for k in range(bracket - 1, -1, -1):
            if tokens[k].kind == "p" and tokens[k].value in ("{", "}"):
                break
            if ce.is_id(tokens, k, "object", "class") and ce.is_id(tokens, k + 1):
                return tokens[k + 1].value
    return None


def code_only(src):
    """src with the text of its one-line strings removed; the names after `$` stay."""
    return re.sub(r'"(?:\\.|[^"\\\n])*"', lambda m: " ".join(re.findall(r"\$\{?[\w.]+", m.group())), src)


def const_uses(name, owner, own, sources):
    """Where a constant is used in a place only a constant may stand. own is the declaring source."""
    for path, src in sources:
        if name not in src:
            continue
        # Elsewhere the name counts only with its owner, or an enum entry of the same name would hit.
        ref = r"(?<![\w.])" + re.escape(name) + r"\b"
        if owner:
            qualified = r"(?<![\w])" + re.escape(owner) + r"\." + re.escape(name) + r"\b"
            ref = "(?:%s|%s)" % (qualified, ref) if src == own else qualified
        for what, pattern in (
                ("an annotation", r"^[ \t]*@[\w:.]+\([^)\n]*?" + ref),
                ("another const val", r"\bconst\s+val\s+\w+[^=\n]*=[^\n]*?" + ref),
                ("a `when` condition", r"^[ \t]*(?:[\w.]+\.)??" + ref + r"[ \t]*(?:,[^\n]*)?->")):
            if re.search(pattern, code_only(src), re.M):
                return "used in %s (%s)" % (what, os.path.relpath(path, ce.ROOT) if path else "this file")
    return None


def const_declaration(tokens, i):
    """(index of `const`, name index) when tokens[i] is the value of a const val."""
    if not ce.is_p(tokens, i - 1, "="):
        return None
    name = i - 4 if ce.is_p(tokens, i - 3, ":") else i - 2
    if ce.is_id(tokens, name) and ce.is_id(tokens, name - 1, "val") and ce.is_id(tokens, name - 2, "const"):
        return name - 2, name
    return None


def process(src, sources):
    """(edits, left): edits are (start, end, new text), left are (line, reason, literal)."""
    tokens = ce.lex(src)
    around = enclosing(tokens)
    regions = ce.deferred_regions(tokens)
    edits, left, exempt = [], [], set()
    for i in range(len(tokens)):
        if ce.is_tr_call(tokens, i):
            exempt.update(range(i, ce.matching(tokens, i + 1) + 1))

    def leave(token, reason):
        if ce.TWO_WORDS.search(text_of(token)) or ONE_WORD.search(text_of(token)):
            left.append((token.line, reason, ce.allow_form(token.value)))

    def nested(token, reason):
        for kind, value in token.parts:
            if kind == "e":
                for t in value:
                    if t.kind == "str":
                        leave(t, reason)
                        nested(t, reason)

    i = 0
    while i < len(tokens):
        if tokens[i].kind != "str" or i in exempt:
            i += 1
            continue
        first = last = i
        while ce.is_p(tokens, last + 1, "+") and last + 2 < len(tokens) and tokens[last + 2].kind == "str":
            last += 2
        i = last + 1
        chain = [tokens[k] for k in range(first, last + 1, 2)]
        head = chain[0]
        prose = any(ce.is_prose(tokens, k) for k in range(first, last + 1, 2)) \
            or any(ce.TWO_WORDS.search(text_of(t)) for t in chain)
        const = const_declaration(tokens, first)
        deferred = any(a <= first <= b for a, b in regions)
        templates = any(p[0] == "e" for t in chain for p in t.parts)
        reason = context_refusal(tokens, around, first, last)
        if reason is None and const:
            if templates:
                reason = "constant built from another: write one whole sentence"
            else:
                reason = const_uses(tokens[const[1]].value, owner_of(tokens, around, const[1]), src, sources)
        elif reason is None:
            if not deferred:
                reason = "plain initializer or default: getter or perLanguage by hand"
            else:
                reason = position_refusal(tokens, around, first)
        if reason is None and any(has_words_inside(t) for t in chain):
            reason = "words inside ${}: plural (trn) or one sentence per case"
        if reason is None and any(re.search(r"\{[A-Za-z_]\w*\}", text_of(t)) for t in chain):
            reason = "already holds {name}: by eye"
        if reason is None and not prose:
            reason = "one word: by eye"
        if reason is not None:
            for t in chain:
                leave(t, reason)
                nested(t, "inside ${} of a literal left bare")
            continue
        if const:
            keyword, name = const
            edits.append((tokens[keyword].start, tokens[keyword + 1].start, ""))
            edits.append((tokens[name].end, head.start, ": String get() = "))
        edits.append((head.start, chain[-1].end, wrapped(src, chain)))
    return edits, left


def add_import(src):
    if re.search(r"^package com\.tether\.app\.protocol\.i18n\s*$", src, re.M) or re.search(
            "^" + re.escape(IMPORT) + r"\s*$", src, re.M):
        return src
    imports = list(re.finditer(r"^import [^\n]*\n", src, re.M))
    if imports:
        later = [m for m in imports if m.group(0).strip() > IMPORT]
        at = later[0].start() if later else imports[-1].end()
        return src[:at] + IMPORT + "\n" + src[at:]
    package = re.search(r"^package [^\n]*\n", src, re.M)
    at = package.end() if package else 0
    return src[:at] + "\n" + IMPORT + "\n" + src[at:]


def wrap(src, sources=()):
    """(new source, edits, left) for one file."""
    edits, left = process(src, sources or [("", src)])
    out = src
    for start, end, new in sorted(edits, reverse=True):
        out = out[:start] + new + out[end:]
    if edits:
        out = add_import(out)
    return out, edits, left


def repo_sources():
    for folder, dirs, files in os.walk(ce.ROOT):
        dirs[:] = [d for d in dirs if d not in ("build", ".git", ".gradle")]
        for name in files:
            if name.endswith(".kt"):
                path = os.path.join(folder, name)
                with open(path, encoding="utf-8") as f:
                    yield path, f.read()


def main(argv):
    dry = "--dry-run" in argv
    paths = [a for a in argv if a != "--dry-run"]
    if not paths or any(p.startswith("-") for p in paths):
        print(__doc__, file=sys.stderr)
        return 2
    sources = list(repo_sources())
    for path in paths:
        with open(path, encoding="utf-8", newline="") as f:
            src = f.read()
        out, edits, left = wrap(src, sources)
        for start, end, new in sorted(edits):
            if new.startswith("tr("):
                print("%s:%d wrap %s" % (path, src.count("\n", 0, start) + 1, ce.allow_form(new)))
        for line, reason, literal in sorted(left):
            print('%s:%d left [%s] "%s"' % (path, line, reason, literal))
        print("%s: %d wrapped, %d left%s" % (
            path, sum(e[2].startswith("tr(") for e in edits), len(left), " (dry run)" if dry else ""))
        if not dry and out != src:
            with open(path, "w", encoding="utf-8", newline="") as f:
                f.write(out)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
