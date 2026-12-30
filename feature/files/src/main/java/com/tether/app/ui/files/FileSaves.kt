package com.tether.app.ui.files

import android.content.Context
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import com.tether.app.client.FilesResult
import com.tether.app.client.WorkspaceFileEntry
import com.tether.app.client.WorkspaceFiles
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** One Save to device still running. [percent] is null while the server has given no length. */
data class RunningSave(val id: Long, val name: String, val percent: Int?, val path: String = "")

/** One Save to device that ended, saved ([failure] null) or not. A cancelled one is not reported. */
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
    private val _finished = MutableSharedFlow<FinishedSave>(extraBufferCapacity = 8)
    val finished: SharedFlow<FinishedSave> = _finished.asSharedFlow()
    var onStarted: () -> Unit = {}

    fun start(
        platform: BrowserPlatform,
        files: WorkspaceFiles,
        entry: WorkspaceFileEntry,
        target: Uri,
    ): Deferred<Result<FilesResult<Long>>> {
        val id = ids.incrementAndGet()
        _running.update { it + RunningSave(id, entry.name, null, entry.path) }
        val job = scope.async {
            try {
                val result = platform.saveTo(files, entry, target) { percent ->
                    _running.update { list -> list.map { if (it.id == id) it.copy(percent = percent) else it } }
                }
                _finished.tryEmit(FinishedSave(id, entry.name, (result as? FilesResult.Failed)?.message))
                Result.success(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _finished.tryEmit(FinishedSave(id, entry.name, AndroidBrowserPlatform.SAVE_FAILED))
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

    fun cancelAll() = jobs.values.forEach { it.cancel() }

    companion object {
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
