#!/usr/bin/env python3
"""Translation extraction checker.

  check_extraction.py <base> [<head>]   wrapping text in tr() must not change any literal
  check_extraction.py <base> --worktree the same, against the working tree
  check_extraction.py --guard [--shrink] a quick local run of I18nGuardTest's rules (a) and (b)

The first form reads each changed main .kt file at <base> and <head> (default HEAD), joins
"a" + "b" chains, turns $x, ${..} and {name} into {} and requires the same multiset of
literals per module. Exit 1 prints the difference.

--guard mirrors core/protocol/src/test/.../i18n/I18nGuardTest.kt, which is authoritative.
--shrink only removes allow entries that no source literal uses; nothing ever adds one.
"""
import collections
import os
import re
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
MODULES = [
    "app",
    "core/data", "core/designsystem", "core/net", "core/protocol", "core/reducer",
    "feature/auth", "feature/chat", "feature/files", "feature/office", "feature/overview",
    "feature/scheduled", "feature/settings", "feature/setup", "feature/shell", "feature/sidebar",
]
I18N_DIR = "core/protocol/src/main/java/com/tether/app/protocol/i18n/"

OPERATORS = ("?.", "?:", "::", "->", "==", "!=", "&&", "||", "+=", "-=", "++", "--", "..")


class Token:
    __slots__ = ("kind", "value", "line", "newline", "parts", "start", "end")

    def __init__(self, kind, value, line, newline, parts=None):
        self.kind, self.value, self.line, self.newline, self.parts = kind, value, line, newline, parts
        self.start = self.end = 0  # source offsets, for wrap.py

    def __repr__(self):
        return "%s(%r)" % (self.kind, self.value)


class Lexer:
    """Kotlin, as far as literals need it: comments, chars, strings and their ${} code."""

    def __init__(self, src):
        self.src, self.pos, self.line = src, 0, 1

    def tokens(self, in_template=False):
        out, depth, newline = [], 0, False
        src, n = self.src, len(self.src)
        while self.pos < n:
            c = src[self.pos]
            if c == "\n":
                self.line += 1
                self.pos += 1
                newline = True
                continue
            if c.isspace():
                self.pos += 1
                continue
            if src.startswith("//", self.pos):
                end = src.find("\n", self.pos)
                self.pos = n if end < 0 else end
                continue
            if src.startswith("/*", self.pos):
                self._block_comment()
                continue
            begin, count = self.pos, len(out)
            if c == '"':
                out.append(self._string(newline))
            elif c == "'":
                start = self.pos
                self.pos += 1
                while self.pos < n and src[self.pos] != "'":
                    self.pos += 2 if src[self.pos] == "\\" else 1
                self.pos += 1
                out.append(Token("chr", src[start:self.pos], self.line, newline))
            elif c == "`":
                end = src.find("`", self.pos + 1)
                out.append(Token("id", src[self.pos + 1:end], self.line, newline))
                self.pos = end + 1
            elif c.isalnum() or c == "_":
                start = self.pos
                while self.pos < n and (src[self.pos].isalnum() or src[self.pos] == "_"):
                    self.pos += 1
                out.append(Token("id", src[start:self.pos], self.line, newline))
            else:
                two = src[self.pos:self.pos + 2]
                op = two if two in OPERATORS else c
                if in_template:
                    if op == "{":
                        depth += 1
                    elif op == "}":
                        if depth == 0:
                            self.pos += 1
                            return out
                        depth -= 1
                self.pos += len(op)
                out.append(Token("p", op, self.line, newline))
            if len(out) > count:
                out[-1].start, out[-1].end = begin, self.pos
            newline = False
        return out

    def _block_comment(self):
        depth, src = 0, self.src
        while self.pos < len(src):
            if src.startswith("/*", self.pos):
                depth += 1
                self.pos += 2
            elif src.startswith("*/", self.pos):
                depth -= 1
                self.pos += 2
                if depth == 0:
                    return
            else:
                if src[self.pos] == "\n":
                    self.line += 1
                self.pos += 1

    def _string(self, newline):
        src, line = self.src, self.line
        triple = src.startswith('"""', self.pos)
        self.pos += 3 if triple else 1
        start = self.pos
        parts, text = [], self.pos

        def flush(end):
            if end > text:
                parts.append(("t", src[text:end]))

        while self.pos < len(src):
            c = src[self.pos]
            if triple and src.startswith('"""', self.pos) and not src.startswith('""""', self.pos):
                break
            if not triple and c == '"':
                break
            if not triple and c == "\\":
                self.pos += 2
                continue
            if c == "$" and src.startswith("${", self.pos):
                flush(self.pos)
                self.pos += 2
                parts.append(("e", self.tokens(in_template=True)))
                text = self.pos
                continue
            if c == "$" and self.pos + 1 < len(src) and (src[self.pos + 1].isalpha() or src[self.pos + 1] == "_"):
                flush(self.pos)
                self.pos += 1
                first = self.pos
                while self.pos < len(src) and (src[self.pos].isalnum() or src[self.pos] == "_"):
                    self.pos += 1
                name = Token("id", src[first:self.pos], self.line, False)
                name.start, name.end = first, self.pos
                parts.append(("e", [name]))
                text = self.pos
                continue
            if c == "\n":
                self.line += 1
            self.pos += 1
        flush(self.pos)
        raw = src[start:self.pos]
        self.pos += 3 if triple else 1
        return Token("str", raw, line, newline, parts)


