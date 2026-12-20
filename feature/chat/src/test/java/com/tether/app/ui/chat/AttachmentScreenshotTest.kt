package com.tether.app.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
// ta-xov2: the v2 rule (StandardTestDispatcher): a coroutine resumed from the off-main thumbnail decode is queued to the
// main thread, never run on the decode thread (v1's Unconfined ran Compose and View work there: CalledFromWrongThreadException).
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.tether.app.client.AttachmentSendResult
import com.tether.app.client.StagedAttachment
import com.tether.app.protocol.Attachment
import com.tether.app.ui.theme.TetherSkin
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * T7.4 visual states, every skin at phone size (the brief's minimum is Studio light and dark):
 * `attach-sheet` = the paperclip's sheet over a composer holding two staged attachments (the web's
 * touch shell: Add image, Take photo (ta-coik.3), Paste image, Upload file); `composer-attachments` = those staged chips (a
 * picture with its thumbnail, a file with its glyph, names and sizes, the remove keys);
 * `bubble-attachments` = a sent message with a materialized picture (the thumbnail through the
 * tool-media path) and a file chip. Tablet (from 48rem): the sheet as the centred card. The failure
 * tile: `bubble-attachments-failed` (Studio light and dark).
 *
 * T8.4: the sheet carries "Add issue or PR" after Paste image (attach-sheet.tsx 90fbb9f :259-261);
 * `attach-github` = its "Attach issue or PR" view: the search and the folder's open issues and pull
 * requests (a draft PR with its glyph), read from a fake source at once.
 */
private val exact = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f))

private val stagedFixture: List<StagedAttachment> by lazy {
    listOf(
        StagedAttachment(1, Attachment("screenshot.png", "image/png", ComposerAttachmentFixtures.PNG_BASE64), 245_760),
        StagedAttachment(2, Attachment("build-output.log", "text/plain", "aGVsbG8="), 18_432),
    )
}

/** T8.4: the reads the sheet's GitHub view draws (answers at once; nothing goes on any wire). */
private object GitHubFixtureReads : com.tether.app.client.GitHubWorkSource {
    private const val ORIGIN = "https://tether.test:443"
    override suspend fun issues(origin: String, cwd: String) = com.tether.app.client.SecurityResult.Ok(
        com.tether.app.client.GitHubIssuesList(
            "octo/tether",
            listOf(
                com.tether.app.client.GitHubIssue(60, "Add the GitHub issues button", "The composer needs it."),
                com.tether.app.client.GitHubIssue(61, "Sidebar flickers on resume"),
            ),
        ),
        ORIGIN,
        null,
    )
    override suspend fun pullRequests(origin: String, cwd: String) = com.tether.app.client.SecurityResult.Ok(
        com.tether.app.client.GitHubPullRequestsList(
            "octo/tether",
            listOf(
                com.tether.app.client.GitHubPullRequest(76, "Pull requests tab", headRefName = "feature/prs", baseRefName = "main"),
                com.tether.app.client.GitHubPullRequest(78, "WIP: attach sheet row", isDraft = true),
            ),
        ),
        ORIGIN,
        null,
    )
}

