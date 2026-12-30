package com.tether.app.ui.files

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import com.tether.app.client.EditOpen
import com.tether.app.client.EditViewOnly
import com.tether.app.client.FileEditCopy
import com.tether.app.client.FilesCopy
import com.tether.app.client.FilesResult
import com.tether.app.client.MAX_EDIT_BYTES
import com.tether.app.client.Utf8Stream
import com.tether.app.client.WorkspaceFileEntry
import com.tether.app.client.WorkspaceFiles
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.files.edit.FileEditorState
import com.tether.app.ui.video.VideoPhase
import com.tether.app.ui.video.VideoPlayer
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** D3-27 (file-viewer.tsx `ViewerRequest`): the file a chat mention opens, and the line it named. */
data class FileViewerRequest(
    val path: String,
    val line: Int? = null,
    val col: Int? = null,
    val lineEnd: Int? = null,
    /** The path is only a guess under the session folder (the error copy says so). */
    val relative: Boolean = false,
)

enum class ViewerKind { Image, Video, Audio, Text, Other }

/** file-viewer.tsx `Probe`. */
sealed interface ViewerProbe {
    data object Loading : ViewerProbe
    data object Empty : ViewerProbe
    data object Network : ViewerProbe
    data class Error(val status: Int?, val message: String) : ViewerProbe
    data class Image(val size: Long) : ViewerProbe
    data class Other(val size: Long) : ViewerProbe
    data class Binary(val size: Long) : ViewerProbe
    data class Text(val size: Long, val text: String, val truncated: Boolean, val notUtf8: Boolean) : ViewerProbe
}

/** The pure rules of the viewer sheet (file-viewer.tsx 49-87, 400-409, 515-524), so they are testable without a screen. */
object FileViewerRules {
    const val MAX_TEXT_BYTES = 1_048_576

    fun basename(path: String): String = path.substring(path.lastIndexOf('/') + 1)

    /** `extensionOf`: a leading dot or a trailing dot is no extension. */
    fun extension(name: String): String {
        val dot = name.lastIndexOf('.')
        return if (dot <= 0 || dot == name.length - 1) "" else name.substring(dot + 1).lowercase(Locale.ROOT)
    }

    fun kindOf(name: String): ViewerKind {
        val ext = extension(name)
        return when {
            ext in FileKinds.IMAGE_EXTENSIONS -> ViewerKind.Image
            ext in FileKinds.VIDEO_EXTENSIONS -> ViewerKind.Video
            ext in FileKinds.AUDIO_EXTENSIONS -> ViewerKind.Audio
            ext in FileKinds.TEXT_EXTENSIONS || name.lowercase(Locale.ROOT) in FileKinds.TEXT_FILENAMES || ext.isEmpty() -> ViewerKind.Text
            else -> ViewerKind.Other
        }
    }

    /** svg and html also offer the sandboxed preview page (GH #339). */
    fun hasSandboxPreview(name: String): Boolean = extension(name) in setOf("svg", "html", "htm")

    fun kindWord(name: String, kind: ViewerKind): String {
        val ext = extension(name)
        return when {
            ext == "svg" -> tr("SVG image")
            ext == "html" || ext == "htm" -> tr("HTML source")
            kind == ViewerKind.Image -> tr("Image")
            kind == ViewerKind.Video -> tr("Video")
            kind == ViewerKind.Audio -> tr("Audio")
            kind == ViewerKind.Text -> tr("Text")
            ext.isNotEmpty() -> tr("{ext} file", "ext" to ext.uppercase(Locale.ROOT))
            else -> tr("File")
        }
    }

    /** `lineLabel`. */
    fun lineLabel(req: FileViewerRequest): String? {
        val line = req.line ?: return null
        return when {
            req.lineEnd != null && req.lineEnd != line -> tr("Lines {line}–{end}", "line" to line, "end" to req.lineEnd)
            req.col != null -> tr("Line {line}, column {column}", "line" to line, "column" to req.col)
            else -> tr("Line {line}", "line" to line)
        }
    }

    /** `lineCount`: no trailing empty line; the viewer prints it WITHOUT digit grouping (the browser's preview groups). */
    fun lineCount(text: String): Int {
        if (text.isEmpty()) return 0
        val n = text.split('\n').size
        return if (text.endsWith("\n")) n - 1 else n
    }

