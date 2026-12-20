package com.tether.app.ui.office

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import com.tether.app.protocol.office.officeEscape
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tether.app.protocol.office.OFFICE_ART_FAILED
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.theme.CssLineHeight
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography

object OfficeTags {
    const val Root = "office-root"
    const val PlateRing = "office-plate-ring"
    const val EntryLabel = "office-entry-label"
    const val Title = "office-title"
    const val Loading = "office-loading"
    const val BackPill = "office-back"
    const val ArtFailed = "office-art-failed"
    const val Chips = "office-chips"
    const val WorkspacesEntry = "office-workspaces-entry"
    const val Strip = "office-strip"
    const val Viewport = "office-viewport"
    const val Foot = "office-foot"
    const val Popover = "office-popover"
    const val PopoverTitle = "office-popover-title"
    const val PopoverBackground = "office-popover-background"
    const val ZoomGroup = "office-zoom"
    fun hit(key: String, charId: String) = "office-hit-$key-$charId"
    fun stripItem(key: String) = "office-strip-$key"
    fun room(key: String) = "office-room-$key"
    fun plate(key: String) = "office-plate-$key"
    fun plateTap(key: String) = "office-plate-tap-$key"
    fun plateName(key: String) = "office-plate-name-$key"
    fun pill(key: String, charId: String) = "office-pill-$key-$charId"
}

internal fun officeText(family: FontFamily, rem: Float, weight: Int, lineHeight: Float? = null) = TextStyle(
    fontFamily = family,
    fontSize = (rem * 16f).sp,
    fontWeight = FontWeight(weight),
    lineHeight = lineHeight?.em ?: androidx.compose.ui.unit.TextUnit.Unspecified,
    lineHeightStyle = CssLineHeight,
)

/**
 * The Office page (office.module.css:4-29, 120-134; office-view.tsx:833-930, phone branch). [harnessLabel] is the harness office's label (null: the whole office),
 * [scene] the model (null while the feed or the art is not there), [art] the loaded sheets. The rooms are drawn still (one frame per change; motion is L8c).
 */
@Composable
fun OfficeScreen(
    harnessLabel: String?,
    workspaceView: Boolean,
    scene: OfficeScene?,
    art: OfficeArt?,
    artFailed: Boolean,
    onBack: () -> Unit,
    onOpenHarness: (href: String, from: String) -> Unit = { _, _ -> },
    onOpenWorkspaces: (href: String) -> Unit = {},
    onZoom: (Int) -> Unit = {},
    onOpenSession: (sessionId: String) -> Unit = {},
    onMarkWorkspace: (key: String) -> Unit = {},
    modifier: Modifier = Modifier,
    /** Reduced motion or the app not started (office-view.tsx:262-263): one still frame per change, no frame loop. */
    still: Boolean = true,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    // The selected hit (office-view.tsx:266 `open`), kept here so Esc (tsx:594-606, officeEscape) reaches it.
    var open by remember { mutableStateOf<Pair<String, String>?>(null) }
    // The root keeps the focus so Esc works after a touch (the web's document keydown, tsx:594-606, has no Compose equivalent: with no focused node a key event has no
    // receiver, probed: removing this loses Esc after a hit tap). Known extra tab stop, see the L8c R3 receipt.
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    // `.page`: column, gap 0.75rem, padding 1.75rem 0.75rem 1.5rem, --mineral.
    Column(
        modifier.fillMaxSize()
            .onKeyEvent { e ->
                if (e.key != Key.Escape || e.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (officeEscape(open != null, harnessLabel != null, workspaceView)) {
                    "close" -> { open = null; true }
                    "back" -> { onBack(); true }
                    else -> false
                }
            }
            .focusRequester(focus).focusable()
            .background(t.mineral).statusBarsPadding().padding(start = 12.dp, end = 12.dp, top = 28.dp, bottom = 24.dp).testTag(OfficeTags.Root),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val title = if (workspaceView) "Workspaces" else harnessLabel ?: "Office"
        if (harnessLabel == null && !workspaceView) {
            OfficeTitle(title)
        } else {
            // `.summaryRow` (gap 1rem): the back pill and the h1.
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                val interaction = remember { MutableInteractionSource() }
                Row(
                    Modifier
                        .heightIn(min = 44.dp)
                        .cssSurface(RoundedCornerShape(999.dp), androidx.compose.ui.graphics.Color.Transparent, CssBorder(1.dp, t.line))
                        .clickable(interaction, indication = null, role = Role.Button, onClick = onBack)
                        .clearAndSetSemantics { contentDescription = "Back to the whole office"; role = Role.Button; testTag = OfficeTags.BackPill }
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) { Text("‹ Office", color = t.ink, maxLines = 1, style = officeText(type.ui, 0.875f, 400)) }
                OfficeTitle(title)
            }
        }
        if (artFailed) {
            Text(OFFICE_ART_FAILED, color = t.muted, style = officeText(type.ui, 0.875f, 400), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag(OfficeTags.ArtFailed))
        }
        if (scene == null || art == null) {
            if (!artFailed) {
                Text(
                    "Loading the office…",
                    color = t.muted,
                    style = officeText(type.ui, 0.875f, 400),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag(OfficeTags.Loading),
                )
            }
        } else {
            OfficeBody(scene, art, onOpenHarness, onOpenWorkspaces, onZoom, onOpenSession, onMarkWorkspace, open, { open = it }, still)
        }
    }
}

/** `.title`: 2.25rem / 780 / 1.1, --white (office.module.css:23-29). */
@Composable
private fun OfficeTitle(text: String) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Text(text, color = t.white, maxLines = 1, style = officeText(type.ui, 2.25f, 780, 1.1f), modifier = Modifier.semantics { heading() }.testTag(OfficeTags.Title))
}
