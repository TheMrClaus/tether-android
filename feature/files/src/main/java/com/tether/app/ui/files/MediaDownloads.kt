package com.tether.app.ui.files

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tether.app.client.DeclaredLengthSink
import com.tether.app.client.FilesCopy
import com.tether.app.client.FilesResult
import com.tether.app.client.ToolMediaResult
import com.tether.app.client.ToolMediaSource
import com.tether.app.client.WorkspaceFileEntry
import com.tether.app.client.WorkspaceFiles
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.theme.LocalTetherTokens
import java.io.OutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** The chat's media fetch as the one thing Save to device needs of [WorkspaceFiles]: a download. */
internal class ToolMediaFiles(private val source: ToolMediaSource, private val size: Long?) : WorkspaceFiles by WorkspaceFiles.Unavailable {
    override suspend fun download(path: String, maxBytes: Long, sink: OutputStream): FilesResult<Long> {
        size?.takeIf { it > 0 }?.let { (sink as? DeclaredLengthSink)?.declaredLength(it) }
        return when (val r = source.fetch(path, maxBytes, sink)) {
            is ToolMediaResult.Ok -> FilesResult.Ok(r.bytes)
            ToolMediaResult.TooLarge -> FilesResult.Failed(FilesCopy.DOWNLOAD_TOO_LARGE, tooLarge = true)
            ToolMediaResult.SignedOut -> FilesResult.Failed(FilesCopy.NOT_SIGNED_IN)
            ToolMediaResult.LocalNetworkBlocked -> FilesResult.Failed(FilesCopy.LOCAL_NETWORK_BLOCKED)
            ToolMediaResult.Refused -> FilesResult.Failed(FilesCopy.FILE_FALLBACK)
            is ToolMediaResult.Blocked -> FilesResult.Failed(FilesCopy.FILE_FALLBACK, r.code)
            is ToolMediaResult.Failed ->
                if (r.code == null) FilesResult.Failed(FilesCopy.UNREACHABLE, unreachable = true) else FilesResult.Failed(FilesCopy.FILE_FALLBACK, r.code)
        }
    }
}

/**
 * Save to device for media that is not a workspace file (the chat's clips), by its source address. It runs in the same
 * [FileSaves] as the file viewer's Download.
 */
@Stable
class MediaDownloads internal constructor(
    private val source: ToolMediaSource,
    private val platform: BrowserPlatform,
    internal val saves: FileSaves,
    private val scope: CoroutineScope,
) {
    /** How the last save of each source ended, in words. */
    internal val outcomes = mutableStateMapOf<String, String>()

    /** The sources whose status line is on screen now (once per line). */
    internal val shown = mutableListOf<String>()

    init {
        saves.watch("media") { it in shown }
    }

    internal fun save(src: String, name: String, size: Long?, target: Uri) {
        outcomes.remove(src)
        val entry = WorkspaceFileEntry(name, src, size ?: 0L, 0.0, false)
        val job = saves.start(platform, ToolMediaFiles(source, size), entry, target)
        scope.launch {
            outcomes[src] = when (val result = job.await().getOrThrow()) {
                is FilesResult.Ok -> tr("Saved to “{name}”.", "name" to LocalNames.safe(platform.savedName(target) ?: name))
                is FilesResult.Failed -> result.message
            }
        }
    }
}

internal class MediaDownloadsModel(source: ToolMediaSource, platform: BrowserPlatform) : ViewModel() {
    val downloads = MediaDownloads(source, platform, FileSaves.app, viewModelScope)
}

/** What a screen needs for a Download key on a piece of media: ask for the place, then say how it goes. */
@Stable
class MediaDownloader internal constructor(
    private val downloads: MediaDownloads,
    private val ask: (src: String, name: String, size: Long?) -> Unit,
) {
    /** Opens the system save dialog with [name] suggested; the save starts when it answers. */
    fun save(src: String, name: String, size: Long?) = ask(src, name, size)

    /** The running save of [src] with its Cancel, or how it ended; nothing when neither. */
    @Composable
    fun Status(src: String, modifier: Modifier = Modifier) {
        DisposableEffect(downloads, src) {
            downloads.shown.add(src)
            onDispose { downloads.shown.remove(src) }
        }
        val running by downloads.saves.running.collectAsState()
        val save = running.lastOrNull { it.path == src }
        if (save != null) {
            SaveRow(save, downloads.saves, modifier)
        } else {
            downloads.outcomes[src]?.let { Text(it, modifier.padding(vertical = 4.dp), color = LocalTetherTokens.current.muted) }
        }
    }
}

@Composable
fun rememberMediaDownloader(source: ToolMediaSource): MediaDownloader {
    val context = LocalContext.current.applicationContext
    keepSavesAlive(context)
    val model = viewModel(key = "media-downloads") { MediaDownloadsModel(source, AndroidBrowserPlatform(context)) }
    // What the save dialog is choosing a place for, kept across a new activity.
    var pendingSrc by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingName by rememberSaveable { mutableStateOf("") }
    var pendingSize by rememberSaveable { mutableLongStateOf(0L) }
    val createDocument = rememberLauncherForActivityResult(remember { CreateNamedDocument() }) { uri ->
        val src = pendingSrc
        pendingSrc = null
        if (uri != null) if (src != null) model.downloads.save(src, pendingName, pendingSize.takeIf { it > 0 }, uri) else model.downloads.saves.lost()
    }
    return remember(model, createDocument) {
        MediaDownloader(model.downloads) { src, name, size ->
            pendingSrc = src
            pendingName = name
            pendingSize = size ?: 0L
            createDocument.launch(LocalNames.safe(name))
        }
    }
}
