package com.tether.app.client

import com.tether.app.protocol.TetherJson
import java.io.IOException
import java.io.OutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.Buffer
import okio.BufferedSink
import okio.source

/**
 * Where a /api/files call may go, decided per call from ONE consistent read of the client's
 * (server, credential) pair, so a sign-in to another server between two calls can never pair
 * this server's credential with that server's origin.
 */
sealed interface FilesAuthority {
    data object SignedOut : FilesAuthority
    data object LocalNetworkBlocked : FilesAuthority

    /**
     * The paired server's [origin] and the one way to attach its credential to a request.
     * [sign] is RealTetherClient's `authorize` (the only place the two credential kinds differ);
     * this class never sees the credential itself.
     */
    class Paired(val origin: HttpUrl, val sign: (Request.Builder) -> Request.Builder) : FilesAuthority
}

/**
 * [WorkspaceFiles] over OkHttp. [http] MUST NOT follow redirects (RealTetherClient's `authHttp`):
 * OkHttp drops `Authorization` on a cross-host redirect but keeps a hand-set `Cookie`, so a
 * followed 3xx could hand the credential to another origin. A 3xx is therefore just a failure.
 *
 * Every URL is built on [FilesAuthority.Paired.origin] with a fixed route path; only the query
 * carries caller data, percent-encoded exactly as the web's `encodeURIComponent`. Cancelling the
 * calling coroutine cancels the HTTP call (the web's AbortController).
 */