def lex(src):
    return Lexer(src).tokens()


def is_p(tokens, i, value):
    return 0 <= i < len(tokens) and tokens[i].kind == "p" and tokens[i].value == value


def is_id(tokens, i, *values):
    return 0 <= i < len(tokens) and tokens[i].kind == "id" and (not values or tokens[i].value in values)


def matching(tokens, i):
    """Index of the bracket closing the one at i, or the last index."""
    depth = 0
    for k in range(i, len(tokens)):
        t = tokens[k]
        if t.kind != "p":
            continue
        if t.value in ("(", "[", "{"):
            depth += 1
        elif t.value in (")", "]", "}"):
            depth -= 1
            if depth == 0:
                return k
    return len(tokens) - 1


def call_args(tokens, open_paren):
    close = matching(tokens, open_paren)
    args, depth, start = [], 0, open_paren + 1
    for k in range(open_paren + 1, close):
        t = tokens[k]
        if t.kind != "p":
            continue
        if t.value in ("(", "[", "{"):
            depth += 1
        elif t.value in (")", "]", "}"):
            depth -= 1
        elif t.value == "," and depth == 0:
            args.append((start, k))
            start = k + 1
    if start < close:
        args.append((start, close))
    return args


def is_tr_call(tokens, i):
    return is_id(tokens, i, "tr", "trn") and is_p(tokens, i + 1, "(") and not (
        is_id(tokens, i - 1, "fun") or is_p(tokens, i - 1, "."))


# The markers of ServerSentence.kt and the ctx their keys carry.
SERVER_MARKERS = {"serverSent": None, "serverStatus": "server-status"}


def is_server_sent(tokens, i):
    """serverSent("..") / serverStatus(".."): a table key kept as data, so it may sit in an initializer."""
    return is_id(tokens, i, *SERVER_MARKERS) and is_p(tokens, i + 1, "(") and not (
        is_id(tokens, i - 1, "fun") or is_p(tokens, i - 1, "."))


def tr_parts(tokens, i):
    """(templates, ctx, names) of the tr/trn call at i, each a list of index ranges or indexes."""
    positional, ctx, names = [], None, []
    for start, end in call_args(tokens, i + 1):
        if is_id(tokens, start) and is_p(tokens, start + 1, "="):
            if tokens[start].value == "ctx":
                ctx = (start + 2, end)
                continue
            start += 2
        if start + 1 < end and tokens[start].kind == "str" and is_id(tokens, start + 1, "to"):
            names.append(start)
        positional.append((start, end))
    wanted = positional[:1] if tokens[i].value == "tr" else positional[1:3]
    return wanted, ctx, names


