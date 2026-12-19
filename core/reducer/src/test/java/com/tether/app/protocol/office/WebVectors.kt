package com.tether.app.protocol.office

import com.ibm.icu.text.Collator
import com.ibm.icu.text.RuleBasedCollator
import com.ibm.icu.util.ULocale
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonUnquotedLiteral
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import java.util.zip.GZIPInputStream

/**
 * The web's own office tests, recorded as (function, args, result) vectors by tools/office-record (every call a test in andpar-ref
 * tests/office-{model,room,workspaces,fit,engine}.test.mjs makes into the lib, inputs read from its fixture files). The Kotlin port replays each
 * vector and must give the web's result.
 */
object WebVectors {
    val json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true; classDiscriminator = "op"; allowSpecialFloatingPointValues = true }

    class Vector(val fn: String, val test: String, val args: List<JsonElement>, val res: JsonElement)

    val all: List<Vector> by lazy {
        val stream = WebVectors::class.java.getResourceAsStream("/office/web-vectors.jsonl.gz")!!
        GZIPInputStream(stream).bufferedReader().readLines().filter { it.isNotBlank() }.map {
            val o = Json.parseToJsonElement(it) as JsonObject
            Vector(
                (o["fn"] as JsonPrimitive).content, (o["test"] as JsonPrimitive).content,
                (o["args"] as JsonArray).map(::untag), untag(o["res"]!!).let { r -> o["res"]!! },
            )
        }
    }

    /** `{ $n: "Infinity" }` -> the number; other tags stay (the dispatch reads them). */
    fun untag(e: JsonElement): JsonElement = when {
        e is JsonObject && e.size == 1 && e.containsKey("\$n") -> JsonUnquotedLiteral((e["\$n"] as JsonPrimitive).content)
        e is JsonObject -> JsonObject(e.mapValues { untag(it.value) })
        e is JsonArray -> JsonArray(e.map(::untag))
        else -> e
    }

    fun isUndefined(e: JsonElement?) = e == null || (e is JsonObject && e.size == 1 && e.containsKey("\$u"))

    /** Normal form for comparison: nulls dropped from objects, numbers as doubles. */
    fun norm(e: JsonElement): JsonElement = when (e) {
        is JsonObject -> JsonObject(e.filterValues { it !is JsonNull }.mapValues { norm(it.value) })
        is JsonArray -> JsonArray(e.map { if (it is JsonNull) it else norm(it) })
        is JsonPrimitive -> if (e is JsonNull || e.isString) e else (e.doubleOrNull?.let { JsonPrimitive(it) } ?: e)
    }

    fun <T> decode(s: KSerializer<T>, e: JsonElement?): T = json.decodeFromJsonElement(s, e!!)
    fun <T> enc(s: KSerializer<T>, v: T): JsonElement = json.encodeToJsonElement(s, v)

    /** `new Intl.Collator("en", { sensitivity: "base", numeric: true })`. */
    val collator = OfficeCollator { a, b ->
        val c = Collator.getInstance(ULocale("en")) as RuleBasedCollator
        c.strength = Collator.PRIMARY
        c.numericCollation = true
        c.compare(a, b)
    }

    fun mapTagged(m: Map<String, String>): JsonElement = buildJsonObject {
        put("\$map", JsonArray(m.map { (k, v) -> JsonArray(listOf(JsonPrimitive(k), JsonPrimitive(v))) }))
    }

    fun strings(e: JsonElement?): List<String> = decode(ListSerializer(String.serializer()), e)

    fun taggedOrder(e: JsonElement?): List<String>? = if (isUndefined(e) || e is JsonNull) null else strings(e)
}
