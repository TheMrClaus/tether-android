package com.tether.app.ui.chat

import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.Dp
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.ui.chat.ComposerFixtures.QueueSpec
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.VisualStyle
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * T7.1 composer states (DoD: both Studio skins at phone size, the expanded layout where it differs, 1.3×):
 * `idle` = the web's idle-session deck (empty well, the disabled Send key); `busy` = the web's
 * streaming deck (the run row above the well, the busy placeholder, Interrupt alone because an
 * empty Queue key is hidden on a phone); `draft` = a three-line draft, focused (the well's violet
 * edge and focus glow, the auto-grown field, Send enabled); `queue` = two queued messages (the
 * second a legacy next-call row, both V4, the first with "Interrupt and send") and a typed draft, so Queue shows.
 * Delivery (spec §1, §4.1a C, §4.2): `queue-steer` = V5 rows (the engine can steer); `queue-steer-attachments` = the same engine, a row with attachments (V4); `held-open-failed`,
 * `held-steer-uncertain`, `held-attachment-missing` = a held row beside a live one; `interrupt-send-confirm` = the next
 * row's "Interrupt and send" tapped (heading, the cost sentence + the steered line, Keep queued + the danger commit);
 * `stop-confirm` = the composer's Stop tapped with live work (Keep running + the cost); `stop-confirm-steered` = the same with one steered message (Claude: the §4.1a line); `stop-confirm-spared` = Claude persistent on a >= 155 server (background tasks keep running); `held-handover` = a held handover instruction row.
 */
enum class ComposerShot(val id: String) {
    Idle("idle"),
    Busy("busy"),
    Draft("draft"),
    Queue("queue"),
    /** ta-lnka: the two .chat-waiting lines above the well. */
    WaitingApproval("waiting-approval"),
    WaitingQuestion("waiting-question"),
    QueueSteer("queue-steer"),
    QueueSteerAttachments("queue-steer-attachments"),
    /** D-GH-8 (tth-5u90): the owner's report: two long peer messages and an operator row; each is ONE compact line. */
    QueuePeers("queue-peers"),
    HeldOpenFailed("held-open-failed"),
    HeldSteerUncertain("held-steer-uncertain"),
    HeldAttachmentMissing("held-attachment-missing"),
    InterruptSendConfirm("interrupt-send-confirm"),
    StopConfirm("stop-confirm"),
    HeldHandover("held-handover"),
    HeldPeer("held-peer"),
    StopConfirmSteered("stop-confirm-steered"),
    StopConfirmSpared("stop-confirm-spared"),
}

