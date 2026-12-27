package com.tether.app.client

import com.tether.app.protocol.i18n.tr
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * T11.1: the workspace file browser's HTTP routes (`/api/files`, `/api/files/list|mkdir|touch|rename|move|copy|upload`, server.mjs 7152-7390), the
 * native twin of the `fetch` calls in components/workspace-file-browser.tsx.
 *
 * Trust boundary: every call goes ONLY to the paired server, with the one credential in force
 * (see [HttpWorkspaceFiles]); a redirect is never followed. Everything the server sends back
 * (names, paths, file bytes, error copy) is untrusted content: it is shown as text or decoded
 * as a bitmap, never executed, and never used to build a local filesystem path.
 *
 * Paths are the server's own absolute paths (the listing's `path` / `current` / `parent`), sent
 * back verbatim; the server resolves every one through its workspace containment authority.
 */
interface WorkspaceFiles {
    /** `GET /api/files/list?path=`: the folder's entries (the server orders them: folders first, then by name). */
    suspend fun list(path: String): FilesResult<WorkspaceFileListing>

    /** `POST /api/files/mkdir {path, name}`: a folder [name] inside [parent]. */
    suspend fun mkdir(parent: String, name: String): FilesResult<WorkspaceMutation>

    /** `POST /api/files/touch {path, name}`: an empty file [name] inside [parent]. */
    suspend fun touch(parent: String, name: String): FilesResult<WorkspaceMutation>

    /** `POST /api/files/rename {path, name}`. */
    suspend fun rename(path: String, name: String): FilesResult<WorkspaceMutation>

    /** `POST /api/files/move {path, destination}`: [destination] is a folder. */
    suspend fun move(path: String, destination: String): FilesResult<WorkspaceMutation>

    /** `POST /api/files/copy {path, destination}`: [destination] is a folder. */
    suspend fun copy(path: String, destination: String): FilesResult<WorkspaceMutation>

    /** `DELETE /api/files?path=`: irreversible (a folder goes with everything inside it). */
    suspend fun delete(path: String): FilesResult<WorkspaceMutation>

    /**
     * `PUT /api/files/upload?path=&name=` with the raw bytes as the body, streamed from
     * [source] (never buffered whole) and refused locally past [MAX_UPLOAD_BYTES], the
     * server's own cap. [overwrite] adds `overwrite=1`; the web never sets it.
     */
    suspend fun upload(parent: String, name: String, source: UploadSource, overwrite: Boolean = false): FilesResult<WorkspaceMutation>

    /** `HEAD /api/files?path=`: the file's current length and type, no body. */
    suspend fun head(path: String): FilesResult<FileHead>

    /**
     * Does the file route serve [path]? A failure carries the server's own `{error}` (a HEAD has no body to read it
     * from, so this is a one-byte GET); the default asks [head]. A file the server will not list but does serve
     * (a dotfile, a symlink) is a success.
     */
    suspend fun probe(path: String): FilesResult<Unit> = when (val r = head(path)) {
        is FilesResult.Ok -> FilesResult.Ok(Unit)
        is FilesResult.Failed -> r
    }

    /**
     * The text preview (workspace-file-browser.tsx selectFile): `GET /api/files?path=` with
     * `Range: bytes=0-(MAX_TEXT_PREVIEW_BYTES-1)` when [listedSize] > 0, and at most
     * [MAX_TEXT_PREVIEW_BYTES] read even if the server ignores the range, decoded as UTF-8.
     */
    suspend fun readText(path: String, listedSize: Long): FilesResult<String>

    /**
     * [readText] plus whether the bytes read are NOT valid UTF-8 (a streaming strict decode, like the web's
     * `TextDecoder("utf-8", {fatal: true}).decode(bytes, {stream: true})`: a cut in the middle of a character passes).
     * Default: the text only, flagged valid.
     */
    suspend fun readTextChecked(path: String, listedSize: Long): FilesResult<TextRead> =
        when (val r = readText(path, listedSize)) {
            is FilesResult.Ok -> FilesResult.Ok(TextRead(r.value, notUtf8 = false))
            is FilesResult.Failed -> r
        }

    /**
     * `GET /api/files?path=` streamed into [sink] and cut off past [maxBytes] (refused before
     * any byte when the declared length is already over). Returns the byte count.
     */
    suspend fun download(path: String, maxBytes: Long, sink: OutputStream): FilesResult<Long>

