package com.tether.app.ui.chat

import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import androidx.compose.runtime.mutableIntStateOf
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.LruCache
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tether.app.client.ToolMediaResult
import com.tether.app.ui.media.LocalAbovePictureCover
import com.tether.app.ui.media.PictureCover
import com.tether.app.client.ToolMediaSource
import com.tether.app.ui.components.SpinningIcon
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.media.AnimatedPictures
import com.tether.app.ui.media.MovingImage
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/*
 * T6.2: tool-result / attachment / spawned-run media (chat-tool-render.tsx `ToolMedia` +
 * `MediaLightbox`). The web hands the journaled URL to an <img>/<video>; natively the bytes come
 * over [ToolMediaSource] (the paired credential, the paired origin only, no redirects), images are
 * decoded under hard bounds, and a clip plays in the platform MediaPlayer while its one download
 * lands in a scratch file (ToolClips.kt). No WebView anywhere.
 */

/** What loading one picture came to. */
@Immutable
sealed interface MediaImage {
    /**
     * [naturalWidth] x [naturalHeight]: the SOURCE image's real pixel size (the header's, before the
     * bounded decode sampled it down), which is what an inline prose picture is laid out from.
     * [motion]: ta-7qtd, the animated file of a moving picture ([bitmap] is then its first frame).
     */
    data class Ok(
        val bitmap: ImageBitmap,
        val naturalWidth: Int = bitmap.width,
        val naturalHeight: Int = bitmap.height,
        val motion: File? = null,
    ) : MediaImage
    data object TooLarge : MediaImage

    /** T6.8: a sign-in gateway answered instead of Tether ([ToolMediaResult.Blocked]). */
    data object Blocked : MediaImage
    data object Failed : MediaImage

    /** ta-7qtd: the download got no byte for [MediaLimits.STALL_MS] and was given up; a tap tries again. */
    data object Stalled : MediaImage
}

/** How far one picture's download is: queued until [started], then [received] bytes of [total] (null: not declared). */
data class MediaProgress(val started: Boolean = false, val received: Long = 0, val total: Long? = null)

/** What loading one clip came to: a local, bounded copy to play. */
@Immutable
sealed interface MediaVideo {
    data class Ok(val file: File) : MediaVideo
    data object TooLarge : MediaVideo

    /** T6.8: a sign-in gateway answered instead of Tether ([ToolMediaResult.Blocked]). */
    data object Blocked : MediaVideo
    data object Failed : MediaVideo
}

/**
 * T6.8: what an unshowable picture or clip says. A sign-in page gets its own two lines (the web
 * has no copy here: its `<img>` just breaks), worded like the sign-in screen's gateway notice;
 * nothing from the gateway's answer is ever shown. Every other failure keeps its one line.
 */
internal object MediaCopy {
    val BLOCKED: String get() = tr("Blocked by a sign-in page")
    val BLOCKED_DETAIL: String get() = tr("A sign-in gateway (SSO or a proxy) answered instead of Tether. Exempt /api/tool-media/ for paired devices.")
    val IMAGE_TOO_LARGE: String get() = tr("Image too large to show")
    val IMAGE_UNAVAILABLE: String get() = tr("Image unavailable")
    val VIDEO_UNAVAILABLE: String get() = tr("Video unavailable")
}

/** The seam the transcript loads media through (a fake in tests and goldens). */
interface ToolMediaLoader {
    /** [full]: the viewer's larger decode; otherwise the in-row thumbnail. */
    suspend fun image(item: ToolMediaItem, full: Boolean = false): MediaImage

    /** ta-coik.58: an inline prose picture, decoded to [MediaLimits.PROSE_SIDE] (default: the thumbnail). */
    suspend fun prose(item: ToolMediaItem): MediaImage = image(item)

    /** [prose], telling [progress] how far the download is while it runs (the waiting box's words). */
    suspend fun prose(item: ToolMediaItem, progress: MutableStateFlow<MediaProgress?>): MediaImage = prose(item)
    suspend fun video(item: ToolMediaItem): MediaVideo
}

/** Null = no loader (previews): media tiles stay in their placeholder state. */
val LocalToolMediaLoader = staticCompositionLocalOf<ToolMediaLoader?> { null }

/**
 * Bounds for in-transcript media. Native-only: the web's <img> has no cap, but a hostile or broken
 * server must never be able to exhaust a phone's memory with pictures (security review M1). Every
 * picture streams to a temporary file (never a byte array), at most [CONCURRENT_IMAGE_LOADS] at a
 * time app-wide, and decodes under the T11.1 three-way bound — tighter for a row thumbnail than
 * for the viewer, since a transcript can hold many.
 */
object MediaLimits {
    /** Encoded bytes fetched for one picture (declared and streamed). */
    const val MAX_IMAGE_BYTES: Long = 32L * 1024L * 1024L

    /** A row thumbnail: at most this many pixels a side and bytes decoded (it shows ≤ 320dp tall). */
    const val THUMB_SIDE: Int = 512
    const val THUMB_DECODED_BYTES: Long = 1L * 1024L * 1024L

    /**
     * An inline prose picture (ta-coik.58): enough for a column-wide picture at about 2.6x density
     * without softness, 1280 x 1280 x 4 = ~6.5 MB decoded (a third of [CACHE_BYTES], where the
     * viewer's 16 MB would take two thirds of it).
     */
    const val PROSE_SIDE: Int = 1280
    const val PROSE_DECODED_BYTES: Long = 1280L * 1280L * 4L

    /** The viewer's decode. */
    const val FULL_SIDE: Int = 2048
    const val FULL_DECODED_BYTES: Long = 16L * 1024L * 1024L

    /** A header claiming more pixels than this is refused outright (a decompression bomb). */
    const val MAX_IMAGE_PIXELS: Long = 100_000_000L

    /**
     * A clip's byte bound: 100 MiB, which is the SERVER's own cap, not an app limit
     * (`MAX_MEDIA_BYTES`, tether lib/tool-media-store.mjs:31 at 29537e0): the server never stores or
     * serves a larger one, so a clip that claims more is not one of its clips.
     */
    const val MAX_VIDEO_BYTES: Long = ToolMediaSource.MAX_MEDIA_BYTES

    /** Decoded pictures kept in memory across scrolling, by the bitmaps' own allocation size. */
    const val CACHE_BYTES: Int = 24 * 1024 * 1024

    /** Picture loads in flight at once, across the whole app. */
    const val CONCURRENT_IMAGE_LOADS: Int = 2

