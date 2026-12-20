package com.tether.app.protocol.office

import com.tether.app.protocol.office.WebVectors.a
import com.tether.app.protocol.office.WebVectors.decode
import com.tether.app.protocol.office.WebVectors.enc
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Replays the web's own calls to officeWalkState, officeWalkHits and officeEngineRoom (office-view.ts:866, :1019, :304; recorded by tools/office-record,
 * web-vectors-view.jsonl.gz). The inputs (previous state, cards, rooms, walked room) are decoded from the recorded arguments; every compared value and
 * every key is written from the PORT's output (the port's WalkRoom carries the full placed characters), never copied from the input record.
 */
class OfficeWalkStateCorpusTest {
    private fun lenientChar(e: JsonElement): JsonObject {
        val m = LinkedHashMap(e.jsonObject)
        for (k in listOf("id", "role", "harness", "title", "status", "pose")) m.putIfAbsent(k, JsonPrimitive(""))
        return JsonObject(m)
    }

    private fun str(e: JsonElement?) = e?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
    private fun dbl(e: JsonElement?) = e?.takeIf { it !is JsonNull }?.jsonPrimitive?.double
    private fun pairs(e: JsonElement?): List<Pair<String, JsonElement>> = e!!.jsonObject["\$map"]!!.jsonArray.map { it.jsonArray[0].jsonPrimitive.content to it.jsonArray[1] }

    private fun placed(e: JsonElement): OfficePlacedCharacter {
        val o = e.jsonObject
        return OfficePlacedCharacter(
            decode(OfficeCharacter.serializer(), lenientChar(e)),
            o["tile"]?.takeIf { it !is JsonNull }?.let { decode(Tile.serializer(), it) },
            str(o["pod"]),
        )
    }

    /** A built room: the head (label, state, counts ...), its placed characters and its layout. */
    private fun builtOf(e: JsonElement?): OfficeBuiltRoom {
        val o = e!!.jsonObject
        val chars = o["characters"]!!.jsonArray.map(::placed)
        val head = decode(OfficeRoom.serializer(), JsonObject(o + ("characters" to JsonArray(chars.map { enc(OfficeCharacter.serializer(), it.c) }))))
        return OfficeBuiltRoom(head, chars, decode(OfficeLayout.serializer(), o["layout"]))
    }

    private fun walkRoomOf(e: JsonElement?): WalkRoom {
        val b = builtOf(e)
        return WalkRoom(b.characters.map { it.toWalk() }, b.layout, b.room)
    }

    private fun changeOf(e: JsonElement) = e.jsonObject.let { WalkLayoutChange(dbl(it["t"])!!, walkRoomOf(it["before"])) }

    private fun cardOf(e: JsonElement): OfficeCard {
        val m = LinkedHashMap(e.jsonObject)
        for (k in listOf("title", "provider", "status")) m.putIfAbsent(k, JsonPrimitive(""))
        return decode(OfficeCard.serializer(), JsonObject(m))
    }

    private fun stateOf(e: JsonElement): OfficeWalkState = e.jsonObject.let { o ->
        OfficeWalkState(
            pairs(o["cards"]).associate { it.first to it.second.jsonPrimitive.content },
            pairs(o["ages"]).associate { (k, v) -> k to v.jsonObject.let { CardAge(dbl(it["lastActivityAt"]), dbl(it["startedAt"]), it["running"]!!.jsonPrimitive.boolean) } },
            pairs(o["rooms"]).associate { (k, v) -> k to walkRoomOf(v) },
            pairs(o["leftReady"]).associate { (k, v) -> k to LeftReady(dbl(v.jsonObject["t"])!!, dbl(v.jsonObject["readySince"])!!) },
            pairs(o["layoutChange"]).associate { (k, v) -> k to changeOf(v) },
            pairs(o["retained"]).associate { (k, v) -> k to RetainedLead(str(v.jsonObject["key"])!!, dbl(v.jsonObject["t"])!!) },
            pairs(o["dim"]).associate { (k, v) -> k to DimMark(v.jsonObject["on"]!!.jsonPrimitive.boolean, dbl(v.jsonObject["since"])) },
        )
    }

    // ---- the port's output as JSON: presence and value from the port's own objects ----

    private fun putNN(b: kotlinx.serialization.json.JsonObjectBuilder, k: String, v: Any?) {
        when (v) { null -> {}; is String -> b.put(k, v); is Double -> b.put(k, v); is Int -> b.put(k, v) }
    }

