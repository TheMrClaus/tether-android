package com.tether.app.protocol.office

import com.tether.app.protocol.i18n.tr
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

// Port of components/office/office-sprites.ts (andpar-ref 83ac0ea5): load the shipped sheets by manifest and recolour by the exact swap of each sidecar's
// two key colours. Pure: bytes and pixels in, pixels out (the platform decodes a PNG to ARGB ints and turns pixels into its own bitmap), so the pixel
// tests run on the JVM with no Robolectric.

/** S14's text (the spec): shown when any sheet or sidecar fails to load. */
val OFFICE_ART_FAILED: String get() = tr("The office art could not be loaded.")

class OfficeArtException(message: String) : Exception(message)

data class ManifestFile(val file: String, val sha256: String)
data class ManifestEntry(val png: ManifestFile, val json: ManifestFile)
data class OfficeManifest(val version: Int, val chars: Map<String, ManifestEntry>, val tiles: Map<String, ManifestEntry>)
data class OfficeSidecar(val frame: List<Int>, val rows: List<SpriteRow>, val accountKey: OfficeColour)

private fun malformed(what: String): Nothing = throw OfficeArtException(what)

private fun fileOf(e: JsonElement?): ManifestFile {
    val o = e as? JsonObject ?: malformed("office manifest is malformed")
    val file = (o["file"] as? JsonPrimitive)?.takeIf { it.isString }?.content
    val sha = (o["sha256"] as? JsonPrimitive)?.takeIf { it.isString }?.content
    return ManifestFile(file ?: malformed("office manifest is malformed"), sha ?: malformed("office manifest is malformed"))
}

private fun entriesOf(e: JsonElement?): Map<String, ManifestEntry> {
    val o = e as? JsonObject ?: malformed("office manifest is malformed")
    return o.entries.associate { (name, v) ->
        val entry = v as? JsonObject ?: malformed("office manifest entry is malformed: $name")
        name to ManifestEntry(fileOf(entry["png"]), fileOf(entry["json"]))
    }
}

/** office-sprites.ts:57 */
fun parseOfficeManifest(text: String): OfficeManifest {
    val o = try { Json.parseToJsonElement(text) as? JsonObject } catch (e: Exception) { null } ?: malformed("office manifest is malformed")
    return OfficeManifest(o["version"]?.jsonPrimitive?.intOrNull ?: 0, entriesOf(o["chars"]), entriesOf(o["tiles"]))
}

private val HEX = Regex("^#[0-9a-fA-F]{6}$")

