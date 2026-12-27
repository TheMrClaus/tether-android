package com.tether.app.protocol.i18n

import com.tether.app.protocol.i18n.ptbr.PT_BR_TABLES
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.w3c.dom.Element

/**
 * The translation rules, over every module's main sources:
 * (a) no prose literal outside `tr` / `trn` beyond tools/i18n/allow/<module>.txt, which only shrinks;
 * (b) `tr` / `trn` take literal templates and never run in a plain initializer;
 * (c) every table key is used by a source; (d) no key has two translations;
 * (e) pt-BR is all there or not there at all.
 */
class I18nGuardTest {
    private val root = File(requireNotNull(System.getProperty("tether.repoRoot")) { "tether.repoRoot is not set" })

    private val modules = listOf(
        "app",
        "core/data", "core/designsystem", "core/net", "core/protocol", "core/reducer",
        "feature/auth", "feature/chat", "feature/files", "feature/office", "feature/overview",
        "feature/scheduled", "feature/settings", "feature/setup", "feature/shell", "feature/sidebar",
    )

    /** The i18n package holds the other languages, so it is not scanned. */
    private val i18nDir = "core/protocol/src/main/java/com/tether/app/protocol/i18n/"

    private val scans: Map<String, List<Pair<String, Scan>>> by lazy {
        modules.associateWith { module ->
            File(root, "$module/src/main").walk()
                .filter { it.isFile && it.extension == "kt" }
                .map { it.relativeTo(root).invariantSeparatorsPath to it }
                .filterNot { (path, _) -> path.startsWith(i18nDir) }
                .sortedBy { it.first }
                .map { (path, file) -> path to scanSource(file.readText()) }
                .toList()
        }
    }

    private val usedKeys: Set<UsedKey> by lazy { scans.values.flatten().flatMapTo(HashSet()) { it.second.keys } }

    private fun moduleId(module: String) = module.replace('/', '-')

    private fun listFile(name: String) = File(root, "tools/i18n/$name").readLines().filterNot { it.isBlank() || it.startsWith("#") }

    private fun report(problems: List<String>) {
        if (problems.isNotEmpty()) fail(problems.joinToString("\n", prefix = "\n"))
    }

    @Test
    fun everyModuleIsScanned() {
        val onDisk = listOf("core", "feature")
            .flatMap { group -> File(root, group).listFiles().orEmpty().map { "$group/${it.name}" } }
            .plus("app")
            .filter { File(root, "$it/src/main").isDirectory }
        assertEquals(onDisk.sorted(), modules.sorted())
        assertEquals(modules.sorted(), PT_BR_TABLES.map { it.first }.sorted())
    }

    @Test
    fun proseIsTranslatedOrAllowed() {
        val finished = listFile("finished.txt").map { it.trim() }.toSet()
        val problems = ArrayList<String>()
        (finished - modules.toSet()).forEach { problems.add("finished.txt: no module $it") }
        for (module in modules) {
            val name = "allow/${moduleId(module)}.txt"
            val allowed = HashMap<String, Int>()
            for (line in listFile(name)) {
                val literal = line.substringBefore('\t')
                if (literal.length < 2 || !literal.startsWith('"') || !literal.endsWith('"')) {
                    problems.add("$name: not a \"literal\" line: $line")
                    continue
                }
                if (module in finished && line.substringAfter('\t', "").isBlank()) {
                    problems.add("$name: $module is finished, so this exception needs a reason: $line")
                }
                allowed.merge(literal.substring(1, literal.length - 1), 1, Int::plus)
            }
            for ((path, scan) in scans.getValue(module)) {
                for ((literal, line) in scan.loose) {
                    val left = allowed[literal] ?: 0
                    if (left > 0) allowed[literal] = left - 1 else problems.add("$path:$line untranslated: \"$literal\"")
                }
            }
            allowed.filterValues { it > 0 }.keys.forEach { problems.add("$name: no source has this any more, remove it: \"$it\"") }
        }
        report(problems)
    }

    @Test
    fun templatesAreLiteralAndReadWhenShown() {
        report(
            scans.values.flatten().flatMap { (path, scan) -> scan.problems.map { (why, line) -> "$path:$line $why" } },
        )
    }

    private fun entries(): List<Triple<String, UsedKey, Any>> = PT_BR_TABLES.flatMap { (module, fill) ->
        val table = PtTable().apply(fill)
        table.texts.map { (key, value) -> Triple(module, UsedKey.Text(key.en, key.ctx), value) } +
            table.plurals.map { (key, value) -> Triple(module, UsedKey.Plural(key.one, key.other, key.ctx), value) }
    }

    @Test
    fun everyTableKeyIsUsed() {
        report(entries().filter { it.second !in usedKeys }.map { "${it.first}: unused entry ${it.second}" })
    }

    @Test
    fun noKeyHasTwoTranslations() {
        report(
            entries().groupBy { it.second }
                .filterValues { same -> same.map { it.third }.toSet().size > 1 }
                .map { (key, same) -> "$key differs between ${same.map { it.first }}" },
        )
    }