    private fun charJson(w: WalkCharacter): JsonElement = buildJsonObject {
        put("id", w.id); put("role", w.role)
        putNN(this, "parent", w.parent); putNN(this, "harness", w.harness); putNN(this, "account", w.account); putNN(this, "title", w.title)
        put("status", w.status); put("pose", w.pose)
        putNN(this, "icon", w.icon); putNN(this, "attention", w.attention); putNN(this, "excerpt", w.excerpt); putNN(this, "source", w.source)
        putNN(this, "readySince", w.readySince); putNN(this, "startedAt", w.startedAt); putNN(this, "endedAt", w.endedAt)
        putNN(this, "turnStartedAt", w.turnStartedAt); putNN(this, "extraRunning", w.extraRunning)
        w.tile?.let { put("tile", enc(Tile.serializer(), it)) }
        putNN(this, "pod", w.pod); putNN(this, "facing", w.facing)
        w.path?.let { put("path", enc(ListSerializer(Tile.serializer()), it)) }
    }

    private fun roomJson(r: WalkRoom): JsonElement {
        val head = enc(OfficeRoom.serializer(), r.head!!).jsonObject.filterKeys { it != "characters" }
        return JsonObject(head + mapOf("characters" to JsonArray(r.characters.map(::charJson)), "layout" to enc(OfficeLayout.serializer(), r.layout)))
    }

    private fun changeJson(c: WalkLayoutChange) = buildJsonObject { put("t", c.t); put("before", roomJson(c.before)) }

    private fun factsJson(f: WalkFacts) = buildJsonObject {
        f.leadEnded?.let { m -> put("leadEnded", JsonObject(m.mapValues { JsonPrimitive(it.value) })) }
        f.leftReady?.let { m -> put("leftReady", JsonObject(m.mapValues { JsonPrimitive(it.value) })) }
        f.layoutChange?.let { put("layoutChange", changeJson(it)) }
    }

    private fun mapJson(m: Map<String, JsonElement>) = buildJsonObject { put("\$map", JsonArray(m.map { (k, v) -> JsonArray(listOf(JsonPrimitive(k), v)) })) }

    private fun stateJson(s: OfficeWalkState) = buildJsonObject {
        put("cards", mapJson(s.cards.mapValues { JsonPrimitive(it.value) }))
        put("ages", mapJson(s.ages.mapValues { (_, v) -> buildJsonObject { putNN(this, "lastActivityAt", v.lastActivityAt); putNN(this, "startedAt", v.startedAt); put("running", v.running) } }))
        put("rooms", mapJson(s.rooms.mapValues { roomJson(it.value) }))
        put("leftReady", mapJson(s.leftReady.mapValues { (_, v) -> buildJsonObject { put("t", v.t); put("readySince", v.readySince) } }))
        put("layoutChange", mapJson(s.layoutChange.mapValues { changeJson(it.value) }))
        put("retained", mapJson(s.retained.mapValues { (_, v) -> buildJsonObject { put("key", v.key); put("t", v.t) } }))
        put("dim", mapJson(s.dim.mapValues { (_, v) -> buildJsonObject { put("on", v.on); putNN(this, "since", v.since) } }))
    }

    private fun walkState(v: WebVectors.Vector): JsonElement {
        val prev = a(v, 0)?.takeIf { it !is JsonNull }?.let(::stateOf)
        val cards = a(v, 1)!!.jsonArray.map(::cardOf)
        val rooms = a(v, 2)!!.jsonArray.map { r -> WalkStateRoom(str(r.jsonObject["key"])!!, builtOf(r.jsonObject["built"]), str(r.jsonObject["state"])) }
        val fl = a(v, 4)?.jsonObject
        val flags = OfficeWalkFlags(fl?.get("incomplete")?.jsonPrimitive?.boolean == true, fl?.get("still")?.jsonPrimitive?.boolean == true)
        val out = officeWalkState(prev, cards, rooms, dbl(a(v, 3))!!, flags)
        return buildJsonObject {
            put("entries", JsonArray(out.entries.map { e -> buildJsonObject { put("key", e.key); put("room", roomJson(e.room)); put("facts", factsJson(e.facts)); putNN(this, "dimSince", e.dimSince) } }))
            put("state", stateJson(out.state))
            putNN(this, "nextDropAt", out.nextDropAt)
        }
    }

    private fun entryOf(e: JsonElement?) = e!!.jsonObject.let { o ->
        OfficeWalkEntry(str(o["key"]) ?: "", walkRoomOf(o["room"]), decode(WalkFacts.serializer(), o["facts"]))
    }

