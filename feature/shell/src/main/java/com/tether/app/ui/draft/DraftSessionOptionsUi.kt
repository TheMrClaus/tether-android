package com.tether.app.ui.draft

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import com.tether.app.client.AUTO_LABEL
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.chat.ControlPill
import com.tether.app.ui.icons.TetherIcons

/*
 * The new-session sheet's Effort and Mode are drawn by the launcher (launcher/SegmentedEffort.kt, LauncherSettingsGrid.kt) from
 * [com.tether.app.client.DraftSessionOptionsModel]. What stays here is shared with the proposal surface (ProposalOptionRows):
 * the test tags, the Auto row's value and opencode's Auto chip. The phone settings hub and the live row were retired with the
 * all-in-one launcher (W10d-A, D2).
 */

/** Test tags of the Effort / Mode controls. */
object DraftOptionsTags {
    const val Effort = "draft-effort"
    const val Mode = "draft-mode"
    const val Auto = "draft-auto"

    /** A select option row ([com.tether.app.ui.chat.ControlOptionRow]'s own tag). */
    fun option(value: String) = "control-option-$value"

    /** The Mode view's Auto row (opencode). */
    val AutoRow = option(AUTO_ROW_VALUE)
}

/** session-settings-sheet.tsx: the Auto row's value inside the Mode list. */
internal const val AUTO_ROW_VALUE = "__auto__"

/** What the untouched effort (the engine's default) reads (session-settings-sheet.tsx `|| "Default"`). */
internal val EFFORT_DEFAULT: String get() = tr("Default")

/**
 * draft-composer.tsx `.draft-auto-chip` (opencode): Zap + "Auto"; on = `is-danger` and the state in
 * words ("On"), so the posture is never colour alone. A tap flips it (toggleAuto).
 */
@Composable
internal fun DraftAutoChip(on: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    ControlPill(
        label = AUTO_LABEL,
        enabled = true,
        contentDescription = tr("Auto mode"),
        onClick = onToggle,
        modifier = modifier,
        icon = TetherIcons.Zap,
        danger = on,
        chevron = false,
        role = Role.Switch,
        stateDescription = if (on) tr("On — runs tools without asking; tap to turn off") else tr("Off — tap to run tools without asking"),
        testTag = DraftOptionsTags.Auto,
    )
}
