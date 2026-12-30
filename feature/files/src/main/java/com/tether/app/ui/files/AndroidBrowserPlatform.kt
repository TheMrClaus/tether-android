package com.tether.app.ui.files

import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.media.AnimatedPictures
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.FileProvider
import com.tether.app.client.DeclaredLengthSink
import com.tether.app.client.FilesCopy
import com.tether.app.client.FilesResult
import com.tether.app.client.WorkspaceFileEntry
import com.tether.app.client.WorkspaceFiles
import com.tether.app.ui.video.MediaVideoPlayer
import com.tether.app.ui.video.VideoPlayer
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext

/**
 * The document the user chose in the system "create document" picker, behind a seam (the real one
 * is the ContentResolver; tests pass their own). Every call may throw anything a provider throws.
 */
interface DocumentTarget {
    /** The document's current size, null when the provider does not say. */
    fun sizeOf(uri: Uri): Long?

    /** The name the document has (the one typed in the save dialog), null when the provider does not say. */
    fun nameOf(uri: Uri): String? = null
    fun openForWrite(uri: Uri, truncate: Boolean): OutputStream
    fun delete(uri: Uri)

    /** Keep the right to the document past the activity that got it, until [release]. */
    fun hold(uri: Uri) {}
    fun release(uri: Uri) {}
}

class ResolverDocuments(private val resolver: ContentResolver) : DocumentTarget {
    override fun sizeOf(uri: Uri): Long? =
        resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            cursor.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !cursor.isNull(it) }?.let(cursor::getLong)
        }

    override fun nameOf(uri: Uri): String? =
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 && !cursor.isNull(it) }?.let(cursor::getString)
        }

    override fun openForWrite(uri: Uri, truncate: Boolean): OutputStream =
        resolver.openOutputStream(uri, if (truncate) "wt" else "w") ?: throw IOException("the provider gave no stream")

    override fun delete(uri: Uri) {
        DocumentsContract.deleteDocument(resolver, uri)
    }

    override fun hold(uri: Uri) = resolver.takePersistableUriPermission(uri, GRANT)

    override fun release(uri: Uri) = resolver.releasePersistableUriPermission(uri, GRANT)

    private companion object {
        const val GRANT = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    }
}

/** Writes a download into the chosen document, opening it at the first byte, and counts how far it is. */
private class SaveSink(private val open: () -> OutputStream, private val onProgress: (Int?) -> Unit) : OutputStream(), DeclaredLengthSink {
    private var out: OutputStream? = null
    private var length = 0L
    private var written = 0L
    private var last: Int? = null
    var writeError: Exception? = null
        private set
    val opened: Boolean get() = out != null

    override fun declaredLength(bytes: Long) {
        length = bytes
        if (bytes > 0) report(0)
    }

    override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

    override fun write(b: ByteArray, off: Int, len: Int) {
        guard { stream().write(b, off, len) }
        written += len
        if (length > 0) report((written * 100 / length).toInt().coerceIn(0, 100))
    }

    /** The whole file is in: an empty one is still a document, and a failed close is a failed save. */
    fun finish() = guard {
        stream().close()
    }

    fun closeQuietly() {
        runCatching { out?.close() }
    }

    private fun stream(): OutputStream = out ?: open().also { out = it }

    private fun report(percent: Int) {
        if (percent == last) return
        last = percent
        onProgress(percent)
    }

    private inline fun guard(block: () -> Unit) {
        try {
            block()
        } catch (e: IOException) {
            writeError = e
            throw e
        } catch (e: RuntimeException) {
            writeError = e
            throw e
        }
    }
}

/**
 * The real [BrowserPlatform]. Every byte comes through [WorkspaceFiles.download] (streamed); previews and
 * shares go through the app cache ([FileCache]), Save writes straight into the document the user chose. Nothing is ever written to a path derived from a server-supplied name, and no
 * provider, decoder or I/O failure escapes as an exception: each is an error result.
 */