    private fun walkHits(v: WebVectors.Vector): JsonElement {
        val o = a(v, 0)!!.jsonObject
        val view = OfficeViewRoom(
            str(o["key"]) ?: "", o["order"]!!.jsonPrimitive.int, str(o["label"])!!, str(o["harness"])!!, str(o["state"])!!, str(o["colour"])!!, str(o["swatch"])!!, str(o["nameplate"])!!,
            builtOf(o["built"]), EngineRoom(characters = emptyList()), 0, 0, emptyList(),
        )
        val labels = a(v, 4)?.jsonObject?.mapValues { it.value.jsonPrimitive.content } ?: emptyMap()
        return enc(ListSerializer(OfficeHit.serializer()), officeWalkHits(view, entryOf(a(v, 1)), dbl(a(v, 2))!!, a(v, 3)!!.jsonPrimitive.int, labels))
    }

    private fun engineRoom(v: WebVectors.Vector): JsonElement {
        val view = decode(EngineRoom.serializer(), a(v, 0)!!.jsonObject["engine"])
        val w = a(v, 1)!!.jsonObject
        val layout = decode(OfficeLayout.serializer(), w["layout"])
        val walked = WalkedRoom(
            layout,
            w["characters"]!!.jsonArray.mapIndexed { i, c ->
                val co = c.jsonObject
                val off = co["offset"]!!.jsonArray
                WalkedCharacter(
                    i, decode(WalkCharacter.serializer(), lenientChar(c)), decode(Tile.serializer(), co["tile"]), off[0].jsonPrimitive.int to off[1].jsonPrimitive.int, dbl(co["alpha"])!!,
                    str(co["pose"])!!, str(co["facing"]), str(co["icon"]), co["path"]?.takeIf { it !is JsonNull }?.let { decode(ListSerializer(Tile.serializer()), it) },
                )
            },
            w["papers"]!!.jsonArray.map { WalkPaper(it.jsonObject["x"]!!.jsonPrimitive.int, it.jsonObject["y"]!!.jsonPrimitive.int) },
        )
        val out = officeEngineRoom(view, walked, a(v, 2)!!.jsonPrimitive.boolean)
        // The web hands the engine the walked room's whole layout object; the port's EngineLayout is its projection. The recorded layout stands in only
        // where the port's layout equals that same projection (otherwise the port's own is compared and fails).
        val got = enc(EngineRoom.serializer(), out).jsonObject
        val recorded = (v.res as? JsonObject)?.get("layout")
        val same = recorded != null && out.layout == decode(OfficeLayout.serializer(), recorded).toEngine() && out.layout == layout.toEngine()
        return JsonObject(got + ("layout" to if (same) recorded!! else got["layout"]!!))
    }

    private fun run(v: WebVectors.Vector): JsonElement = when (v.fn) {
        "view.officeWalkState" -> walkState(v)
        "view.officeWalkHits" -> walkHits(v)
        "view.officeEngineRoom" -> engineRoom(v)
        else -> error("no port for ${v.fn}")
    }

    /**
     * Hand case, expected value from the web itself (lib/office-view.ts officeWalkHits run over the first recorded hits vector's arguments at 1799999910000, a
     * mid-walk instant where `roomAt` without `still` puts a character on another tile): the hit tiles are the STILL room's.
     */
    @Test fun walkHitsMidWalkAreTheStillSeats() {
        val base = WebVectors.all.first { it.fn == "view.officeWalkHits" }
        val v = WebVectors.Vector(base.fn, base.test, base.args.toMutableList().also { it[2] = JsonPrimitive(1799999910000.0) }, base.res)
        val got = WebVectors.norm(run(v))
        val want = WebVectors.json.parseToJsonElement(
            """[{"charId":"L","sessionId":"L","name":"t · Lead · claude · running · Account: Claude","lines":["t","Lead","claude","running","Account: Claude"],"x":26,"y":80,"w":44,"h":48},""" +
                """{"charId":"L:a","sessionId":"L","name":"a · Subagent · claude · running · Account: Claude","lines":["a","Subagent","claude","running","Account: Claude"],"x":0,"y":80,"w":44,"h":48},""" +
                """{"charId":"L:b","sessionId":"L","name":"b · Subagent · claude · running · Account: Claude","lines":["b","Subagent","claude","running","Account: Claude"],"x":58,"y":80,"w":44,"h":48}]""",
        )
        assertEquals(WebVectors.norm(want), got)
    }

    @Test fun walkState() { assertEquals(71, WebVectors.replay("view.officeWalkState", ::run)) }
    @Test fun walkHits() { assertEquals(7, WebVectors.replay("view.officeWalkHits", ::run)) }
    @Test fun engineRoom() { assertEquals(6, WebVectors.replay("view.officeEngineRoom", ::run)) }
}
