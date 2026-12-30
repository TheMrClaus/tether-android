package com.tether.app.ui.files

import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import com.tether.app.client.EditOpen
import com.tether.app.client.EditRoute
import com.tether.app.client.FileEditCopy
import com.tether.app.client.EditViewOnly
import com.tether.app.client.FilesCopy
import com.tether.app.client.MAX_EDIT_BYTES
import com.tether.app.client.FilesResult
import com.tether.app.client.LabelText
import com.tether.app.client.TextCut
import com.tether.app.client.UploadSource
import com.tether.app.client.WorkspaceFileEntry
import com.tether.app.client.WorkspaceFileListing
import com.tether.app.client.WorkspaceFiles
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.files.edit.FileEditorState
import com.tether.app.ui.video.VideoPlayer
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/** workspace-file-browser.tsx NamePromptMode. */
enum class NamePromptMode { NewFolder, NewFile, Rename }

/**
 * ta-28i r2: [hiddenRemoved] = the Rename field was pre-filled with the name WITHOUT its hidden
 * characters ([LabelText.withoutHidden]): the field then says so, and renaming saves it without them.
 */
data class NamePrompt(val mode: NamePromptMode, val entry: WorkspaceFileEntry? = null, val value: String = "", val hiddenRemoved: Boolean = false)

/**
 * A neutral outcome line. ta-28i r2: the file [name] in it is drawn by the one-line code rule
 * between our own words [before] and [after]; [text] is the plain sentence.
 */
data class BrowserNotice(val before: String, val name: String = "", val after: String = "") {
    val text: String get() = before + name + after
}

/** One translated sentence, cut at `{name}`: the name between the halves is drawn by the code rule. */
internal fun aroundName(template: String): Pair<String, String> =
    template.substringBefore("{name}") to template.substringAfter("{name}", "")

enum class DestinationMode { Move, Copy }

/** workspace-file-browser.tsx DestinationPickerState. */
data class DestinationPicker(
    val entry: WorkspaceFileEntry,
    val mode: DestinationMode,
    val path: String,
    val listing: WorkspaceFileListing? = null,
    val loading: Boolean = true,
    val error: String = "",
)

/**
 * One document picked for upload: the provider's display name (checked by [UploadNames] before
 * anything is sent) and its byte stream. [onFinished] runs once the upload is over for it, whatever
 * way it ended (sent, failed, refused, cancelled): a scratch photo deletes itself there.
 */
class PickedUpload(val displayName: String?, val source: UploadSource, val onFinished: () -> Unit = {})

/** A downloaded copy ready to hand to the system share sheet; [id] names it to the platform. */
data class ShareReady(val uri: Uri, val mimeType: String, val name: String, val id: String)

/** [BrowserPlatform.sweep]: only what is past its window, or everything (sign-out). */
enum class SweepMode { Expired, All }

sealed interface ImageLoad {
    /** [motion]: ta-7qtd, the animated file of a moving picture ([image] is then its first frame). */
    data class Ok(val image: ImageBitmap, val motion: java.io.File? = null) : ImageLoad
    data class Failed(val message: String) : ImageLoad
}

/** What loading an SVG for the preview came to. There is no size limit: the web's `<img>` has none. */
sealed interface SvgLoad {
    data class Ok(val svg: ParsedSvg) : SvgLoad
    data class Failed(val message: String) : SvgLoad
}

/**
 * The platform side of the browser, behind a seam so the state machine runs on the JVM:
 * decoding a preview image, saving to a document the user picked, making a shareable copy, and
 * sweeping the scratch cache. [AndroidBrowserPlatform] is the real one.
 */
interface BrowserPlatform {
    suspend fun loadImage(files: WorkspaceFiles, entry: WorkspaceFileEntry): ImageLoad

    /** An SVG file, parsed script-free with nothing fetched ([SvgImages]); drawn later at the size it is shown at. */
    suspend fun loadSvg(files: WorkspaceFiles, entry: WorkspaceFileEntry): SvgLoad

