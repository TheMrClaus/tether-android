package com.tether.app.ui.files

import androidx.compose.runtime.setValue
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.ui.semantics.Role
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.serverSentence
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.TetherKey
import com.tether.app.ui.components.dialogScrim
import com.tether.app.ui.components.swallowTaps
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.video.VideoPhase
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.theme.syntax
import com.tether.app.ui.text.CopyNoticeHost
import com.tether.app.ui.text.CopyNotices
import com.tether.app.ui.text.SafeCopyClipboard
import com.tether.app.ui.text.SafeText
import com.tether.app.ui.text.codeDirection
import com.tether.app.ui.text.copyExact
import com.tether.app.ui.text.styledDisplay
import com.tether.app.ui.text.tokenStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

object FileViewerTags {
    const val Sheet = "file-viewer"
    const val Close = "file-viewer-close"
    const val Copy = "file-viewer-copy"
    const val Download = "file-viewer-download"
    const val Preview = "file-viewer-open-preview"
    const val Edit = "file-viewer-edit"
    const val Retry = "file-viewer-retry"
    const val Notice = "file-viewer-notice"
}

/**
 * D3-27 (file-viewer.tsx 186-518): the file viewer, a bottom sheet over the chat. [openUrl] shows the minted preview page
 * (D3-28) in a Custom Tab; the host provides it, the URL never leaves it.
 */
@Composable
fun FileViewerHost(state: FileViewerState, openUrl: (String) -> Unit) {
    var saving by rememberPendingSave()
    val createDocument = rememberLauncherForActivityResult(remember { CreateNamedDocument() }) { uri ->
        val entry = saving
        saving = null
        if (uri != null) if (entry != null) state.saveTo(uri, entry) else state.saves.lost()
    }
    if (!state.isOpen) return
    Dialog(onDismissRequest = { if (state.fullscreen) state.fullscreen = false else state.close() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        NoWindowDim()
        val t = LocalTetherTokens.current
        val progress = rememberDialogIn()
        Box(
            Modifier.fillMaxSize().background(dialogScrim(t)).clickable(interactionSource = null, indication = null) { state.close() },
            contentAlignment = Alignment.BottomCenter,
        ) {
            val full = state.player?.takeIf { state.fullscreen }
            // The sheet leaves while the video is full screen: a player draws onto one surface.
            if (full != null) FullscreenVideo(full) { state.fullscreen = false } else FileViewerSheet(
                state,
                onDownload = {
                    saving = state.entryOf()
                    createDocument.launch(LocalNames.safe(state.name))
                },
                onOpenPreview = { state.openPreview(openUrl) },
                modifier = Modifier.swallowTaps().graphicsLayer { translationY = (1f - progress.value) * size.height },
            )
        }
        state.editor?.let { editor ->
            Dialog(onDismissRequest = { editor.back(state::closeEditor) }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false)) {
                NoWindowDim()
                com.tether.app.ui.files.edit.FileEditorScreen(editor, onClose = state::closeEditor)
            }
        }
    }
}

/** The sheet surface: docked bottom, full width, top radius 16, 1 dp line-strong top edge, window height - 56 dp for the tall kinds. */
@Composable
fun FileViewerSheet(state: FileViewerState, onDownload: () -> Unit, onOpenPreview: () -> Unit, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    val compact = state.probe is ViewerProbe.Other && state.kind != ViewerKind.Video
    val shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
    Column(
        modifier
            .testTag(FileViewerTags.Sheet)
            .fillMaxWidth()
            .let { if (compact) it.statusBarsPadding().padding(top = 56.dp) else it.statusBarsPadding().padding(top = 56.dp).fillMaxSize() }
            .clip(shape)
            .background(t.graphite)
            .drawTopEdge(t.lineStrong),
    ) {
        val pathNotices = remember(state.path) { CopyNotices() }
        ViewerHeader(state, pathNotices)
        Box(Modifier.weight(1f, fill = !compact).fillMaxWidth().background(t.syntax.bg)) {
            Column(Modifier.fillMaxSize()) {
                Notices(state)
                Box(Modifier.weight(1f, fill = !compact).fillMaxWidth().heightIn(min = 192.dp)) { ViewerBody(state) }
            }
            CopyNoticeHost(pathNotices, Modifier.align(Alignment.TopCenter).padding(8.dp))
        }
        SaveStrip(state.saves)
        if (state.footerShown) ViewerFooter(state, onDownload, onOpenPreview)
    }
}

