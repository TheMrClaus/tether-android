package com.tether.app.client

import com.tether.app.protocol.TetherJson
import com.tether.app.protocol.i18n.tr
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/**
 * The file editor's two HTTP routes (`GET /api/files/edit`, `PUT /api/files/save`, no protocol bump) as typed
 * results, the native twin of the browser client in `lib/file-edit-client.ts` over `lib/workspace-file-edit.ts`.
 * Everything here is pure (status + body in, a result out) so every refusal is provable without a socket.
 */
const val MAX_EDIT_BYTES: Long = 5L * 1024L * 1024L

/** Does the paired server have the edit route? (`HEAD /api/files/edit`: 204 yes, 404 an older server.) */
enum class EditRoute { Present, Absent, Unknown }

/** Why a file opens as view only (the server's `code`). */
enum class EditViewOnly(val code: String) {
    TooLarge("too_large"),
    NotUtf8("not_utf8"),
    Binary("binary"),
    NotWritable("not_writable"),
    Protected("protected"),
    ;

    companion object {
        fun of(code: String?): EditViewOnly? = entries.firstOrNull { it.code == code }
    }
}

/** What `GET /api/files/edit` answers for a file that can be edited. */
data class EditRead(
    val path: String,
    val realPath: String,
    val isLink: Boolean,
    val size: Long,
    val mtimeNs: String,
    val sha256: String,
    val eol: String,
    val bom: Boolean,
    val finalNewline: Boolean,
    val mode: Int,
    val text: String,
)

data class DiskVersion(val sha256: String, val size: Long, val mtimeNs: String)

sealed interface EditOpen {
    data class Ok(val read: EditRead) : EditOpen

    /** The file opens in view mode: [notice] is the web's sentence for [reason], shown verbatim above the preview. */
    data class ViewOnly(val reason: EditViewOnly, val notice: String) : EditOpen

    /** The file is no longer there (`not_found`): back to the preview with the server's sentence. */
    data class Gone(val message: String) : EditOpen

    /** An older server: the route answered 404 without a coded refusal. No Edit entry at all. */
    data object Unsupported : EditOpen

    /** Anything else (network, signed out, a refusal without a view-only meaning): [message] is the sentence to show. */
    data class Error(val message: String) : EditOpen
}

sealed interface EditSave {
    data class Ok(val sha256: String, val size: Long, val mtimeNs: String, val mode: Int, val inPlace: Boolean, val realPath: String) : EditSave

    /** 409 `conflict`: [text] is the disk version when it can be compared, else null with the [reason]. */
    data class Conflict(val message: String, val current: DiskVersion, val text: String?, val reason: EditViewOnly?) : EditSave

    /** 409 `gone`: the file was deleted or moved since it was opened. */
    data class Gone(val message: String) : EditSave

    /** 409 `exists`: a create found the name taken. */
    data class Exists(val message: String) : EditSave

    /** 413: the text grew past the limit. */
    data class TooLarge(val message: String) : EditSave

    /** The server now refuses the file for a view-only reason (not writable, protected). */
    data class ViewOnly(val reason: EditViewOnly, val notice: String) : EditSave

    /** Every other refusal or failure: [message] is the sentence, edits stay. */
    data class Error(val message: String) : EditSave
}

object FileEditCopy {
    val NETWORK: String get() = tr("Tether could not be reached. Your edits are still here; check the connection, then save again.")
    val OPEN_NETWORK: String get() = tr("Tether could not be reached. Check the connection, then try again.")
    val SIGNED_OUT: String get() = tr("You are signed out. Sign in again in another tab, then save; your edits stay here while this tab is open.")
    val TOO_LARGE: String get() = tr("The text is now larger than 5 MB, the limit for saving here. Make it smaller, then save.")
    val SAVE_FAILED: String get() = tr("That file could not be saved.")
    val OPEN_FAILED: String get() = tr("That file could not be opened.")
    val OPEN_TITLE: String get() = tr("Tether could not open this file for editing.")

    /** lib/file-edit-client.ts REFUSAL. */
    fun viewOnly(reason: EditViewOnly): String = when (reason) {
        EditViewOnly.TooLarge -> tr("View only: this file is larger than 5 MB, the editing limit.")
        EditViewOnly.NotUtf8 -> tr("View only: this file is not UTF-8 text, so Tether does not edit it. Characters that are not UTF-8 show as �.")
        EditViewOnly.Binary -> tr("View only: this file is not text, so Tether does not edit it.")
        EditViewOnly.NotWritable -> tr("View only: the host account cannot write to this file.")
        EditViewOnly.Protected -> tr("View only: this is one of Tether's own files, which are not changed from here.")
    }
}