    /** The pause before a download cut part way is asked for again, once. */
    const val CUT_RETRY_MS: Long = 1_000

    /** A download with no byte for this long gives its slot to the next one (it goes on meanwhile). */
    const val QUIET_MS: Long = 5_000

    /** A download with no byte for this long is given up. A slow one that still moves is never ended. */
    const val STALL_MS: Long = 60_000

    /**
     * Tiles one CARD draws in total — its own result and every sub-agent entry share this budget
     * (R3-M1: a per-row budget let 50 entries × 12 tiles hold 600 bitmaps) — then "+N more" tiles.
     */
    const val MAX_TILES: Int = 12

    /** The image types a `data:` URI may carry (lib/tool-media-store.mjs IMAGE_MEDIA_TYPES). */
    val IMAGE_TYPES = setOf("image/png", "image/jpeg", "image/gif", "image/webp")
}

/**
 * The card-wide tile budget (R3-M1): [MediaLimits.MAX_TILES] handed out in order across [rows]
 * — in screen order: each drawn sub-agent entry of an OPEN thread first, then the card's own
 * result; a row past the budget gets 0 tiles and only its "+N more" tile.
 */
internal fun tileBudget(rows: List<Int>, budget: Int = MediaLimits.MAX_TILES): List<Int> {
    var left = budget
    return rows.map { n -> minOf(n, left).also { left -= it } }
}

/** The app-wide gates: picture loads share one semaphore, clip downloads one lock per content hash. */
internal object MediaGates {
    val images = kotlinx.coroutines.sync.Semaphore(MediaLimits.CONCURRENT_IMAGE_LOADS)

    /** The memory bound: decodes, apart from the download slots a quiet download gives up. */
    val decodes = kotlinx.coroutines.sync.Semaphore(MediaLimits.CONCURRENT_IMAGE_LOADS)
    private val clips = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.sync.Mutex>()
    fun clip(sha: String): kotlinx.coroutines.sync.Mutex = clips.getOrPut(sha) { kotlinx.coroutines.sync.Mutex() }
}

/**
 * L3: the file's first bytes must be the format its extension / declared type names — PNG
 * `89 50 4E 47`, JPEG `FF D8 FF`, GIF `GIF8`, WebP `RIFF….WEBP`, MP4 `ftyp` at offset 4 — before
 * anything decodes or plays it.
 */
object MediaMagic {
    fun matches(file: File, mediaType: String): Boolean {
        val head = ByteArray(12)
        val n = try {
            java.io.FileInputStream(file).use { input -> input.read(head) }
        } catch (_: java.io.IOException) {
            return false
        }
        return matches(head.copyOf(maxOf(n, 0)), mediaType)
    }

    /** The image type [file]'s first bytes name (png, jpeg, gif, webp), or null. */
    fun imageType(file: File): String? = MediaLimits.IMAGE_TYPES.firstOrNull { matches(file, it) }

    fun matches(head: ByteArray, mediaType: String): Boolean {
        fun at(offset: Int, vararg bytes: Int) = head.size >= offset + bytes.size && bytes.indices.all { head[offset + it] == bytes[it].toByte() }
        return when (mediaType) {
            "image/png" -> at(0, 0x89, 0x50, 0x4E, 0x47)
            "image/jpeg" -> at(0, 0xFF, 0xD8, 0xFF)
            "image/gif" -> at(0, 'G'.code, 'I'.code, 'F'.code, '8'.code)
            "image/webp" -> at(0, 'R'.code, 'I'.code, 'F'.code, 'F'.code) && at(8, 'W'.code, 'E'.code, 'B'.code, 'P'.code)
            "video/mp4" -> at(4, 'f'.code, 't'.code, 'y'.code, 'p'.code)
            else -> false
        }
    }
}

/** Bounded bitmap decoding from a FILE (the T11.1 BoundedImages plan, with the transcript's bounds). */
object BoundedMediaDecoder {
    fun decode(
        file: File,
        maxSide: Int = MediaLimits.FULL_SIDE,
        maxBytes: Long = MediaLimits.FULL_DECODED_BYTES,
        decodeFile: (String, BitmapFactory.Options) -> Bitmap? = { path, o -> BitmapFactory.decodeFile(path, o) },
    ): MediaImage = try {
        val options = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        decodeFile(file.path, options)
        // The header's size, read NOW: the full decode below rewrites outWidth/outHeight to the sampled size.
        val naturalWidth = options.outWidth
        val naturalHeight = options.outHeight
        val sample = plan(options.outWidth, options.outHeight, if (options.outConfig == Bitmap.Config.RGBA_F16) 8 else 4, maxSide, maxBytes)
        when {
            options.outWidth <= 0 || options.outHeight <= 0 -> MediaImage.Failed
            sample == null -> MediaImage.TooLarge
            else -> {
                options.inJustDecodeBounds = false
                options.inSampleSize = sample
                val bitmap = decodeFile(file.path, options)
                when {
                    bitmap == null -> MediaImage.Failed
                    bitmap.allocationByteCount > maxBytes -> {
                        bitmap.recycle()
                        MediaImage.TooLarge
                    }
                    else -> MediaImage.Ok(bitmap.asImageBitmap(), naturalWidth, naturalHeight)
                }
            }
        }
    } catch (_: OutOfMemoryError) {
        MediaImage.TooLarge
    } catch (_: RuntimeException) {
        MediaImage.Failed
    }

    /** The power-of-two sample that fits both caps, or null past [MediaLimits.MAX_IMAGE_PIXELS]. */
    fun plan(width: Int, height: Int, bytesPerPixel: Int, maxSide: Int = MediaLimits.FULL_SIDE, maxBytes: Long = MediaLimits.FULL_DECODED_BYTES): Int? {
        if (width <= 0 || height <= 0) return 1
        if (width.toLong() * height > MediaLimits.MAX_IMAGE_PIXELS) return null
        var sample = 1
        while (true) {
            val w = (width / sample).toLong()
            val h = (height / sample).toLong()
            if (w <= maxSide && h <= maxSide && w * h * bytesPerPixel <= maxBytes) return sample
            sample *= 2
        }
    }
}

/** A string's characters as bytes (base64 is ASCII), read in place: the payload is never copied. */
internal class AsciiInputStream(private val text: String, private var index: Int = 0) : java.io.InputStream() {
    override fun read(): Int = if (index < text.length) text[index++].code and 0xFF else -1

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        if (index >= text.length) return -1
        val n = minOf(len, text.length - index)
        for (i in 0 until n) b[off + i] = text[index + i].code.toByte()
        index += n
        return n
    }
}