    /** The meta line under the title. */
    fun meta(req: FileViewerRequest, probe: ViewerProbe, dims: Pair<Int, Int>? = null): String {
        val name = basename(req.path)
        val kind = kindOf(name)
        var meta = kindWord(name, kind)
        when (probe) {
            is ViewerProbe.Image -> meta += " · ${FileFormat.size(probe.size)}"
            is ViewerProbe.Text -> meta += " · ${FileFormat.size(probe.size)}"
            is ViewerProbe.Other -> meta += " · ${FileFormat.size(probe.size)}"
            is ViewerProbe.Binary -> meta = tr("File · {size}", "size" to FileFormat.size(probe.size))
            else -> Unit
        }
        if (probe is ViewerProbe.Binary) return meta
        if (probe is ViewerProbe.Empty) meta += " · 0 B"
        if (probe is ViewerProbe.Image && dims != null) meta += " · ${dims.first} × ${dims.second}"
        if (probe is ViewerProbe.Text) {
            if (!probe.truncated) meta += " · ${FilesPhrases.metaLines(lineCount(probe.text))}"
            lineLabel(req)?.let { meta += " · $it" }
        }
        return meta
    }

    /** `probe()` for a 200/206 text body: the bytes read so far and the file's total length. */
    fun textProbe(bytes: ByteArray, size: Long?): ViewerProbe {
        val total = size ?: bytes.size.toLong()
        if (total == 0L || bytes.isEmpty()) return ViewerProbe.Empty
        if (bytes.take(8192).any { it == 0.toByte() }) return ViewerProbe.Binary(total)
        val cut = if (bytes.size > MAX_TEXT_BYTES) bytes.copyOf(MAX_TEXT_BYTES) else bytes
        var text = String(cut, Charsets.UTF_8)
        val truncated = total > MAX_TEXT_BYTES
        // A strict decode says "not UTF-8"; a cut in the middle of a character passes (the web's `stream: truncated`).
        val notUtf8 = if (truncated) !Utf8Stream.isValid(cut) else !strictValid(cut)
        if (truncated) {
            val at = text.lastIndexOf('\n')
            if (at > 0) text = text.substring(0, at + 1)
        }
        return ViewerProbe.Text(total, text, truncated, notUtf8)
    }

    private fun strictValid(bytes: ByteArray): Boolean = try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
            .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
            .decode(java.nio.ByteBuffer.wrap(bytes))
        true
    } catch (_: java.nio.charset.CharacterCodingException) {
        false
    }
}

/**
 * D3-27: the file viewer bottom sheet opened from a file mention in chat (components/file-viewer.tsx). One probe per open
 * (and per Try again / editor close); Open preview mints the sandboxed page URL and hands it to [openUrl] (never logged).
 */