    /**
     * One ranged read of `GET /api/files?path=` (`Range: bytes=offset-(offset+length-1)`, the single
     * byte range the server answers with 206; the web's `<video>` seeks with the same requests): at
     * most [length] bytes from [offset], however large the file is, never the whole file. The
     * paired server and its credential are read afresh for every call, like every read here.
     *
     * [pinnedOrigin] (a previous result's [RangeRead.origin]) keeps a long read sequence on ONE
     * server: when the paired server is no longer that origin (another server, or a sign-in to
     * one), the call fails before anything is sent, so a player never mixes two servers' bytes
     * and the credential never goes to an origin the read did not start on.
     *
     * [serverWords]: a refusal carries the server's own `{error}` copy (the file viewer's probe shows it); off, the fallback only.
     * Default body: an implementation that cannot read ranges (a fake in a test) fails the call.
     */
    suspend fun readRange(path: String, offset: Long, length: Int, pinnedOrigin: String? = null, serverWords: Boolean = false): FilesResult<RangeRead> =
        FilesResult.Failed(FilesCopy.FILE_FALLBACK)

    /**
     * `POST /api/files/exists {paths}` (one request: at most [ExistsBatches.MAX_PATHS] paths and [ExistsBatches.MAX_BODY]
     * characters; see [ExistsBatches.split]). Ok only for a 200 JSON answer whose `exists` array has one entry per path;
     * an entry is the server's explicit true / false, or null when it is anything else. Every other outcome (an older
     * server's 404, a 401/403, a gateway's page, a network error) is a failure: the caller keeps what it had.
     * Default body: an implementation that cannot ask (a fake in a test) fails the call.
     */
    suspend fun exists(paths: List<String>): FilesResult<List<Boolean?>> = FilesResult.Failed(FilesCopy.FILE_FALLBACK)

    /**
     * D3-28: mints the sandboxed preview capability URL of an svg/html file (`GET /api/files/preview?path=`, a 303) and
     * returns the ABSOLUTE url on the paired origin. The url is a bearer token: open it, never log or keep it.
     */
    suspend fun previewLocation(path: String): FilesResult<String> = FilesResult.Failed(FilesCopy.PREVIEW_FALLBACK)

    // File editor (`GET /api/files/edit`, `PUT /api/files/save`): see FileEditRoutes.kt.

    /** `HEAD /api/files/edit`: does the paired server have the edit route? Default: unknown (a fake that cannot ask). */
    suspend fun editRoute(): EditRoute = EditRoute.Unknown

    /** `GET /api/files/edit?path=`: the whole file for editing, or the typed refusal. */
    suspend fun readForEdit(path: String): EditOpen = EditOpen.Error(FileEditCopy.OPEN_FAILED)

    /**
     * `PUT /api/files/save?path=&base=&force=&create=&bom=` with the UTF-8 [bytes] as the raw body. [base] is the
     * `sha256` the read returned; [force] the disk token a conflict returned; [create] refuses an existing name.
     */
    suspend fun saveEdit(path: String, bytes: ByteArray, base: String?, force: String? = null, create: Boolean = false, bom: Boolean? = null): EditSave =
        EditSave.Error(FileEditCopy.SAVE_FAILED)

    /** No server / not signed in: every call fails without touching the network. */
    object Unavailable : WorkspaceFiles {
        private fun <T> no(fallback: String): FilesResult<T> = FilesResult.Failed(fallback)
        override suspend fun list(path: String): FilesResult<WorkspaceFileListing> = no(FilesCopy.LIST_FALLBACK)
        override suspend fun mkdir(parent: String, name: String): FilesResult<WorkspaceMutation> = no(FilesCopy.MKDIR_FALLBACK)
        override suspend fun touch(parent: String, name: String): FilesResult<WorkspaceMutation> = no(FilesCopy.TOUCH_FALLBACK)
        override suspend fun rename(path: String, name: String): FilesResult<WorkspaceMutation> = no(FilesCopy.RENAME_FALLBACK)
        override suspend fun move(path: String, destination: String): FilesResult<WorkspaceMutation> = no(FilesCopy.ACTION_FALLBACK)
        override suspend fun copy(path: String, destination: String): FilesResult<WorkspaceMutation> = no(FilesCopy.ACTION_FALLBACK)
        override suspend fun delete(path: String): FilesResult<WorkspaceMutation> = no(FilesCopy.DELETE_FALLBACK)
        override suspend fun upload(parent: String, name: String, source: UploadSource, overwrite: Boolean): FilesResult<WorkspaceMutation> =
            no(FilesCopy.uploadFallback(name))
        override suspend fun head(path: String): FilesResult<FileHead> = no(FilesCopy.FILE_FALLBACK)
        override suspend fun readText(path: String, listedSize: Long): FilesResult<String> = no(FilesCopy.TEXT_FALLBACK)
        override suspend fun download(path: String, maxBytes: Long, sink: OutputStream): FilesResult<Long> = no(FilesCopy.FILE_FALLBACK)
    }

