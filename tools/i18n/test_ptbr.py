"""python3 tools/i18n/test_ptbr.py"""
import json
import os
import tempfile
import unittest

import ptbr
from ptbr import Key

CHAT = '''package a
val A: String get() = tr("Save")
val B by perLanguage { listOf(tr("Joined " + "words"), tr("Open", ctx = "state")) }
fun f(n: Int) = trn(n, "{n} file", "{n} files") + "${tr("Cost \\$5 {who}", "who" to w)}" + tr("Hello {name}", "name" to x)
'''
NET = 'fun g() = tr("Save") + tr("Two words") + tr("{a} of {b}", "a" to 1, "b" to 2)\n'
WEB_EN = {
    "common.save": "Save", "common.save2": "Two words", "common.two": "Two words",
    "common.files": "{count, plural, one {# file} other {# files}}",
    "common.hello": "Hello {user}", "common.of": "{x} of {y}", "common.open": "Open",
}
WEB_PT = {
    "common.save": "Salvar", "common.save2": "Duas palavras", "common.two": "Dois termos",
    "common.files": "{count, plural, =0 {Nenhum arquivo} one {# arquivo} other {# arquivos}}",
    "common.hello": "Olá, {user}", "common.of": "{x} de {y}", "common.open": "Aberto",
}


def write(root, path, text):
    path = os.path.join(root, path)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        f.write(text)


class PtBrTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = temp.name
        write(self.root, "feature/chat/src/main/java/Chat.kt", CHAT)
        write(self.root, "core/net/src/main/java/Net.kt", NET)
        for module in ptbr.MODULE_ORDER:
            write(self.root, os.path.relpath(ptbr.table_path(self.root, module), self.root),
                  ptbr.render(module, {}))
        self.web = os.path.join(self.root, "web")
        body = "".join("  %s: %s,\n" % (json.dumps(k), json.dumps(v)) for k, v in WEB_EN.items())
        write(self.web, "lib/i18n/en/common.ts", "export const common = {\n%s} as const;\n" % body)
        write(self.web, "lib/i18n/locales/pt-BR/common.json", json.dumps(WEB_PT))

    def table(self, module):
        return ptbr.read_tables(self.root)[module]

    def check(self, module=None):
        lines = []
        return ptbr.check(self.root, module, lines.append), "\n".join(lines)

    def test_keys_are_what_the_compiler_sees(self):
        uses, bad = ptbr.scan(self.root)
        self.assertEqual([], bad)
        self.assertIn(Key("Joined words", None, None), uses)
        self.assertIn(Key("Open", None, "state"), uses)
        self.assertIn(Key("Cost $5 {who}", None, None), uses)
        self.assertIn(Key("{n} file", "{n} files", None), uses)
        self.assertEqual(["core/net", "feature/chat"], [u[0] for u in uses[Key("Save", None, None)]])
        self.assertEqual(2, uses[Key("Save", None, None)][1][2])

    def test_computed_key_is_reported(self):
        write(self.root, "app/src/main/java/X.kt", "fun f(x: String) = tr(x)\n")
        self.assertEqual(["app/src/main/java/X.kt:1"], ptbr.scan(self.root)[1])

    def test_fill(self):
        conflicts = ptbr.fill(self.root, self.web, out=lambda _: None)
        net, chat = self.table("core/net"), self.table("feature/chat")
        self.assertEqual("Salvar", net[Key("Save", None, None)])
        self.assertNotIn(Key("Save", None, None), chat)
        self.assertEqual("Olá, {name}", chat[Key("Hello {name}", None, None)])
        self.assertEqual({"zero": "Nenhum arquivo", "one": "{n} arquivo", "other": "{n} arquivos"},
                         chat[Key("{n} file", "{n} files", None)])
        self.assertNotIn(Key("{a} of {b}", None, None), net)  # two names that differ: a guess
        self.assertNotIn(Key("Open", None, "state"), chat)
        why = {c["en"]: (c["why"], len(c["web"])) for c in conflicts}
        self.assertEqual(("conflict", 2), why['"Two words"'])
        self.assertEqual("placeholders not mappable", why['"{a} of {b}"'][0])
        self.assertEqual("has ctx", why['"Open" [ctx state]'][0])

    def test_table_round_trip_and_split(self):
        entries = {Key('a "$x" \\ \n\t{n}', None, "c"): "pé $ \" \\ \u00a0…",
                   Key("{n} a", "{n} as", None): {"zero": "", "one": "u", "other": "v"}}
        for i in range(801):
            entries[Key("k%04d" % i, None, None)] = "v"
        text = ptbr.render("app", entries)
        self.assertEqual(entries, dict(ptbr.parse_table(text)))
        self.assertIn("private fun PtTable.ptBrApp3()", text)
        self.assertNotIn("ptBrApp4", text)
        self.assertEqual(text, ptbr.render("app", dict(reversed(list(entries.items())))))
        self.assertIn('\\$x', text)

    def test_work_and_apply_then_check(self):
        data = ptbr.work(self.root, "feature/chat", self.web)
        for e in data["entries"]:
            if "one" in e:
                e["pt"] = {"zero": "Nenhum arquivo", "one": "{n} arquivo", "other": "{n} arquivos"}
            else:
                e["pt"] = {"Joined words": "Palavras juntas", "Open": "Aberto",
                           "Cost $5 {who}": "Custo $5 {who}", "Hello {name}": "Olá, {name}"}[e["en"]]
        ptbr.apply(self.root, data)
        code, text = self.check("feature/chat")
        self.assertEqual(0, code, text)
        self.assertIn("feature/chat: total 5, filled 5, open 0", text)

    def test_check_failures(self):
        write(self.root, os.path.relpath(ptbr.table_path(self.root, "core/net"), self.root), ptbr.render("core/net", {
            Key("Save", None, None): " Guardar",
            Key("{a} of {b}", None, None): "{a} de {c}",
            Key("Gone", None, None): "Foi",
        }))
        code, text = self.check("core/net")
        self.assertEqual(1, code)
        for wanted in ("edge spaces", "banned", "placeholders", "not used any more", "missing \"Two words\""):
            self.assertIn(wanted, text)

    def test_plural_needs_zero(self):
        key = Key("{n} file", "{n} files", None)
        write(self.root, os.path.relpath(ptbr.table_path(self.root, "feature/chat"), self.root),
              ptbr.render("feature/chat", {key: {"zero": "", "one": "{n} arquivo", "other": "arquivos"}}))
        _, text = self.check("feature/chat")
        self.assertIn("zero: no text", text)
        self.assertIn("other: placeholders: missing ['n']", text)


if __name__ == "__main__":
    unittest.main()