def literal_chain(tokens, start, end):
    """True when [start, end) is "a" or "a" + "b" with no interpolation."""
    if (end - start) % 2 != 1:
        return False
    for k in range(start, end):
        if (k - start) % 2 == 0:
            t = tokens[k]
            if t.kind != "str" or any(p[0] == "e" for p in t.parts):
                return False
        elif not is_p(tokens, k, "+"):
            return False
    return True


# ---- guard -----------------------------------------------------------------

DECLARATION = {
    "fun", "val", "var", "class", "object", "interface", "private", "internal", "public",
    "protected", "override", "companion", "enum", "sealed", "typealias", "const", "suspend",
    "lateinit", "abstract", "tailrec",
}
SOFT_DECLARATION = {"data", "value", "open", "operator", "annotation", "infix", "inline", "final"}


def starts_declaration(tokens, k):
    if is_p(tokens, k, "@") or is_p(tokens, k, "}"):
        return True
    if is_id(tokens, k, "init"):
        return is_p(tokens, k + 1, "{")
    if is_id(tokens, k, *SOFT_DECLARATION):
        return is_id(tokens, k + 1)
    return is_id(tokens, k, *DECLARATION)


def body_after(tokens, j):
    """The body region starting at or after j (a block or an `=` expression), or None."""
    depth, k = 0, j
    while k < len(tokens):
        t = tokens[k]
        if depth == 0:
            if is_p(tokens, k, "{"):
                return (k, matching(tokens, k))
            if is_p(tokens, k, "="):
                return (k, expression_end(tokens, k))
            if (t.newline and k > j and starts_declaration(tokens, k)) or is_p(tokens, k, "}") or is_p(tokens, k, ")"):
                return None
        if t.kind == "p" and t.value in ("(", "<"):
            depth += 1
        elif t.kind == "p" and t.value in (")", ">"):
            depth -= 1
        k += 1
    return None


def expression_end(tokens, equals):
    depth, k = 0, equals + 1
    while k < len(tokens):
        t = tokens[k]
        if t.kind == "p" and t.value in ("(", "[", "{"):
            depth += 1
        elif t.kind == "p" and t.value in (")", "]", "}"):
            if depth == 0:
                break
            depth -= 1
        elif depth == 0 and t.newline and k > equals + 1 and starts_declaration(tokens, k):
            break
        k += 1
    return k - 1


def deferred_regions(tokens):
    """Token ranges that run when called, not when the object that holds them is built."""
    regions = []
    for i, t in enumerate(tokens):
        if t.kind != "id":
            continue
        if t.value == "fun" and not is_id(tokens, i + 1, "interface"):
            k, angle = i + 1, 0
            while k < len(tokens) and not (angle == 0 and is_p(tokens, k, "(")):
                if is_p(tokens, k, "<"):
                    angle += 1
                elif is_p(tokens, k, ">"):
                    angle -= 1
                k += 1
            if k >= len(tokens):
                continue
            close = matching(tokens, k)
            regions.append((k, close))
            body = body_after(tokens, close + 1)
            if body:
                regions.append(body)
        elif t.value in ("get", "set") and is_p(tokens, i + 1, "(") and not is_p(tokens, i - 1, "."):
            close = matching(tokens, i + 1)
            if is_p(tokens, close + 1, "{") or is_p(tokens, close + 1, "=") or is_p(tokens, close + 1, ":"):
                body = body_after(tokens, close + 1)
                if body:
                    regions.append(body)
        elif t.value == "perLanguage" and is_p(tokens, i + 1, "{"):
            regions.append((i + 1, matching(tokens, i + 1)))
    return regions


ARGUMENT_NAMES = ("label", "title", "contentDescription", "placeholder", "hint")
TWO_WORDS = re.compile(r"[A-Za-z][A-Za-z'\u2019]*[,.:;!?\u2026]? +[A-Za-z][A-Za-z'\u2019]*")


