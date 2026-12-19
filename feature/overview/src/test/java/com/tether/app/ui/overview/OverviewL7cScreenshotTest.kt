package com.tether.app.ui.overview

import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.tether.app.protocol.overview.OverviewClientState
import com.tether.app.ui.theme.TetherSkin
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.TimeZone

/**
 * L7c goldens at phone width (412dp), Studio light and dark: the banner's states (outside only, a question), the Filters panel under
 * the status strip, the Client IP question (ask, saving, failed), the warning, a console item alone, and the confirm dialog
 * (choose, confirm, Something else + field, Technical details). The dialog is its own window: captured as the whole screen.
 */
enum class OverviewL7cShot(
    val id: String,
    val state: OverviewClientState,
    val dialog: Boolean = false,
    val script: (ComposeContentTestRule) -> Unit = {},
) {
    FiltersOpen("overview-filters-open", OverviewFixtures.populated, script = { it.onNodeWithTag(OverviewTags.Filters).performClick() }),
    OutsideOnly("overview-banner-outside-only", ClientIpFixtures.outsideOnly),
    Question("overview-banner-question", ClientIpFixtures.question),
    Ask("overview-client-ip-ask", ClientIpFixtures.withConsole(ClientIpFixtures.ask)),
    AskSaving("overview-client-ip-ask-saving", ClientIpFixtures.withConsole(ClientIpFixtures.askConfirm), script = { r ->
        r.onNodeWithTag(ClientIpTags.Answer).performClick()
        r.mainClock.advanceTimeBy(100); r.onAllNodes(isRoot()).fetchSemanticsNodes(); r.mainClock.advanceTimeByFrame()
        r.onNodeWithTag(ClientIpTags.Primary).performClick()
        r.mainClock.advanceTimeBy(100); r.onAllNodes(isRoot()).fetchSemanticsNodes(); r.mainClock.advanceTimeByFrame()
    }),
    AskFailed("overview-client-ip-ask-failed", ClientIpFixtures.withConsole(ClientIpFixtures.ask), script = { r ->
        r.onNodeWithTag(ClientIpTags.Skip).performClick()
        r.mainClock.advanceTimeBy(100); r.onAllNodes(isRoot()).fetchSemanticsNodes(); r.mainClock.advanceTimeByFrame()
        r.mainClock.advanceTimeBy(6_200)
        r.onAllNodes(isRoot()).fetchSemanticsNodes(); r.mainClock.advanceTimeByFrame()
    }),
    Warning("overview-client-ip-warning", ClientIpFixtures.withConsole(ClientIpFixtures.warning)),
    ClientIpOnly("overview-client-ip-only", ClientIpFixtures.consoleOnly(ClientIpFixtures.ask)),
    DialogChoose("client-ip-dialog-choose", ClientIpFixtures.withConsole(ClientIpFixtures.ask), dialog = true, script = { it.onNodeWithTag(ClientIpTags.Answer).performClick() }),
    DialogConfirm("client-ip-dialog-confirm", ClientIpFixtures.withConsole(ClientIpFixtures.askConfirm), dialog = true, script = { it.onNodeWithTag(ClientIpTags.Answer).performClick() }),
    DialogCustom("client-ip-dialog-custom", ClientIpFixtures.withConsole(ClientIpFixtures.ask), dialog = true, script = { r ->
        r.onNodeWithTag(ClientIpTags.Answer).performClick()
        r.mainClock.advanceTimeBy(100); r.onAllNodes(isRoot()).fetchSemanticsNodes(); r.mainClock.advanceTimeByFrame()
        r.onNodeWithTag(ClientIpTags.choice("custom")).performSemanticsAction(SemanticsActions.OnClick)
        r.mainClock.advanceTimeBy(100); r.onAllNodes(isRoot()).fetchSemanticsNodes(); r.mainClock.advanceTimeByFrame()
        r.mainClock.autoAdvance = true; r.onNodeWithTag(ClientIpTags.Header).performScrollTo(); r.mainClock.autoAdvance = false
    }),
    DialogDetails("client-ip-dialog-details", ClientIpFixtures.withConsole(ClientIpFixtures.ask), dialog = true, script = { r ->
        r.onNodeWithTag(ClientIpTags.Answer).performClick()
        r.mainClock.advanceTimeBy(100); r.onAllNodes(isRoot()).fetchSemanticsNodes(); r.mainClock.advanceTimeByFrame()
        r.onNodeWithTag(ClientIpTags.choice("nginx")).performSemanticsAction(SemanticsActions.OnClick)
        r.mainClock.advanceTimeBy(100); r.onAllNodes(isRoot()).fetchSemanticsNodes(); r.mainClock.advanceTimeByFrame()
        r.onNodeWithTag(ClientIpTags.Details).performSemanticsAction(SemanticsActions.OnClick)
        r.mainClock.advanceTimeBy(100); r.onAllNodes(isRoot()).fetchSemanticsNodes(); r.mainClock.advanceTimeByFrame()
        r.mainClock.autoAdvance = true; r.onNodeWithTag(ClientIpTags.DetailsBody).performScrollTo(); r.mainClock.autoAdvance = false
    }),
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h2600dp-420dpi")
class OverviewL7cScreenshotTest(private val shot: OverviewL7cShot, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    private val zone = TimeZone.getDefault()

    @Before fun utc() = TimeZone.setDefault(TimeZone.getTimeZone("UTC"))

    @After fun restore() = TimeZone.setDefault(zone)

    @Test fun overview() {
        rule.mainClock.autoAdvance = false
        rule.setContent { OverviewUnderTest(skin, shot.state, actions = OverviewActions(onUpdateServerSettings = { true })) }
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
        shot.script(rule)
        rule.mainClock.advanceTimeBy(700)
        rule.waitForIdle()
        val options = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f))
        val path = "src/test/screenshots/${shot.id}/${skin.id}-phone.png"
        if (shot.dialog) captureScreenRoboImage(path, roborazziOptions = options) else rule.onRoot().captureRoboImage(path, roborazziOptions = options)
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = OverviewL7cShot.entries.filter { !it.dialog }.flatMap { s -> listOf(TetherSkin.Studio, TetherSkin.StudioDark).map { arrayOf<Any>(s, it) } }
    }
}

@RunWith(ParameterizedRobolectricTestRunner::class)
/** The dialog is its own window, centred in a phone-height screen (the page shots use a tall one). */
@Config(qualifiers = "w412dp-h915dp-420dpi")
class OverviewL7cDialogScreenshotTest(private val shot: OverviewL7cShot, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    private val zone = TimeZone.getDefault()

    @Before fun utc() = TimeZone.setDefault(TimeZone.getTimeZone("UTC"))

    @After fun restore() = TimeZone.setDefault(zone)

    @Test fun overview() {
        rule.mainClock.autoAdvance = false
        rule.setContent { OverviewUnderTest(skin, shot.state, actions = OverviewActions(onUpdateServerSettings = { true })) }
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
        shot.script(rule)
        rule.mainClock.advanceTimeBy(700)
        rule.waitForIdle()
        val options = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f))
        val path = "src/test/screenshots/${shot.id}/${skin.id}-phone.png"
        if (shot.dialog) captureScreenRoboImage(path, roborazziOptions = options) else rule.onRoot().captureRoboImage(path, roborazziOptions = options)
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = OverviewL7cShot.entries.filter { it.dialog }.flatMap { s -> listOf(TetherSkin.Studio, TetherSkin.StudioDark).map { arrayOf<Any>(s, it) } }
    }
}