/** Copies at most [max] bytes; false when the source has more (the copy is then useless). */
internal fun copyBounded(input: java.io.InputStream, out: java.io.OutputStream, max: Long): Boolean {
    val chunk = ByteArray(64 * 1024)
    var total = 0L
    while (true) {
        val n = input.read(chunk)
        if (n == -1) return true
        total += n
        if (total > max) return false
        out.write(chunk, 0, n)
    }
}

/** A `data:<type>;base64,<payload>` URI: its declared type and where the payload starts (never copied out). */
internal data class DataUri(val mediaType: String, val payloadStart: Int, val payloadLength: Int)

internal fun parseDataUri(src: String): DataUri? {
    if (!src.startsWith("data:")) return null
    val comma = src.indexOf(',')
    if (comma < 0) return null
    val meta = src.substring(5, comma)
    if (!meta.endsWith(";base64")) return null
    return DataUri(meta.removeSuffix(";base64"), comma + 1, src.length - comma - 1)
}

/**
 * The on-disk clip cache (`<cacheDir>/tool-media/<origin key>/<sha256>.mp4`), one directory per
 * paired server. [sync] runs whenever the sign-in changes: signed out, everything goes; signed in,
 * every other server's directory goes. [evict] keeps a directory under [MAX_BYTES] and drops files
 * older than [MAX_AGE_MS], oldest first. Content-addressed files are only kept after their bytes
 * hash to their own name (see [ToolMediaRepository]).
 */
object ToolMediaCache {
    const val DIR = "tool-media"
    const val MAX_BYTES: Long = 256L * 1024L * 1024L
    const val MAX_AGE_MS: Long = 7L * 24 * 60 * 60 * 1000

    /** The directory name for one server: a hash of its origin (the URL itself never lands on disk). */
    fun originKey(origin: String): String = sha256Hex(origin.toByteArray(Charsets.UTF_8)).substring(0, 16)

    fun dirFor(cacheDir: File, origin: String): File = File(File(cacheDir, DIR), originKey(origin))

    fun sync(cacheDir: File, signedIn: Boolean, origin: String?) {
        // R3-L3: picture downloads in flight belong to the old sign-in too: another server's (all of them when
        // signed out) are cancelled and remove their own file. A file a download still holds is never deleted here
        // (ta-7qtd: this runs at launch, and it failed the picture already on its way).
        MediaFlights.cancelAllBut(if (signedIn && origin != null) originKey(origin) else null)
        val tmp = File(cacheDir, ToolMediaRepository.TMP_DIR)
        tmp.listFiles()?.forEach { if (it.absolutePath !in held) it.delete() }
        tmp.delete() // only when nothing is left in it
        val root = File(cacheDir, DIR)
        if (!signedIn || origin == null) {
            root.deleteRecursively()
            return
        }
        val keep = originKey(origin)
        root.listFiles()?.forEach { if (it.name != keep) it.deleteRecursively() }
    }

    /**
     * The part files running downloads hold (absolute paths). [evict] never touches one: a download that has been
     * quiet for over a minute is slow, not dead (the web's `<video>` waits), and its part is still being played from.
     */
    private val held: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    internal fun hold(part: File) {
        held += part.absolutePath
    }

    internal fun release(part: File) {
        held -= part.absolutePath
    }

    /** Deletes [part] and lets go of it. */
    internal fun deletePart(part: File) {
        try {
            if (part.exists()) part.delete()
        } finally {
            release(part)
        }
    }

    fun evict(dir: File, now: Long = System.currentTimeMillis(), maxBytes: Long = MAX_BYTES, maxAgeMs: Long = MAX_AGE_MS) {
        val files = dir.listFiles()?.filter { it.isFile && it.absolutePath !in held }?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        for (file in files) {
            val stale = now - file.lastModified() > maxAgeMs || file.name.endsWith(".part") && now - file.lastModified() > 60_000
            if (stale || total > maxBytes) {
                total -= file.length()
                file.delete()
            }
        }
    }
}

/**
 * Keeps the clip cache to the sign-in in force, for as long as the caller's scope lives (UiRoot):
 * once the stored settings are read, every change of (signed in, server) applies
 * [ToolMediaCache.sync] — a sign-out drops every clip, a sign-in to another server drops the
 * previous server's. An unchanged pair (a re-launch after a rotation) is applied again, which
 * keeps the current server's clips.
 */
suspend fun syncToolMediaCache(client: com.tether.app.client.TetherClient, cacheDir: File) {
    client.storedSettingsLoaded.first { it }
    kotlinx.coroutines.flow.combine(client.configured, client.serverUrl) { signedIn, origin -> signedIn to origin }
        .distinctUntilChanged()
        .collect { (signedIn, origin) -> withContext(Dispatchers.IO) { ToolMediaCache.sync(cacheDir, signedIn, origin) } }
}

internal fun sha256Hex(bytes: ByteArray): String =
    java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

/** The sha256 a `/api/tool-media/<sha256>.<ext>` path names (the server content-addresses by it). */
internal fun namedSha256(src: String): String? = if (ToolMediaSource.extensionOf(src) != null) src.substringAfterLast('/').substringBefore('.') else null

