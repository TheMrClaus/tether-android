package com.tether.app.protocol.i18n

import com.tether.app.protocol.i18n.ptbr.PT_BR_TABLES
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.properties.ReadOnlyProperty
import kotlin.reflect.KProperty

/*
 * In-code gettext. The English literal stays at its call site, wrapped in [tr] / [trn], and is the
 * table key; the other languages live in Kotlin tables (ptbr/). Pure Kotlin, so every module and
 * every plain JVM test can call it. Rules: the Android CLAUDE.md, "Translated text".
 *
 * Nothing here is Compose state: after [I18n.follow] the activity is recreated, which rebuilds the
 * composed text. Text already held elsewhere keeps the language it was made in.
 */

/** [en] in the current language; [en] itself when there is no entry. [ctx] separates equal English. */
fun tr(en: String, ctx: String? = null): String = I18n.text(en, ctx)

/** [tr] with `{name}` placeholders, replaced in one pass. A `{name}` with no argument stays as written. */
fun tr(en: String, vararg args: Pair<String, Any?>, ctx: String? = null): String = fill(I18n.text(en, ctx), args, null)

/** The plural form of [n]; `{n}` is [n] without digit grouping. English: [one] iff n == 1. */
fun trn(n: Int, one: String, other: String, ctx: String? = null): String = fill(I18n.plural(n, one, other, ctx), NO_ARGS, n)

/** [trn] with more placeholders. An argument named `n` replaces the default `{n}`. */
fun trn(n: Int, one: String, other: String, vararg args: Pair<String, Any?>, ctx: String? = null): String =
    fill(I18n.plural(n, one, other, ctx), args, n)

/**
 * For a list, map or enum lookup that holds prose: `val X by perLanguage { listOf(tr("..")) }`.
 * [make] runs once per language and each language keeps its instance.
 */
fun <T : Any> perLanguage(make: () -> T): ReadOnlyProperty<Any?, T> = PerLanguage(make)

object I18n {
    const val ENGLISH = "en"
    const val PT_BR = "pt-BR"

    /** The languages a user can get. Each needs complete tables, XML values and a locales_config line. */
    val LISTED: List<String> = listOf(ENGLISH, PT_BR)

    private val PT_LOCALE: Locale = Locale.forLanguageTag(PT_BR)
    private val english = Language(ENGLISH, null)
    private val portuguese = Language(PT_BR, lazy { Catalog(PT_BR_TABLES.map { (_, fill) -> PtTable().apply(fill) }) })

    @Volatile
    internal var language: Language = english
        private set

    /** The current language tag, [ENGLISH] or [PT_BR]. */
    val current: String get() = language.tag

    /**
     * Follows the device or per-app language list ([tags] as LocaleList.toLanguageTags() gives it).
     * Returns true when the language changed.
     */
    fun follow(tags: String): Boolean {
        val next = if (pick(tags, LISTED) == PT_BR) portuguese else english
        val changed = next !== language
        language = next
        return changed
    }

    /** The first tag that is English or Portuguese wins; anything else, or unlisted, is English. */
    fun pick(tags: String, listed: List<String>): String {
        val first = tags.split(',')
            .map { it.trim().substringBefore('-').substringBefore('_').lowercase(Locale.ROOT) }
            .firstOrNull { it == "en" || it == "pt" }
        return if (first == "pt" && PT_BR in listed) PT_BR else ENGLISH
    }

    /** The locale for displayed dates and numbers. English keeps the caller's [english] locale. */
    fun locale(english: Locale): Locale = if (language.catalog == null) english else PT_LOCALE

    /** lib/i18n/intl.ts `decimalText`: a fixed-point number's text, with a decimal comma in Portuguese. */
    fun decimalText(fixed: String): String = if (language.catalog == null) fixed else fixed.replace('.', ',')

    /**
     * Tests only: runs [block] in [tag], listed or not, then restores. [table] adds entries that win
     * over the shipped ones. The language is process-global, so tests change it no other way.
     */
    inline fun <R> use(tag: String, noinline table: (PtTable.() -> Unit)? = null, block: () -> R): R {
        val before = swap(tag, table)
        try {
            return block()
        } finally {
            restore(before)
        }
    }