private fun AndroidComposeTestRule<*, ComponentActivity>.showStaged(
    skin: TetherSkin,
    width: androidx.compose.ui.unit.Dp? = null,
    busy: Boolean = false,
    sendResult: AttachmentSendResult = AttachmentSendResult.Sent,
) {
    setContent {
        ComposerHost(skin, width) {
            Composer(
                session = ComposerFixtures.session,
                projection = (if (busy) ComposerFixtures.busy else ComposerFixtures.idle).projection,
                controls = SessionControlFixtures.claudeIdleControls,
                serverNow = { ComposerFixtures.BUSY_NOW },
                onSend = { _, _ -> true },
                onInterrupt = { com.tether.app.client.InterruptResult.Sent },
                onQueueEdit = { _, _ -> },
                onQueueRemove = {},
                onRequestControls = {},
                liveness = ComposerLiveness.Live,
                // A3: the busy shots have an EMPTY draft: the photos alone enable the Queue key.
                initialDraft = if (busy) "" else "What changed between these two runs?",
                controlActions = SessionControlFixtures.Recorder().actions(),
                attachments = ComposerAttachments(stagedFixture, { emptyList() }, {}, { _, _ -> sendResult }),
                tree = if (busy) ComposerFixtures.busy.tree else null,
                github = ComposerGitHub(GitHubFixtureReads, "https://tether.test:443"),
            )
        }
    }
    // The chip thumbnail decodes off the main thread.
    waitUntil(10_000) { onAllNodes(hasTestTag("staged-attachment-thumb"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    mainClock.autoAdvance = false
    mainClock.advanceTimeBy(600)
    waitForIdle()
}

/** A3: the BUSY composer holding staged photos (the Queue key enabled by the photos alone); [flash] taps it to the NotQueueable refusal. */
private fun AndroidComposeTestRule<*, ComponentActivity>.snapBusyStaged(skin: TetherSkin, size: String, flash: Boolean, width: androidx.compose.ui.unit.Dp? = null, suffix: String = "") {
    showStaged(skin, width, busy = true, sendResult = if (flash) AttachmentSendResult.NotQueueable else AttachmentSendResult.Sent)
    if (flash) {
        onNodeWithContentDescription("Queue message").performClick()
        mainClock.advanceTimeBy(600)
        waitForIdle()
    }
    val dir = if (flash) "composer-attachments-busy-flash" else "composer-attachments-busy"
    onNodeWithTag(ComposerTag).captureRoboImage("src/test/screenshots/$dir/${skin.id}-$size$suffix.png", roborazziOptions = exact)
}

private fun AndroidComposeTestRule<*, ComponentActivity>.snapSheet(skin: TetherSkin, size: String, width: androidx.compose.ui.unit.Dp? = null) {
    showStaged(skin, width)
    onNodeWithContentDescription("Add attachment").performClick()
    mainClock.advanceTimeBy(16)
    waitForIdle()
    mainClock.advanceTimeBy(600)
    waitForIdle()
    captureScreenRoboImage("src/test/screenshots/attach-sheet/${skin.id}-$size.png", roborazziOptions = exact)
}

/** T8.4: the sheet, then its "Add issue or PR" row: the GitHub view with the lists read. */
private fun AndroidComposeTestRule<*, ComponentActivity>.snapGitHub(skin: TetherSkin, size: String, width: androidx.compose.ui.unit.Dp? = null) {
    showStaged(skin, width)
    onNodeWithContentDescription("Add attachment").performClick()
    mainClock.advanceTimeBy(616)
    waitForIdle()
    onNodeWithTag(ATTACH_ROW_GITHUB_TAG).performClick()
    mainClock.advanceTimeBy(600)
    waitForIdle()
    onNodeWithTag(attachGitHubRowTag(GitHubWorkSelection.PullRequest(com.tether.app.client.GitHubPullRequest(78, "")))).assertExists()
    captureScreenRoboImage("src/test/screenshots/attach-github/${skin.id}-$size.png", roborazziOptions = exact)
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class AttachGitHubPhoneScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun github() = rule.snapGitHub(skin, "phone")

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = TetherSkin.entries.map { arrayOf<Any>(it) }
    }
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-mdpi")
class AttachGitHubTabletScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun github() = rule.snapGitHub(skin, "tablet", WellWidthTablet)

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = TetherSkin.entries.map { arrayOf<Any>(it) }
    }
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class AttachSheetPhoneScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun sheet() = rule.snapSheet(skin, "phone")

    @Test fun chips() {
        rule.showStaged(skin)
        rule.onNodeWithTag(ComposerTag).captureRoboImage("src/test/screenshots/composer-attachments/${skin.id}-phone.png", roborazziOptions = exact)
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = TetherSkin.entries.map { arrayOf<Any>(it) }
    }
}

/** From 48rem the sheet is the centred `min(22rem, 100vw - 1.5rem)` card. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-mdpi")
class AttachSheetTabletScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun sheet() = rule.snapSheet(skin, "tablet", WellWidthTablet)

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = listOf(TetherSkin.Studio, TetherSkin.StudioDark).map { arrayOf<Any>(it) }
    }
}

private fun AndroidComposeTestRule<*, ComponentActivity>.snapBubble(skin: TetherSkin, loader: ToolMediaLoader, name: String) {
    mainClock.autoAdvance = false
    setContent {
        ChatHost(skin, wellHeight = 360.dp) {
            CompositionLocalProvider(LocalToolMediaLoader provides loader) {
                Column(Modifier.padding(12.dp)) { UserBubble(BubbleFixtures.imageAndFile, timeLabel = "14:02") }
            }
        }
    }
    mainClock.advanceTimeBy(600)
    waitForIdle()
    onNodeWithTag(WellTag).captureRoboImage("src/test/screenshots/$name/${skin.id}-phone.png", roborazziOptions = exact)
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class BubbleAttachmentsScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun bubble() = rule.snapBubble(skin, ToolFixtures.FakeLoader(MediaImage.Ok(ToolFixtures.checker(240, 150))), "bubble-attachments")

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = TetherSkin.entries.map { arrayOf<Any>(it) }
    }
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class BubbleAttachmentsFailedScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun bubble() = rule.snapBubble(skin, ToolFixtures.FakeLoader(MediaImage.Failed), "bubble-attachments-failed")

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = listOf(TetherSkin.Studio, TetherSkin.StudioDark).map { arrayOf<Any>(it) }
    }
}

/** A3: busy + staged photos (Queue enabled) and the NotQueueable flash: phone every skin, tablet and 1.3x font Studio light and dark. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class AttachBusyPhoneScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun busyChips() = rule.snapBusyStaged(skin, "phone", flash = false)

    @Test fun notQueueableFlash() = rule.snapBusyStaged(skin, "phone", flash = true)

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = TetherSkin.entries.map { arrayOf<Any>(it) }
    }
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-mdpi")
class AttachBusyTabletScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun busyChips() = rule.snapBusyStaged(skin, "tablet", flash = false, width = WellWidthTablet)

    @Test fun notQueueableFlash() = rule.snapBusyStaged(skin, "tablet", flash = true, width = WellWidthTablet)

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = listOf(TetherSkin.Studio, TetherSkin.StudioDark).map { arrayOf<Any>(it) }
    }
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi", fontScale = 1.3f)
class AttachBusyFontScaleScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun busyChips() = rule.snapBusyStaged(skin, "phone", flash = false, suffix = "-font-1.3x")

    @Test fun notQueueableFlash() = rule.snapBusyStaged(skin, "phone", flash = true, suffix = "-font-1.3x")

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = listOf(TetherSkin.Studio, TetherSkin.StudioDark).map { arrayOf<Any>(it) }
    }
}