/** office-sprites.ts:63 */
fun parseOfficeSidecar(text: String): OfficeSidecar {
    val o = try { Json.parseToJsonElement(text) as? JsonObject } catch (e: Exception) { null } ?: malformed("office sidecar is malformed")
    val frame = o["frame"] as? kotlinx.serialization.json.JsonArray ?: malformed("office sidecar is malformed")
    val key = o["accountKey"] as? JsonObject ?: malformed("office sidecar is malformed")
    val main = (key["main"] as? JsonPrimitive)?.takeIf { it.isString }?.content
    val shade = (key["shade"] as? JsonPrimitive)?.takeIf { it.isString }?.content
    if (main == null || shade == null || !HEX.matches(main) || !HEX.matches(shade)) malformed("office sidecar key colours are malformed")
    val rows = ArrayList<SpriteRow>()
    (o["rows"] as? kotlinx.serialization.json.JsonArray)?.forEach { r ->
        val ro = r as? JsonObject ?: return@forEach
        val name = (ro["name"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val row = (ro["row"] as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull
        val frames = (ro["frames"] as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull
        if (name != null && row != null && frames != null) {
            rows.add(SpriteRow(name, row.toInt(), frames.toInt(), (ro["fps"] as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull ?: 0.0))
        }
    }
    return OfficeSidecar(frame.mapNotNull { (it as? JsonPrimitive)?.takeUnless { p -> p.isString }?.doubleOrNull?.toInt() }, rows, OfficeColour(main, shade))
}

/** A decoded sheet: ARGB ints (Android's `Bitmap.getPixels` packing), row by row. */
class SpritePixels(val width: Int, val height: Int, val argb: IntArray)

private fun rgbOf(hex: String) = Integer.parseInt(hex.substring(1), 16) and 0xFFFFFF

/** office-sprites.ts:104: the alpha plane of the pixels, `width * height` values 0..255 (the lead outline reads it). */
fun alphaPlane(p: SpritePixels): AlphaPlane = AlphaPlane(p.width, p.height, IntArray(p.argb.size) { (p.argb[it] ushr 24) and 0xFF })

/**
 * office-sprites.ts:139: the exact swap of the sheet's two key colours, [key] (the sidecar's `accountKey`) -> [target] (the palette colour): a pixel
 * with alpha 0 is skipped, one whose RGB is exactly the key's main (shade) becomes the target's main (shade) and keeps its alpha; every other pixel
 * is untouched. Returns a new array; [px] is not modified.
 */
fun recolourPixels(px: IntArray, key: OfficeColour, target: OfficeColour): IntArray {
    val km = rgbOf(key.main); val ks = rgbOf(key.shade); val m = rgbOf(target.main); val s = rgbOf(target.shade)
    val out = px.copyOf()
    for (i in out.indices) {
        val p = out[i]
        if ((p ushr 24) == 0) continue
        val rgb = p and 0xFFFFFF
        if (rgb == km) out[i] = (p and 0xFF000000.toInt()) or m else if (rgb == ks) out[i] = (p and 0xFF000000.toInt()) or s
    }
    return out
}

/** The loaded art: the engine's sprite set, each sheet's pixels, and the recolour cached per (sheet, colour). */
class OfficeSprites internal constructor(
    val set: SpriteSet,
    private val images: Map<String, SpritePixels>,
    private val keys: Map<String, OfficeColour>,
    private val files: Map<String, String>,
) {
    private val cache = HashMap<String, SpritePixels>()

    /** The image of a draw operation's source (`ground`, `icons`, `chars/claude`, ...), recoloured when [colour] is a palette id. */
    @Synchronized
    fun image(src: String, colour: String?): SpritePixels {
        val base = images[src] ?: throw OfficeArtException("office sheet not loaded: $src")
        if (colour == null) return base
        val id = "$src|$colour"
        return cache.getOrPut(id) {
            val key = keys[src]
            val target = OFFICE_PALETTE_COLOURS[colour]
            if (key == null || target == null) throw OfficeArtException("office recolour failed: $id")
            SpritePixels(base.width, base.height, recolourPixels(base.argb, key, target))
        }
    }

    /** The file a loaded sheet came from (`icons` -> "icons.d6d99179.png"). */
    fun file(src: String): String = files[src] ?: throw OfficeArtException("office sheet not loaded: $src")
}

sealed class OfficeSpritesLoad {
    class Ready(val sprites: OfficeSprites) : OfficeSpritesLoad()
    /** S14: any failure of any sheet or sidecar. */
    class Failed(val message: String = OFFICE_ART_FAILED, val cause: Throwable? = null) : OfficeSpritesLoad()
}

/**
 * office-sprites.ts:111: loads every sheet the manifest names. [read] gives a file's bytes (an asset, in the app); [decode] turns PNG bytes into pixels.
 * Any failure (a missing file, a bad sidecar, a decode error) is the one [OfficeSpritesLoad.Failed].
 */
fun loadOfficeSprites(read: (String) -> ByteArray, decode: (ByteArray) -> SpritePixels): OfficeSpritesLoad = try {
    val manifest = parseOfficeManifest(String(read("manifest.json"), Charsets.UTF_8))
    val images = LinkedHashMap<String, SpritePixels>()
    val keys = LinkedHashMap<String, OfficeColour>()
    val files = LinkedHashMap<String, String>()
    val sheets = LinkedHashMap<String, SpriteSheet>()
    fun add(src: String, entry: ManifestEntry, isChar: Boolean) {
        val pixels = decode(read(entry.png.file))
        val side = parseOfficeSidecar(String(read(entry.json.file), Charsets.UTF_8))
        images[src] = pixels; files[src] = entry.png.file; keys[src] = side.accountKey
        if (isChar) sheets[src.removePrefix("chars/")] = SpriteSheet(side.frame, side.rows, alphaPlane(pixels))
    }
    for ((name, entry) in manifest.chars) add("chars/$name", entry, true)
    for ((name, entry) in manifest.tiles) add(name, entry, false)
    val harnessIds = sheets.keys.filter { it != "fallback" }
    OfficeSpritesLoad.Ready(OfficeSprites(SpriteSet(harnessIds, "fallback", sheets), images, keys, files))
} catch (e: Exception) {
    OfficeSpritesLoad.Failed(cause = e)
}