def allow_form(raw):
    return raw.replace("\r", "").replace("\n", "\\n").replace("\t", "\\t")


def is_prose(tokens, i):
    text = "\0".join(p[1] for p in tokens[i].parts if p[0] == "t")
    if TWO_WORDS.search(text):
        return True
    argument = (is_p(tokens, i - 1, "(") and is_id(tokens, i - 2, "Text")) or (
        is_p(tokens, i - 1, "=") and (
            is_id(tokens, i - 2, *ARGUMENT_NAMES)
            or (is_id(tokens, i - 2, "text") and is_p(tokens, i - 3, "(") and is_id(tokens, i - 4, "Text"))))
    first = tokens[i].parts[0] if tokens[i].parts else None
    return bool(argument and first and first[0] == "t" and len(first[1]) > 1
                and first[1][0].isupper() and first[1][1].islower())


def scan(tokens, deferred, found, problems):
    """Collects loose prose literals and rule (b) breaks. deferred is None at file level."""
    regions = deferred_regions(tokens) if deferred is None else None

    def is_deferred(i):
        return deferred if regions is None else any(a <= i <= b for a, b in regions)

    exempt = set()
    for i in range(len(tokens)):
        if is_server_sent(tokens, i):
            args = call_args(tokens, i + 1)
            if len(args) == 1 and literal_chain(tokens, *args[0]):
                exempt.update(range(*args[0]))
            else:
                problems.append((tokens[i].line, "%s( needs a literal template" % tokens[i].value))
        if not is_tr_call(tokens, i):
            continue
        templates, ctx, names = tr_parts(tokens, i)
        exempt.update(names)
        if ctx:
            exempt.update(range(*ctx))
        if len(templates) != (1 if tokens[i].value == "tr" else 2) or not all(
                literal_chain(tokens, a, b) for a, b in templates):
            problems.append((tokens[i].line, "%s( needs a literal template" % tokens[i].value))
        for a, b in templates:
            if literal_chain(tokens, a, b):
                exempt.update(range(a, b))
        if not is_deferred(i):
            problems.append((tokens[i].line, "%s( in a plain initializer freezes the language" % tokens[i].value))
    for i, t in enumerate(tokens):
        if t.kind != "str":
            continue
        if i not in exempt and is_prose(tokens, i):
            found.append((allow_form(t.value), t.line))
        for part in t.parts:
            if part[0] == "e":
                scan(part[1], is_deferred(i), found, problems)


def module_id(module):
    return module.replace("/", "-")


def main_sources(module):
    top = os.path.join(ROOT, module, "src", "main")
    for folder, _, files in os.walk(top):
        for name in files:
            if name.endswith(".kt"):
                path = os.path.join(folder, name)
                if not os.path.relpath(path, ROOT).replace(os.sep, "/").startswith(I18N_DIR):
                    yield path


def scan_module(module):
    found, problems = [], []
    for path in sorted(main_sources(module)):
        with open(path, encoding="utf-8") as f:
            tokens = lex(f.read())
        here, broken = [], []
        scan(tokens, None, here, broken)
        rel = os.path.relpath(path, ROOT)
        found += [(text, "%s:%d" % (rel, line)) for text, line in here]
        problems += ["%s:%d %s" % (rel, line, why) for line, why in broken]
    return found, problems


def allow_path(module):
    return os.path.join(ROOT, "tools", "i18n", "allow", module_id(module) + ".txt")


def allow_text(line):
    """The literal of one allow line ("literal"<TAB>reason), or None for comments and blanks."""
    if not line.startswith('"'):
        return None
    literal = line.rstrip("\n").split("\t", 1)[0]
    return literal[1:-1]