class HttpWorkspaceFiles(
    private val http: OkHttpClient,
    private val authority: () -> FilesAuthority,
    // The server's caps; parameters only so tests can reach them without moving 512 MB.
    private val uploadCap: Long = WorkspaceFiles.MAX_UPLOAD_BYTES,
    private val listingCap: Long = WorkspaceFiles.MAX_LISTING_BYTES,
) : WorkspaceFiles {

    /**
     * ta-daw9: the paired client with only its read timeout lifted, for the reads that move a file's bytes (a
     * preview, a download, a Range read for the video player). The web's fetch / `<video>` has no stall limit: a
     * stalled byte stream just waits. Redirect rules, interceptors, the connect timeout and the rest stay the
     * paired client's; a dead connection still ends the call (a socket error is an IOException). Listings and
     * mutations keep [http] as is.
     */
    private val streamHttp: OkHttpClient by lazy { http.newBuilder().readTimeout(0, java.util.concurrent.TimeUnit.MILLISECONDS).build() }

    init {
        require(!http.followRedirects && !http.followSslRedirects) {
            "HttpWorkspaceFiles needs a client that never follows redirects (the credential must stay on its origin)"
        }
    }

    override suspend fun list(path: String): FilesResult<WorkspaceFileListing> {
        val fallback = FilesCopy.LIST_FALLBACK
        return call(fallback, { route("/api/files/list", "path" to path).header("Accept", "application/json") }) { response ->
            if (!response.isSuccessful) return@call failure(response, fallback)
            val text = readCapped(response, listingCap) ?: return@call FilesResult.Failed(fallback, response.code)
            parseListing(text)?.let { FilesResult.Ok(it) } ?: FilesResult.Failed(fallback, response.code)
        }
    }

    override suspend fun mkdir(parent: String, name: String) =
        postJson("/api/files/mkdir", FilesCopy.MKDIR_FALLBACK, "path" to parent, "name" to name)

    override suspend fun touch(parent: String, name: String) =
        postJson("/api/files/touch", FilesCopy.TOUCH_FALLBACK, "path" to parent, "name" to name)

    override suspend fun rename(path: String, name: String) =
        postJson("/api/files/rename", FilesCopy.RENAME_FALLBACK, "path" to path, "name" to name)

    override suspend fun move(path: String, destination: String) =
        postJson("/api/files/move", FilesCopy.ACTION_FALLBACK, "path" to path, "destination" to destination)

    override suspend fun copy(path: String, destination: String) =
        postJson("/api/files/copy", FilesCopy.ACTION_FALLBACK, "path" to path, "destination" to destination)

    override suspend fun delete(path: String): FilesResult<WorkspaceMutation> {
        val fallback = FilesCopy.DELETE_FALLBACK
        return call(fallback, { route("/api/files", "path" to path).header("Accept", "application/json").delete() }) { mutation(it, fallback) }
    }

    override suspend fun upload(parent: String, name: String, source: UploadSource, overwrite: Boolean): FilesResult<WorkspaceMutation> {
        val fallback = FilesCopy.uploadFallback(name)
        val declared = source.length
        // The server refuses a declared length past its cap with 413 before reading a byte;
        // refusing here saves opening (and the radio sending) any of it.
        if (declared != null && declared > uploadCap) {
            return FilesResult.Failed(FilesCopy.UPLOAD_TOO_LARGE, tooLarge = true)
        }
        val query = buildList {
            add("path" to parent)
            add("name" to name)
            if (overwrite) add("overwrite" to "1")
        }.toTypedArray()
        return try {
            call(fallback, { route("/api/files/upload", *query).header("Accept", "application/json").put(StreamingBody(source, uploadCap)) }) {
                mutation(it, fallback)
            }
        } catch (_: UploadTooLarge) {
            FilesResult.Failed(FilesCopy.UPLOAD_TOO_LARGE, tooLarge = true)
        }
    }

    override suspend fun head(path: String): FilesResult<FileHead> {
        val fallback = FilesCopy.FILE_FALLBACK
        return call(fallback, { route("/api/files", "path" to path).head() }) { response ->
            if (!response.isSuccessful) return@call FilesResult.Failed(fallback, response.code)
            FilesResult.Ok(FileHead(response.header("Content-Length")?.toLongOrNull()?.takeIf { it >= 0 }, response.header("Content-Type")))
        }
    }

    override suspend fun exists(paths: List<String>): FilesResult<List<Boolean?>> {
        val fallback = FilesCopy.FILE_FALLBACK
        val body = ExistsBatches.body(paths).toRequestBody(JSON)
        return call(fallback, { route("/api/files/exists").header("Accept", "application/json").post(body) }) { response ->
            if (response.code != 200) return@call FilesResult.Failed(fallback, response.code)
            val text = readCapped(response, ERROR_BODY_CAP) ?: return@call FilesResult.Failed(fallback, response.code)
            val answers = (parseObject(text)?.get("exists") as? JsonArray)
                ?.takeIf { it.size == paths.size }
                ?: return@call FilesResult.Failed(fallback, response.code)
            // Only an explicit true / false is an answer; anything else in a slot is "not answered".
            FilesResult.Ok(answers.map { (it as? JsonPrimitive)?.takeIf { p -> !p.isString }?.booleanOrNull })
        }
    }

    override suspend fun probe(path: String): FilesResult<Unit> {
        val fallback = FilesCopy.FILE_FALLBACK
        return call(fallback, { route("/api/files", "path" to path).header("Range", "bytes=0-0").header("Accept-Encoding", "identity") }, streaming = true) { response ->
            // 200/206: served. 416: an empty file (nothing to range over) is still a file.
            if (response.isSuccessful || response.code == 416) FilesResult.Ok(Unit) else failure(response, fallback)
        }
    }

    /**
     * D3-28 (GH #339): `GET /api/files/preview?path=` answers 303 to `/preview/<token>/<path>`. The redirect is read, never
     * followed; only a relative `/preview/` Location is accepted and it is resolved on the PAIRED origin (a server-chosen
     * host or scheme is refused). No `Sec-Fetch-Site` is sent (absent = allowed by the server). The URL carries a bearer
     * token: it is returned to the caller to open and is never logged or kept here.
     */
    override suspend fun previewLocation(path: String): FilesResult<String> {
        val fallback = FilesCopy.PREVIEW_FALLBACK
        return call(fallback, { route("/api/files/preview", "path" to path).header("Accept", "application/json") }, passRedirect = true) { response ->
            if (response.code != 303) return@call failure(response, fallback)
            // The origin this very request went to (one read): a second authority() read could see a re-pair in between.
            val resolved = previewTarget(response.header("Location"), response.request.url)
                ?: return@call FilesResult.Failed(fallback, response.code)
            FilesResult.Ok(resolved)
        }
    }

    override suspend fun readText(path: String, listedSize: Long): FilesResult<String> {
        val fallback = FilesCopy.TEXT_FALLBACK
        val cap = WorkspaceFiles.MAX_TEXT_PREVIEW_BYTES
        return call(fallback, {
            route("/api/files", "path" to path).header("Accept", "text/plain").apply {
                // Metadata can race a growing file: bound the response too (web selectFile).
                if (listedSize > 0) header("Range", "bytes=0-${cap - 1}")
            }
        }, streaming = true) { response ->
            // The web reads no error body here: a failed preview always says the same thing.
            if (!response.isSuccessful) return@call FilesResult.Failed(fallback, response.code)
            FilesResult.Ok(readPrefix(response, cap).readUtf8())
        }
    }

    override suspend fun readTextChecked(path: String, listedSize: Long): FilesResult<TextRead> {
        val fallback = FilesCopy.TEXT_FALLBACK
        val cap = WorkspaceFiles.MAX_TEXT_PREVIEW_BYTES
        return call(fallback, {
            route("/api/files", "path" to path).header("Accept", "text/plain").apply {
                if (listedSize > 0) header("Range", "bytes=0-${cap - 1}")
            }
        }, streaming = true) { response ->
            if (!response.isSuccessful) return@call FilesResult.Failed(fallback, response.code)
            val buffer = readPrefix(response, cap)
            val bytes = buffer.clone().readByteArray()
            FilesResult.Ok(TextRead(buffer.readUtf8(), notUtf8 = !Utf8Stream.isValid(bytes)))
        }
    }

    override suspend fun download(path: String, maxBytes: Long, sink: OutputStream): FilesResult<Long> {
        val fallback = FilesCopy.FILE_FALLBACK
        return call(fallback, { route("/api/files", "path" to path) }, streaming = true) { response ->
            if (!response.isSuccessful) return@call FilesResult.Failed(fallback, response.code)
            val declared = response.header("Content-Length")?.toLongOrNull()
            if (declared != null && declared > maxBytes) return@call FilesResult.Failed(FilesCopy.DOWNLOAD_TOO_LARGE, response.code, tooLarge = true)
            if (declared != null) (sink as? DeclaredLengthSink)?.declaredLength(declared)
            val source = response.body.source()
            val chunk = ByteArray(COPY_CHUNK)
            var total = 0L
            val input = source.inputStream()
            while (true) {
                val read = input.read(chunk)
                if (read == -1) break
                total += read
                // Past the cap: stop reading (the call is cancelled with the response) and keep nothing.
                if (total > maxBytes) return@call FilesResult.Failed(FilesCopy.DOWNLOAD_TOO_LARGE, response.code, tooLarge = true)
                sink.write(chunk, 0, read)
            }
            FilesResult.Ok(total)
        }
    }

    override suspend fun readRange(path: String, offset: Long, length: Int, pinnedOrigin: String?, serverWords: Boolean): FilesResult<RangeRead> {
        val fallback = FilesCopy.FILE_FALLBACK
        if (offset < 0 || length <= 0) return FilesResult.Failed(fallback)
        return call(fallback, {
            route("/api/files", "path" to path)
                .header("Range", "bytes=$offset-${offset + length - 1}")
                // A compressed answer would not be the bytes of the range.
                .header("Accept-Encoding", "identity")
        }, pinnedOrigin, streaming = true) { response ->
            val origin = originKey(response.request.url)
            when (response.code) {
                206 -> {
                    val range = parseContentRange(response.header("Content-Range")) ?: return@call FilesResult.Failed(fallback, response.code)
                    // The server must answer the range asked for, never some other part of the file.
                    if (range.start != offset) return@call FilesResult.Failed(fallback, response.code)
                    val want = minOf(length.toLong(), range.end - range.start + 1)
                    FilesResult.Ok(RangeRead(readPrefix(response, want).readByteArray(), range.total, origin))
                }
                // The server ignored the Range header: the body is the whole file from byte 0. Only
                // its first [length] bytes are read (the call is cancelled with the response); a
                // read from further in cannot be served without downloading the file, so it fails.
                200 -> {
                    if (offset != 0L) return@call FilesResult.Failed(fallback, response.code)
                    val total = response.header("Content-Length")?.toLongOrNull()?.takeIf { it >= 0 }
                    FilesResult.Ok(RangeRead(readPrefix(response, length.toLong()).readByteArray(), total, origin))
                }
                // Past the end (or an empty file): nothing to read, and the length says where the end is.
                416 -> {
                    val total = UNSATISFIED_RANGE.matchEntire(response.header("Content-Range")?.trim().orEmpty())
                        ?.groupValues?.get(1)?.toLongOrNull()
                        ?: return@call FilesResult.Failed(fallback, response.code)
                    FilesResult.Ok(RangeRead(ByteArray(0), total, origin))
                }
                else -> if (serverWords) failure(response, fallback) else FilesResult.Failed(fallback, response.code)
            }
        }
    }

    // ------------------------------------------------------------------

    // File editor

    override suspend fun editRoute(): EditRoute {
        val result = call(FilesCopy.FILE_FALLBACK, { route("/api/files/edit").head() }) { response ->
            FilesResult.Ok(
                when {
                    response.code == 204 || response.code == 200 -> EditRoute.Present
                    response.code == 404 -> EditRoute.Absent
                    else -> EditRoute.Unknown
                },
            )
        }
        return when (result) {
            is FilesResult.Ok -> result.value
            is FilesResult.Failed -> EditRoute.Unknown
        }
    }

    override suspend fun readForEdit(path: String): EditOpen {
        val result = call(FileEditCopy.OPEN_NETWORK, { route("/api/files/edit", "path" to path).header("Accept", "application/json") }, streaming = true) { response ->
            val text = readCapped(response, EDIT_BODY_CAP)
            FilesResult.Ok(FileEditWire.parseOpen(response.code, text))
        }
        return when (result) {
            is FilesResult.Ok -> result.value
            is FilesResult.Failed -> EditOpen.Error(if (result.message == FilesCopy.UNREACHABLE) FileEditCopy.OPEN_NETWORK else result.message)
        }
    }

    override suspend fun saveEdit(path: String, bytes: ByteArray, base: String?, force: String?, create: Boolean, bom: Boolean?): EditSave {
        if (bytes.size > MAX_EDIT_BYTES) return EditSave.TooLarge(FileEditCopy.TOO_LARGE)
        val query = buildList {
            add("path" to path)
            if (!base.isNullOrEmpty()) add("base" to base)
            if (!force.isNullOrEmpty()) add("force" to force)
            if (create) add("create" to "1")
            if (bom != null) add("bom" to if (bom) "1" else "0")
        }.toTypedArray()
        val body = bytes.toRequestBody(OCTET_STREAM)
        val result = call(FileEditCopy.NETWORK, { route("/api/files/save", *query).header("Accept", "application/json").put(body) }, streaming = true) { response ->
            FilesResult.Ok(FileEditWire.parseSave(response.code, readCapped(response, ERROR_BODY_CAP), bytes.size))
        }
        return when (result) {
            is FilesResult.Ok -> result.value
            is FilesResult.Failed -> EditSave.Error(if (result.message == FilesCopy.UNREACHABLE) FileEditCopy.NETWORK else result.message)
        }
    }

    private suspend fun postJson(route: String, fallback: String, vararg fields: Pair<String, String>): FilesResult<WorkspaceMutation> {
        val body = buildJsonObject { fields.forEach { (k, v) -> put(k, v) } }.toString().toRequestBody(JSON)
        return call(fallback, { route(route).header("Accept", "application/json").post(body) }) { mutation(it, fallback) }
    }

    /** web readJsonOrThrow: any 2xx succeeds (whatever the body), anything else carries `{error}`. */
    private fun mutation(response: Response, fallback: String): FilesResult<WorkspaceMutation> {
        if (!response.isSuccessful) return failure(response, fallback)
        val obj = readCapped(response, ERROR_BODY_CAP)?.let(::parseObject)
        return FilesResult.Ok(
            WorkspaceMutation(
                parent = obj?.string("parent"),
                path = obj?.string("path"),
                size = (obj?.get("size") as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.toLong(),
            ),
        )
    }

    private fun failure(response: Response, fallback: String): FilesResult.Failed {
        val message = readCapped(response, ERROR_BODY_CAP)?.let(::parseObject)?.string("error") ?: fallback
        return FilesResult.Failed(message, response.code, tooLarge = response.code == 413)
    }

    /** A request on the paired origin: [route] is a fixed path, [query] is encoded like encodeURIComponent. */
    private class RouteBuilder(private val origin: HttpUrl) {
        fun route(route: String, vararg query: Pair<String, String>): Request.Builder {
            val url = origin.newBuilder()
                .encodedPath(route)
                .encodedQuery(query.takeIf { it.isNotEmpty() }?.joinToString("&") { (k, v) -> "$k=${encodeUriComponent(v)}" })
                .fragment(null)
                .build()
            return Request.Builder().url(url)
        }
    }

    private suspend fun <T> call(
        fallback: String,
        build: RouteBuilder.() -> Request.Builder,
        pinnedOrigin: String? = null,
        streaming: Boolean = false,
        passRedirect: Boolean = false,
        handle: (Response) -> FilesResult<T>,
    ): FilesResult<T> {
        val paired = when (val a = authority()) {
            FilesAuthority.SignedOut -> return FilesResult.Failed(FilesCopy.NOT_SIGNED_IN)
            FilesAuthority.LocalNetworkBlocked -> return FilesResult.Failed(FilesCopy.LOCAL_NETWORK_BLOCKED)
            is FilesAuthority.Paired -> a
        }
        // A read pinned to the server it started on never goes (or carries a credential) anywhere else.
        if (pinnedOrigin != null && originKey(paired.origin) != pinnedOrigin) return FilesResult.Failed(fallback)
        val unsigned = RouteBuilder(paired.origin).build()
        val request = paired.sign(unsigned).build()
        // Defence in depth: the credential only ever travels to the origin it belongs to. A request
        // that would leave it is refused before anything is sent.
        if (!sameOrigin(request.url, paired.origin)) return FilesResult.Failed(fallback)
        val call = (if (streaming) streamHttp else http).newCall(request)
        return try {
            callCancellably(call) { response ->
                // A redirect is never followed (see the class doc) — and never trusted either.
                if (response.code in 300..399 && !passRedirect) FilesResult.Failed(fallback, response.code) else handle(response)
            }
        } catch (e: UploadTooLarge) {
            throw e
        } catch (_: UploadSourceFailed) {
            FilesResult.Failed(fallback)
        } catch (_: IOException) {
            FilesResult.Failed(FilesCopy.UNREACHABLE)
        } catch (e: CancellationException) {
            throw e
        } catch (_: RuntimeException) {
            // A sink or source that throws something else (a provider's SecurityException) fails
            // this call, never the app.
            FilesResult.Failed(fallback)
        }
    }

    private suspend fun <T> callCancellably(call: Call, block: (Response) -> T): T = coroutineScope {
        // Cancelling the caller cancels the socket too, so an abandoned preview/listing (a new
        // folder opened, the browser closed) stops reading at once instead of draining the body.
        val guard = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                call.cancel()
            }
        }
        try {
            withContext(Dispatchers.IO) { call.execute().use(block) }
        } finally {
            guard.cancel()
        }
    }

    /** At most [cap] bytes of the body as text, or null when it is longer (refused, not truncated). */
    private fun readCapped(response: Response, cap: Long): String? {
        val source = response.body.source()
        val buffer = Buffer()
        while (buffer.size <= cap) {
            if (source.read(buffer, COPY_CHUNK.toLong()) == -1L) return buffer.readUtf8()
        }
        return null
    }

    /** The first [cap] bytes of the body (a truncated read, like a honoured Range). */
    private fun readPrefix(response: Response, cap: Long): Buffer {
        val source = response.body.source()
        val buffer = Buffer()
        while (buffer.size < cap) {
            if (source.read(buffer, minOf(COPY_CHUNK.toLong(), cap - buffer.size)) == -1L) break
        }
        return buffer
    }

    /** The upload body: streamed from [source] once, cut off past the server's cap. */
    private class StreamingBody(private val source: UploadSource, private val cap: Long) : RequestBody() {
        override fun contentType() = OCTET_STREAM
        override fun contentLength(): Long = source.length ?: -1L

        // Never replayed on a retry: the stream is read once.
        override fun isOneShot(): Boolean = true

        override fun writeTo(sink: BufferedSink) {
            val stream = try {
                source.open()
            } catch (e: IOException) {
                // An unreadable document: this upload's failure, not the server's. (Anything else a
                // provider throws, a revoked grant's SecurityException, lands in call()'s catch.)
                throw UploadSourceFailed(e)
            }
            stream.source().use { input ->
                val buffer = Buffer()
                var total = 0L
                while (true) {
                    val read = input.read(buffer, COPY_CHUNK.toLong())
                    if (read == -1L) break
                    total += read
                    if (total > cap) throw UploadTooLarge()
                    sink.write(buffer, read)
                }
            }
        }
    }

    private class UploadTooLarge : IOException("upload passes the server's cap")

    /** The picked document could not be read: the upload's own failure, not the server's. */
    private class UploadSourceFailed(cause: Exception) : IOException("the upload source could not be opened", cause)

    companion object {
        private val JSON = "application/json".toMediaType()
        private val OCTET_STREAM = "application/octet-stream".toMediaType()
        private const val COPY_CHUNK = 64 * 1024
        private const val ERROR_BODY_CAP = 16L * 1024L

        /** The edit read's JSON body: a 5 MiB text escaped, with room. */
        private const val EDIT_BODY_CAP = 48L * 1024L * 1024L

        private fun sameOrigin(a: HttpUrl, b: HttpUrl) = a.scheme == b.scheme && a.host == b.host && a.port == b.port

        /** scheme://host:port, what [RangeRead.origin] is and what a pinned read is compared with. */
        internal fun originKey(url: HttpUrl) = "${url.scheme}://${url.host}:${url.port}"

        private val UNSATISFIED_RANGE = Regex("""bytes \*/(\d+)""")
        private val CONTENT_RANGE = Regex("""bytes (\d+)-(\d+)/(\d+|\*)""")

        private class ContentRange(val start: Long, val end: Long, val total: Long?)

        /** `bytes 0-99/1234` (the total may be `*`); null when it is anything else. */
        private fun parseContentRange(header: String?): ContentRange? {
            val match = CONTENT_RANGE.matchEntire(header?.trim().orEmpty()) ?: return null
            val start = match.groupValues[1].toLongOrNull() ?: return null
            val end = match.groupValues[2].toLongOrNull() ?: return null
            if (end < start) return null
            return ContentRange(start, end, match.groupValues[3].toLongOrNull())
        }

        /** The absolute preview URL for a 303 [location], or null unless it is a relative `/preview/` path (no `//host`, no scheme). */
        internal fun previewTarget(location: String?, origin: HttpUrl): String? {
            val value = location ?: return null
            if (!value.startsWith("/preview/") || value.startsWith("//") || value.contains('\\') || value.any { it.isISOControl() }) return null
            val url = origin.resolve(value) ?: return null
            if (!sameOrigin(url, origin)) return null
            return url.toString()
        }

        private const val UNRESERVED = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_.!~*'()"

        /** JavaScript `encodeURIComponent`: UTF-8, every byte outside [UNRESERVED] as %XX. */
        fun encodeUriComponent(value: String): String = buildString {
            for (byte in value.toByteArray(Charsets.UTF_8)) {
                val c = byte.toInt() and 0xFF
                if (c < 0x80 && UNRESERVED.indexOf(c.toChar()) >= 0) {
                    append(c.toChar())
                } else {
                    append('%').append(HEX[c shr 4]).append(HEX[c and 0x0F])
                }
            }
        }

        private const val HEX = "0123456789ABCDEF"

        private fun parseObject(text: String): JsonObject? = try {
            // T6.2: a deeply nested body would overflow the parser's stack (ServerMessage.MAX_FRAME_DEPTH).
            if (com.tether.app.protocol.ServerMessage.nestsDeeperThan(text, com.tether.app.protocol.ServerMessage.MAX_FRAME_DEPTH)) return null
            TetherJson.parseToJsonElement(text) as? JsonObject
        } catch (_: Exception) {
            null
        }

        private fun JsonObject.string(name: String): String? = (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content

        /** Tolerant: an entry without a string name/path is dropped, never guessed. */
        internal fun parseListing(text: String): WorkspaceFileListing? {
            val obj = parseObject(text) ?: return null
            val current = obj.string("current") ?: return null
            val crumbs = (obj["breadcrumbs"] as? JsonArray).orEmpty().mapNotNull { element ->
                val crumb = element as? JsonObject ?: return@mapNotNull null
                WorkspaceBreadcrumb(crumb.string("name") ?: return@mapNotNull null, crumb.string("path") ?: return@mapNotNull null)
            }
            val entries = (obj["entries"] as? JsonArray).orEmpty().mapNotNull { element ->
                val entry = element as? JsonObject ?: return@mapNotNull null
                fun num(key: String) = (entry[key] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
                WorkspaceFileEntry(
                    name = entry.string("name") ?: return@mapNotNull null,
                    path = entry.string("path") ?: return@mapNotNull null,
                    size = num("size")?.toLong() ?: -1L,
                    mtime = num("mtime") ?: Double.NaN,
                    isDirectory = (entry["isDirectory"] as? JsonPrimitive)?.booleanOrNull == true,
                )
            }
            return WorkspaceFileListing(current, obj.string("parent"), crumbs, entries)
        }
    }
}