    companion object {
        /** workspace-file-browser.tsx MAX_TEXT_PREVIEW_BYTES. */
        const val MAX_TEXT_PREVIEW_BYTES: Long = 1024L * 1024L

        /** server.mjs MAX_UPLOAD_BYTES (the server answers 413 past it). */
        const val MAX_UPLOAD_BYTES: Long = 512L * 1024L * 1024L

        /**
         * A listing larger than this is refused rather than parsed (the web has no cap; a folder
         * whose JSON listing passes 8 MiB is ~50k entries, far past anything the list can show).
         */
        const val MAX_LISTING_BYTES: Long = 8L * 1024L * 1024L
    }
}

/** lib/protocol.ts WorkspaceFileEntry. */
data class WorkspaceFileEntry(
    val name: String,
    val path: String,
    val size: Long,
    /** Milliseconds since the epoch (the server's `mtimeMs`, which can carry a fraction). */
    val mtime: Double,
    val isDirectory: Boolean,
)

data class WorkspaceBreadcrumb(val name: String, val path: String)

/** lib/protocol.ts WorkspaceFileListing. */
data class WorkspaceFileListing(
    val current: String,
    val parent: String?,
    val breadcrumbs: List<WorkspaceBreadcrumb>,
    val entries: List<WorkspaceFileEntry>,
)

/** lib/protocol.ts WorkspaceMutationResult: `parent` is the folder to re-list. */
data class WorkspaceMutation(val parent: String?, val path: String? = null, val size: Long? = null)

/**
 * What a ranged read got: [bytes] from the requested offset (shorter than asked at the end of the
 * file, empty past it), the file's [total] length when the server said (Content-Range / Content-Length),
 * and the [origin] it came from (scheme://host:port), to pin the next read to.
 */
class RangeRead(val bytes: ByteArray, val total: Long?, val origin: String)

/** What `HEAD /api/files` reports. [length] is null when the server sent no usable Content-Length. */
data class FileHead(val length: Long?, val contentType: String?)

/** A text read: the lenient UTF-8 text and the strict streaming verdict. */
data class TextRead(val text: String, val notUtf8: Boolean)

sealed interface FilesResult<out T> {
    data class Ok<T>(val value: T) : FilesResult<T>

    /**
     * [message] is the server's `{error}` copy when it sent one (web readJsonOrThrow), else the
     * operation's fallback. [status] is the HTTP status, null for a local refusal or a transport
     * failure. [tooLarge] marks a size cap (local or the server's 413).
     */
    data class Failed(val message: String, val status: Int? = null, val tooLarge: Boolean = false, val unreachable: Boolean = false) : FilesResult<Nothing>
}

/** An upload body: opened once, read once (the request body is one-shot, never replayed). */
interface UploadSource {
    /** Bytes, when known up front (sent as Content-Length); null streams it chunked. */
    val length: Long?

    @Throws(IOException::class)
    fun open(): InputStream
}

/** The web's user-facing copy for every /api/files outcome it names. */
object FilesCopy {
    val LIST_FALLBACK: String get() = tr("This folder could not be opened.")
    val TEXT_FALLBACK: String get() = tr("This text file could not be opened.")
    val MKDIR_FALLBACK: String get() = tr("That folder could not be created.")
    val TOUCH_FALLBACK: String get() = tr("That file could not be created.")
    val RENAME_FALLBACK: String get() = tr("That item could not be renamed.")
    val DELETE_FALLBACK: String get() = tr("That item could not be deleted.")
    val ACTION_FALLBACK: String get() = tr("That action could not be completed.")
    val UPLOAD_TOO_LARGE: String get() = tr("Uploads are limited to 512 MB.")
    fun uploadFallback(name: String) = tr("\"{name}\" could not be uploaded.", "name" to name)

    /** Native-only copy (no web counterpart). */
    val PREVIEW_FALLBACK: String get() = tr("This preview could not be opened.")
    val FILE_FALLBACK: String get() = tr("This file could not be opened.")
    val UNREACHABLE: String get() = tr("The server could not be reached.")
    val NOT_SIGNED_IN: String get() = tr("Sign in to browse workspace files.")
    val LOCAL_NETWORK_BLOCKED: String get() = tr("Local network access is blocked.")
    val DOWNLOAD_TOO_LARGE: String get() = tr("This file is too large to open here.")
}
