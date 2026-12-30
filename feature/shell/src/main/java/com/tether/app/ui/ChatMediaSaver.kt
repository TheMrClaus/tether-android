package com.tether.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.tether.app.client.ToolMediaSource
import com.tether.app.ui.chat.ToolMediaItem
import com.tether.app.ui.chat.ToolMediaSaver
import com.tether.app.ui.chat.downloadName
import com.tether.app.ui.files.rememberMediaDownloader

/** The chat's Download key on a clip, on the files code's Save to device. */
@Composable
internal fun rememberChatMediaSaver(source: ToolMediaSource): ToolMediaSaver {
    val downloader = rememberMediaDownloader(source)
    return remember(downloader) {
        object : ToolMediaSaver {
            override fun save(item: ToolMediaItem) = downloader.save(item.src, item.downloadName, item.bytes?.toLong())

            @Composable
            override fun Status(item: ToolMediaItem, modifier: Modifier) = downloader.Status(item.src, modifier)
        }
    }
}