def guard(shrink):
    failed = False
    for module in MODULES:
        found, problems = scan_module(module)
        with open(allow_path(module), encoding="utf-8") as f:
            lines = f.readlines()
        left = collections.Counter(text for text, _ in found)
        kept, stale = [], []
        for line in lines:
            text = allow_text(line)
            if text is None:
                kept.append(line)
            elif left[text] > 0:
                left[text] -= 1
                kept.append(line)
            else:
                stale.append(text)
        for why in problems:
            print(why)
        for text, where in found:
            if left[text] > 0:
                left[text] -= 1
                print('%s untranslated: "%s"' % (where, text))
                failed = True
        if stale and shrink:
            with open(allow_path(module), "w", encoding="utf-8") as f:
                f.writelines(kept)
            print("%s: removed %d stale allow lines" % (module_id(module), len(stale)))
        elif stale:
            for text in stale:
                print('%s stale allow line: "%s"' % (module_id(module), text))
            failed = True
        failed = failed or bool(problems)
    return 1 if failed else 0


# ---- extraction ------------------------------------------------------------

def normalized(token):
    text = "".join(p[1] if p[0] == "t" else "{}" for p in token.parts)
    return re.sub(r"\{[A-Za-z_]\w*\}", "{}", text)


def literals(tokens, out):
    skipped = set()
    for i in range(len(tokens)):
        if is_tr_call(tokens, i):
            _, ctx, names = tr_parts(tokens, i)
            skipped.update(names)
            if ctx:
                skipped.update(range(*ctx))
    i = 0
    while i < len(tokens):
        t = tokens[i]
        if t.kind != "str":
            i += 1
            continue
        chain = [t]
        while is_p(tokens, i + 1, "+") and i + 2 < len(tokens) and tokens[i + 2].kind == "str":
            i += 2
            chain.append(tokens[i])
        if i not in skipped:
            out["".join(normalized(c) for c in chain)] += 1
        for c in chain:
            for part in c.parts:
                if part[0] == "e":
                    literals(part[1], out)
        i += 1


def git(*args):
    return subprocess.run(["git", "-C", ROOT] + list(args), check=True, capture_output=True).stdout.decode("utf-8")


def module_of(path):
    for module in MODULES:
        if path.startswith(module + "/src/main/") and path.endswith(".kt") and not path.startswith(I18N_DIR):
            return module
    return None


def extraction(base, head):
    """head None means the working tree."""
    refs = [base] if head is None else [base, head]
    paths = git("diff", "--name-only", "--no-renames", *refs).splitlines()
    if head is None:
        paths += git("ls-files", "--others", "--exclude-standard").splitlines()

    def at(ref, path):
        if ref is None:
            full = os.path.join(ROOT, path)
            if not os.path.exists(full):
                return ""
            with open(full, encoding="utf-8") as f:
                return f.read()
        if not git("ls-tree", "--name-only", ref, "--", path):
            return ""
        return git("show", "%s:%s" % (ref, path))

    sides = collections.defaultdict(lambda: (collections.Counter(), collections.Counter()))
    for path in sorted(set(paths)):
        module = module_of(path)
        if module is None:
            continue
        before, after = sides[module]
        literals(lex(at(base, path)), before)
        literals(lex(at(head, path)), after)
    differences = 0
    for module in sorted(sides):
        before, after = sides[module]
        for sign, extra in (("-", before - after), ("+", after - before)):
            for text in sorted(extra.elements()):
                print('%s %s "%s"' % (module_id(module), sign, allow_form(text)))
                differences += 1
    print("check_extraction: %d module(s) changed, %d difference(s)" % (len(sides), differences))
    return 1 if differences else 0


def main(argv):
    if argv[:1] == ["--guard"] and argv[1:] in ([], ["--shrink"]):
        return guard(bool(argv[1:]))
    if len(argv) == 1 and not argv[0].startswith("-"):
        return extraction(argv[0], "HEAD")
    if len(argv) == 2 and not argv[0].startswith("-"):
        return extraction(argv[0], None if argv[1] == "--worktree" else argv[1])
    print(__doc__, file=sys.stderr)
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