    /**
     * A video, opened for playback at once ([VideoPlayer.phase] says how far it got): it streams by
     * Range reads, plays nothing until asked, and has no size cap. [onFailed] is called (on the
     * main thread) when it cannot be played.
     */
    fun openVideo(files: WorkspaceFiles, entry: WorkspaceFileEntry, onFailed: () -> Unit): VideoPlayer
    /** [onProgress] hears the whole percent as it grows (null when the server gives no length). */
    suspend fun saveTo(files: WorkspaceFiles, entry: WorkspaceFileEntry, target: Uri, onProgress: (Int?) -> Unit = {}): FilesResult<Long>
    /** Removes [target] if it holds nothing: the save dialog's new file, when no transfer ran. */
    suspend fun discardEmpty(target: Uri) {}

    /** True once when the last save left [target], which held something before, part-written. */
    fun takeIncomplete(target: Uri): Boolean = false

    /** A save to [target] starts: keep the right to it until [releaseTarget]. */
    fun holdTarget(target: Uri) {}
    fun releaseTarget(target: Uri) {}

    /** What the chosen document is called, null when its provider does not say. */
    suspend fun savedName(target: Uri): String? = null
    suspend fun shareCopy(files: WorkspaceFiles, entry: WorkspaceFileEntry): FilesResult<ShareReady>

    /** The share sheet took [share]: it now lives out its window. */
    fun claimShare(share: ShareReady)

    /** [share] will never reach a share sheet: delete it now. */
    fun discardShare(share: ShareReady)

    /** Delete every copy made but never claimed (a result lost to a cancellation included). */
    fun discardUnclaimedShares()

    /** Sweep the scratch cache, off the main thread. */
    fun sweep(mode: SweepMode)
}

/**
 * The browser's state and every operation of components/workspace-file-browser.tsx, ported
 * one for one (loadDirectory, selectFile, open(initialPath), the name prompt, delete confirm,
 * the destination picker, uploads), plus the native "save to device" / "share" exports.
 *
 * Starting a listing cancels the previous listing and preview (the web's AbortControllers), and
 * a response that lands after its request was superseded never touches the state.
 */
