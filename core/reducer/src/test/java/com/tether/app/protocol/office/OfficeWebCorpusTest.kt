package com.tether.app.protocol.office

import com.tether.app.protocol.office.WebVectors.decode
import com.tether.app.protocol.office.WebVectors.enc
import com.tether.app.protocol.office.WebVectors.isUndefined
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Replays the web's own office-test calls (recorded by tools/office-record) against the Kotlin port, one JUnit test per ported function. */
class OfficeWebCorpusTest {
    @kotlinx.serialization.Serializable
    private data class InputDto(
        val cards: List<OfficeCard>, val catalog: List<OfficeCatalogEntry>, val harnessIds: List<String>,
        val now: Double, val idleCutoffMs: Double, val totalCards: Int, val previousWorkspaceKeys: List<String>? = null,
    ) {
        fun toInput() = OfficeModelInput(cards, catalog, harnessIds, now, idleCutoffMs, totalCards, previousWorkspaceKeys)
    }

    @kotlinx.serialization.Serializable
    private data class AccountDto(val key: String, val label: String, val harness: String)

    @kotlinx.serialization.Serializable
    private data class NameRoomDto(val key: String, val label: String, val harness: String)

    private fun a(v: com.tether.app.protocol.office.WebVectors.Vector, i: Int): JsonElement? = v.args.getOrNull(i)?.takeUnless { isUndefined(it) }

