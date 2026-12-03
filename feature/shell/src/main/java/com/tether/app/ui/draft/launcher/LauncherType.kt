package com.tether.app.ui.draft.launcher

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography

/**
 * The one micro-label style of the launcher (W10d-A spec section 2): the mono face, 11sp, weight 650,
 * 0.08em tracking, `muted`, no case transform (a caller that wants capitals uppercases the string).
 * The accounts caption and the Effort label draw with it; nothing else in the package spells these numbers.
 */
@Composable
fun launcherLabelStyle(): TextStyle {
    val type = LocalTetherTypography.current
    return type.body.copy(
        fontFamily = type.mono,
        fontSize = 11.sp, fontWeight = FontWeight(650),
        letterSpacing = 0.08.em,
        color = LocalTetherTokens.current.muted,
    )
}

/** Test seam only: told the style each launcher label actually laid out with (null in the app). */
internal val LocalLabelStyleSink = compositionLocalOf<((String, TextStyle) -> Unit)?> { null }