    @Test
    fun portugueseIsCompleteOrAbsent() {
        report(
            releaseProblems(
                listed = I18n.PT_BR in I18n.LISTED,
                sources = modules.map { File(root, "$it/src/main") },
                missingKeys = usedKeys - entries().map { it.second }.toSet(),
            ),
        )
    }

    private fun xmlStrings(dir: File): Set<String> = dir.listFiles().orEmpty().filter { it.extension == "xml" }.flatMap { file ->
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement.childNodes
        (0 until nodes.length).mapNotNull { nodes.item(it) as? Element }
            .filter { it.tagName in setOf("string", "plurals", "string-array") && it.getAttribute("translatable") != "false" }
            .map { it.getAttribute("name") }
    }.toSet()

    private fun releaseProblems(listed: Boolean, sources: List<File>, missingKeys: Set<UsedKey>): List<String> {
        val files = sources.flatMap { it.walk().toList() }
        val portuguese = files.filter { it.isDirectory && it.name.startsWith("values-b+pt") }
        val localeConfig = files.filter { it.isFile && it.extension == "xml" && "locale-config" in it.readText() }
        val declared = files.filter { it.name == "AndroidManifest.xml" && "android:localeConfig" in it.readText() }
        if (!listed) {
            return (portuguese + localeConfig + declared).map { "pt-BR is not listed, yet ${it.path} offers it" }
        }
        val problems = ArrayList<String>()
        if (localeConfig.isEmpty() || declared.isEmpty()) problems.add("pt-BR is listed without a declared localeConfig")
        missingKeys.forEach { problems.add("no pt-BR entry for $it") }
        for (main in sources) {
            val english = xmlStrings(File(main, "res/values"))
            (english - xmlStrings(File(main, "res/values-b+pt+BR"))).forEach { problems.add("${main.path}: no pt-BR value for $it") }
        }
        return problems
    }

    // The guard's own plants: each rule turns red on a fixture that breaks it.

    private fun loose(src: String) = scanSource(src).loose.map { it.first }

    private fun problems(src: String) = scanSource(src).problems.map { it.first }

    @Test
    fun plantedProseIsFound() {
        assertEquals(listOf("Planted words here"), loose("fun f() { Text(\"Planted words here\") }"))
        assertEquals(listOf("Save", "Name"), loose("fun f() { Text(\"Save\"); Field(label = \"Name\") }"))
        assertEquals(listOf("\$n more rows"), loose("val x = \"\$n more rows\""))
        assertEquals(listOf("That folder"), loose("fun f() = tr(\"{f} x\", \"f\" to c.ifEmpty { \"That folder\" })"))
        assertEquals(listOf("In a template"), loose("val x = \"\${y.or(\"In a template\")}\""))
    }

    @Test
    fun translatedAndBareTextPasses() {
        val src = """
            val BASE: String get() = tr("Base words", ctx = "a name")
            val ROWS by perLanguage { listOf(tr("Some rows")) }
            // "Not in a comment" /* "nor /* a nested */ here" */
            fun f(n: Int) = trn(n, "{n} row here", "{n} rows here") + "origin/main" + '"'
            fun g(label: String = tr("A default")): String {
                return tr("Joined " + "words")
            }
        """.trimIndent()
        assertEquals(emptyList<String>(), loose(src))
        assertEquals(emptyList<String>(), problems(src))
        assertTrue(UsedKey.Text("Joined words", null) in scanSource(src).keys)
        assertTrue(UsedKey.Text("Base words", "a name") in scanSource(src).keys)
    }

    @Test
    fun listedServerSentencesAreKeys() {
        val src = "val SENT = setOf(serverSent(\"Listed server words.\"))"
        assertEquals(emptyList<String>(), loose(src))
        assertEquals(emptyList<String>(), problems(src))
        assertTrue(UsedKey.Text("Listed server words.", null) in scanSource(src).keys)
        assertTrue(UsedKey.Text("Ready", "server-status") in scanSource("val W = serverStatus(\"Ready\")").keys)
        assertEquals(listOf("serverSent( needs a literal template"), problems("fun f(x: String) = serverSent(x)"))
    }

    @Test
    fun plantedFrozenOrComputedTemplatesAreFound() {
        val frozen = "tr( in a plain initializer freezes the language"
        assertEquals(listOf(frozen), problems("object O { val A = tr(\"x\") }"))
        assertEquals(listOf(frozen), problems("enum class E(val label: String) { A(tr(\"x\")) }"))
        assertEquals(listOf(frozen), problems("data class D(val label: String = tr(\"x\"))"))
        assertEquals(listOf(frozen), problems("class C { fun f() = 1\n private val a = MutableStateFlow(tr(\"x\")) }"))
        assertEquals(listOf(frozen), problems("class C { init { show(tr(\"x\")) } }"))
        assertEquals(listOf(frozen), problems("val rows by lazy { tr(\"x\") }"))
        val computed = "tr( needs a literal template"
        assertEquals(listOf(computed), problems("fun f(x: String) = tr(x)"))
        assertEquals(listOf(computed), problems("fun f(x: String) = tr(\"Hi \$x\")"))
    }
}
