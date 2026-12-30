package com.tether.app.ui.files

import android.content.Context
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import com.tether.app.client.FilesResult
import com.tether.app.client.WorkspaceFileEntry
import com.tether.app.client.WorkspaceFiles
import com.tether.app.protocol.i18n.tr
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** One Save to device still running. [percent] is null while the server has given no length. */
data class RunningSave(val id: Long, val name: String, val percent: Int?, val path: String = "")

/**
 * One Save to device that ended, saved ([failure] null) or not. [name] is the chosen document's when saved, empty when
 * no file could be told apart. A cancelled one is not reported.
 */
data class FinishedSave(val id: Long, val name: String, val failure: String?)

/**
 * The Save to device jobs. The app's own instance ([app]) belongs to the process, not to a screen: closing the sheet,
 * leaving the chat or recreating the activity stops nothing. [onStarted] lets the app ask the system to keep the
 * process alive while something is running.
 */
class FileSaves(private val scope: CoroutineScope) {
    private val ids = AtomicLong()
    private val jobs = java.util.concurrent.ConcurrentHashMap<Long, Job>()
    private val _running = MutableStateFlow<List<RunningSave>>(emptyList())
    val running: StateFlow<List<RunningSave>> = _running.asStateFlow()
    private val _unseen = MutableStateFlow<List<FinishedSave>>(emptyList())

    /** The saves that ended while no screen was showing them, until one says them ([seen]). */
    val unseen: StateFlow<List<FinishedSave>> = _unseen.asStateFlow()
    private val watchers = java.util.concurrent.ConcurrentHashMap<String, (String) -> Boolean>()
    var onStarted: () -> Unit = {}

    /** Told every end, seen or not (the app's notification). */
    var onFinished: (FinishedSave) -> Unit = {}

    /** A screen that says how a save of a path ended: [shows] is true while it is on that path. One per [key]. */
    fun watch(key: String, shows: (path: String) -> Boolean) {
        watchers[key] = shows
    }

    fun seen(ids: Collection<Long>) = _unseen.update { list -> list.filterNot { it.id in ids } }

    /** The save dialog answered and nothing remembers what for: say so; no request, and the document stays. */
    fun lost() = end(FinishedSave(ids.incrementAndGet(), "", NOTHING_SAVED), path = null)

    private fun end(done: FinishedSave, path: String?) {
        runCatching { onFinished(done) }
        if (path == null || watchers.values.none { it(path) }) _unseen.update { it + done }
    }

    fun start(
        platform: BrowserPlatform,
        files: WorkspaceFiles,
        entry: WorkspaceFileEntry,
        target: Uri,
    ): Deferred<Result<FilesResult<Long>>> {
        if (entry.path.isEmpty()) {
            lost()
            return CompletableDeferred(Result.success(FilesResult.Failed(NOTHING_SAVED)))
        }
        val id = ids.incrementAndGet()
        _running.update { it + RunningSave(id, entry.name, null, entry.path) }
        val job = scope.async {
            try {
                val result = platform.saveTo(files, entry, target) { percent ->
                    _running.update { list -> list.map { if (it.id == id) it.copy(percent = percent) else it } }
                }
                val failure = (result as? FilesResult.Failed)?.message
                val name = if (failure == null) platform.savedName(target) ?: entry.name else entry.name
                end(FinishedSave(id, name, failure), entry.path)
                Result.success(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                end(FinishedSave(id, entry.name, AndroidBrowserPlatform.SAVE_FAILED), entry.path)
                Result.failure(e)
            }
        }
        jobs[id] = job
        job.invokeOnCompletion {
            jobs.remove(id)
            _running.update { list -> list.filterNot { it.id == id } }
        }
        onStarted()
        return job
    }

    fun cancel(id: Long) {
        jobs[id]?.cancel()
    }

    /** Sign-out or another server: the saves stop, and what was still to be said goes with them. */
    fun cancelAll() {
        jobs.values.forEach { it.cancel() }
        _unseen.value = emptyList()
    }

    companion object {
        val NOTHING_SAVED: String get() = tr("Nothing was saved. Download the file again.")
        val app: FileSaves by lazy { FileSaves(CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)) }
    }
}

/** The type the save dialog is told, so an .mp4 is saved as a video and not as anonymous bytes. */
internal fun documentMimeType(name: String): String = when (val ext = name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT)) {
    "mp4" -> "video/mp4"
    "webm" -> "video/webm"
    "mov" -> "video/quicktime"
    // The extension alone, so a "#" in the name is not read as a fragment.
    else -> java.net.URLConnection.guessContentTypeFromName("file.$ext") ?: "application/octet-stream"
}

/** The system "create document" picker, typed by the suggested name. */
internal class CreateNamedDocument : ActivityResultContracts.CreateDocument("application/octet-stream") {
    override fun createIntent(context: Context, input: String) = super.createIntent(context, input).setType(documentMimeType(input))
}
