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
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** One Save to device still running. [percent] is null while the server has given no length. */
data class RunningSave(val id: Long, val name: String, val percent: Int?, val path: String = "")

/**
 * One Save to device that ended, saved ([failure] null) or not. [name] is the chosen document's when saved, empty when
 * no file could be told apart. One he cancelled is not reported, unless it leaves something behind.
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

    /** Why a save was stopped, when the app stopped it and not he. */
    private val reasons = java.util.concurrent.ConcurrentHashMap<Long, String>()
    private val _running = MutableStateFlow<List<RunningSave>>(emptyList())
    val running: StateFlow<List<RunningSave>> = _running.asStateFlow()
    private val _unseen = MutableStateFlow<List<FinishedSave>>(emptyList())

    /** The saves that ended while no screen was showing them, until one says them ([seen]). */
    val unseen: StateFlow<List<FinishedSave>> = _unseen.asStateFlow()
    private val watchers = java.util.concurrent.ConcurrentHashMap<String, (String) -> Boolean>()
    var onStarted: () -> Unit = {}

    /** Whether the sign-in can be used: null while it is still being loaded, false when signed out. */
    var signIn: Flow<Boolean?> = flowOf(true)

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
        val outcome = CompletableDeferred<Result<FilesResult<Long>>>()
        var result: Result<FilesResult<Long>>? = null
        platform.holdTarget(target)
        // Undispatched: the body is always entered, so a save stopped at once still says so.
        val job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                // A save restored after a cold start can be here before the stored sign-in is: wait for it.
                val signedIn = withTimeoutOrNull(SIGN_IN_WAIT_MS) { signIn.first { it != null } }
                if (signedIn != true) {
                    val words = if (signedIn == null) SIGN_IN_SLOW else NOT_SIGNED_IN
                    withContext(NonCancellable) {
                        platform.discardEmpty(target)
                        end(FinishedSave(id, entry.name, words), entry.path)
                    }
                    result = Result.success(FilesResult.Failed(words))
                } else {
                    val fetched = platform.saveTo(files, entry, target) { percent ->
                        _running.update { list -> list.map { if (it.id == id) it.copy(percent = percent) else it } }
                    }
                    // The file is in (or not): a stop that lands now does not unsay it.
                    withContext(NonCancellable) {
                        val failure = (fetched as? FilesResult.Failed)?.message
                        val name = if (failure == null) platform.savedName(target) ?: entry.name else entry.name
                        end(FinishedSave(id, name, failure), entry.path)
                    }
                    result = Result.success(fetched)
                }
            } catch (e: CancellationException) {
                val reason = reasons[id]
                // A file that held something before is his: never discarded, whatever size it reports now.
                val partial = platform.takeIncomplete(target)
                // Stopped before the transfer began, the save dialog's empty file is still there.
                if (!partial) withContext(NonCancellable) { platform.discardEmpty(target) }
                if (reason != null || partial) {
                    withContext(NonCancellable) {
                        val words = listOfNotNull(reason, AndroidBrowserPlatform.LEFT_INCOMPLETE.takeIf { partial }).joinToString(" ")
                        val name = if (partial) platform.savedName(target) ?: entry.name else entry.name
                        // Stopped by the app, no screen is left to say it: the app's own line does.
                        end(FinishedSave(id, name, words), entry.path.takeIf { reason == null })
                        result = Result.success(FilesResult.Failed(words))
                    }
                }
                throw e
            } catch (e: Throwable) {
                end(FinishedSave(id, entry.name, AndroidBrowserPlatform.SAVE_FAILED), entry.path)
                result = Result.failure(e)
            }
        }
        jobs[id] = job
        job.invokeOnCompletion {
            jobs.remove(id)
            reasons.remove(id)
            platform.releaseTarget(target)
            _running.update { list -> list.filterNot { it.id == id } }
            val done = result
            if (done != null) outcome.complete(done) else outcome.cancel()
        }
        onStarted()
        return outcome
    }

    fun cancel(id: Long) {
        jobs[id]?.cancel()
    }

    /**
     * Every running save stops. With a [reason] (the sign-in ended, another server) each one says it; without (he
     * stopped them) they end like a Cancel. What was still to be said stays.
     */
    fun cancelAll(reason: String? = null) {
        jobs.forEach { (id, job) ->
            if (reason != null) reasons[id] = reason
            job.cancel()
        }
    }

    companion object {
        val NOTHING_SAVED: String get() = tr("Nothing was saved. Download the file again.")
        private const val SIGN_IN_WAIT_MS = 30_000L
        val SIGN_IN_SLOW: String get() = tr("The sign-in did not load in time, so nothing was saved. Download the file again.")
        val NOT_SIGNED_IN: String get() = tr("You are signed out, so nothing was saved. Sign in, then download the file again.")
        val SIGNED_OUT: String get() = tr("The sign-in ended, so the download was stopped.")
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
