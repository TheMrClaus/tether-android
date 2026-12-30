package com.tether.app.ui.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

/** Save to device for a chat clip. The shell provides it: this module does not see the files code. */
interface ToolMediaSaver {
    fun save(item: ToolMediaItem)

    /** How [item]'s save goes, or nothing. */
    @Composable
    fun Status(item: ToolMediaItem, modifier: Modifier)
}

/** Null = no Download key (previews, tests). */
val LocalToolMediaSaver = staticCompositionLocalOf<ToolMediaSaver?> { null }

/** The name the save dialog is offered: the stored clip is named by its hash, which says nothing. */
val ToolMediaItem.downloadName: String
    get() = "video-" + src.substringAfterLast('/').substringBefore('.').take(8) + ".mp4"