/** sha256 of a closed file, streamed. */
internal fun sha256OfFile(file: File): String {
    val digest = java.security.MessageDigest.getInstance("SHA-256")
    java.io.FileInputStream(file).use { input ->
        val chunk = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(chunk)
            if (n == -1) break
            digest.update(chunk, 0, n)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

/**
 * The production [ToolMediaLoader]: `data:` pictures (legacy base64 tool results) decode locally,
 * `/api/tool-media/…` ones come over [source]; decoded pictures are cached (keyed by the sha256 of
 * their source), clips under the server's [ToolMediaCache] directory. Fetched bytes must hash to
 * the sha256 their path names, and every file's magic bytes must be its format, else it is
 * dropped: a server cannot swap content under a name the transcript already holds. Pictures stream
 * to a temporary file (no in-memory copy), two at a time app-wide, with no end-to-end time limit (the web's
 * <img> has none); any
 * OutOfMemoryError on the way is "too large", never a crash.
 */
class ToolMediaRepository(
    private val source: ToolMediaSource,
    private val cacheDir: File,
    private val origin: String? = null,
    // ta-coik.58: a prose image's other two sources (`/api/files?path=` over the paired credential,
    // `http(s)` with none). The defaults reach nothing (previews and tests).
    private val files: com.tether.app.client.WorkspaceFiles = com.tether.app.client.WorkspaceFiles.Unavailable,
    private val remote: com.tether.app.client.PublicImageSource = com.tether.app.client.PublicImageSource.Unavailable,
    private val quietMs: Long = MediaLimits.QUIET_MS,
    private val stallMs: Long = MediaLimits.STALL_MS,
    private val decode: (File, Int, Long) -> MediaImage = { file, side, bytes -> BoundedMediaDecoder.decode(file, side, bytes) },
) : ToolMediaLoader {
    private val cache = object : LruCache<String, MediaImage.Ok>(MediaLimits.CACHE_BYTES) {
        override fun sizeOf(key: String, value: MediaImage.Ok): Int = value.bitmap.asAndroidBitmap().allocationByteCount
    }

    private val tmpDir: File get() = File(cacheDir, TMP_DIR).apply { mkdirs() }

    override suspend fun image(item: ToolMediaItem, full: Boolean): MediaImage = load(item, if (full) Tier.Full else Tier.Thumb)

    override suspend fun prose(item: ToolMediaItem): MediaImage = load(item, Tier.Prose)

    override suspend fun prose(item: ToolMediaItem, progress: MutableStateFlow<MediaProgress?>): MediaImage = load(item, Tier.Prose, progress)

    private suspend fun load(item: ToolMediaItem, tier: Tier, progress: MutableStateFlow<MediaProgress?>? = null): MediaImage {
        if (item.isVideo) return MediaImage.Failed
        // R3-L2: an over-size data: picture is refused before anything touches it (no hashing).
        parseDataUri(item.src)?.let { if (it.payloadLength.toLong() / 4 * 3 > MediaLimits.MAX_IMAGE_BYTES) return MediaImage.TooLarge }
        return try {
            // The key is computed once, off the main thread.
            val key = withContext(Dispatchers.IO) { cacheKey(item.src, tier) }
            // A moving picture whose file was evicted or swept is loaded again.
            cache.get(key)?.let { if (it.motion == null || withContext(Dispatchers.IO) { it.motion.exists() }) return it }
            // ta-daw9: no end-to-end limit. The web's <img> has none, so a slow picture keeps loading; only a real
            // failure (an HTTP error, a connect failure, a dropped socket, an undecodable body) ends it as Failed.
            // ta-7qtd: the download belongs to the app, not to the row: scrolled away, it goes on, and the row that
            // comes back joins it instead of starting at byte 0.
            val result = MediaFlights.join(origin, key, progress) { flight ->
                fetchRetryingACut(flight, item.src, tier).also { if (it is MediaImage.Ok) cache.put(key, it) }
            }
            if (result is MediaImage.Ok) cache.put(key, result)
            result
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: OutOfMemoryError) {
            MediaImage.TooLarge
        } catch (_: Exception) {
            // R3-L1: an I/O failure (a cache folder swept mid-load, a full disk) is a failed load, never a crash.
            MediaImage.Failed
        }
    }

    /**
     * ta-7qtd: a connection that drops part way through a big picture is what left "image unavailable" in its place for
     * good. It is asked for once more; an answer from the server (a status) or a second cut stays the failure.
     */
    private suspend fun fetchRetryingACut(flight: MediaFlight, src: String, tier: Tier): MediaImage {
        val first = fetch(flight, src, tier)
        if (first != MediaImage.Failed || !flight.cut) return first
        // Not asked again for nobody; a retry still waiting for its slot is dropped when its last row leaves.
        if (!MediaFlights.requeue(flight)) return first
        delay(MediaLimits.CUT_RETRY_MS)
        return fetch(flight, src, tier)
    }

    /**
     * One flight's load under a download slot. The slot is given back once the bytes are in, and early by a download
     * that has been quiet for [quietMs] (a stuck one never holds the others up). No byte for [stallMs] ends it.
     */
    private suspend fun fetch(flight: MediaFlight, src: String, tier: Tier): MediaImage {
        MediaGates.images.acquire()
        val transfer = MediaTransfer(flight) { MediaGates.images.release() }
        try {
            flight.progress.update { it.copy(started = true) }
            transfer.touch()
            return coroutineScope {
                var stalled = false
                val work = async(Dispatchers.IO) { loadImage(src, tier, transfer) }
                val watch = launch {
                    val tick = (quietMs / 4).coerceAtLeast(1)
                    val clock = IdleClock(tick, System.nanoTime() / 1_000_000, transfer.beats)
                    while (!transfer.done) {
                        delay(tick)
                        val idle = clock.tick(System.nanoTime() / 1_000_000, transfer.beats)
                        if (transfer.done) break
                        if (idle >= quietMs) transfer.giveSlot()
                        if (idle >= stallMs) {
                            stalled = true
                            work.cancel()
                            break
                        }
                    }
                }
                try {
                    work.await()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    if (!stalled) throw e
                    MediaImage.Stalled
                } finally {
                    watch.cancel()
                }
            }
        } finally {
            transfer.giveSlot()
        }
    }

    private suspend fun loadImage(src: String, tier: Tier, transfer: MediaTransfer): MediaImage {
        val side = tier.side
        val bytes = tier.bytes
        var tmp: File? = null
        try {
            val file = File.createTempFile("img", ".part", tmpDir).also { tmp = it; ToolMediaCache.hold(it) }
            val data = parseDataUri(src)
            if (data != null) {
                val type = data.mediaType
                transfer.finished() // nothing to wait for: no network
                if (type !in MediaLimits.IMAGE_TYPES) return MediaImage.Failed
                // Base64 is 4 characters per 3 bytes: refuse before decoding what could not fit.
                if (data.payloadLength.toLong() / 4 * 3 > MediaLimits.MAX_IMAGE_BYTES) return MediaImage.TooLarge
                val fits = try {
                    android.util.Base64InputStream(AsciiInputStream(src, data.payloadStart), Base64.DEFAULT).use { input ->
                        FileOutputStream(file).use { out -> copyBounded(input, out, MediaLimits.MAX_IMAGE_BYTES) }
                    }
                } catch (_: java.io.IOException) {
                    return MediaImage.Failed
                } catch (_: IllegalArgumentException) {
                    return MediaImage.Failed
                }
                if (!fits) return MediaImage.TooLarge
                if (!MediaMagic.matches(file, type)) return MediaImage.Failed
                return decodeKeeping(src, file, side, bytes)
            }
            if (src.startsWith("http://", ignoreCase = true) || src.startsWith("https://", ignoreCase = true)) {
                return proseImage(src, file, side, bytes, transfer) { out -> remote.fetch(src, MediaLimits.MAX_IMAGE_BYTES, out) }
            }
            if (src.startsWith(FILES_ROUTE_PREFIX, ignoreCase = true)) {
                val path = servedFilePath(src) ?: return MediaImage.Failed
                return proseImage(src, file, side, bytes, transfer) { out ->
                    when (val r = files.download(path, MediaLimits.MAX_IMAGE_BYTES, out)) {
                        is com.tether.app.client.FilesResult.Ok -> ToolMediaResult.Ok(r.value, "")
                        is com.tether.app.client.FilesResult.Failed -> if (r.tooLarge) ToolMediaResult.TooLarge else ToolMediaResult.Failed(r.status)
                    }
                }
            }
            val ext = ToolMediaSource.extensionOf(src) ?: return MediaImage.Failed
            if (ext == "mp4") return MediaImage.Failed
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            val result = java.security.DigestOutputStream(FileOutputStream(file), digest).use { out ->
                source.fetch(src, MediaLimits.MAX_IMAGE_BYTES, ProgressSink(out, transfer))
            }
            transfer.finished()
            transfer.noteCut(result)
            return when (result) {
                is ToolMediaResult.Ok -> {
                    val hashed = digest.digest().joinToString("") { "%02x".format(it) }
                    when {
                        hashed != namedSha256(src) -> MediaImage.Failed
                        !MediaMagic.matches(file, ToolMediaSource.CONTENT_TYPE_BY_EXT.getValue(ext)) -> MediaImage.Failed
                        else -> decodeKeeping(src, file, side, bytes)
                    }
                }
                ToolMediaResult.TooLarge -> MediaImage.TooLarge
                is ToolMediaResult.Blocked -> MediaImage.Blocked
                else -> MediaImage.Failed
            }
        } catch (_: java.io.IOException) {
            return MediaImage.Failed
        } finally {
            tmp?.let(ToolMediaCache::deletePart)
        }
    }

    /**
     * ta-coik.58: one prose picture from a source that names no content hash (a served file, a public
     * URL): streamed into [file] under the same byte cap, then it must BE a png / jpeg / gif / webp
     * by its first bytes (the declared type is not trusted) before the bounded decode.
     */
    private suspend fun proseImage(
        src: String,
        file: File,
        side: Int,
        bytes: Long,
        transfer: MediaTransfer,
        fetch: suspend (java.io.OutputStream) -> ToolMediaResult,
    ): MediaImage {
        val result = FileOutputStream(file).use { out -> fetch(ProgressSink(out, transfer)) }
        transfer.finished()
        transfer.noteCut(result)
        return when {
            result == ToolMediaResult.TooLarge -> MediaImage.TooLarge
            result is ToolMediaResult.Blocked -> MediaImage.Blocked
            result !is ToolMediaResult.Ok -> MediaImage.Failed
            MediaMagic.imageType(file) == null -> MediaImage.Failed
            else -> decodeKeeping(src, file, side, bytes)
        }
    }

    /**
     * ta-7qtd: the bounded decode, and for a moving picture its file too: moved into this server's
     * [ToolMediaCache] directory, so the same size bound and sign-out sweep cover it.
     */
    private suspend fun decodeKeeping(src: String, file: File, side: Int, bytes: Long): MediaImage {
        val decoded = MediaGates.decodes.withPermit { decode(file, side, bytes) }
        if (decoded !is MediaImage.Ok || origin == null || !AnimatedPictures.isAnimated(file)) return decoded
        // A decode cannot be cancelled: a sign-out during it has already swept, so nothing is kept after it.
        currentCoroutineContext().ensureActive()
        val dir = ToolMediaCache.dirFor(cacheDir, origin).apply { mkdirs() }
        val kept = File(dir, sha256Hex(src.toByteArray(Charsets.UTF_8)) + ".motion")
        if (!file.renameTo(kept)) return decoded
        ToolMediaCache.evict(dir)
        return decoded.copy(motion = kept)
    }

    /**
     * The whole clip, verified: one [ClipDownload] run to its end (the same engine the inline player
     * reads while it downloads), then its cached file. Not a streaming path and not time-boxed: like the
     * web's `<video>`, a slow clip waits, and only a real error (or a clip that fails the hash / MP4 check) is a
     * failure here.
     */
    override suspend fun video(item: ToolMediaItem): MediaVideo {
        val ext = ToolMediaSource.extensionOf(item.src)
        if (ext != "mp4" || origin == null) return MediaVideo.Failed
        val expected = namedSha256(item.src) ?: return MediaVideo.Failed
        return try {
            MediaGates.clip(expected).withLock {
                withContext(Dispatchers.IO) {
                    val download = ClipDownload(source, cacheDir, origin, item.src, expected)
                    download.run()
                    download.outcome() ?: MediaVideo.Failed
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: OutOfMemoryError) {
            MediaVideo.TooLarge
        } catch (_: Exception) {
            MediaVideo.Failed
        }
    }

    /** A decode tier: the transcript's tile thumbnail, an inline prose picture, the viewer. */
    internal enum class Tier(val key: String, val side: Int, val bytes: Long) {
        Thumb("thumb", MediaLimits.THUMB_SIDE, MediaLimits.THUMB_DECODED_BYTES),
        Prose("prose", MediaLimits.PROSE_SIDE, MediaLimits.PROSE_DECODED_BYTES),
        Full("full", MediaLimits.FULL_SIDE, MediaLimits.FULL_DECODED_BYTES),
    }

    internal companion object {
        const val TMP_DIR = "tool-media-tmp"

        /** Memory-cache key: the sha256 of the source (a data: URI can be megabytes long). */
        fun cacheKey(src: String, tier: Tier): String {
            keysComputed.incrementAndGet()
            return sha256Hex(src.toByteArray(Charsets.UTF_8)) + ":" + tier.key
        }

        fun cacheKey(src: String, full: Boolean): String = cacheKey(src, if (full) Tier.Full else Tier.Thumb)

        /** How many keys were hashed (a test seam: an over-size data: picture must cost none). */
        internal val keysComputed = java.util.concurrent.atomic.AtomicInteger()
    }
}

// --- The inline row ---------------------------------------------------------------------------

/**
 * `.chat-tool-media` (globals.css:5108-5131): a wrapping row, `space-sm` gaps, padded `space-sm
 * space-md` under a `--line` rule ([bare]: the bubble-attachment variant, no padding or rule).
 * Each picture shows at its own size up to the row width and 320dp tall, `--radius-md` corners;
 * a tap opens the viewer. A clip is the web's inline <video controls> (ToolMediaVideo.kt): a tap
 * plays it in the row, its expand key opens the viewer.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ToolMediaRow(items: List<ToolMediaItem>, modifier: Modifier = Modifier, bare: Boolean = false, limit: Int = MediaLimits.MAX_TILES) {
    if (items.isEmpty()) return
    val t = LocalTetherTokens.current
    // ta-coik.68: with a clip registry the viewer is the registry's, hosted by the chat screen (ToolViewerHost):
    // the phone and expanded shells each compose their own transcript, and a lazy one may not compose this row
    // at all after a switch. No registry (previews, tests): this row's own saved index and viewer.
    val registry = LocalToolClips.current
    var localIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    val openIndex: Int? = localIndex
    fun setOpen(index: Int?) {
        if (registry != null && index != null) registry.openViewer(items, index) else localIndex = index
    }
    val line = t.line
    FlowRow(
        modifier
            .fillMaxWidth()
            .then(
                if (bare) {
                    Modifier
                } else {
                    Modifier
                        .drawBehind { drawRect(line, size = androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx())) }
                        .padding(top = 1.dp)
                        .padding(horizontal = t.css.spaceMd, vertical = t.css.spaceSm)
                },
            )
            .testTag("tool-media"),
        horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm),
        verticalArrangement = Arrangement.spacedBy(t.css.spaceSm),
    ) {
        val shown = limit.coerceIn(0, items.size)
        items.take(shown).forEachIndexed { index, item ->
            MediaTile(item, onOpen = { setOpen(index) })
        }
        // At most [limit] tiles load here (the card's share of MAX_TILES); the rest open in the viewer.
        if (items.size > shown) MoreTile(items.size - shown) { setOpen(shown) }
    }
    openIndex?.let { index ->
        if (index in items.indices) {
            MediaLightbox(items, index, onIndexChange = { setOpen(it) }, onClose = { setOpen(null) })
        }
    }
}

/** "+N more": the pictures past the row's tiles, opened in the viewer at the first of them. */
@Composable
private fun MoreTile(count: Int, onOpen: () -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val shape = RoundedCornerShape(t.radiusMd)
    val label = tr("+{count} more", "count" to localeCount(count))
    Box(
        Modifier
            .clip(shape)
            .clickable(role = Role.Button, onClickLabel = tr("View {count} more", "count" to count), onClick = onOpen)
            .semantics { contentDescription = morePicturesLabel(count) }
            .size(44.dp)
            .background(t.tintMd)
            .testTag("tool-media-more"),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = TextStyle(fontFamily = type.ui, fontSize = 11.52.sp), color = t.ink)
    }
}

@Composable
private fun MediaTile(item: ToolMediaItem, onOpen: () -> Unit) {
    val t = LocalTetherTokens.current
    val shape = RoundedCornerShape(t.radiusMd)
    val label = tr("View image full size")
    val clickable = Modifier
        .clip(shape)
        .clickable(role = Role.Button, onClickLabel = label, onClick = onOpen)
        .semantics { contentDescription = label }
    if (item.isVideo) {
        // ta-coik.68: the web's inline <video controls>, plus its expand key (ToolMediaVideo.kt).
        InlineVideo(item, onOpen)
        return
    }
    // A picture that failed (a stalled download) is loaded again by a tap, as a prose one is.
    var attempt by rememberSaveable(item.src) { mutableIntStateOf(0) }
    val image = rememberMediaImage(item, attempt = attempt)
    // v178 (S2, chat-tool-render.tsx:151-156): a stored picture sits in a box reserved from the row's own size (or the default frame) before a byte loads.
    if (item.isFramedPicture) {
        FramedPicture(item, image, clickable, shape, onRetry = { attempt++ })
        return
    }
    when (val state = image) {
        is MediaImage.Ok -> {
            // CSS px = dp: a picture shows at its own size, capped at the row width and 320dp.
            val w = state.bitmap.width.dp
            val h = state.bitmap.height.dp
            MovingImage(
                poster = state.bitmap,
                motion = state.motion,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                // `max-width: 100%; max-height: 320px; object-fit: contain` at the picture's own ratio.
                modifier = clickable.widthIn(max = w).heightIn(max = 320.dp).aspectRatio(w.value / h.value),
            )
        }
        null -> Box(clickable.size(44.dp).background(t.tintXs), contentAlignment = Alignment.Center) {
            SpinningIcon(TetherIcons.Loader, tint = t.muted, size = 14.dp)
        }
        else -> ImageUnavailable(state, clickable = Modifier.clip(shape).retry { attempt++ })
    }
}

/** globals.css:4691-4704 `.chat-tool-media-pic`: the reserved frame's size in dp for a row [maxWidth] wide (`100cqw`); null sizes = `.is-default`. */
internal fun pictureFrameDp(width: Int?, height: Int?, maxWidth: Float): Pair<Float, Float> {
    if (width == null || height == null) return min(maxWidth, DEFAULT_PICTURE_WIDTH) to DEFAULT_PICTURE_HEIGHT
    val w = width.toFloat()
    val h = height.toFloat()
    val pw = min(min(maxWidth, w), DEFAULT_PICTURE_HEIGHT * w / h)
    return max(MIN_PICTURE_SIDE, pw) to max(MIN_PICTURE_SIDE, pw * h / w)
}

/** globals.css:4706: the picture's size in dp inside a [frameW] x [frameH] frame: its natural pixels (1 px = 1 dp) scaled down to fit, never up. */
internal fun pictureShownDp(bitmapW: Int, bitmapH: Int, frameW: Float, frameH: Float): Pair<Float, Float> {
    val w = bitmapW.toFloat()
    val h = bitmapH.toFloat()
    val scale = min(1f, min(frameW / w, frameH / h))
    return w * scale to h * scale
}

internal val ToolMediaItem.isSizedPicture: Boolean get() = width != null && height != null

private const val DEFAULT_PICTURE_WIDTH = 568f
private const val DEFAULT_PICTURE_HEIGHT = 320f
private const val MIN_PICTURE_SIDE = 44f

@Composable
private fun BoxWithFrame(item: ToolMediaItem, state: MediaImage.Ok) {
    // A layout modifier (not BoxWithConstraints, see FramedPicture): the frame's fixed constraints cap the natural size.
    MovingImage(
        poster = state.bitmap,
        motion = state.motion,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = Modifier.layout { measurable, c ->
            val (w, h) = pictureShownDp(state.bitmap.width, state.bitmap.height, c.maxWidth / density, c.maxHeight / density)
            val pw = (w * density).roundToInt().coerceIn(0, c.maxWidth)
            val ph = (h * density).roundToInt().coerceIn(0, c.maxHeight)
            val p = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(pw, ph))
            layout(pw, ph) { p.place(0, 0) }
        },
    )
}

/** The box is fixed before a byte loads and never changes size on load or error (the quiet fill while loading, the picture centred once loaded, the notice in the same box on failure). */
@Composable
private fun FramedPicture(item: ToolMediaItem, state: MediaImage?, clickable: Modifier, shape: RoundedCornerShape, onRetry: () -> Unit) {
    val t = LocalTetherTokens.current
    // A plain layout modifier, not BoxWithConstraints: the bubble measures its children intrinsically, which a subcomposing layout refuses.
    val box = Modifier
        .layout { measurable, c ->
            val maxDp = if (c.hasBoundedWidth) c.maxWidth / density else Float.MAX_VALUE
            val (fw, fh) = pictureFrameDp(item.width, item.height, maxDp)
            val w = (fw * density).roundToInt()
            val h = (fh * density).roundToInt()
            val p = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(w, h))
            layout(w, h) { p.place(0, 0) }
        }
        .testTag("tool-media-frame")
    when (state) {
        // globals.css:4706-4707: the picture keeps its natural size and is only scaled DOWN into the frame (max-width/max-height 100%);
        // top-left in the default frame (`.is-default`, position:absolute top:0 left:0), centred in a sized one (`.is-sized`, flex centre).
        is MediaImage.Ok -> Box(box.then(clickable), contentAlignment = if (item.isSizedPicture) Alignment.Center else Alignment.TopStart) {
            BoxWithFrame(item, state)
        }
        null -> Box(box.then(clickable).background(t.tintXs), contentAlignment = Alignment.Center) {
            SpinningIcon(TetherIcons.Loader, tint = t.muted, size = 14.dp)
        }
        else -> Box(box.clip(shape).background(t.tintXs).retry(onRetry), contentAlignment = Alignment.Center) { ImageUnavailable(state, clickable = Modifier) }
    }
}

private fun Modifier.retry(onRetry: () -> Unit): Modifier = clickable(role = Role.Button, onClickLabel = tr("Try again"), onClick = onRetry)

@Composable
private fun ImageUnavailable(state: MediaImage, clickable: Modifier) = when (state) {
    MediaImage.Blocked -> MediaUnavailable(MediaCopy.BLOCKED, clickable, detail = MediaCopy.BLOCKED_DETAIL)
    MediaImage.TooLarge -> MediaUnavailable(MediaCopy.IMAGE_TOO_LARGE, clickable)
    else -> MediaUnavailable(MediaCopy.IMAGE_UNAVAILABLE, clickable)
}

/** [plain]: no tint behind it (a clip's box draws its own surface); [icon]: the glyph for the kind of media. */
@Composable
internal fun MediaUnavailable(
    text: String,
    clickable: Modifier,
    detail: String? = null,
    icon: androidx.compose.ui.graphics.vector.ImageVector = TetherIcons.FileImage,
    plain: Boolean = false,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Row(
        clickable.then(if (plain) Modifier else Modifier.background(t.tintXs)).padding(horizontal = t.css.spaceSm, vertical = t.css.spaceXs),
        verticalAlignment = if (detail == null) Alignment.CenterVertically else Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(t.css.spaceXs),
    ) {
        Icon(icon, contentDescription = null, tint = t.muted, modifier = Modifier.size(14.dp))
        if (detail == null) {
            Text(text, style = TextStyle(fontFamily = type.ui, fontSize = 11.52.sp), color = t.muted)
        } else {
            Column(Modifier.widthIn(max = 280.dp)) {
                Text(text, style = TextStyle(fontFamily = type.ui, fontSize = 11.52.sp), color = t.ink)
                Text(detail, style = TextStyle(fontFamily = type.ui, fontSize = 11.52.sp), color = t.muted)
            }
        }
    }
}

/** Null while loading; the loader's answer after. No loader (a preview) stays null. */
@Composable
internal fun rememberMediaImage(
    item: ToolMediaItem,
    full: Boolean = false,
    prose: Boolean = false,
    attempt: Int = 0,
    progress: MutableStateFlow<MediaProgress?>? = null,
): MediaImage? {
    val loader = LocalToolMediaLoader.current
    val state by produceState<MediaImage?>(initialValue = null, item.src, loader, full, prose, attempt) {
        // Tried again (a tap): back to the waiting box, never the old failure while it runs.
        if (value !is MediaImage.Ok) value = null
        value = when {
            !prose -> loader?.image(item, full)
            progress != null -> loader?.prose(item, progress)
            else -> loader?.prose(item)
        }
    }
    return state
}

// --- The viewer --------------------------------------------------------------------------------

private const val MIN_SCALE = 1f
private const val MAX_SCALE = 6f
private fun clampScale(value: Float) = min(MAX_SCALE, max(MIN_SCALE, value))

/** "100%" (`Math.round(scale * 100)%`). */
internal fun zoomLabel(scale: Float): String = "${(scale * 100).roundToInt()}%"

/**
 * `MediaLightbox` (chat-tool-render.tsx:179-368, globals.css:5160-5237): a full-screen `--graphite`
 * viewer. Toolbar (images): zoom out / % / zoom in / reset, then close; prev/next while there is
 * somewhere to go. Pinch zooms (1×–6×), a drag pans once zoomed, a double tap toggles 1× / 2×, a
 * tap on the empty stage or Back closes. Changing item resets the zoom.
 */
@Composable
internal fun MediaLightbox(
    items: List<ToolMediaItem>,
    index: Int,
    onIndexChange: (Int) -> Unit,
    onClose: () -> Unit,
    /** The window's system bars and cutout: the viewer draws edge to edge, so its toolbar must stay clear of them. */
    insets: WindowInsets = WindowInsets.safeDrawing,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val item = items[index]
    val saver = LocalToolMediaSaver.current
    var scale by remember(index) { mutableFloatStateOf(1f) }
    var offset by remember(index) { mutableStateOf(Offset.Zero) }
    val canPrev = index > 0
    val canNext = index < items.size - 1
    fun zoomBy(factor: Float) {
        scale = clampScale(scale * factor)
        if (scale == MIN_SCALE) offset = Offset.Zero
    }
    // ta-7qtd: the pictures behind the viewer stop while it covers them.
    DisposableEffect(Unit) {
        PictureCover.count++
        onDispose { PictureCover.count-- }
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        CompositionLocalProvider(LocalAbovePictureCover provides true) {
        Column(
            Modifier
                .fillMaxSize()
                .background(t.graphite)
                // The dialog is edge to edge (decorFitsSystemWindows = false): without this the Close key sat UNDER the
                // status bar, which takes the touches there, and a tap on Close never reached it (device finding).
                .windowInsetsPadding(insets)
                .semantics { contentDescription = if (item.isVideo) tr("Video viewer") else tr("Image viewer") }
                .testTag("media-lightbox"),
        ) {
            val line = t.line
            Row(
                Modifier
                    .fillMaxWidth()
                    .drawBehind { drawRect(line, topLeft = Offset(0f, size.height - 1.dp.toPx()), size = androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx())) }
                    .padding(horizontal = t.css.spaceMd, vertical = t.css.spaceSm),
                horizontalArrangement = Arrangement.spacedBy(t.css.spaceXs, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!item.isVideo) {
                    ViewerKey(TetherIcons.ZoomOut, tr("Zoom out"), enabled = scale > MIN_SCALE) { zoomBy(1 / 1.4f) }
                    Text(
                        zoomLabel(scale),
                        style = TextStyle(fontFamily = type.mono, fontSize = 11.52.sp, textAlign = TextAlign.Center),
                        color = t.muted,
                        modifier = Modifier.widthIn(min = 51.2.dp).padding(horizontal = t.css.spaceXs),
                    )
                    ViewerKey(TetherIcons.ZoomIn, tr("Zoom in"), enabled = scale < MAX_SCALE) { zoomBy(1.4f) }
                    ViewerKey(TetherIcons.RotateCcw, tr("Reset zoom"), enabled = scale > MIN_SCALE) {
                        scale = MIN_SCALE
                        offset = Offset.Zero
                    }
                    Spacer(Modifier.size(t.css.spaceMd - t.css.spaceXs))
                }
                if (item.isVideo && saver != null) ViewerKey(TetherIcons.Download, tr("Download"), enabled = true) { saver.save(item) }
                ViewerKey(TetherIcons.X, tr("Close"), enabled = true, onClick = onClose)
            }
            if (item.isVideo) saver?.Status(item, Modifier.fillMaxWidth().padding(horizontal = t.css.spaceMd))
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .pointerInput(Unit) { detectTapGestures(onTap = { onClose() }) }
                    .padding(t.css.spaceLg),
                contentAlignment = Alignment.Center,
            ) {
                if (item.isVideo) {
                    ViewerVideo(item)
                } else {
                    var attempt by remember(index) { mutableIntStateOf(0) }
                    val image = rememberMediaImage(item, full = true, attempt = attempt)
                    when (image) {
                        is MediaImage.Ok -> MovingImage(
                            poster = image.bitmap,
                            motion = image.motion,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(index) {
                                    detectTapGestures(
                                        onDoubleTap = {
                                            scale = if (scale > MIN_SCALE) MIN_SCALE else 2f
                                            offset = Offset.Zero
                                        },
                                    )
                                }
                                .pointerInput(index) {
                                    detectTransformGestures { _, pan, zoom, _ ->
                                        val next = clampScale(scale * zoom)
                                        scale = next
                                        offset = if (next == MIN_SCALE) Offset.Zero else offset + pan
                                    }
                                }
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                    translationX = offset.x
                                    translationY = offset.y
                                },
                        )
                        null -> SpinningIcon(TetherIcons.Loader, tint = t.muted, size = 18.dp)
                        else -> ImageUnavailable(image, Modifier.retry { attempt++ })
                    }
                }
                if (canPrev) {
                    NavKey(TetherIcons.ChevronLeft, tr("Previous media"), Modifier.align(Alignment.CenterStart)) { onIndexChange(index - 1) }
                }
                if (canNext) {
                    NavKey(TetherIcons.ChevronRight, tr("Next media"), Modifier.align(Alignment.CenterEnd)) { onIndexChange(index + 1) }
                }
            }
        }
        }
    }
}