fun ComposeContentTestRule.snapComposer(shot: ComposerShot, skin: TetherSkin, name: String, size: String, width: Dp? = null, style: VisualStyle = VisualStyle.LiquidGlass) {
    mainClock.autoAdvance = false
    val fixture = when (shot) {
        ComposerShot.Idle, ComposerShot.Draft -> ComposerFixtures.idle
        ComposerShot.Busy -> ComposerFixtures.busy
        ComposerShot.Queue -> ComposerFixtures.queued
        ComposerShot.WaitingApproval -> ApprovalFixtures.write
        ComposerShot.WaitingQuestion -> ApprovalFixtures.question
        ComposerShot.StopConfirm -> ComposerFixtures.deferred()
        ComposerShot.QueueSteer -> ComposerFixtures.delivery(QueueSpec("a", "Then fix the snapshot test and rerun only that suite."), QueueSpec("b", "Also bump the changelog."))
        ComposerShot.QueueSteerAttachments -> ComposerFixtures.delivery(QueueSpec("a", "Here are the screenshots.", attachmentIds = listOf("att-1")))
        ComposerShot.QueuePeers -> ComposerFixtures.delivery(
            QueueSpec("p1", "Message from session disaster52 (s-1): " + "Please look at the parser rewrite and report back what fails. ".repeat(20), origin = "system", kind = "peer"),
            QueueSpec("p2", "Message from session disaster52 (s-1): " + "A second long note about the lint pass and the changelog. ".repeat(20), origin = "system", kind = "peer"),
            QueueSpec("b", "Also bump the changelog."),
        )
        ComposerShot.HeldOpenFailed -> ComposerFixtures.delivery(QueueSpec("h", "Then fix the snapshot test.", held = true, reason = "open_failed"), QueueSpec("b", "Also bump the changelog."))
        ComposerShot.HeldSteerUncertain -> ComposerFixtures.delivery(QueueSpec("h", "Then fix the snapshot test.", held = true, reason = "steer_uncertain"), QueueSpec("b", "Also bump the changelog."))
        ComposerShot.HeldAttachmentMissing -> ComposerFixtures.delivery(QueueSpec("h", "Here are the screenshots.", held = true, reason = "attachment_missing"))
        // tth-y1hv: a held peer row (read-only, Remove only, "cannot be edited; remove it") beside an operator row.
        ComposerShot.HeldPeer -> ComposerFixtures.delivery(
            QueueSpec("p", "Please also run the lint pass.", held = true, origin = "system", kind = "peer"),
            QueueSpec("b", "Also bump the changelog."),
        )
        // Spec §4.1a C: the instruction row's hint.
        ComposerShot.HeldHandover -> ComposerFixtures.delivery(
            QueueSpec("h", "Hand over to a fresh session.", held = true, origin = "system", kind = "handover-request"),
            QueueSpec("b", "Also bump the changelog."),
        )
        // Spec §4.1a A: Claude, one message already sent into the turn, live work -> the Stop panel names it.
        ComposerShot.StopConfirmSteered -> ComposerFixtures.delivery(tools = 1, background = 3, steered = listOf("Also run lint."))
        // Spec §4.1c A: Claude persistent on a >= 155 server: the tasks are spared, the tool call still opens the Stop panel.
        ComposerShot.StopConfirmSpared -> ComposerFixtures.delivery(tools = 1, background = 3)
        ComposerShot.InterruptSendConfirm -> ComposerFixtures.delivery(
            QueueSpec("a", "Then fix the snapshot test and rerun only that suite."),
            QueueSpec("b", "Also bump the changelog."),
            tools = 1, background = 3, steered = listOf("Also run lint."),
        )
    }
    val draft = when (shot) {
        ComposerShot.Draft -> ComposerFixtures.DRAFT
        ComposerShot.Queue -> "Then summarize."
        else -> ""
    }
    setContent {
        ComposerHost(skin, width, style) {
            Composer(
                session = ComposerFixtures.session,
                projection = fixture.projection,
                // T7.2: the web idle-session's controls (Opus (1M context), Manual) on a live session.
                controls = SessionControlFixtures.claudeIdleControls,
                serverNow = { ComposerFixtures.BUSY_NOW },
                onSend = { _, _ -> true },
                onInterrupt = { com.tether.app.client.InterruptResult.Sent },
                onQueueEdit = { _, _ -> },
                onQueueRemove = {},
                onRequestControls = {},
                liveness = ComposerLiveness.Live,
                // AW.3 fixtures' servers: stop-confirm and -steered on protocol 155 (no box); -spared on 156 with CLI 2.1.295 (spares: the box offers the 3 tasks).
                serverProtocol = if (shot == ComposerShot.StopConfirmSpared) 156 else 155,
                persistentSessions = true,
                steerCapableEngine = shot == ComposerShot.QueueSteer || shot == ComposerShot.QueueSteerAttachments,
                initialDraft = draft,
                controlActions = SessionControlFixtures.Recorder().actions(),
                tree = withCliVersion(fixture, if (shot == ComposerShot.StopConfirmSpared) "2.1.295" else null).tree,
            )
        }
    }
    mainClock.advanceTimeBy(600)
    waitForIdle()
    if (shot == ComposerShot.Draft) {
        onNodeWithContentDescription("Message the agent").requestFocus()
        mainClock.advanceTimeBy(600)
        waitForIdle()
    }
    val tap = when (shot) {
        ComposerShot.InterruptSendConfirm -> QUEUE_INTERRUPT_TAG
        ComposerShot.StopConfirm, ComposerShot.StopConfirmSteered, ComposerShot.StopConfirmSpared -> INTERRUPT_KEY_TAG
        else -> null
    }
    if (tap != null) {
        onNodeWithTag(tap).performClick()
        mainClock.advanceTimeBy(600)
        waitForIdle()
    }
    onNodeWithTag(ComposerTag).captureRoboImage(
        "src/test/screenshots/$name/${skin.id}-$size.png",
        roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
    )
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class ComposerPhoneScreenshotTest(private val shot: ComposerShot, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun composer() = rule.snapComposer(shot, skin, "composer-${shot.id}", "phone")

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        // D-GH-8 (tth-5u90): on a phone the interrupt confirmation opens in the row's sheet (a Dialog, not in a node capture), so
        // InterruptSendConfirm is a Medium/tablet shot only; the phone sheets are QueueSheetScreenshotTest's boards.
        fun params(): List<Array<Any>> = ComposerShot.entries.filter { it != ComposerShot.InterruptSendConfirm }.flatMap { s -> TetherSkin.entries.map { arrayOf<Any>(s, it) } }
    }
}

