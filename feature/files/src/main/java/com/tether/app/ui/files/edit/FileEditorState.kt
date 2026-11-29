package com.tether.app.ui.files.edit

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tether.app.client.EditOpen
import com.tether.app.client.EditRead
import com.tether.app.client.EditSave
import com.tether.app.client.FileEditCopy
import com.tether.app.client.MAX_EDIT_BYTES
import com.tether.app.client.WorkspaceFiles
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalTime
import java.time.format.DateTimeFormatter

enum class EditorPhase { Opening, Failed, Ready }

/** The name prompt over the editor: Save a copy (title "Save a copy", button "Save copy") or New file. */
enum class EditorPromptKind { Copy, NewFile }

data class EditorNamePrompt(val kind: EditorPromptKind, val value: String, val error: String = "", val submitting: Boolean = false)

/**
 * One file open in the editor (components/file-editor.tsx): the read, the one [EditorDocument], and the save
 * with the server's conflict check. The save sends the token the read returned (`base`); after an OK save the
 * returned token is the new base, so the next save is checked against what this editor wrote.
 *
 * A save the server refuses keeps every edit and lands in [lastSave] as a typed result ([EditSave.Conflict],
 * [EditSave.Gone], [EditSave.TooLarge], [EditSave.ViewOnly], [EditSave.Error]) with its sentence in [saveRow].
 */