@Composable
private fun ViewerKey(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    val t = LocalTetherTokens.current
    Box(
        Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(t.radiusSm))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (enabled) t.muted else t.faint, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun NavKey(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    val t = LocalTetherTokens.current
    Box(
        modifier
            .size(44.dp)
            .clip(RoundedCornerShape(t.radiusSm))
            .background(t.scrim)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(22.dp))
    }
}

// --- v122 spawned-run media ---------------------------------------------------------------------

/**
 * One source's pictures on a spawned run (subagent-runs.tsx `SpawnedRunMedia`, issue #190):
 * `SpawnedRunProjection.media` filtered to [source] ("input" = handed to the child at spawn,
 * "viewed" = recovered from its rollout), as tool-media items, plus their non-empty labels.
 */
internal fun spawnedRunMedia(media: com.tether.app.protocol.tree.JsValue?, source: String): Pair<List<ToolMediaItem>, List<String>> {
    val items = (media as? com.tether.app.protocol.tree.JsArr)
        ?.filter { asString((it as? com.tether.app.protocol.tree.JsObj)?.get("source")) == source }
        ?: emptyList()
    val labels = items.mapNotNull { asString((it as com.tether.app.protocol.tree.JsObj)["label"])?.takeIf(String::isNotEmpty) }
    return extractToolMedia(com.tether.app.protocol.tree.JsArr.of(items)) to labels
}