private fun Modifier.drawTopEdge(color: Color): Modifier = this.drawWithContent {
    drawContent()
    drawRect(color, topLeft = androidx.compose.ui.geometry.Offset.Zero, size = androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx()))
}

@Composable
private fun ViewerHeader(state: FileViewerState, notices: CopyNotices) {
    val t = LocalTetherTokens.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // The name, the path and the extension in the meta line are the agent's text: a hidden control is a visible token,
    // and a selection copies the exact characters.
    val clipboard = LocalClipboard.current
    val safeClipboard = remember(clipboard, notices) { SafeCopyClipboard(clipboard, notices) }
    val tokens = tokenStyle(t)
    val kind = state.kind
    Column(Modifier.fillMaxWidth().background(t.graphite).padding(start = 20.dp, top = 8.dp, end = 8.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.width(36.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(t.lineStrong))
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(
                when (kind) {
                    ViewerKind.Image -> TetherIcons.FileImage
                    ViewerKind.Video -> TetherIcons.FileVideo2
                    ViewerKind.Audio -> TetherIcons.Volume2
                    ViewerKind.Text -> TetherIcons.FileCode2
                    ViewerKind.Other -> TetherIcons.File
                },
                contentDescription = null, tint = t.muted, modifier = Modifier.size(20.dp),
            )
            Text(
                styledDisplay(SafeText.exact(state.name), tokens), color = t.white, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = fbText(18f, 700, 1.3f, -0.02f),
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            ViewerIconKey(TetherIcons.X, tr("Close file viewer"), 18.dp, state::close, Modifier.testTag(FileViewerTags.Close))
        }
        // studio.css 896: `.file-viewer-path-row { align-items: flex-start }`, so the key sits by the path's first line.
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            CompositionLocalProvider(LocalClipboard provides safeClipboard) {
                SelectionContainer(Modifier.weight(1f).padding(top = 12.dp)) {
                    Text(styledDisplay(SafeText.exact(state.path), tokens), color = t.ink, style = fbText(12.5f, 400, 1.5f, mono = true).copy(textDirection = codeDirection))
                }
            }
            ViewerIconKey(
                if (state.copied) TetherIcons.Check else TetherIcons.Copy,
                if (state.copied) tr("Path copied") else tr("Copy path"),
                16.dp,
                {
                    if (copyExact(context, SafeText.exact(state.path), notices, raw = state.path, label = "path", strict = true)) {
                        scope.launch {
                            state.markCopied(true)
                            delay(FileBrowserState.COPIED_FLASH_MS)
                            state.markCopied(false)
                        }
                    }
                },
                Modifier.testTag(FileViewerTags.Copy),
            )
        }
        Text(styledDisplay(SafeText.exact(state.meta), tokens), color = t.muted, style = fbText(12f, 400, 1.3f))
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(t.line))
}

/** studio.css `.icon-button` in the viewer header: a 44 dp touch target, no frame, muted glyph. */
@Composable
private fun ViewerIconKey(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, iconSize: androidx.compose.ui.unit.Dp, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    Box(
        modifier.size(44.dp).semantics { contentDescription = description }.clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = null, tint = t.muted, modifier = Modifier.size(iconSize)) }
}

@Composable
private fun Notices(state: FileViewerState) {
    val t = LocalTetherTokens.current
    val notices = state.notices
    if (notices.isEmpty()) return
    Column(Modifier.fillMaxWidth().background(t.mineral).padding(bottom = 12.dp)) {
        notices.forEach { line ->
            Row(
                Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp).testTag(FileViewerTags.Notice).semantics { liveRegion = LiveRegionMode.Polite },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(TetherIcons.Info, contentDescription = null, tint = t.muted, modifier = Modifier.size(14.dp).padding(top = 2.dp))
                Text(line, color = t.muted, style = fbText(12f, 400, 1.5f))
            }
        }
    }
}