    private fun run(v: WebVectors.Vector): JsonElement = when (v.fn) {
        "model.buildOfficeScene" -> enc(OfficeScene.serializer(), buildOfficeScene(decode(InputDto.serializer(), a(v, 0)).toInput()))
        "model.buildWorkspaceScene" -> enc(OfficeScene.serializer(), buildWorkspaceScene(decode(InputDto.serializer(), a(v, 0)).toInput(), WebVectors.collator))
        "model.assignOfficeColours" -> enc(ListSerializer(String.serializer()), assignOfficeColours(WebVectors.strings(a(v, 0))))
        "room.buildRoom" -> {
            val src = a(v, 0)!!.jsonObject
            // buildRoom reads `characters` only; the fixtures' other room fields are pass-through (compared on the JSON side).
            val chars0 = decode(ListSerializer(OfficeCharacter.serializer()), src["characters"])
            val built = buildRoom(OfficeRoom(null, "", "", "", OfficeRoomCounts(), "", 0, 0, chars0))
            // The modelled fields of each character are the PORT's (p.c); only the fields OfficeCharacter does not model pass through from the input.
            val modelled = OfficeCharacter.serializer().descriptor.let { d -> (0 until d.elementsCount).map(d::getElementName).toSet() }
            val chars = built.characters.mapIndexed { i, p ->
                val extra = src["characters"]!!.jsonArray[i].jsonObject.filterKeys { it !in modelled }
                JsonObject(extra + enc(OfficeCharacter.serializer(), p.c).jsonObject + listOfNotNull(p.tile?.let { "tile" to enc(Tile.serializer(), it) }, p.pod?.let { "pod" to JsonPrimitive(it) }))
            }
            JsonObject(src + mapOf("characters" to JsonArray(chars), "layout" to enc(OfficeLayout.serializer(), built.layout)))
        }
        "workspaces.workspacePlates" -> WebVectors.mapTagged(workspacePlates(WebVectors.strings(a(v, 0))))
        "workspaces.accountTags" -> WebVectors.mapTagged(
            accountTags(decode(ListSerializer(AccountDto.serializer()), a(v, 0)).map { OfficeAccountRef(it.key, it.label, it.harness) }),
        )
        "workspaces.workspaceOrder" -> enc(
            ListSerializer(String.serializer()),
            workspaceOrder(WebVectors.taggedOrder(a(v, 0)), decode(ListSerializer(WorkspaceOrderRoom.serializer()), a(v, 1)), WebVectors.collator),
        )
        "workspaces.normalizeWorkspaceRoots" -> {
            val x = a(v, 0)
            val list = (x as? JsonArray)?.map { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content ?: Any() }
            enc(ListSerializer(String.serializer()), normalizeWorkspaceRoots(list))
        }
        "workspaces.accountPart" -> JsonPrimitive(accountPart(a(v, 0)!!.jsonPrimitive.content))
        "workspaces.accountName" -> {
            val r = decode(NameRoomDto.serializer(), a(v, 0))
            JsonPrimitive(accountName(r.key, r.label, r.harness, a(v, 1)?.jsonPrimitive?.content))
        }
        "workspaces.hitLabels" -> {
            val o = a(v, 0)!!.jsonObject
            fun pairs(e: JsonElement) = e.jsonArray.map { it.jsonObject["key"]!!.jsonPrimitive.content to it.jsonObject["label"]!!.jsonPrimitive.content }
            val m = hitLabels(pairs(o["rooms"]!!), o["accounts"]?.let(::pairs))
            JsonObject(m.mapValues { JsonPrimitive(it.value) })
        }
        "workspaces.blockedPills" -> enc(ListSerializer(PlacedLabel.serializer()), blockedPills(decode(ListSerializer(PlacedLabel.serializer()), a(v, 0))))
        "fit.gapOf" -> JsonPrimitive(gapOf(a(v, 0)!!.jsonPrimitive.int))
        "fit.fitGrid" -> {
            val g = fitGrid(a(v, 0)!!.jsonPrimitive.int, a(v, 1)!!.jsonPrimitive.int, a(v, 2)!!.jsonPrimitive.int, a(v, 3)!!.jsonPrimitive.content.toBoolean(),
                a(v, 4)?.jsonPrimitive?.int ?: a(v, 2)!!.jsonPrimitive.int)
            enc(FitGrid.serializer(), g)
        }
        "fit.fitGrids" -> enc(
            FitGrids.serializer(),
            fitGrids(a(v, 0)!!.jsonPrimitive.int, a(v, 1)!!.jsonPrimitive.int, a(v, 2)!!.jsonPrimitive.int, a(v, 3)!!.jsonPrimitive.int, a(v, 4)!!.jsonPrimitive.content.toBoolean()),
        )
        "fit.giveWayOrder" -> enc(ListSerializer(String.serializer()), giveWayOrder(decode(FitScene.serializer(), a(v, 0))))
        "fit.fitAllOrder" -> enc(
            ListSerializer(String.serializer()),
            decode(FitScene.serializer(), a(v, 0)).let { s -> a(v, 1)?.let { fitAllOrder(s, it.jsonPrimitive.int) } ?: fitAllOrder(s) },
        )
        "fit.standinCanvasHeight" -> JsonPrimitive(standinCanvasHeight(decode(FitRoom.serializer(), a(v, 0))))
        "fit.roomHits" -> enc(ListSerializer(HitRect.serializer()), roomHits(decode(FitRoom.serializer(), a(v, 0)), a(v, 1)!!.jsonPrimitive.int))
        "fit.standinHits" -> enc(ListSerializer(HitRect.serializer()), standinHits(decode(FitRoom.serializer(), a(v, 0)), a(v, 1)!!.jsonPrimitive.int))
        "fit.hitRect" -> enc(
            HitRect.serializer(),
            hitRect(a(v, 0)!!.jsonPrimitive.content, a(v, 1)!!.jsonPrimitive.double, a(v, 2)!!.jsonPrimitive.double, a(v, 3)!!.jsonPrimitive.int, a(v, 4)!!.jsonPrimitive.double, a(v, 5)!!.jsonPrimitive.double),
        )
        "fit.fitCandidates" -> enc(
            ListSerializer(FitCandidate.serializer()),
            fitCandidates(decode(FitScene.serializer(), a(v, 0)), a(v, 1)!!.jsonPrimitive.content, a(v, 2)?.let { decode(OfficePolicy.serializer(), it) }),
        )
        "engine.buildRoomFrame" -> enc(Frame.serializer(), buildRoomFrame(decode(EngineRoom.serializer(), a(v, 0)), decode(SpriteSet.serializer(), a(v, 1)), a(v, 2)!!.jsonPrimitive.double, decode(EngineOpts.serializer(), a(v, 3))))
        "engine.buildStandinFrame" -> enc(Frame.serializer(), buildStandinFrame(decode(EngineRoom.serializer(), a(v, 0)), decode(SpriteSet.serializer(), a(v, 1)), a(v, 2)!!.jsonPrimitive.double, decode(EngineOpts.serializer(), a(v, 3))))
        "engine.frameIndex" -> JsonPrimitive(
            frameIndex(decode(SpriteRow.serializer(), a(v, 0)), a(v, 1)!!.jsonPrimitive.content, a(v, 2)!!.jsonPrimitive.int, a(v, 3)!!.jsonPrimitive.double, a(v, 4)!!.jsonPrimitive.content.toBoolean()),
        )
        "engine.phaseOf" -> JsonPrimitive(phaseOf(a(v, 0)!!.jsonPrimitive.content, a(v, 1)!!.jsonPrimitive.int))
        "engine.leadCueOn" -> JsonPrimitive(leadCueOn(a(v, 0)?.let { decode(OfficePolicy.serializer(), it) }, a(v, 1)!!.jsonPrimitive.int))
        "engine.dimAlpha" -> JsonPrimitive(dimAlpha(a(v, 0)?.jsonPrimitive?.double, a(v, 1)!!.jsonPrimitive.double, a(v, 2)!!.jsonPrimitive.content.toBoolean()))
        "engine.isDimState" -> JsonPrimitive(isDimState(a(v, 0)?.jsonPrimitive?.content))
        "engine.harnessMark" -> enc(HarnessMark.serializer(), harnessMark(a(v, 0)!!.jsonPrimitive.content))
        else -> error("no port for ${v.fn}")
    }