object FileEditWire {
    private fun parse(text: String): JsonObject? = try {
        TetherJson.parseToJsonElement(text) as? JsonObject
    } catch (_: Exception) {
        null
    }

    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun JsonObject.num(k: String) = (this[k] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
    private fun JsonObject.flag(k: String) = (this[k] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull

    private fun errorOf(body: JsonObject?, fallback: String): String = body?.str("error")?.takeIf { it.isNotEmpty() } ?: fallback

    /** `GET /api/files/edit` -> [EditOpen]. [body] is the response text, or null when it could not be read. */
    fun parseOpen(status: Int, body: String?): EditOpen {
        val obj = body?.let(::parse)
        if (status == 401) return EditOpen.Error(FileEditCopy.SIGNED_OUT)
        if (status in 200..299) {
            val o = obj ?: return EditOpen.Error(FileEditCopy.OPEN_NETWORK)
            val text = o.str("text") ?: return EditOpen.Error(FileEditCopy.OPEN_NETWORK)
            val sha = o.str("sha256") ?: return EditOpen.Error(FileEditCopy.OPEN_NETWORK)
            return EditOpen.Ok(
                EditRead(
                    path = o.str("path").orEmpty(),
                    realPath = o.str("realPath").orEmpty(),
                    isLink = o.flag("isLink") == true,
                    size = o.num("size")?.toLong() ?: text.length.toLong(),
                    mtimeNs = o.str("mtimeNs").orEmpty(),
                    sha256 = sha,
                    eol = o.str("eol") ?: "lf",
                    bom = o.flag("bom") == true,
                    finalNewline = o.flag("finalNewline") == true,
                    mode = o.num("mode")?.toInt() ?: 0,
                    text = text,
                ),
            )
        }
        val code = obj?.str("code")
        val message = errorOf(obj, FileEditCopy.OPEN_FAILED)
        EditViewOnly.of(code)?.let { return EditOpen.ViewOnly(it, FileEditCopy.viewOnly(it)) }
        // An older server has no such route: a plain 404 with no coded refusal.
        if (status == 404 && code == null) return EditOpen.Unsupported
        if (status == 404) return EditOpen.Gone(message)
        return EditOpen.Error(message)
    }

    /** `PUT /api/files/save` -> [EditSave]. */
    fun parseSave(status: Int, body: String?, sentBytes: Int): EditSave {
        val obj = body?.let(::parse)
        if (status in 200..299) {
            return EditSave.Ok(
                sha256 = obj?.str("sha256").orEmpty(),
                size = obj?.num("size")?.toLong() ?: sentBytes.toLong(),
                mtimeNs = obj?.str("mtimeNs").orEmpty(),
                mode = obj?.num("mode")?.toInt() ?: 0,
                inPlace = obj?.flag("inPlace") == true,
                realPath = obj?.str("realPath").orEmpty(),
            )
        }
        if (status == 401) return EditSave.Error(FileEditCopy.SIGNED_OUT)
        val code = obj?.str("code")
        val message = errorOf(obj, FileEditCopy.SAVE_FAILED)
        if (status == 409 && code == "conflict") {
            val cur = obj?.get("current") as? JsonObject
            val reason = EditViewOnly.of(obj?.str("reason"))
            val text = obj?.str("text")?.takeIf { obj.flag("compare") != false }
            return EditSave.Conflict(
                message,
                DiskVersion(cur?.str("sha256").orEmpty(), cur?.num("size")?.toLong() ?: 0L, cur?.str("mtimeNs").orEmpty()),
                text,
                reason,
            )
        }
        if (status == 409 && code == "gone") return EditSave.Gone(message)
        if (status == 409 && code == "exists") return EditSave.Exists(message)
        if (status == 413) return EditSave.TooLarge(FileEditCopy.TOO_LARGE)
        if (code == "not_writable" || code == "protected") {
            EditViewOnly.of(code)?.let { return EditSave.ViewOnly(it, FileEditCopy.viewOnly(it)) }
        }
        return EditSave.Error(message)
    }
}