    @PublishedApi
    internal fun swap(tag: String, table: (PtTable.() -> Unit)?): Any {
        require(tag == ENGLISH || tag == PT_BR) { "unknown language: $tag" }
        require(table == null || tag == PT_BR) { "only pt-BR has a table" }
        val before = language
        language = when {
            tag == ENGLISH -> english
            table == null -> portuguese
            else -> Language(
                PT_BR,
                lazy { Catalog(PT_BR_TABLES.map { (_, fill) -> PtTable().apply(fill) } + PtTable().apply(table)) },
            )
        }
        return before
    }

    @PublishedApi
    internal fun restore(before: Any) {
        language = before as Language
    }

    internal fun text(en: String, ctx: String?): String {
        val catalog = language.catalog ?: return en
        return catalog.value.text(en, ctx) ?: en
    }

    internal fun plural(n: Int, one: String, other: String, ctx: String?): String {
        val forms = language.catalog?.value?.plural(one, other, ctx)
            ?: return if (n == 1) one else other
        // CLDR pt-BR: 0 and 1 are "one", unless the entry words zero itself.
        return when {
            n == 0 && forms.zero != null -> forms.zero
            n in -1..1 -> forms.one
            else -> forms.other
        }
    }
}

/** One language. [catalog] is null for English, so English loads no table. */
internal class Language(val tag: String, val catalog: Lazy<Catalog>?)

/** The tables merged for lookup. A later entry wins; I18nGuardTest keeps shipped tables from differing. */
internal class Catalog(tables: List<PtTable>) {
    private val texts = HashMap<String?, HashMap<String, String>>()
    private val plurals = HashMap<PluralKey, PluralForms>()

    init {
        for (table in tables) {
            for ((key, value) in table.texts) texts.getOrPut(key.ctx) { HashMap() }[key.en] = value
            for ((key, value) in table.plurals) plurals[key] = value
        }
    }

    fun text(en: String, ctx: String?): String? = texts[ctx]?.get(en)

    fun plural(one: String, other: String, ctx: String?): PluralForms? = plurals[PluralKey(one, other, ctx)]
}

internal data class TextKey(val en: String, val ctx: String?)

internal data class PluralKey(val one: String, val other: String, val ctx: String?)

internal data class PluralForms(val zero: String?, val one: String, val other: String)

/** One module's entries, keyed by the English template exactly as its `tr` / `trn` call writes it. */
class PtTable {
    internal val texts = ArrayList<Pair<TextKey, String>>()
    internal val plurals = ArrayList<Pair<PluralKey, PluralForms>>()

    fun text(en: String, pt: String, ctx: String? = null) {
        texts.add(TextKey(en, ctx) to pt)
    }

    fun plural(one: String, other: String, ptOne: String, ptOther: String, ptZero: String? = null, ctx: String? = null) {
        plurals.add(PluralKey(one, other, ctx) to PluralForms(ptZero, ptOne, ptOther))
    }
}

private class PerLanguage<T : Any>(private val make: () -> T) : ReadOnlyProperty<Any?, T> {
    private val made = ConcurrentHashMap<Language, T>(2)

    override fun getValue(thisRef: Any?, property: KProperty<*>): T {
        while (true) {
            val language = I18n.language
            made[language]?.let { return it }
            val value = make()
            // A switch while [make] ran would file one language's text under the other.
            if (I18n.language === language) return made.putIfAbsent(language, value) ?: value
        }
    }
}

private val NO_ARGS = emptyArray<Pair<String, Any?>>()

/** One left-to-right pass: inserted values are never read again. */
private fun fill(template: String, args: Array<out Pair<String, Any?>>, n: Int?): String {
    var open = template.indexOf('{')
    if (open < 0) return template
    val out = StringBuilder(template.length + 16)
    var done = 0
    while (open >= 0) {
        val close = template.indexOf('}', open + 1)
        if (close < 0) break
        val name = template.substring(open + 1, close)
        val arg = args.firstOrNull { it.first == name }
        if (arg != null || (n != null && name == "n")) {
            out.append(template, done, open).append(if (arg != null) arg.second.toString() else n.toString())
            done = close + 1
            open = template.indexOf('{', done)
        } else {
            open = template.indexOf('{', open + 1)
        }
    }
    return out.append(template, done, template.length).toString()
}