/**
 * `.subrun-media`: a "<heading> · N" chip (its labels — the file names — as the accessible name,
 * the web's `title`) over the same [ToolMediaRow] and viewer tool results use. Nothing for no
 * pictures. The spawned-run panel that hosts it is T6.4's.
 */
@Composable
fun SpawnedRunMedia(media: com.tether.app.protocol.tree.JsValue?, source: String, heading: String, modifier: Modifier = Modifier) {
    val (items, labels) = remember(media, source) { spawnedRunMedia(media, source) }
    if (items.isEmpty()) return
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val pill = RoundedCornerShape(999.dp)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(t.css.spaceXs)) {
        Text(
            "$heading · ${items.size}",
            style = TextStyle(fontFamily = type.ui, fontSize = 10.88.sp),
            color = t.muted,
            modifier = Modifier
                .background(t.tintXs, pill)
                .border(1.dp, t.line, pill)
                .padding(horizontal = 8.dp, vertical = 2.dp)
                .semantics { contentDescription = (listOf("$heading · ${items.size}") + labels).joinToString("\n") },
        )
        ToolMediaRow(items, bare = true)
    }
}

internal fun morePicturesLabel(count: Int): String = trn(count, "+{n} more pictures", "+{n} more pictures", "n" to localeCount(count))
