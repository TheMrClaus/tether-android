package com.tether.app.ui.files.edit

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tether.app.client.EditOpen
import com.tether.app.client.EditRead
import com.tether.app.client.EditSave
import com.tether.app.client.FileEditCopy
import com.tether.app.client.WorkspaceFiles
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class EditorPhase { Opening, Failed, Ready }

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
    val path: String,
    val name: String,
    /** The listed size, for the loading bar's copy. */
    val listedSize: Long,
    private val scope: CoroutineScope,
    /** The open ended without an editor: view only, gone, or an older server. The browser goes back to the preview. */
    private val onRefused: (EditOpen) -> Unit = {},
    private val encode: suspend (String) -> ByteArray = { text ->
        if (text.length < 256 * 1024) text.toByteArray(Charsets.UTF_8) else withContext(Dispatchers.Default) { text.toByteArray(Charsets.UTF_8) }
    },
) {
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

    /** A one-line outcome for the Snackbar (`Saved`). */
    var snack by mutableStateOf<String?>(null)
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
    }

    fun save() {
        val doc = document ?: return
        if (saving || phase != EditorPhase.Ready) return
        saving = true
        saveRow = null
        lastSave = null
        scope.launch {
            val savedText = doc.text()
            val bytes = encode(savedText)
            val result = files.saveEdit(path, bytes, base = token, bom = read?.bom)
            saving = false
            lastSave = result
            when (result) {
                is EditSave.Ok -> {
                    if (result.sha256.isNotEmpty()) token = result.sha256
                    if (doc.text() == savedText) doc.markSaved() else doc.markSavedAs(savedText)
                    everSaved = true
                    snack = "Saved"
                }
                is EditSave.Conflict -> saveRow = result.message
                is EditSave.Gone -> saveRow = result.message
                is EditSave.Exists -> saveRow = result.message
                is EditSave.TooLarge -> saveRow = result.message
                is EditSave.ViewOnly -> saveRow = result.notice
                is EditSave.Error -> saveRow = result.message.ifEmpty { FileEditCopy.SAVE_FAILED }
            }
            touch()
        }
    }

    /** Discard changes: the text goes back to what is on disk. One history step, so Undo brings the edits back. */
    fun discard() {
        val doc = document ?: return
        val base = doc.baselineText()
        if (doc.text() == base) return
        doc.replace(0, doc.length, base, caretAfter = 0)
        saveRow = null
        lastSave = null
        caretMoved()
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