class FileEditorState(
    private val files: WorkspaceFiles,
    path: String,
    name: String,
    /** The listed size, for the loading bar's copy. */
    val listedSize: Long,
    private val scope: CoroutineScope,
    /** The open ended without an editor: view only, gone, or an older server. The browser goes back to the preview. */
    private val onRefused: (EditOpen) -> Unit = {},
    private val clock: () -> LocalTime = { LocalTime.now() },
    private val encode: suspend (String) -> ByteArray = { text ->
        if (text.length < 256 * 1024) text.toByteArray(Charsets.UTF_8) else withContext(Dispatchers.Default) { text.toByteArray(Charsets.UTF_8) }
    },
    /** Where find, replace and Compare do their work: never the main thread. */
    work: CoroutineDispatcher = Dispatchers.Default,
    /** The gutter's line numbers: on by default; the choice is handed back so the browser keeps it for the next file. */
    lineNumbers: Boolean = true,
    private val onLineNumbers: (Boolean) -> Unit = {},
) {
    private val compareWork = work

    /** Find and replace over the document (spec 3.3.1). */
    val find = FindState(doc = { document }, scope = scope, work = work, changed = { touch() }, returnToText = { caretMoved() })

    /** Line numbers in the gutter (overflow > Line numbers). */
    var lineNumbers by mutableStateOf(lineNumbers)
        private set

    fun toggleLineNumbers() {
        lineNumbers = !lineNumbers
        onLineNumbers(lineNumbers)
        touch()
    }

    /** The file on screen: changes when Save a copy switches the editor to the copy, or New file opens another. */
    var path: String = path
        private set
    var name: String by mutableStateOf(name)
        private set

    /** The file was just created empty (New file): the label reads "New file" until the first edit. */
    var isNew by mutableStateOf(false)
        private set

    var phase by mutableStateOf(EditorPhase.Opening)
        private set

    /** The server's sentence for a failed open (network, signed out, a refusal without a view-only meaning). */
    var openFailure by mutableStateOf("")
        private set

    var read: EditRead? = null
        private set

    var document: EditorDocument? = null
        private set

    /** Bumps with every change the screen reads (text, selection, save state). */
    var revision by mutableIntStateOf(0)
        private set

    var saving by mutableStateOf(false)
        private set

    /** A refused save's sentence in a plain row; null while there is none. */
    var saveRow by mutableStateOf<String?>(null)
        private set

    var lastSave by mutableStateOf<EditSave?>(null)
        private set

    private fun hhmm(): String = clock().format(DateTimeFormatter.ofPattern("HH:mm"))

    /** A one-line outcome for the Snackbar (`Saved at 14:32 ...`). */
    var snack by mutableStateOf<String?>(null)
        private set

    /** The Snackbar's Undo (Changes discarded, Reloaded from disk): offered for 10 s; null when the outcome has none. */
    var snackUndo: (() -> Unit)? = null
        private set

    /** Counts outcomes, so the same sentence twice in a row still shows twice. */
    var snackSeq by mutableIntStateOf(0)
        private set

    /** Counts programmatic caret moves (undo, redo, keys): the screen moves focus and scroll when it changes. */
    var caretMoves by mutableIntStateOf(0)
        private set

    /** A save went through at least once: the browser reads the file again when the editor closes. */
    var everSaved = false
        private set

    private var token: String = ""
    private var openJob: Job? = null

    /** "Edited": the text is not exactly what is on disk (an exact compare, so typing and deleting back is clean). */
    val dirty: Boolean get() {
        @Suppress("UNUSED_EXPRESSION") revision
        return document?.isDirty() == true
    }

    /** The token the next save sends as `base`. */
    val baseToken: String get() = token

    fun open() {
        openJob?.cancel()
        phase = EditorPhase.Opening
        openFailure = ""
        openJob = scope.launch {
            when (val result = files.readForEdit(path)) {
                is EditOpen.Ok -> {
                    read = result.read
                    token = result.read.sha256
                    // A small file is cut here and now (no thread hop before the first editable frame); a big one off the main thread.
                    document = if (result.read.text.length < OFF_THREAD_CHARS) {
                        EditorDocument(result.read.text, result.read.eol)
                    } else {
                        withContext(Dispatchers.Default) { EditorDocument(result.read.text, result.read.eol) }
                    }
                    phase = EditorPhase.Ready
                    touch()
                    if (isNew) caretMoved()
                }
                is EditOpen.Error -> {
                    openFailure = result.message
                    phase = EditorPhase.Failed
                }
                else -> onRefused(result)
            }
        }
    }

    fun retry() = open()

    fun cancel() {
        openJob?.cancel()
    }

    /** Called after any document change the screen should redraw. */
    fun touch() {
        revision++
        find.documentChanged()
    }

    /**
     * Save the buffer. [force] is the disk token a conflict returned (Save over it); [create] writes the path
     * again after a gone answer (no base). [thenLeave] runs after an OK save only (the guard's Save and leave):
     * any other outcome keeps the editor open with its sheet or row.
     */
    fun save(force: String? = null, create: Boolean = false, thenLeave: (() -> Unit)? = null) {
        val doc = document ?: return
        if (saving || phase != EditorPhase.Ready) return
        saving = true
        saveRow = null
        lastSave = null
        sheetOpen = false
        compareOpen = false
        scope.launch {
            val savedText = doc.text()
            val bytes = encode(savedText)
            if (bytes.size > MAX_EDIT_BYTES) {
                // The web checks the size before it asks (components/file-edit-panel.tsx runSave).
                saving = false
                lastSave = EditSave.TooLarge(FileEditCopy.TOO_LARGE)
                saveRow = FileEditCopy.TOO_LARGE
                touch()
                return@launch
            }
            val result = files.saveEdit(path, bytes, base = if (create) null else token, force = force, create = create, bom = read?.bom)
            saving = false
            lastSave = result
            when (result) {
                is EditSave.Ok -> {
                    if (result.sha256.isNotEmpty()) token = result.sha256
                    if (doc.text() == savedText) doc.markSaved() else doc.markSavedAs(savedText)
                    everSaved = true
                    isNew = false
                    snack = when {
                        force != null -> "Saved over the changed file at ${hhmm()}"
                        create -> "Saved at ${hhmm()} \u00B7 the file was created again"
                        result.inPlace -> "Saved at ${hhmm()} \u00B7 written in place to keep its links and owner"
                        else -> "Saved at ${hhmm()} \u00B7 line endings and file mode kept"
                    }
                    snackUndo = null
                    snackSeq++
                    thenLeave?.invoke()
                }
                is EditSave.Conflict -> { saveRow = result.message; sheetOpen = true }
                is EditSave.Gone -> { saveRow = result.message; sheetOpen = true }
                is EditSave.Exists -> saveRow = result.message
                is EditSave.TooLarge -> saveRow = result.message
                is EditSave.ViewOnly -> saveRow = result.notice
                is EditSave.Error -> saveRow = result.message.ifEmpty { FileEditCopy.SAVE_FAILED }
            }
            touch()
        }
    }

    /** Ctrl+S and the Save key: while a conflict or gone answer is unresolved, the choices open again instead. */
    fun saveOrChoose() {
        if (compareOpen) return
        if (blocked) { sheetOpen = true; touch() } else if (dirty) save()
    }

    /** A conflict or gone answer is waiting for the user's choice: Save is off, as on the web. */
    val blocked: Boolean get() = lastSave is EditSave.Conflict || lastSave is EditSave.Gone

    /** The conflict / gone choices are showing as a sheet (dismissed: the band row reopens it). */
    var sheetOpen by mutableStateOf(false)
        private set

    fun reopenSheet() {
        if (blocked) { sheetOpen = true; touch() }
    }

    fun dismissSheet() {
        sheetOpen = false
        touch()
    }

    // ---- Compare (yours against the disk's version of a conflict) -------------------------------------

    /** The read-only comparison is showing over the editor. */
    var compareOpen by mutableStateOf(false)
        private set

    /** The rows, null while they are being worked out (`Comparing…`). */
    var comparison by mutableStateOf<Comparison?>(null)
        private set
    private var compareJob: Job? = null

    /** The conflict's disk text can be compared (the server sent it; else the sheet's Compare is absent). */
    val canCompare: Boolean get() = (lastSave as? EditSave.Conflict)?.text != null

    fun openCompare() {
        val disk = (lastSave as? EditSave.Conflict)?.text ?: return
        val doc = document ?: return
        compareJob?.cancel()
        compareOpen = true
        sheetOpen = false
        comparison = null
        val yours = doc.text()
        compareJob = scope.launch { comparison = withContext(compareWork) { FileCompare.compare(disk, yours) } }
        touch()
    }

    /** Back to editing at the previous caret; the conflict stays unresolved (its band row reopens the sheet). */
    fun closeCompare() {
        compareJob?.cancel()
        compareOpen = false
        comparison = null
        touch()
    }

    // ---- Go to line ---------------------------------------------------------------------------------

    /** The Go to line prompt's text, or null while it is closed. */
    var goToLine by mutableStateOf<String?>(null)
        private set

    fun openGoToLine() {
        if (phase == EditorPhase.Ready) { goToLine = ""; touch() }
    }

    fun enterGoToLine(value: String) {
        goToLine = value.filter { it.isDigit() }.take(9)
    }

    fun closeGoToLine() {
        goToLine = null
        touch()
    }

    /** Go: the caret goes to the start of that line; a number past the last line lands on the last (as the web's go-to-line). */
    fun submitGoToLine() {
        val doc = document ?: return
        val n = goToLine?.toIntOrNull() ?: return
        goToLine = null
        doc.placeCaret(doc.lineStartOffset(maxOf(n, 1) - 1))
        caretMoved()
    }

    /** Save over it: the write carries the disk token the conflict returned; if the disk moved again the conflict returns. */
    fun saveOver() {
        val c = lastSave as? EditSave.Conflict ?: return
        compareOpen = false
        save(force = c.current.sha256)
    }

    /** Gone: write the buffer to the same path, creating the file again. */
    fun saveToSamePath() {
        if (lastSave !is EditSave.Gone) return
        save(create = true)
    }

    // ---- the unsaved guard --------------------------------------------------------------------

    var guardOpen by mutableStateOf(false)
        private set
    private var guardAfter: (() -> Unit)? = null

    /** Runs [after] at once when nothing is unsaved, else asks first (components/file-edit-panel.tsx guard). */
    fun guard(after: () -> Unit) {
        if (!dirty) { after(); return }
        guardAfter = after
        guardOpen = true
        touch()
    }

    fun keepEditing() {
        guardOpen = false
        guardAfter = null
        touch()
    }

    fun leaveWithoutSaving() {
        val after = guardAfter
        guardOpen = false
        guardAfter = null
        touch()
        after?.invoke()
    }

    /** Save and leave: if the save fails or conflicts the guard is gone and the row or sheet shows. */
    fun saveAndLeave() {
        val after = guardAfter
        guardOpen = false
        guardAfter = null
        save(thenLeave = after)
    }

    /**
     * The system Back and the top bar's Back: the topmost layer answers (guard, name prompt, sheet), else the
     * editor is left, through the guard when it holds unsaved edits.
     */
    fun back(leave: () -> Unit) {
        when {
            guardOpen -> keepEditing()
            namePrompt != null -> closeNamePrompt()
            goToLine != null -> closeGoToLine()
            compareOpen -> closeCompare()
            find.isOpen -> find.close()
            sheetOpen -> dismissSheet()
            phase != EditorPhase.Ready -> leave()
            else -> guard(leave)
        }
    }

    /** Discard changes: the text goes back to what is on disk, with Undo for 10 s that restores the exact edits. */
    fun discard() {
        val doc = document ?: return
        val base = doc.baselineText()
        val edits = doc.text()
        if (edits == base) return
        val anchor = doc.anchor
        val focus = doc.focus
        doc.replace(0, doc.length, base, caretAfter = 0)
        saveRow = null
        lastSave = null
        sheetOpen = false
        snack = "Changes discarded."
        snackUndo = {
            val d = document
            if (d != null) {
                d.replace(0, d.length, edits, caretAfter = focus)
                d.select(anchor, focus)
                caretMoved()
            }
        }
        snackSeq++
        caretMoved()
    }

    /**
     * Reload from disk: the buffer takes what the disk holds now and the editor is clean against its new token.
     * Edits that were replaced come back with Undo (10 s), unsaved against that new base.
     */
    fun reloadFromDisk() {
        val doc = document ?: return
        if (saving) return
        scope.launch {
            when (val result = files.readForEdit(path)) {
                is EditOpen.Ok -> {
                    val edits = doc.text()
                    val hadEdits = doc.isDirty()
                    val oldEol = doc.eol
                    val anchor = doc.anchor
                    val focus = doc.focus
                    val fresh = EditorDocument(result.read.text, result.read.eol)
                    document = fresh
                    read = result.read
                    token = result.read.sha256
                    saveRow = null
                    lastSave = null
                    sheetOpen = false
                    compareOpen = false
                    snack = if (hadEdits) "Reloaded from disk. Your edits were replaced." else "Reloaded from disk."
                    snackUndo = if (!hadEdits) null else {
                        {
                            val back = EditorDocument(edits, oldEol)
                            back.markSavedAs(result.read.text)
                            back.select(anchor, focus)
                            document = back
                            caretMoved()
                        }
                    }
                    snackSeq++
                    caretMoved()
                }
                is EditOpen.Gone -> { compareOpen = false; lastSave = EditSave.Gone(result.message); saveRow = result.message; sheetOpen = true; touch() }
                is EditOpen.ViewOnly -> { lastSave = EditSave.ViewOnly(result.reason, result.notice); saveRow = result.notice; touch() }
                is EditOpen.Error -> { lastSave = EditSave.Error(result.message); saveRow = result.message; touch() }
                is EditOpen.Unsupported -> { lastSave = EditSave.Error(FileEditCopy.OPEN_FAILED); saveRow = FileEditCopy.OPEN_FAILED; touch() }
            }
        }
    }

    // ---- Save a copy / New file ---------------------------------------------------------------

    var namePrompt by mutableStateOf<EditorNamePrompt?>(null)
        private set

    /** Something was created next to the browser's open folder (a copy or a new file): the listing is read again on close. */
    var listingStale = false
        private set

    private fun dirOf(p: String): String = p.substringBeforeLast('/', "").ifEmpty { "/" }

    private fun join(dir: String, leaf: String) = if (dir == "/") "/$leaf" else "$dir/$leaf"

    /** `app.yaml` -> `app.edited.yaml`, then `app.edited-2.yaml` while the name is taken (lib/file-edit-client.ts copyNameFor). */
    internal fun copyNameFor(taken: Set<String> = emptySet()): String {
        var n = 1
        while (editedName(n) in taken) n++
        return editedName(n)
    }

    private fun editedName(n: Int): String {
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        return if (n == 1) "$stem.edited$ext" else "$stem.edited-$n$ext"
    }

    fun openCopyPrompt() {
        if (phase != EditorPhase.Ready || saving) return
        val first = copyNameFor()
        namePrompt = EditorNamePrompt(EditorPromptKind.Copy, first)
        touch()
        // Best effort: skip names that are taken already; a failed check leaves the first suggestion.
        scope.launch {
            val dir = dirOf(path)
            val candidates = (1..9).map { n -> editedName(n) }
            val answer = files.exists(candidates.map { join(dir, it) })
            if (answer is com.tether.app.client.FilesResult.Ok) {
                val taken = candidates.filterIndexed { i, _ -> answer.value.getOrNull(i) == true }.toSet()
                val pick = copyNameFor(taken)
                val now = namePrompt
                if (now != null && now.kind == EditorPromptKind.Copy && now.value == first && pick != first) {
                    namePrompt = now.copy(value = pick)
                }
            }
        }
    }

    /** New file: the browser's name prompt; the file is created empty and the editor opens on it. A dirty buffer goes through the guard first. */
    fun requestNewFile() {
        guard {
            namePrompt = EditorNamePrompt(EditorPromptKind.NewFile, "")
            touch()
        }
    }

    fun updateNamePrompt(value: String) {
        namePrompt = namePrompt?.copy(value = value, error = "")
    }

    fun closeNamePrompt() {
        namePrompt = null
        touch()
    }

    fun submitNamePrompt() {
        val prompt = namePrompt ?: return
        val value = prompt.value.trim()
        if (value.isEmpty() || prompt.submitting) return
        if (value.contains('/') || value.contains('\\')) {
            namePrompt = prompt.copy(value = value, error = "A file name cannot contain a slash.")
            return
        }
        namePrompt = prompt.copy(submitting = true, error = "")
        val dir = dirOf(path)
        when (prompt.kind) {
            EditorPromptKind.Copy -> submitCopy(value, dir)
            EditorPromptKind.NewFile -> submitNewFile(value, dir)
        }
    }

    private fun submitCopy(value: String, dir: String) {
        val doc = document ?: return
        scope.launch {
            val target = join(dir, value)
            val text = doc.text()
            val bytes = encode(text)
            val result = if (bytes.size > MAX_EDIT_BYTES) EditSave.TooLarge(FileEditCopy.TOO_LARGE) else files.saveEdit(target, bytes, base = null, create = true, bom = read?.bom)
            when (result) {
                is EditSave.Ok -> {
                    // The editor now shows the COPY, clean; the original is unchanged.
                    path = result.realPath.ifEmpty { target }
                    name = value
                    if (result.sha256.isNotEmpty()) token = result.sha256
                    if (doc.text() == text) doc.markSaved() else doc.markSavedAs(text)
                    everSaved = true
                    listingStale = true
                    isNew = false
                    saveRow = null
                    lastSave = null
                    sheetOpen = false
                    namePrompt = null
                    snack = "Saved as $value. The original is unchanged."
                    snackUndo = null
                    snackSeq++
                }
                is EditSave.Exists -> namePrompt = namePrompt?.copy(submitting = false, error = result.message)
                is EditSave.Error -> namePrompt = namePrompt?.copy(submitting = false, error = result.message.ifEmpty { "That file could not be saved." })
                else -> namePrompt = namePrompt?.copy(submitting = false, error = "That file could not be saved.")
            }
            touch()
        }
    }

    private fun submitNewFile(value: String, dir: String) {
        scope.launch {
            when (val result = files.touch(dir, value)) {
                is com.tether.app.client.FilesResult.Ok -> {
                    namePrompt = null
                    listingStale = true
                    path = result.value.path ?: join(dir, value)
                    name = value
                    isNew = true
                    saveRow = null
                    lastSave = null
                    sheetOpen = false
                    guardAfter = null
                    open()
                }
                is com.tether.app.client.FilesResult.Failed -> namePrompt = namePrompt?.copy(submitting = false, error = result.message)
            }
            touch()
        }
    }

    fun undo() {
        if (document?.undo() == true) caretMoved()
    }

    fun redo() {
        if (document?.redo() == true) caretMoved()
    }

    /** Tab: two spaces at the caret (CodeMirror's default indent unit), or over a selection. */
    fun indent() {
        val doc = document ?: return
        doc.userEdit(doc.selStart, doc.selEnd, "  ")
        caretMoved()
    }

    /** Outdent: up to two leading spaces (or one tab) off the caret's line. */
    fun outdent() {
        val doc = document ?: return
        val caret = doc.focus
        val lineStart = lineStartOf(doc, caret)
        val head = doc.slice(lineStart, minOf(lineStart + 2, doc.length))
        val n = when {
            head.startsWith("\t") -> 1
            head.startsWith("  ") -> 2
            head.startsWith(" ") -> 1
            else -> 0
        }
        if (n == 0) return
        doc.userEdit(lineStart, lineStart + n, "", caretAfter = maxOf(lineStart, caret - n))
        caretMoved()
    }

    fun snackShown() {
        snack = null
        snackUndo = null
    }

    fun caretMoved() {
        caretMoves++
        touch()
    }

    private fun lineStartOf(doc: EditorDocument, offset: Int): Int {
        var o = offset.coerceIn(0, doc.length)
        while (o > 0 && doc.slice(o - 1, o) != "\n") o--
        return o
    }

    private companion object {
        const val OFF_THREAD_CHARS = 256 * 1024
    }
}
