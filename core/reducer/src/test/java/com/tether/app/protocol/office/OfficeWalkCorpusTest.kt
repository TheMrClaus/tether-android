package com.tether.app.protocol.office

import com.tether.app.protocol.office.WebVectors.a
import com.tether.app.protocol.office.WebVectors.decode
import com.tether.app.protocol.office.WebVectors.enc
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Test

/** Replays the web's own tests/office-walk.test.mjs calls (recorded by tools/office-record/record.sh) against OfficeWalk.kt. */
class OfficeWalkCorpusTest {
    /** The web's synthetic test layouts omit what the walk never reads (rule, door, props, pod ids ...): fill them so the strict model decodes. */
    private fun lenient(e: JsonElement?): JsonElement? = when (e) {
        is JsonObject -> JsonObject(
            e.mapValues { (k, v) -> if (k == "layout" && v is JsonObject) fillLayout(v) else lenient(v)!! },
        )
        is JsonArray -> JsonArray(e.map { lenient(it)!! })
        else -> e
    }

    private fun fillLayout(l: JsonObject): JsonObject {
        val zero = JsonArray(listOf(JsonPrimitive(0), JsonPrimitive(0)))
        val empty = JsonArray(emptyList())
        val m = LinkedHashMap(l)
        m.putIfAbsent("rule", JsonPrimitive(""))
        for (k in listOf("door", "entry")) m.putIfAbsent(k, zero)
        for (k in listOf("wallItems", "props", "deskRows", "breakSpots", "blocking", "pods")) m.putIfAbsent(k, empty)
        m["pods"] = JsonArray(m["pods"]!!.jsonArray.map { p -> JsonObject(mapOf("id" to JsonPrimitive(""), "subs" to empty) + p.jsonObject) })
        return JsonObject(m)
    }

    private fun layoutOf(e: JsonElement?) = decode(OfficeLayout.serializer(), lenient(buildJsonObject { put("layout", e!!) })!!.jsonObject["layout"])

    private fun tiles(l: List<Tile>?): JsonElement = if (l == null) JsonNull else enc(ListSerializer(Tile.serializer()), l)

    private fun roomAtJson(v: WebVectors.Vector): JsonElement {
        val roomJson = a(v, 0)!!.jsonObject
        val factsJson = a(v, 1)!!.jsonObject
        val room = decode(WalkRoom.serializer(), lenient(roomJson))
        val facts = decode(WalkFacts.serializer(), lenient(factsJson))
        val opts = decode(WalkOpts.serializer(), a(v, 3))
        val t = a(v, 2)!!.jsonPrimitive.double
        val out = roomAt(room, facts, t, opts)
        val before = factsJson["layoutChange"]?.jsonObject
        val sourceChars = (if (before != null && t < before["t"]!!.jsonPrimitive.double) before["before"]!!.jsonObject else roomJson)["characters"]!!.jsonArray
        // The layout is the PORT's: compared against the recorded web layout (v.res), never rebuilt from the input.
        // The web's synthetic layouts omit fields the strict model defaults, so the recorded one is filled the same way before the comparison.
        val wantLayout = (v.res as? JsonObject)?.get("layout")
        val gotLayout = enc(OfficeLayout.serializer(), out.layout)
        val layoutJson = if (wantLayout != null && gotLayout == enc(OfficeLayout.serializer(), layoutOf(wantLayout))) wantLayout else gotLayout
        val chars = out.characters.map { w ->
            val input = sourceChars[w.index].jsonObject
            val base = input.filterKeys { it !in setOf("path", "facing", "icon", "parent", "status", "readySince", "startedAt", "endedAt") }
            // Presence AND value come from the PORT's output (w.src), never from the input (ta-cxdd): a key the port adds where the web has none fails
            // (WebVectors.norm drops only nulls). `status` defaults to "" in the model, so it is emitted only when the port carries one.
            val carried = listOf(
                "parent" to (w.src.parent?.let { JsonPrimitive(it) } ?: JsonNull),
                "status" to (w.src.status.takeIf { it.isNotEmpty() }?.let { JsonPrimitive(it) } ?: JsonNull),
                "readySince" to (w.src.readySince?.let { JsonPrimitive(it) } ?: JsonNull),
                "startedAt" to (w.src.startedAt?.let { JsonPrimitive(it) } ?: JsonNull),
                "endedAt" to (w.src.endedAt?.let { JsonPrimitive(it) } ?: JsonNull),
            )
            JsonObject(
                base + mapOf("id" to JsonPrimitive(w.src.id), "role" to JsonPrimitive(w.src.role), "tile" to enc(Tile.serializer(), w.tile), "offset" to JsonArray(listOf(JsonPrimitive(w.offset.first), JsonPrimitive(w.offset.second))), "alpha" to JsonPrimitive(w.alpha), "pose" to JsonPrimitive(w.pose)) + carried +
                    listOfNotNull(w.facing?.let { "facing" to JsonPrimitive(it) }, w.icon?.let { "icon" to JsonPrimitive(it) }, w.path?.let { "path" to tiles(it) }),
            )
        }
        val papers = out.papers.map { buildJsonObject { put("x", it.x); put("y", it.y) } }
        return JsonObject(roomJson + mapOf("layout" to layoutJson, "characters" to JsonArray(chars), "papers" to JsonArray(papers)))
    }

    private fun run(v: WebVectors.Vector): JsonElement = when (v.fn) {
        "walk.walkGraph" -> {
            val g = walkGraph(layoutOf(a(v, 0)))
            buildJsonObject {
                put("floor", buildJsonObject { put("\$set", JsonArray(g.floor.map { JsonPrimitive(it) })) })
                put("flags", buildJsonObject { put("\$map", JsonArray(g.flags.map { (k, f) -> JsonArray(listOf(JsonPrimitive(k), JsonArray(f.map { JsonPrimitive(it) }))) })) })
            }
        }
        "walk.route" -> tiles(route(layoutOf(a(v, 0)), decode(Tile.serializer(), a(v, 1)), decode(Tile.serializer(), a(v, 2))))
        "walk.routeCost" -> enc(ListSerializer(Int.serializer()), routeCost(layoutOf(a(v, 0)), decode(ListSerializer(Tile.serializer()), a(v, 1))))
        "walk.exitDuration" -> JsonPrimitive(exitDuration(layoutOf(a(v, 0)), decode(Tile.serializer(), a(v, 1))))
        "walk.retainedEnd" -> WebVectors.num(
            retainedEnd(decode(WalkRoom.serializer(), lenient(a(v, 0))), decode(WalkFacts.serializer(), lenient(a(v, 1))), WebVectors.strings(a(v, 2)?.let { (it as? JsonObject)?.get("\$set") ?: it }).toSet()),
        )
        "walk.roomAt" -> roomAtJson(v)
        else -> error("no port for ${v.fn}")
    }

    @Test fun walkGraph() { WebVectors.replay("walk.walkGraph", ::run) }
    @Test fun routesAndCosts() { WebVectors.replay("walk.route", ::run) }
    @Test fun exitAndRetained() { WebVectors.replay("walk.exitDuration", ::run); WebVectors.replay("walk.retainedEnd", ::run) }
    @Test fun roomAtFrames() { WebVectors.replay("walk.roomAt", ::run) }
}
