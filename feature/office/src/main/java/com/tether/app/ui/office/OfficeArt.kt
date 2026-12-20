package com.tether.app.ui.office

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.tether.app.protocol.model.OverviewCard
import com.tether.app.protocol.office.DrawOp
import com.tether.app.protocol.office.OfficeBackgroundWork
import com.tether.app.protocol.office.OfficeCard
import com.tether.app.protocol.office.OfficeCardSubagent
import com.tether.app.protocol.office.OfficeCardWorkspace
import com.tether.app.protocol.office.OfficeKind
import com.tether.app.protocol.office.OfficeSprites
import com.tether.app.protocol.office.OfficeSpritesLoad
import com.tether.app.protocol.office.SpritePixels
import com.tether.app.protocol.office.loadOfficeSprites
import kotlin.math.roundToInt

/** The loaded art with each (sheet, colour) as a drawable image, made once (office-sprites.ts `image`). */
class OfficeArt(val sprites: OfficeSprites) {
    private val bitmaps = HashMap<String, ImageBitmap>()

    @Synchronized
    fun image(src: String, colour: String?): ImageBitmap = bitmaps.getOrPut("$src|$colour") {
        val px = sprites.image(src, colour)
        Bitmap.createBitmap(px.argb, px.width, px.height, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
}

/** The result of loading the sheets from the app's assets (office-sprites.ts:111). */
fun loadOfficeArt(context: Context): OfficeArtLoad {
    val read = { name: String -> context.assets.open("office/$name").use { it.readBytes() } }
    val decode = { bytes: ByteArray ->
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: throw IllegalStateException("png")
        val px = IntArray(bmp.width * bmp.height)
        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        SpritePixels(bmp.width, bmp.height, px)
    }
    return when (val l = loadOfficeSprites(read, decode)) {
        is OfficeSpritesLoad.Ready -> OfficeArtLoad.Ready(OfficeArt(l.sprites))
        is OfficeSpritesLoad.Failed -> OfficeArtLoad.Failed
    }
}

sealed class OfficeArtLoad {
    class Ready(val art: OfficeArt) : OfficeArtLoad()
    object Failed : OfficeArtLoad()
}

/** A CSS colour the engine emits: `#rgb`, `#rrggbb`, `#rrggbbaa`, `rgb(r g b / a)`, `rgba(r, g, b, a)`. */
fun parseCssColour(text: String): Color {
    val s = text.trim()
    if (s.startsWith("#")) {
        val h = s.substring(1)
        val full = if (h.length == 3) h.map { "$it$it" }.joinToString("") else h
        val v = full.substring(0, 6).toLong(16)
        val a = if (full.length >= 8) full.substring(6, 8).toInt(16) / 255f else 1f
        return Color(((v shr 16) and 0xFF).toInt(), ((v shr 8) and 0xFF).toInt(), (v and 0xFF).toInt(), (a * 255f).roundToInt())
    }
    val inner = s.substringAfter('(').substringBefore(')')
    val parts = inner.split(',', ' ', '/').map { it.trim() }.filter { it.isNotEmpty() }
    fun channel(p: String) = if (p.endsWith("%")) (p.dropLast(1).toFloat() * 2.55f).roundToInt() else p.toFloat().roundToInt()
    val alpha = parts.getOrNull(3)?.let { if (it.endsWith("%")) it.dropLast(1).toFloat() / 100f else it.toFloat() } ?: 1f
    return Color(channel(parts[0]), channel(parts[1]), channel(parts[2]), (alpha * 255f).roundToInt())
}

fun Color.toCssHex(): String = "#%02x%02x%02x%02x".format((red * 255).roundToInt(), (green * 255).roundToInt(), (blue * 255).roundToInt(), (alpha * 255).roundToInt())

/**
 * The engine's draw operations on a canvas (office-view.tsx:106-119 paintTarget + office-engine.ts `paint`): one canvas px = [unit] device px, pixels kept
 * (FilterQuality.None, `image-rendering: pixelated`). Every edge is rounded on its own so a fractional [unit] leaves no seam between tiles.
 */
fun DrawScope.paintOps(ops: List<DrawOp>, art: OfficeArt, unit: Float) {
    var alpha = 1f
    fun e(v: Int) = (v * unit).roundToInt()
    for (op in ops) when (op) {
        is DrawOp.GlobalAlpha -> alpha = op.value.toFloat()
        is DrawOp.FillRect -> drawRect(parseCssColour(op.fillStyle), Offset(e(op.x).toFloat(), e(op.y).toFloat()), Size((e(op.x + op.w) - e(op.x)).toFloat(), (e(op.y + op.h) - e(op.y)).toFloat()), alpha = alpha)
        is DrawOp.DrawImage -> drawImage(
            art.image(op.src, op.colour), IntOffset(op.sx, op.sy), IntSize(op.sw, op.sh),
            IntOffset(e(op.dx), e(op.dy)), IntSize(e(op.dx + op.dw) - e(op.dx), e(op.dy + op.dh) - e(op.dy)), alpha, filterQuality = FilterQuality.None,
        )
    }
}

/** An Overview card as the Office model reads it (office-model.ts:27-48; the wire fields are the same, ov.tsx:306). */
fun OverviewCard.toOfficeCard() = OfficeCard(
    sessionId = sessionId, title = title, provider = provider, profileId = profileId, providerLabel = providerLabel.ifEmpty { null }, status = status,
    statusSince = statusSince?.toDouble(), turnStartedAt = turnStartedAt?.toDouble(), startedAt = startedAt?.toDouble(), lastActivityAt = lastActivityAt?.toDouble(),
    excerpt = excerpt?.let { OfficeKind(it.kind) }, attention = attention?.let { OfficeKind(it.kind) }, pending = pending.map { OfficeKind(it.kind) },
    parentSessionId = parentSessionId,
    subagents = subagents.map { OfficeCardSubagent(it.id, it.kind, it.label, it.status, it.activity, it.provider, it.startedAt?.toDouble(), it.endedAt?.toDouble()) },
    subagentsRunning = subagentsRunning,
    backgroundWork = backgroundWork.map { OfficeBackgroundWork(it.kind, it.label, it.startedAt?.toDouble(), it.count) },
    backgroundWorkTotal = backgroundWorkTotal,
    workspace = OfficeCardWorkspace(workspace.key, workspace.label),
)