/** The web desktop composer (1280×800): the chat frame's 950dp column. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-mdpi")
class ComposerTabletScreenshotTest(private val shot: ComposerShot, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun composer() = rule.snapComposer(shot, skin, "composer-${shot.id}", "tablet", WellWidthTablet)

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = listOf(ComposerShot.Idle, ComposerShot.WaitingApproval, ComposerShot.WaitingQuestion, ComposerShot.Queue, ComposerShot.QueuePeers, ComposerShot.QueueSteer, ComposerShot.QueueSteerAttachments, ComposerShot.HeldOpenFailed, ComposerShot.HeldSteerUncertain, ComposerShot.HeldAttachmentMissing, ComposerShot.InterruptSendConfirm, ComposerShot.StopConfirm, ComposerShot.HeldHandover, ComposerShot.StopConfirmSteered, ComposerShot.StopConfirmSpared).flatMap { s -> TetherSkin.entries.map { arrayOf<Any>(s, it) } }
    }
}

/** PLAN §4: 1.3× font scale (Studio light + dark). */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi", fontScale = 1.3f)
class ComposerFontScaleScreenshotTest(private val shot: ComposerShot, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun composer() = rule.snapComposer(shot, skin, "composer-${shot.id}-font-1.3x", "phone")

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = listOf(ComposerShot.Draft, ComposerShot.Queue, ComposerShot.QueuePeers, ComposerShot.QueueSteer, ComposerShot.QueueSteerAttachments, ComposerShot.HeldOpenFailed, ComposerShot.HeldSteerUncertain, ComposerShot.HeldAttachmentMissing, ComposerShot.StopConfirm, ComposerShot.HeldHandover, ComposerShot.StopConfirmSteered, ComposerShot.StopConfirmSpared).flatMap { s ->
            listOf(TetherSkin.StudioDark, TetherSkin.Studio).map { arrayOf<Any>(s, it) }
        }
    }
}

/** AW.3.7: the new panel goldens at 360dp: Claude persistent, server 156, CLI 2.1.295, 1 tool + 3 background tasks; unchecked, then the box checked. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-420dpi")
class ComposerStopPanel360ScreenshotTest(private val checked: Boolean, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun panel() {
        rule.mainClock.autoAdvance = false
        val fixture = withCliVersion(ComposerFixtures.delivery(tools = 1, background = 3), "2.1.295")
        rule.setContent {
            ComposerHost(skin) {
                Composer(
                    session = ComposerFixtures.session,
                    projection = fixture.projection,
                    controls = SessionControlFixtures.claudeIdleControls,
                    serverNow = { ComposerFixtures.BUSY_NOW },
                    onSend = { _, _ -> true },
                    onInterrupt = { com.tether.app.client.InterruptResult.Sent },
                    onQueueEdit = { _, _ -> },
                    onQueueRemove = {},
                    onRequestControls = {},
                    liveness = ComposerLiveness.Live,
                    serverProtocol = 156,
                    persistentSessions = true,
                    controlActions = SessionControlFixtures.Recorder().actions(),
                    tree = fixture.tree,
                )
            }
        }
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
        rule.onNodeWithTag(INTERRUPT_KEY_TAG).performClick()
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
        if (checked) {
            rule.onNodeWithTag(STOP_BOX_TAG).performClick()
            // Manual clock: the click's state write must be applied before frames advance (StopPanelBehaviourTest.frames does the same).
            rule.runOnIdle { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
            rule.mainClock.advanceTimeBy(600)
            rule.waitForIdle()
            // The shot must picture the checked box and the checked sentence, never the unchecked panel under the checked name.
            rule.onNodeWithTag(STOP_BOX_TAG).assertIsOn()
            rule.onNodeWithText("It also stops 3 background tasks.", substring = true).assertExists()
        }
        rule.onNodeWithTag(ComposerTag).captureRoboImage(
            "src/test/screenshots/composer-stop-panel-box${if (checked) "-checked" else ""}/${skin.id}-phone-360.png",
            roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
        )
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = listOf(false, true).flatMap { c -> listOf(TetherSkin.Studio, TetherSkin.StudioDark).map { arrayOf<Any>(c, it) } }
    }
}
