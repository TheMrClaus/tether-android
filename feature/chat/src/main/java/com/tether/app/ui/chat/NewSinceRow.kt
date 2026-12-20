package com.tether.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tether.app.protocol.helpers.NewSinceDivider
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.Manrope
import com.tether.app.ui.theme.TetherDimens
import com.tether.app.ui.theme.TetherWeights
import java.util.Locale

/**
 * The shell's capture of the "new since you left" mark (dashboard.tsx:495, 2739): the mark for the session on screen, or null.
 * Its own object so a change recomposes the transcript's derivation and not the shell.
 */
@Stable
class NewSinceHolder {
    var mark: NewSinceDivider.Mark? by mutableStateOf(null)
}

/** Provided by the shell; null (tests, previews, the side chat's sheet) draws no divider. */
val LocalNewSince = staticCompositionLocalOf<NewSinceHolder?> { null }

/** The row's test tag. */
internal const val NEW_SINCE_TAG = "chat-new-since"

/**
 * globals.css:6033-6054 `.chat-new-since` (chat-view.tsx:4562): a hairline with a small uppercase label before the first turn the
 * operator has not seen. The line is 1px `--line-strong` either side, the label 0.72rem / 650 / 0.06em / `--muted`, gap `--space-sm`,
 * margin `--space-xs` 0. A `role="separator"` named "New since you left"; the visible label is aria-hidden.
 */
@Composable
internal fun NewSinceRow(modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    Row(
        modifier
            .fillMaxWidth()
            .padding(vertical = TetherDimens.spaceXs)
            .clearAndSetSemantics {
                testTag = NEW_SINCE_TAG
                contentDescription = NewSinceDivider.LABEL
                role = Role.Image
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TetherDimens.spaceSm),
    ) {
        Hairline(Modifier.weight(1f))
        Text(
            NewSinceDivider.LABEL.uppercase(Locale.ROOT),
            color = t.muted,
            fontFamily = Manrope,
            fontWeight = TetherWeights.name,
            fontSize = 11.52.sp,
            letterSpacing = 0.06.em,
            maxLines = 1,
            overflow = TextOverflow.Clip,
        )
        Hairline(Modifier.weight(1f))
    }
}

@Composable
private fun Hairline(modifier: Modifier) {
    Box(modifier.height(1.dp).background(LocalTetherTokens.current.lineStrong))
}