@Stable
class FileViewerState(
    private val files: WorkspaceFiles,
    private val platform: BrowserPlatform,
    private val scope: CoroutineScope,
    saves: FileSaves? = null,
) {
    /** Save to device runs here, so it outlives the sheet. */
    internal val saves: FileSaves = saves ?: FileSaves(scope)

    init {
        // While the sheet is on a file it says how that file's save ended.
        this.saves.watch("viewer") { request?.path == it }
    }

    var request by mutableStateOf<FileViewerRequest?>(null)
        private set
    var probe by mutableStateOf<ViewerProbe>(ViewerProbe.Loading)
        private set
    var image by mutableStateOf<ImageBitmap?>(null)
        private set
    var imageMotion by mutableStateOf<java.io.File?>(null)
        private set
    var svg by mutableStateOf<ParsedSvg?>(null)
        private set
    var imageFailed by mutableStateOf(false)
        private set

    /** A line under the meta: the server's edit refusal, or an Open preview refusal. */
    var notice by mutableStateOf("")
        private set
    var editor by mutableStateOf<FileEditorState?>(null)
        private set
    var copied by mutableStateOf(false)
        private set
    /** The video or audio file's player, released with the sheet. It streams by Range reads and starts only when asked. */
    var player by mutableStateOf<VideoPlayer?>(null)
        private set

    /** The video fills the whole window. */
    var fullscreen by mutableStateOf(false)

    /** The player shown full screen. A stream that failed leaves it, so the sheet can say so. */
    val fullPlayer: VideoPlayer? get() = player?.takeIf { fullscreen && it.phase !is VideoPhase.Failed }

    private var job: Job? = null
    private var editRefusal: String? = null

    val isOpen: Boolean get() = request != null
    val path: String get() = request?.path.orEmpty()
    val name: String get() = FileViewerRules.basename(path)
    val kind: ViewerKind get() = FileViewerRules.kindOf(name)

    val dims: Pair<Int, Int>? get() = image?.let { it.width to it.height }
    val meta: String get() = request?.let { FileViewerRules.meta(it, probe, dims) }.orEmpty()

    /** The 1-based line range to light up, or null. */
    val target: IntRange? get() = request?.line?.let { it..(request?.lineEnd?.takeIf { end -> end >= it } ?: it) }

    fun open(req: FileViewerRequest) {
        request = req
        notice = ""
        editRefusal = null
        probeNow()
    }

    fun close() {
        job?.cancel()
        editor?.cancel()
        editor = null
        request = null
        releasePlayer()
        image = null
        dropMotion()
        svg = null
        imageFailed = false
        copied = false
        notice = ""
        probe = ViewerProbe.Loading
    }

    /** ta-7qtd: a moving picture's copy goes with the picture that played from it. */
    private fun dropMotion() {
        imageMotion?.delete()
        imageMotion = null
    }

    /** Try again (network) and the re-read after the editor closes. */
    fun retry() = probeNow()

    private fun probeNow() {
        val req = request ?: return
        job?.cancel()
        probe = ViewerProbe.Loading
        releasePlayer()
        image = null
        dropMotion()
        svg = null
        imageFailed = false
        val wantsText = kind == ViewerKind.Text
        job = scope.launch {
            val result = files.readRange(req.path, 0, if (wantsText) FileViewerRules.MAX_TEXT_BYTES else 1, serverWords = true)
            if (request != req) return@launch
            probe = when (result) {
                is FilesResult.Failed -> when {
                    result.unreachable -> ViewerProbe.Network
                    result.status == null -> ViewerProbe.Error(null, result.message)
                    else -> ViewerProbe.Error(result.status, result.message)
                }
                is FilesResult.Ok -> {
                    val size = result.value.total
                    if (wantsText) {
                        FileViewerRules.textProbe(result.value.bytes, size)
                    } else if (size == 0L) {
                        ViewerProbe.Empty
                    } else if (kind == ViewerKind.Image) {
                        ViewerProbe.Image(size ?: 0)
                    } else {
                        ViewerProbe.Other(size ?: 0)
                    }
                }
            }
            if (probe is ViewerProbe.Image) loadPicture(req)
            // A failure shows as the player's Failed phase, so there is nothing to do on the callback.
            if (probe is ViewerProbe.Other && (kind == ViewerKind.Video || kind == ViewerKind.Audio)) {
                player = platform.openVideo(files, entryOf()) {}
            }
        }
    }

    private fun releasePlayer() {
        fullscreen = false
        player?.release()
        player = null
    }

    private suspend fun loadPicture(req: FileViewerRequest) {
        val entry = entryOf()
        if (FileKinds.isSvg(entry.name)) {
            when (val r = platform.loadSvg(files, entry)) {
                is SvgLoad.Ok -> if (request == req) svg = r.svg
                is SvgLoad.Failed -> if (request == req) imageFailed = true
            }
        } else {
            when (val r = platform.loadImage(files, entry)) {
                is ImageLoad.Ok -> if (request == req) {
                    image = r.image
                    imageMotion = r.motion
                } else {
                    r.motion?.delete()
                }
                is ImageLoad.Failed -> if (request == req) imageFailed = true
            }
        }
    }

    fun svgDrawFailed(shown: ParsedSvg) {
        if (svg === shown) imageFailed = true
    }

    private fun sizeOf(): Long = when (val p = probe) {
        is ViewerProbe.Text -> p.size
        is ViewerProbe.Image -> p.size
        is ViewerProbe.Other -> p.size
        is ViewerProbe.Binary -> p.size
        else -> 0L
    }

    /** The entry the browser's helpers (Save to device, the editor) take. */
    fun entryOf(): WorkspaceFileEntry = WorkspaceFileEntry(name, path, sizeOf(), 0.0, false)

    // --- Footer ---

    /** The reason Edit is not offered (FileEditCopy.viewOnly, or the server's refusal), shown first among the notices. */
    val viewOnlyReason: String?
        get() {
            val p = probe
            return editRefusal
                ?: if (p is ViewerProbe.Text && p.size > MAX_EDIT_BYTES) FileEditCopy.viewOnly(EditViewOnly.TooLarge)
                else if (p is ViewerProbe.Text && p.notUtf8) FileEditCopy.viewOnly(EditViewOnly.NotUtf8)
                else null
        }

    val canEdit: Boolean
        get() = kind == ViewerKind.Text && (probe is ViewerProbe.Empty || (probe is ViewerProbe.Text && viewOnlyReason == null))

    val canPreview: Boolean get() = FileViewerRules.hasSandboxPreview(name)

    /** The footer shows for image / text / binary / empty / other; not while loading, on an error or offline. */
    val footerShown: Boolean get() = probe !is ViewerProbe.Loading && probe !is ViewerProbe.Error && probe !is ViewerProbe.Network

    /** The notices over the body, in order (file-viewer.tsx notices). */
    val notices: List<String>
        get() {
            val out = ArrayList<String>()
            viewOnlyReason?.let(out::add)
            val p = probe
            val req = request
            if (p is ViewerProbe.Text && p.truncated) {
                out += FilesPhrases.truncated(FileFormat.size(p.size), canEdit)
            }
            if (p is ViewerProbe.Text && req?.line != null) {
                val shownLines = FileViewerRules.lineCount(p.text)
                if (p.truncated && req.line > shownLines) out += tr("Line {line} is past the first 1 MB shown.", "line" to req.line)
                else if (!p.truncated && req.line > shownLines) out += FilesPhrases.pastEnd(req.line, shownLines)
            }
            if (notice.isNotEmpty()) out += notice
            return out
        }

    // --- Open preview (D3-28) ---

    /**
     * Mints the sandboxed page and opens it through [openUrl]. The URL carries a bearer token: it goes to [openUrl] and nowhere
     * else (never logged, never kept). A refusal shows the server's words as a notice line.
     */
    fun openPreview(openUrl: (String) -> Unit) {
        if (!canPreview) return
        notice = ""
        scope.launch {
            when (val r = files.previewLocation(path)) {
                is FilesResult.Ok -> openUrl(r.value)
                is FilesResult.Failed -> notice = if (r.unreachable) NETWORK_TITLE else r.message
            }
        }
    }

    // --- Edit ---

    fun openEditor() {
        if (!canEdit) return
        editor?.cancel()
        val opening = FileEditorState(
            files, path, name, sizeOf(), scope,
            onRefused = { refused ->
                editor = null
                when (refused) {
                    is EditOpen.ViewOnly -> editRefusal = refused.notice
                    is EditOpen.Gone -> notice = refused.message
                    else -> Unit
                }
            },
        )
        editor = opening
        opening.open()
    }

    /** Back from the editor: the sheet reads the file again so it shows the saved bytes. */
    fun closeEditor() {
        val closing = editor ?: return
        editor = null
        closing.cancel()
        if (closing.everSaved) probeNow()
    }

    /** Download: Save to device (the system create-document picker chose [target] for [entry]). */
    fun saveTo(target: android.net.Uri, entry: WorkspaceFileEntry = entryOf()) {
        val job = saves.start(platform, files, entry, target)
        scope.launch {
            val result = job.await().getOrThrow()
            val line = when (result) {
                is FilesResult.Failed -> result.message
                is FilesResult.Ok -> tr("Saved to “{name}”.", "name" to LocalNames.safe(platform.savedName(target) ?: FileViewerRules.basename(entry.path)))
            }
            if (request?.path == entry.path) notice = line
        }
    }

    fun markCopied(on: Boolean) {
        copied = on
    }

    companion object {
        val NETWORK_TITLE: String get() = tr("Tether could not be reached")
    }
}