    private fun check(prefix: String): Int {
        val vs = WebVectors.all.filter { it.fn.startsWith(prefix) }
        assertTrue("no vectors for $prefix", vs.isNotEmpty())
        val bad = ArrayList<String>()
        for (v in vs) {
            val got = try { run(v) } catch (e: Throwable) { buildJsonObject { put("\$throw", e.message ?: e.toString()) } }
            val want = v.res.let { if (isUndefined(it)) JsonNull else it }
            val gotN = WebVectors.norm(if (got is JsonObject && got.containsKey("\$map")) got else got)
            if (gotN != WebVectors.norm(want)) bad.add("${v.fn} [${v.test}]\n  want ${want.toString().take(300)}\n  got  ${gotN.toString().take(300)}")
        }
        assertEquals("${bad.size} of ${vs.size} web vectors differ:\n" + bad.take(5).joinToString("\n"), 0, bad.size)
        return vs.size
    }

    @Test fun model() { check("model.") }
    @Test fun room() { check("room.") }
    @Test fun workspacesPlatesTagsOrder() { check("workspaces.") }
    @Test fun fitGrids() { check("fit.fitGrid"); check("fit.gapOf") }
    @Test fun fitGiveWayAndCandidates() { check("fit.giveWay"); check("fit.fitAll"); check("fit.fitCandidates") }
    @Test fun fitHits() { check("fit.roomHits"); check("fit.standinHits"); check("fit.hitRect"); check("fit.standinCanvasHeight") }
    @Test fun engineFrames() { check("engine.buildRoomFrame"); check("engine.buildStandinFrame") }
    @Test fun engineScalars() { for (p in listOf("engine.frameIndex", "engine.phaseOf", "engine.leadCueOn", "engine.dimAlpha", "engine.isDimState", "engine.harnessMark")) check(p) }
    @Test fun corpusSizeIsAsRecorded() { assertTrue(WebVectors.all.size >= 500) }
}