@Stable
class FileBrowserState(
    private val files: WorkspaceFiles,
    private val platform: BrowserPlatform,
    parent: CoroutineScope,
    /** Where an unexpected failure is reported: its exception CLASS name only, never a message (it may carry a path or content). */
    private val log: (String) -> Unit = { line -> runCatching { Log.w(LOG_TAG, line) } },
    private val injectedSaves: FileSaves? = null,
) {
    /**
     * The browser's jobs: a child of [parent] that one failure cannot take down, with a handler so
     * nothing unexpected (a provider's SecurityException, a decoder's OOM…) ever reaches the thread's
     * uncaught-exception handler and kills the app. It lands as the web's generic copy instead.
     */
    private val scope = CoroutineScope(
        parent.coroutineContext + SupervisorJob(parent.coroutineContext[Job]) + CoroutineExceptionHandler { _, error ->
            log("file browser job failed: ${error.javaClass.name}")
            onUnexpectedFailure()
        },
    )

    private fun onUnexpectedFailure() {
        loading = false
        previewLoading = false
        uploading = null
        submitting = false
        mutationError = FilesCopy.ACTION_FALLBACK
    }

    var cwd by mutableStateOf("")
    var sessionName by mutableStateOf("")
    var isOpen by mutableStateOf(false)
        private set

    var listing by mutableStateOf<WorkspaceFileListing?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf("")
        private set
    var selected by mutableStateOf<WorkspaceFileEntry?>(null)
        private set
    var text by mutableStateOf<String?>(null)
        private set
    var image by mutableStateOf<ImageBitmap?>(null)
        private set
    var imageMotion by mutableStateOf<java.io.File?>(null)
        private set

    /** The selected SVG, parsed; the preview draws it at the size it is shown at. */
    var svg by mutableStateOf<ParsedSvg?>(null)
        private set

    /** The selected video's player: owned here, released on every way out of the selection. */
    var video by mutableStateOf<VideoPlayer?>(null)
        private set
    var previewLoading by mutableStateOf(false)
        private set
    var previewError by mutableStateOf("")
        private set
    var previewFullscreen by mutableStateOf(false)
        private set
    var mutationError by mutableStateOf("")
        private set

    /** Native: a neutral outcome line ("Saved …") in the slot the web uses for mutation errors. */
    var notice by mutableStateOf<BrowserNotice?>(null)
        private set

    /** Native: the upload in flight (the web gives no feedback during a long PUT). */
    var uploading by mutableStateOf<String?>(null)
        private set

    /** The frame is in the phone layout (the row popup is drawn by the frame, not by a dialog). */
    var phoneLayout by mutableStateOf(false)

    /** D3-20: the filter field's text; cleared on every folder load (web `loadDirectory`). */
    var filter by mutableStateOf("")
        private set

    /** D3-20: the sort choice; kept for the browser's life. */
    var sort by mutableStateOf(FileSort.Name)
        private set

    /** D3-19: the path box shows every crumb; kept across folder changes (web `useState(false)`, only the toggle changes it). */
    var crumbsExpanded by mutableStateOf(false)
        private set

    /** D3-26: the text read of the selected file was not valid UTF-8 (streaming strict decode); Edit is hidden. */
    var notUtf8 by mutableStateOf(false)
        private set

    /** The listing as shown: sorted, then filtered (web `visibleEntries`). */
    val visibleEntries: List<WorkspaceFileEntry>
        get() = FileListView.visible(listing?.entries.orEmpty(), sort, filter)

    fun updateFilter(value: String) {
        filter = value
    }

    fun clearFilter() {
        filter = ""
    }

    fun selectSort(value: FileSort) {
        sort = value
    }

    fun toggleCrumbs() {
        crumbsExpanded = !crumbsExpanded
    }

    var itemActions by mutableStateOf<WorkspaceFileEntry?>(null)
        private set
    var namePrompt by mutableStateOf<NamePrompt?>(null)
        private set
    var namePromptError by mutableStateOf("")
        private set
    var deleteTarget by mutableStateOf<WorkspaceFileEntry?>(null)
        private set
    var deleteError by mutableStateOf("")
        private set
    var destPicker by mutableStateOf<DestinationPicker?>(null)
        private set

    /** Native: a confirm is in flight, so its key cannot send the same destructive request twice. */
    var submitting by mutableStateOf(false)
        private set

    /** Set when a shareable copy is ready; the host starts the share sheet and calls [shareHandled]. */
    var pendingShare by mutableStateOf<ShareReady?>(null)
        private set

    private var requestedPath = ""
    private var pendingSelectPath: String? = null
    private var listingJob: Job? = null
    private var previewJob: Job? = null
    private var destJob: Job? = null

    /** `listing?.current || cwd`. */
    val currentDir: String get() = listing?.current ?: cwd

    val selectedKind: PreviewKind? get() = selected?.let(FileKinds::previewKind)

    /**
     * web `open(initialPath?)`: a directory loads directly; otherwise its parent loads and the file
     * is selected once that listing lands.
     */
    fun open(initialPath: String? = null) {
        if (cwd.isEmpty()) return
        // By age only: a copy another app may still be reading stays for its window.
        if (!isOpen) platform.sweep(SweepMode.Expired)
        isOpen = true
        val target = initialPath?.trim()?.takeIf { it.isNotEmpty() } ?: cwd
        if (target == cwd) {
            loadDirectory(cwd)
            return
        }
        loadDirectory(target) { openedAsDirectory ->
            if (!openedAsDirectory) {
                val parent = target.replace(PARENT_TAIL, "").ifEmpty { "/" }
                pendingSelectPath = target
                loadDirectory(parent)
            }
        }
    }

    /**
     * The dialog closed: abort requests, leave fullscreen, let go of the preview (a bitmap can be
     * tens of MB), drop any shared copy that never reached a share sheet, sweep what has expired.
     */
    fun close() {
        listingJob?.cancel()
        previewJob?.cancel()
        destJob?.cancel()
        isOpen = false
        editor?.cancel()
        editor = null
        clearSelection()
        itemActions = null
        namePrompt = null
        deleteTarget = null
        destPicker = null
        pendingShare?.let(platform::discardShare)
        pendingShare = null
        dropMotion()
        platform.discardUnclaimedShares()
        platform.sweep(SweepMode.Expired)
    }

    /** web `loadDirectory(path)`; [then] gets whether it opened (false when it failed or was superseded). */
    fun loadDirectory(path: String, then: (Boolean) -> Unit = {}) {
        requestedPath = path
        filter = ""
        listingJob?.cancel()
        previewJob?.cancel()
        loading = true
        error = ""
        selected = null
        text = null
        image = null
        dropMotion()
        svg = null
        releaseVideo()
        previewError = ""
        previewLoading = false
        previewFullscreen = false
        mutationError = ""
        notice = null
        launchLatest({ listingJob = it }) { self ->
            val result = files.list(path)
            if (listingJob !== self) return@launchLatest
            loading = false
            when (result) {
                is FilesResult.Ok -> {
                    listing = result.value
                    val missing = selectPending(result.value)
                    if (missing != null) {
                        // ta-9jnm: the parent lists but the file is not in it (gone, or a dotfile or symlink the listing hides):
                        // ask the FILE route about it and show its own words; a file that is there raises nothing.
                        val probe = files.probe(missing)
                        if (listingJob !== self) return@launchLatest
                        if (probe is FilesResult.Failed) mutationError = probe.message
                    }
                    then(true)
                }
                is FilesResult.Failed -> {
                    error = result.message
                    then(false)
                }
            }
        }
    }

    /** Selects the pending file when [listing] holds it; returns the pending path when [listing] does not hold it at all. */
    private fun selectPending(listing: WorkspaceFileListing): String? {
        val target = pendingSelectPath ?: return null
        pendingSelectPath = null
        val match = listing.entries.firstOrNull { it.path == target }
        if (match != null && !match.isDirectory) selectFile(match)
        return if (match == null) target else null
    }

    /**
     * The session this browser belonged to is over (sign-out, another server): stop every job,
     * in-flight saves and uploads included, and drop the state. The owner makes a fresh browser.
     */
    fun dispose() {
        close()
        scope.cancel()
    }

    /** "Try again" after a failed listing. */
    fun retry() = loadDirectory(requestedPath.ifEmpty { cwd })

    fun openParent() {
        val parent = listing?.parent ?: return
        if (!loading) loadDirectory(parent)
    }

    /** A row's name: a folder opens, a file previews. */
    fun activate(entry: WorkspaceFileEntry) = if (entry.isDirectory) loadDirectory(entry.path) else selectFile(entry)

    /** web `selectFile(entry)`, plus the native image fetch (the web's <img> loads itself). */
    fun selectFile(entry: WorkspaceFileEntry) {
        previewJob?.cancel()
        releaseVideo()
        selected = entry
        text = null
        notUtf8 = false
        image = null
        dropMotion()
        svg = null
        previewError = ""
        val kind = FileKinds.previewKind(entry)
        if (kind == PreviewKind.Text) probeEditRoute()
        if (kind == PreviewKind.Video || kind == PreviewKind.Audio) {
            // The web's <video preload="metadata">: opened, never started. No size check (it has none).
            previewLoading = false
            val token = Any()
            videoToken = token
            video = platform.openVideo(files, entry) {
                // Only the video still on screen speaks (a late failure of a replaced one is nothing).
                if (videoToken === token) previewError = VIDEO_ERROR
            }
            return
        }
        val nativeImage = FileKinds.nativeImage(entry.name)
        val textFits = kind == PreviewKind.Text && entry.size <= WorkspaceFiles.MAX_TEXT_PREVIEW_BYTES
        if (!textFits && !nativeImage) {
            previewLoading = false
            return
        }
        previewLoading = true
        launchLatest({ previewJob = it }) { self ->
            if (textFits) {
                val result = files.readTextChecked(entry.path, entry.size)
                if (previewJob !== self) return@launchLatest
                when (result) {
                    is FilesResult.Ok -> {
                        notUtf8 = result.value.notUtf8
                        text = result.value.text
                    }
                    is FilesResult.Failed -> previewError = result.message
                }
            } else if (FileKinds.isSvg(entry.name)) {
                val result = platform.loadSvg(files, entry)
                if (previewJob !== self) return@launchLatest
                when (result) {
                    is SvgLoad.Ok -> svg = result.svg
                    // The web's <img onError> copy.
                    is SvgLoad.Failed -> previewError = IMAGE_ERROR
                }
            } else {
                val result = platform.loadImage(files, entry)
                if (previewJob !== self) {
                    (result as? ImageLoad.Ok)?.motion?.delete()
                    return@launchLatest
                }
                when (result) {
                    is ImageLoad.Ok -> {
                        image = result.image
                        imageMotion = result.motion
                    }
                    // The web's <img onError> copy.
                    is ImageLoad.Failed -> previewError = IMAGE_ERROR
                }
            }
            previewLoading = false
        }
    }

    /** ta-7qtd: a moving picture's copy goes with the picture that played from it. */
    private fun dropMotion() {
        imageMotion?.delete()
        imageMotion = null
    }

    /** The SVG [shown] could not be drawn (memory, a hostile file): the web's <img onError> copy, if it is still the one on screen. */
    fun svgDrawFailed(shown: ParsedSvg) {
        if (svg === shown) previewError = IMAGE_ERROR
    }

    private var videoToken: Any? = null

    /** Stops and frees the selected video's player (and its connection), whatever way the selection ends. */
    private fun releaseVideo() {
        videoToken = null
        val player = video ?: return
        video = null
        player.release()
    }

    fun clearSelection() {
        previewJob?.cancel()
        releaseVideo()
        selected = null
        text = null
        notUtf8 = false
        image = null
        dropMotion()
        svg = null
        previewError = ""
        previewLoading = false
        previewFullscreen = false
    }

    // --- File editor ---

    /** Does the paired server have the edit route? Asked once per browser, when the first text file is selected (an older server: no Edit at all). */
    var editRoute by mutableStateOf(EditRoute.Unknown)
        private set

    /** The editor, while one is open over the browser. */
    var editor by mutableStateOf<FileEditorState?>(null)
        private set

    /** Paths the server refused at open (not writable, Tether's own files, not UTF-8, gone): the preview carries the notice and no Edit. */
    private val editNotices = mutableStateMapOf<String, String>()

    private var routeJob: Job? = null

    private fun probeEditRoute() {
        if (editRoute != EditRoute.Unknown || routeJob?.isActive == true) return
        routeJob = scope.launch { editRoute = files.editRoute() }
    }

    /** What the text preview's header and body offer for [entry]. */
    fun editEntry(entry: WorkspaceFileEntry): EditEntry {
        if (FileKinds.previewKind(entry) != PreviewKind.Text || editRoute != EditRoute.Present) return EditEntry.None
        editNotices[entry.path]?.let { return EditEntry.ViewOnly(it) }
        if (entry.size > MAX_EDIT_BYTES) return EditEntry.ViewOnly(FileEditCopy.viewOnly(EditViewOnly.TooLarge))
        if (notUtf8 && selected?.path == entry.path) return EditEntry.ViewOnly(FileEditCopy.viewOnly(EditViewOnly.NotUtf8))
        return EditEntry.Edit
    }

    fun openEditor(entry: WorkspaceFileEntry) {
        if (editEntry(entry) != EditEntry.Edit) return
        editor?.cancel()
        val opening = FileEditorState(
            files, entry.path, entry.name, entry.size, scope,
            onRefused = { refused -> editRefused(entry, refused) },
        )
        editor = opening
        opening.open()
    }

    /** D3-24: Edit from the row popup; the route is probed first when it is not known yet (a row is not a selected file). */
    fun openEditorFromMenu(entry: WorkspaceFileEntry) {
        if (editRoute != EditRoute.Unknown) {
            openEditor(entry)
            return
        }
        scope.launch {
            editRoute = files.editRoute()
            openEditor(entry)
        }
    }

    /** The browser's New file: the editor opens on the created empty file in the new-file state. */
    private suspend fun openNewFile(path: String, name: String) {
        if (editRoute == EditRoute.Unknown) editRoute = files.editRoute()
        editor?.cancel()
        val opening = FileEditorState(
            files, path, name, 0L, scope,
            onRefused = { refused -> editRefused(WorkspaceFileEntry(name = name, path = path, size = 0L, mtime = 0.0, isDirectory = false), refused) },
            isNew = true,
        )
        editor = opening
        opening.open()
    }

    private fun editRefused(entry: WorkspaceFileEntry, result: EditOpen) {
        editor = null
        when (result) {
            is EditOpen.ViewOnly -> editNotices[entry.path] = result.notice
            is EditOpen.Gone -> previewError = result.message
            is EditOpen.Unsupported -> editRoute = EditRoute.Absent
            else -> Unit
        }
    }

    /** Back from the editor to the preview; a file that was saved is read again so the preview shows what is on disk. */
    fun closeEditor() {
        val closing = editor ?: return
        editor = null
        closing.cancel()
        if (closing.everSaved) selected?.let(::selectFile)
        // A copy or a new file was written next to the open folder: the list shows it.
        if (closing.listingStale) loadDirectory(currentDir)
    }

    /** The preview's error banner (a failed Copy path: "The path could not be copied."). */
    fun reportPreviewError(message: String) {
        previewError = message
    }

    fun toggleFullscreen() {
        previewFullscreen = !previewFullscreen
    }

    // --- per-item actions sheet ---

    /** D3-24: the trigger's bounds in the window (the popup sits under it); null = no anchor known (a test, a fallback). */
    var itemAnchor by mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)
        private set

    fun openItemActions(entry: WorkspaceFileEntry, anchor: androidx.compose.ui.geometry.Rect? = null) {
        itemActions = entry
        itemAnchor = anchor
    }

    /** D3-26: the Copy path key shows "Copied" for [COPIED_FLASH_MS] after a copy. */
    var copiedPath by mutableStateOf(false)
        private set
    private var copiedJob: Job? = null

    fun markPathCopied() {
        copiedPath = true
        copiedJob?.cancel()
        copiedJob = scope.launch {
            kotlinx.coroutines.delay(COPIED_FLASH_MS)
            copiedPath = false
        }
    }

    fun closeItemActions() {
        itemActions = null
        itemAnchor = null
    }

    /** An action from the sheet: the sheet closes first, then the action's own step opens. */
    fun pickAction(open: (WorkspaceFileEntry) -> Unit) {
        val entry = itemActions
        closeItemActions()
        if (entry != null) open(entry)
    }

    // --- New folder / New file / Rename ---

    fun openNamePrompt(mode: NamePromptMode, entry: WorkspaceFileEntry? = null) {
        namePromptError = ""
        // r2: a Rename field shows what it holds: the name without its hidden characters (and says so).
        val shown = if (mode == NamePromptMode.Rename && entry != null) LabelText.withoutHidden(entry.name) else ""
        namePrompt = NamePrompt(mode, entry, shown, hiddenRemoved = mode == NamePromptMode.Rename && entry != null && shown != entry.name)
    }

    fun updateNamePrompt(value: String) {
        // The web's <input maxLength={200}>.
        // r2: cut at a character-cluster boundary, never half a surrogate pair or an accent.
        namePrompt = namePrompt?.copy(value = TextCut.cut(value, NAME_MAX_LENGTH))
    }

    fun closeNamePrompt() {
        namePrompt = null
        namePromptError = ""
    }

    fun submitNamePrompt() {
        val prompt = namePrompt ?: return
        val value = prompt.value.trim()
        if (value.isEmpty() || submitting) return
        namePromptError = ""
        submit {
            val dir = currentDir
            val result = when (prompt.mode) {
                NamePromptMode.NewFolder -> files.mkdir(dir, value)
                NamePromptMode.NewFile -> files.touch(dir, value)
                NamePromptMode.Rename -> files.rename(prompt.entry?.path ?: return@submit, value)
            }
            when (result) {
                is FilesResult.Ok -> {
                    closeNamePrompt()
                    loadDirectory(dir)
                    // Web workspace-file-browser.tsx:691-700: a new file opens straight in the editor, on the empty file.
                    if (prompt.mode == NamePromptMode.NewFile) {
                        val created = result.value.path ?: (dir.trimEnd('/') + "/" + value)
                        openNewFile(created, value)
                    }
                }
                is FilesResult.Failed -> namePromptError = result.message
            }
        }
    }

    // --- Delete ---

    fun openDeleteConfirm(entry: WorkspaceFileEntry) {
        deleteError = ""
        deleteTarget = entry
    }

    fun closeDeleteConfirm() {
        deleteTarget = null
        deleteError = ""
    }

    fun confirmDelete() {
        val target = deleteTarget ?: return
        if (submitting) return
        deleteError = ""
        submit {
            val dir = currentDir
            when (val result = files.delete(target.path)) {
                is FilesResult.Ok -> {
                    closeDeleteConfirm()
                    loadDirectory(dir)
                }
                is FilesResult.Failed -> deleteError = result.message
            }
        }
    }

    // --- Move to… / Copy to… ---

    fun openDestPicker(entry: WorkspaceFileEntry, mode: DestinationMode) {
        val start = currentDir
        destPicker = DestinationPicker(entry, mode, start)
        loadDestDirectory(start)
    }

    fun loadDestDirectory(path: String) {
        destPicker = destPicker?.copy(loading = true, error = "") ?: return
        destJob?.cancel()
        launchLatest({ destJob = it }) { self ->
            val result = files.list(path)
            if (destJob !== self) return@launchLatest
            destPicker = destPicker?.let { prev ->
                when (result) {
                    is FilesResult.Ok -> prev.copy(path = path, listing = result.value, loading = false)
                    is FilesResult.Failed -> prev.copy(loading = false, error = result.message)
                }
            }
        }
    }

    fun closeDestPicker() {
        destJob?.cancel()
        destPicker = null
    }

    fun confirmDestPicker() {
        val picker = destPicker ?: return
        if (submitting) return
        submit {
            val dir = currentDir
            val result = when (picker.mode) {
                DestinationMode.Move -> files.move(picker.entry.path, picker.path)
                DestinationMode.Copy -> files.copy(picker.entry.path, picker.path)
            }
            when (result) {
                is FilesResult.Ok -> {
                    closeDestPicker()
                    loadDirectory(dir)
                }
                is FilesResult.Failed -> destPicker = destPicker?.copy(error = result.message)
            }
        }
    }

    // --- Upload (web handleUploadFiles) ---

    /**
     * One PUT per document, in order; the last failure is shown; then the folder re-lists. A name
     * a browser's File.name could never be (a control character) is refused without a request.
     */
    fun upload(picked: List<PickedUpload>, destination: String? = null) {
        if (picked.isEmpty()) return
        mutationError = ""
        notice = null
        val job = scope.launch {
            // The folder the Upload key was pressed in (kept across a configuration change by the host).
            val dir = destination ?: currentDir
            for (item in picked) {
                val name = UploadNames.fromDisplayName(item.displayName)
                if (name == null) {
                    mutationError = UploadNames.INVALID
                    continue
                }
                uploading = name
                val result = files.upload(dir, name, item.source)
                if (result is FilesResult.Failed) mutationError = result.message
            }
            uploading = null
            val lastError = mutationError
            loadDirectory(dir)
            // loadDirectory clears the banner (web: setMutationError("") in loadDirectory), so on
            // the web the upload error only flashes; keep it, it is the only word the user gets.
            mutationError = lastError
        }
        // Sent, failed, refused or cancelled (sign-out, a cleared owner, a scope already gone):
        // scratch copies go, even when the body never ran.
        job.invokeOnCompletion { picked.forEach { item -> runCatching { item.onFinished() } } }
    }

    /** A word for the mutation banner from the host (the camera could not start). */
    fun reportError(message: String) {
        mutationError = message
        notice = null
    }

    // --- Native exports ---

    /** Save to device runs here, so it outlives the browser. */
    internal val saves: FileSaves by lazy {
        (injectedSaves ?: FileSaves(scope)).also { it.watch("browser") { path -> isOpen && path in mySaves } }
    }

    /** The paths saved from here: while the browser is open it says how those ended. */
    private val mySaves = mutableSetOf<String>()

    fun saveTo(entry: WorkspaceFileEntry, target: Uri) {
        mutationError = ""
        notice = null
        mySaves.add(entry.path)
        val job = saves.start(platform, files, entry, target)
        scope.launch {
            when (val result = job.await().getOrThrow()) {
                is FilesResult.Ok -> {
                    val name = platform.savedName(target) ?: entry.name
                    notice = aroundName(tr("Saved to “{name}”.")).let { (before, after) -> BrowserNotice(before, name, after) }
                }
                is FilesResult.Failed -> mutationError = result.message
            }
        }
    }

    fun share(entry: WorkspaceFileEntry) {
        mutationError = ""
        notice = null
        scope.launch {
            when (val result = platform.shareCopy(files, entry)) {
                // Closed meanwhile: no sheet will open, so the copy goes now.
                is FilesResult.Ok -> if (isOpen) pendingShare = result.value else platform.discardShare(result.value)
                is FilesResult.Failed -> mutationError = result.message
            }
        }
    }

    /** The host tried the share sheet: [started] claims the copy for its window, else it goes. */
    fun shareHandled(started: Boolean) {
        val share = pendingShare ?: return
        pendingShare = null
        if (started) platform.claimShare(share) else platform.discardShare(share)
    }

    /**
     * A job that a newer one of its kind supersedes: [block] gets the job itself, to compare with
     * the one now current. It is created unstarted and started only once [store] has kept it,
     * because the scope is Dispatchers.Main.immediate: from the main thread the block runs at once,
     * and when a result is already in hand (a fast server, a preempted main thread) nothing suspends
     * it, so it can finish before launch returns — a job stored only after launch would take itself
     * for superseded and drop its own result (ta-g04).
     */
    private fun launchLatest(store: (Job) -> Unit, block: suspend CoroutineScope.(self: Job) -> Unit) {
        val job = scope.launch(start = CoroutineStart.LAZY) { block(coroutineContext.job) }
        store(job)
        job.start()
    }

    private fun submit(block: suspend () -> Unit) {
        submitting = true
        scope.launch {
            try {
                block()
            } finally {
                submitting = false
            }
        }
    }

    companion object {
        val IMAGE_ERROR: String get() = tr("This image could not be displayed.")

        /** workspace-file-browser.tsx's `<video onError>` copy. */
        val VIDEO_ERROR: String get() = tr("This video could not be played.")
        const val LOG_TAG = "TetherFiles"
        const val NAME_MAX_LENGTH = 200

        /** The Copy path key reads "Copied" this long (workspace-file-browser.tsx 1.5 s). */
        const val COPIED_FLASH_MS = 1_500L
        private val PARENT_TAIL = Regex("/+[^/]+/?$")
    }
}

/** What the text preview offers for a file: nothing (no edit route), the Edit pill, or a view-only notice with no Edit. */
sealed interface EditEntry {
    data object None : EditEntry
    data object Edit : EditEntry
    data class ViewOnly(val notice: String) : EditEntry
}
