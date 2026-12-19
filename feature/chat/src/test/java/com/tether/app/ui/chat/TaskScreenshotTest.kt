package com.tether.app.ui.chat

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Dp
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.ui.theme.TetherSkin
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * L5b: the finished background-task rows in the transcript and the task sheet (web step-row.tsx / step-sheet.tsx / tool-card.tsx:160-214),
 * one board per state. The sheet is drawn in place over the dimmed transcript (a Dialog is not in a node capture): the phone docks it,
 * the expanded width draws the right-edge panel. `copied` and `copy-failed` press the summary Copy key before the capture.
 */
enum class TaskShot(val dir: String, val fixture: () -> ChatFixtures.Folded, val sheetKey: String?, val press: Boolean = false, val copyOk: Boolean = true) {
    Rows("task-rows", { TaskFixtures.board }, null),
    Completed("task-sheet-completed", { TaskFixtures.board }, "task:bsh1"),
    Failed("task-sheet-failed", { TaskFixtures.board }, "task:bag1"),
    Empty("task-sheet-empty", { TaskFixtures.one(summary = null, outputFile = null) }, "task:bsh1"),
    Copied("task-sheet-copied", { TaskFixtures.board }, "task:bsh1", press = true),
    CopyFailed("task-sheet-copy-failed", { TaskFixtures.board }, "task:bsh1", press = true, copyOk = false),
}

fun ComposeContentTestRule.snapTask(shot: TaskShot, skin: TetherSkin, dir: String, size: String, wellHeight: Dp, wellWidth: Dp? = null, docked: Boolean = true) {
    mainClock.autoAdvance = false
    val fixture = shot.fixture()
    setContent {
        ChatHost(skin, wellHeight, wellWidth) {
            CompositionLocalProvider(LocalMessageCopier provides MessageCopier { shot.copyOk }) {
                ActivityBoardContent(fixture, shot.sheetKey, richCodex = false, showThinking = true, docked = docked)
            }
        }
    }
    mainClock.advanceTimeBy(600)
    waitForIdle()
    if (shot.press) {
        // The semantics click: a touch on the first key does not reach its click under Robolectric (see TaskSheetTest).
        onNodeWithTag("task-copy-summary", useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick)
        // No waitForIdle here: it lets the clock run on and the 1.5 s Check would already be gone.
        mainClock.advanceTimeBy(300)
    }
    onNodeWithTag(WellTag).captureRoboImage(
        "src/test/screenshots/$dir/${skin.id}-$size.png",
        roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
    )
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class TaskPhoneScreenshotTest(private val shot: TaskShot, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun board() = rule.snapTask(shot, skin, shot.dir, "phone", WellHeightPhone)

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = TaskShot.entries.flatMap { s -> TetherSkin.entries.map { arrayOf<Any>(s, it) } }
    }
}

/** The expanded width (1280x800): the sheet is the web's right-edge panel. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-mdpi")
class TaskTabletScreenshotTest(private val shot: TaskShot, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun board() = rule.snapTask(shot, skin, shot.dir, "tablet", WellHeightTablet, WellWidthTablet, docked = false)

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = TaskShot.entries.filter { it != TaskShot.Rows }.flatMap { s -> TetherSkin.entries.map { arrayOf<Any>(s, it) } }
    }
}

/** 360 dp at 1.3x: the rows. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-420dpi", fontScale = 1.3f)
class TaskFont13ScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun board() = rule.snapTask(TaskShot.Rows, skin, "task-rows-360-font-1.3x", "phone", WellHeightPhone)

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = TetherSkin.entries.map { arrayOf<Any>(it) }
    }
}
