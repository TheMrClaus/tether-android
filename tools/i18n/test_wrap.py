"""python3 tools/i18n/test_wrap.py"""
import collections
import unittest

import check_extraction as ce
import wrap

HEAD = "package a\n\nimport a.b\n\n"


def run(body):
    out, _, left = wrap.wrap(HEAD + body)
    return out, {literal: reason for _, reason, literal in left}


def literals(src):
    found = collections.Counter()
    ce.literals(ce.lex(src), found)
    return found


class WrapTest(unittest.TestCase):
    def check(self, body, expected, left=()):
        out, reasons = run(body)
        self.assertEqual(out.replace("import com.tether.app.protocol.i18n.tr\n", ""), HEAD + expected)
        self.assertEqual(literals(HEAD + body), literals(out))
        for literal, word in left:
            self.assertIn(word, reasons[literal])

    def test_templates(self):
        self.check(
            'fun f() = "$name is in ${dir.path} now, ${size(a, 1)} of ${n ?: 0} and $name"\n',
            'fun f() = tr("{name} is in {path} now, {size} of {n} and {name}", '
            '"name" to name, "path" to dir.path, "size" to size(a, 1), "n" to (n ?: 0))\n')

    def test_escaped_dollar_stays(self):
        self.check('fun f() = "Costs \\$5 per run"\n', 'fun f() = tr("Costs \\$5 per run")\n')

    def test_joined(self):
        self.check('fun f(): String {\n    return "One two " +\n        "three $x"\n}\n',
                   'fun f(): String {\n    return tr("One two " +\n        "three {x}", "x" to x)\n}\n')

    def test_when_branches_and_conditions(self):
        self.check(
            'fun f(s: String) = when (s) {\n    "two words" -> "Shown to people"\n    else -> "Not sent"\n}\n',
            'fun f(s: String) = when (s) {\n    "two words" -> tr("Shown to people")\n'
            '    else -> tr("Not sent")\n}\n',
            [("two words", "when")])

    def test_ui_arguments(self):
        self.check('fun f() { Text("Save"); Row(label = "Base", key = "Some key") }\n',
                   'fun f() { Text(tr("Save")); Row(label = tr("Base"), key = "Some key") }\n',
                   [("Some key", "key")])

    def test_bare_places(self):
        body = ('@Deprecated("Do not use")\nfun f(x: String) {\n    if (x == "No sessions") return\n'
                '    Log.d("T", "went very wrong")\n    error("bad input here")\n    x.startsWith("Clears in ")\n'
                '    Modifier.testTag("the tag")\n    Regex("two words")\n}\nval y = "Plain initial value"\n'
                'fun g(n: Int) = "$n file${if (n == 1) "" else "s"} left over"\n')
        self.check(body, body, [("Do not use", "annotation"), ("No sessions", "comparison"),
                                ("went very wrong", "log"), ("bad input here", "log"),
                                ("Clears in ", "compared"), ("the tag", "tag"), ("two words", "compared"),
                                ("Plain initial value", "initializer")])

    def test_const(self):
        self.check('const val Model = "Model picker"\n', 'val Model: String get() = tr("Model picker")\n')
        self.check('private const val A = "Two words"\n',
                   'private val A: String get() = tr("Two words")\n')
        body = 'const val B = "Two words"\n@Named(B)\nfun f() = 1\n'
        self.check(body, body, [("Two words", "annotation")])
        body = 'object O {\n    const val B = "Two words"\n}\nfun f(x: Any) = when (x) {\n    O.B -> 1\n}\n'
        self.check(body, body, [("Two words", "when")])
        self.check('object O {\n    const val B = "Two words"\n}\nfun f(x: E) = when (x) {\n    E.B -> 1\n}\n',
                   'object O {\n    val B: String get() = tr("Two words")\n}\nfun f(x: E) = when (x) {\n    E.B -> 1\n}\n')

    def test_import_and_second_run(self):
        out, _ = run('fun f() = "Two words"\n')
        self.assertIn("import a.b\nimport com.tether.app.protocol.i18n.tr\n", out)
        self.assertEqual(wrap.wrap(out)[0], out)


if __name__ == "__main__":
    unittest.main()
