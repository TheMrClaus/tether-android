package com.tether.app.ui.chat

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.protocol.model.AgentSession
import com.tether.app.ui.components.LocalWindowWidthDp
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.VisualStyle

/** The composer of [fixture] in one look, [width] wide (null = the window), with [work] as its background rows. */
internal fun ComposeContentTestRule.hostComposerLook(
    fixture: ChatFixtures.Folded,
    style: VisualStyle,
    skin: TetherSkin,
    width: Dp? = null,
    work: BackgroundWorkUi = BackgroundWorkUi.None,
    session: AgentSession = ComposerFixtures.session,
    sideChat: SideChatEnv? = null,
    telemetryOpen: Boolean = false,
    /** The measured window width (MainShell's [LocalWindowWidthDp]); null = the configuration's. Read in composition, so it can change. */
    window: () -> Int? = { null },
    onOpenBand: () -> Unit = {},
) {
    setContent {
        ComposerHost(skin, width, style) {
            CompositionLocalProvider(LocalSideChat provides sideChat, LocalWindowWidthDp provides window()) {
                Composer(
                    session = session,
                    projection = fixture.projection,
                    controls = SessionControlFixtures.claudeIdleControls,
                    serverNow = { ComposerFixtures.BUSY_NOW },
                    onSend = { _, _ -> true },
                    onInterrupt = { com.tether.app.client.InterruptResult.Sent },
                    onQueueEdit = { _, _ -> },
                    onQueueRemove = {},
                    onRequestControls = {},
                    liveness = ComposerLiveness.Live,
                    backgroundWork = work,
                    telemetryOpen = telemetryOpen,
                    onOpenBackgroundBand = onOpenBand,
                )
            }
        }
    }
    waitForIdle()
}

/** Records or verifies the hosted composer as `<name>/<skin>-<size>.png`; Liquid Glass off is `classic-<name>`. */
internal fun ComposeContentTestRule.shootComposerLook(name: String, style: VisualStyle, skin: TetherSkin, size: String) {
    val folder = if (style == VisualStyle.Classic) "classic-$name" else name
    onNodeWithTag(ComposerTag).captureRoboImage(
        "src/test/screenshots/$folder/${skin.id}-$size.png",
        roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
    )
}