class AndroidBrowserPlatform(
    private val context: Context,
    private val documents: DocumentTarget = ResolverDocuments(context.contentResolver),
    private val cache: FileCache = FileCache(context.cacheDir),
    /** Runs a sweep off the main thread (tests run it inline). */
    private val background: (() -> Unit) -> Unit = FileCache::sweepInBackground,
    /** The content URI the share sheet gets (the provider's grant); a seam only for tests. */
    private val uriFor: (File) -> Uri = { file -> FileProvider.getUriForFile(context, FileCache.authority(context), file) },
) : BrowserPlatform {

    /** Shared copies made but not yet handed to the share sheet, by id (their directory). */
    private val unclaimed = ConcurrentHashMap<String, File>()

    /** Documents that held something before and were left part-written, until [takeIncomplete] asks. */
    private val incomplete: MutableSet<Uri> = ConcurrentHashMap.newKeySet()

    /**
     * The web's `<img>` has no size cap, so neither does this: the file streams to a scratch copy on
     * disk (no byte limit; a full disk is an I/O failure) and is decoded from there, sampled down to
     * fit the memory bounds ([BoundedImages]) rather than refused. Any failure is "could not be displayed".
     */
    override suspend fun loadImage(files: WorkspaceFiles, entry: WorkspaceFileEntry): ImageLoad {
        var kept: File? = null
        var delivered = false
        try {
            return decodeImage(files, entry) { kept = it }.also { delivered = true }
        } finally {
            // Cancelled after the decode, the answer is dropped on the way back: its copy goes with it.
            if (!delivered) kept?.delete()
        }
    }

    private suspend fun decodeImage(files: WorkspaceFiles, entry: WorkspaceFileEntry, keeping: (File) -> Unit): ImageLoad = withContext(Dispatchers.IO) {
        var scratch: File? = null
        var moving = false
        try {
            val file = cache.newScratch().also { scratch = it }
            val result = file.outputStream().use { out -> files.download(entry.path, Long.MAX_VALUE, out) }
            when (result) {
                is FilesResult.Failed -> ImageLoad.Failed(FileBrowserState.IMAGE_ERROR)
                is FilesResult.Ok -> when (val decoded = BoundedImages.decode(file)) {
                    is Decoded.Ok -> {
                        moving = file.length() <= AnimatedPictures.MAX_PLAY_BYTES && AnimatedPictures.isAnimated(file)
                        if (moving) keeping(file)
                        ImageLoad.Ok(decoded.bitmap.asImageBitmap(), file.takeIf { moving })
                    }
                    Decoded.Failed -> ImageLoad.Failed(FileBrowserState.IMAGE_ERROR)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            ImageLoad.Failed(FileBrowserState.IMAGE_ERROR)
        } catch (_: RuntimeException) {
            ImageLoad.Failed(FileBrowserState.IMAGE_ERROR)
        } finally {
            // A still picture keeps only its bitmap, so the copy goes at once. A moving one (ta-7qtd) plays
            // from the copy, which the cache's own sweeps remove.
            if (!moving) scratch?.delete()
        }
    }

    /**
     * An SVG has no byte cap (the web's `<img>` has none): it streams into a scratch copy and is
     * parsed from there, the copy deleted at once. A file too big to parse is an out-of-memory in the
     * parser, which is "could not be displayed", never a crash.
     */
    override suspend fun loadSvg(files: WorkspaceFiles, entry: WorkspaceFileEntry): SvgLoad = withContext(Dispatchers.IO) {
        var scratch: File? = null
        try {
            val file = cache.newScratch("svg").also { scratch = it }
            val result = file.outputStream().use { out -> files.download(entry.path, Long.MAX_VALUE, out) }
            when (result) {
                is FilesResult.Failed -> SvgLoad.Failed(result.message)
                is FilesResult.Ok -> SvgImages.parse(file)?.let { SvgLoad.Ok(it) } ?: SvgLoad.Failed(FileBrowserState.IMAGE_ERROR)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            SvgLoad.Failed(FileBrowserState.IMAGE_ERROR)
        } catch (_: RuntimeException) {
            SvgLoad.Failed(FileBrowserState.IMAGE_ERROR)
        } finally {
            scratch?.delete()
        }
    }

    override fun openVideo(files: WorkspaceFiles, entry: WorkspaceFileEntry, onFailed: () -> Unit): VideoPlayer =
        MediaVideoPlayer(
            WorkspaceMediaDataSource(files, entry.path),
            CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
            onFailed,
        )

    /**
     * The bytes go straight into [target] as they arrive (no cache copy, no size cap). The document is opened only at
     * the first byte, so a refused request never touches a file the user chose to overwrite. A save that fails or is
     * cancelled deletes only the document the picker created for it (empty before the save). Any other one, or one
     * whose size the provider does not say, stays, and the failure says so.
     */
    override suspend fun saveTo(
        files: WorkspaceFiles,
        entry: WorkspaceFileEntry,
        target: Uri,
        onProgress: (Int?) -> Unit,
    ): FilesResult<Long> = withContext(Dispatchers.IO) {
        val before = try {
            documents.sizeOf(target)
        } catch (_: RuntimeException) {
            null
        }
        val wasEmpty = before == 0L
        incomplete.remove(target)
        val sink = SaveSink({ documents.openForWrite(target, truncate = !wasEmpty) }, onProgress)
        var saved = false
        try {
            val fetched = files.download(entry.path, Long.MAX_VALUE, sink)
            if (fetched is FilesResult.Ok) {
                sink.finish()
                saved = true
                return@withContext fetched
            }
            // The client folds the document's own write error into its failure: ours says what really happened.
            left(sink.writeError?.let { FilesResult.Failed(wordsFor(it)) } ?: fetched as FilesResult.Failed, before, sink.opened)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            left(FilesResult.Failed(wordsFor(e)), before, sink.opened)
        } catch (_: RuntimeException) {
            // SecurityException (grant revoked), IllegalArgumentException / UnsupportedOperationException (mode).
            left(FilesResult.Failed(SAVE_FAILED), before, sink.opened)
        } finally {
            sink.closeQuietly()
            if (!saved && wasEmpty) discard(target)
            if (!saved && !wasEmpty && sink.opened) incomplete.add(target)
        }
    }

    override suspend fun discardEmpty(target: Uri) = withContext(Dispatchers.IO) {
        val size = try {
            documents.sizeOf(target)
        } catch (_: RuntimeException) {
            null
        }
        if (size == 0L) discard(target)
    }

    override fun takeIncomplete(target: Uri): Boolean = incomplete.remove(target)

    override fun holdTarget(target: Uri) {
        // A provider that offers no lasting grant: the activity's own has to do.
        runCatching { documents.hold(target) }
    }

    override fun releaseTarget(target: Uri) {
        runCatching { documents.release(target) }
    }

    override suspend fun savedName(target: Uri): String? = withContext(Dispatchers.IO) {
        try {
            documents.nameOf(target)?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    /** [failed], saying what stays behind when the document was not empty before (or nobody can tell). */
    private fun left(failed: FilesResult.Failed, before: Long?, opened: Boolean): FilesResult.Failed = when {
        before == 0L -> failed
        opened -> failed.copy(message = failed.message + " " + LEFT_INCOMPLETE)
        before == null -> failed.copy(message = failed.message + " " + LEFT_UNKNOWN)
        else -> failed
    }

    private fun wordsFor(error: Throwable): String =
        if (generateSequence(error) { it.cause }.any { it.message?.contains("ENOSPC") == true }) DISK_FULL else SAVE_FAILED

    private fun discard(target: Uri) {
        try {
            documents.delete(target)
        } catch (_: Exception) {
            // Best effort: not every provider can delete.
        }
    }

    override suspend fun shareCopy(files: WorkspaceFiles, entry: WorkspaceFileEntry): FilesResult<ShareReady> = withContext(Dispatchers.IO) {
        if (entry.size > BrowserLimits.MAX_EXPORT_BYTES) return@withContext FilesResult.Failed(FilesCopy.DOWNLOAD_TOO_LARGE, tooLarge = true)
        var dir: File? = null
        var handedOver = false
        try {
            val file = cache.newShareFile(entry.name)
            val parent = checkNotNull(file.parentFile)
            dir = parent
            // Tracked from the start: a copy whose result is lost to a cancellation is still found.
            unclaimed[parent.path] = parent
            val result = file.outputStream().use { out -> files.download(entry.path, BrowserLimits.MAX_EXPORT_BYTES, out) }
            when (result) {
                is FilesResult.Failed -> result
                is FilesResult.Ok -> {
                    val uri = uriFor(file)
                    handedOver = true
                    FilesResult.Ok(ShareReady(uri, mimeFor(file), file.name, parent.path))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            FilesResult.Failed(SHARE_FAILED)
        } catch (_: RuntimeException) {
            FilesResult.Failed(SHARE_FAILED)
        } finally {
            if (!handedOver) {
                dir?.let {
                    unclaimed.remove(it.path)
                    it.deleteRecursively()
                }
            }
        }
    }

    /** The share sheet has it: its window starts now, and only an expiry sweep removes it. */
    override fun claimShare(share: ShareReady) {
        val now = System.currentTimeMillis()
        unclaimed.remove(share.id)?.walkTopDown()?.forEach { it.setLastModified(now) }
    }

    override fun discardShare(share: ShareReady) {
        unclaimed.remove(share.id)?.let { dir -> background { dir.deleteRecursively() } }
    }

    override fun discardUnclaimedShares() {
        val dirs = unclaimed.keys.toList().mapNotNull { unclaimed.remove(it) }
        if (dirs.isNotEmpty()) background { dirs.forEach { it.deleteRecursively() } }
    }

    override fun sweep(mode: SweepMode) {
        background {
            when (mode) {
                SweepMode.Expired -> cache.sweepExpired()
                SweepMode.All -> cache.sweepAll()
            }
        }
    }

    companion object {
        val SAVE_FAILED: String get() = tr("The file could not be saved.")
        val DISK_FULL: String get() = tr("There is not enough space on this device.")
        val LEFT_INCOMPLETE: String get() = tr("The file you chose was not deleted and may be incomplete.")
        val LEFT_UNKNOWN: String get() = tr("The file you chose was not deleted and may be empty.")
        val SHARE_FAILED: String get() = tr("The file could not be prepared for sharing.")

        /** By extension only (never the server's Content-Type, never sniffed). */
        fun mimeFor(file: File): String =
            java.net.URLConnection.guessContentTypeFromName(file.name) ?: "application/octet-stream"
    }
}