@Composable
private fun ViewerBody(state: FileViewerState) {
    val t = LocalTetherTokens.current
    val name = state.name
    when (val p = state.probe) {
        is ViewerProbe.Loading -> PhoneState(null, null, tr("Opening {name}…", "name" to SafeText.exact(name)), spinner = true, preview = true)
        is ViewerProbe.Empty -> PhoneState(TetherIcons.File, tr("This file is empty"), "0 B.", preview = true, iconSize = 30.dp)
        is ViewerProbe.Binary -> PhoneState(TetherIcons.File, tr("This file is not text"), tr("It contains binary data, so it is not shown."), preview = true, iconSize = 30.dp)
        is ViewerProbe.Other -> {
            val player = state.player
            when {
                player == null -> PhoneState(TetherIcons.File, tr("No preview for this file type"), tr("Download it to open it with another app."), preview = true, iconSize = 30.dp)
                player.phase is VideoPhase.Failed -> PhoneState(TetherIcons.FileX2, tr("This file cannot be played"), tr("Download it to open it with another app."), preview = true, iconSize = 30.dp, alert = true)
                state.kind == ViewerKind.Audio -> AudioPanel(player)
                else -> VideoPanel(player) { state.fullscreen = true }
            }
        }
        is ViewerProbe.Network -> PhoneState(
            TetherIcons.FileX2, tr("Tether could not be reached"), tr("Check the connection, then try again."), preview = true, iconSize = 30.dp, alert = true,
            action = { TetherKey(onClick = state::retry, label = tr("Try again"), modifier = Modifier.testTag(FileViewerTags.Retry)) },
        )
        is ViewerProbe.Error -> PhoneState(
            TetherIcons.FileX2, tr("Tether could not open this file"),
            buildString {
                p.status?.let { append(it).append(' ') }
                append(serverSentence(SafeText.exact(p.message)))
                if (state.request?.relative == true) append(tr("\nThis link assumed the file sits under the session folder."))
            },
            preview = true, iconSize = 30.dp, alert = true,
        )
        is ViewerProbe.Image -> if (state.imageFailed) {
            PhoneState(TetherIcons.FileImage, tr("This image could not be shown"), tr("The browser could not decode it. Download it to open it elsewhere."), preview = true, iconSize = 30.dp)
        } else {
            Box(Modifier.fillMaxWidth().heightIn(min = 192.dp).padding(12.dp), contentAlignment = Alignment.Center) {
                ImagePreviewOf(state.image, state.svg, name, loading = true, noError = true, onSvgFailed = state::svgDrawFailed, motion = state.imageMotion)
            }
        }
        is ViewerProbe.Text -> CodeView(p.text, name, androidx.compose.runtime.remember { CopyNotices() }, target = state.target)
    }
}

@Composable
private fun ViewerFooter(state: FileViewerState, onDownload: () -> Unit, onOpenPreview: () -> Unit) {
    val t = LocalTetherTokens.current
    Box(Modifier.fillMaxWidth().height(1.dp).background(t.line))
    Row(
        Modifier.fillMaxWidth().background(t.graphite).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val edit = state.canEdit
        TetherKey(onClick = onDownload, label = tr("Download"), modifier = Modifier.weight(1f).testTag(FileViewerTags.Download), classes = KeyClasses.ButtonSecondary)
        if (state.canPreview) {
            TetherKey(
                onClick = onOpenPreview, label = tr("Open preview"), icon = TetherIcons.ExternalLink, iconAfter = true, maxLines = 2,
                modifier = Modifier.weight(1f).testTag(FileViewerTags.Preview),
                classes = if (edit) KeyClasses.ButtonSecondary else KeyClasses.ButtonPrimary,
            )
        }
        if (edit) TetherKey(onClick = state::openEditor, label = tr("Edit"), icon = TetherIcons.Pencil, modifier = Modifier.weight(1f).testTag(FileViewerTags.Edit), classes = KeyClasses.ButtonPrimary)
    }
}
