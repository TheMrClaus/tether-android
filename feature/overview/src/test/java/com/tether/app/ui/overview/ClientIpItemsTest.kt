package com.tether.app.ui.overview

import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.isNotFocused
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.tether.app.protocol.overview.OverviewClientState
import com.tether.app.ui.theme.TetherSkin
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * L7c R4/R5: the Client IP question and warning in the Overview banner. A write is ONE `set-server-settings` patch sent only by an
 * operator press; the item leaving is the acknowledgement; 6 s of silence is "Couldn't save. Try again."; focus moves on leave only
 * when a write was awaited or the dialog was open (client-ip-items.tsx:32-37, 73-81). The clock is the test's own.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h2600dp-420dpi")
class ClientIpItemsTest {
    @get:Rule val rule = createComposeRule()

    private val sent = mutableListOf<JsonObject>()
    private var opened = 0
    private var state by mutableStateOf<OverviewClientState>(OverviewFixtures.populated)
    private var connected = true

    private fun show(initial: OverviewClientState) {
        state = initial
        rule.mainClock.autoAdvance = false
        rule.setContent {
            OverviewUnderTest(
                TetherSkin.Studio, state,
                actions = OverviewActions(
                    onUpdateServerSettings = { sent += it; connected },
                    onOpenClientIpSettings = { opened++ },
                ),
            )
        }
        rule.mainClock.advanceTimeBy(100)
    }

    /** The tags (of the two focus targets and the note) that hold focus now. */
    private fun focusedTags(): List<String> = listOf(OverviewTags.PendingHeading, OverviewTags.Title, ClientIpTags.Note).filter { tag ->
        rule.onAllNodesWithTag(tag).fetchSemanticsNodes().any { it.config.getOrNull(SemanticsProperties.Focused) == true }
    }

    /** Advances the fake clock; the tree is read once between the time step and the frames so the semantics are rebuilt (they go stale otherwise). */
    private fun tick(ms: Long) { rule.mainClock.advanceTimeBy(ms); rule.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes(); repeat(3) { rule.mainClock.advanceTimeByFrame() }; rule.waitForIdle() }

    /** A code chip breaks anywhere with invisible joiners (the code rule): the words are what is compared. */
    private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertCodeText(expected: String) {
        val text = fetchSemanticsNode().config[SemanticsProperties.Text].joinToString("") { it.text }.replace("\u2060", "").replace("\u200B", "")
        assertEquals(expected, text)
    }

    private fun json(s: String) = kotlinx.serialization.json.Json.parseToJsonElement(s)

    @Test fun skipSendsExactlyTheConfirmedFlagOnceAndBothKeysGoBusy() {
        show(ClientIpFixtures.withConsole(ClientIpFixtures.ask))
        rule.onNodeWithTag(ClientIpTags.Skip).performScrollTo().performClick()
        tick(50)
        assertEquals(listOf(json("""{"clientIpSourceConfirmed":true}""")), sent.map { it })
        rule.onNodeWithTag(ClientIpTags.Skip).assertTextEquals("Skipping…")
        rule.onNodeWithTag(ClientIpTags.Skip).assertIsNotEnabled()
        rule.onNodeWithTag(ClientIpTags.Answer).assertIsNotEnabled()
    }

    @Test fun theSkipKeyIsDimmedToTheWebsDisabledOpacityOnlyWhileBusy() {
        assertEquals(0.48f, skipAlpha(true))
        assertEquals(1f, skipAlpha(false))
    }

    @Test fun anOverviewWriteGoesOnlyToTheOriginTheDataCameFrom() {
        assertEquals("https://a.test", OverviewWriteOrigin.resolve("https://a.test", "https://a.test"))
        assertEquals(null, OverviewWriteOrigin.resolve("https://a.test", "https://b.test"))
        assertEquals(null, OverviewWriteOrigin.resolve(null, "https://b.test"))
        assertEquals(null, OverviewWriteOrigin.resolve("https://a.test", null))
    }

    @Test fun nothingIsSentWhenTheItemArrivesOrTheDialogOpens() {
        show(ClientIpFixtures.withConsole(ClientIpFixtures.askConfirm))
        assertTrue(sent.isEmpty())
        rule.onNodeWithTag(ClientIpTags.Answer).performScrollTo().performClick()
        tick(50)
        rule.onNodeWithTag(ClientIpTags.Primary).assertTextEquals("Yes, that's right")
        assertTrue("preselection is not a save", sent.isEmpty())
        rule.onNodeWithTag(ClientIpTags.NotNow).performClick()
        tick(50)
        assertTrue(sent.isEmpty())
    }

    @Test fun saveSendsOneFrameThenSaysSaving() {
        show(ClientIpFixtures.withConsole(ClientIpFixtures.ask))
        rule.onNodeWithTag(ClientIpTags.Answer).performScrollTo().performClick()
        tick(50)
        rule.onNodeWithTag(ClientIpTags.Primary).assertIsNotEnabled()
        rule.onNodeWithTag(ClientIpTags.choice("custom")).performScrollTo().performClick()
        tick(50)
        rule.onNodeWithTag(ClientIpTags.Primary).assertIsNotEnabled()
        rule.onNodeWithTag(ClientIpTags.Header).performScrollTo().performTextInput("  X-Real-IP ")
        tick(50)
        rule.onNodeWithTag(ClientIpTags.Primary).assertIsEnabled().performClick()
        tick(50)
        assertEquals(listOf(json("""{"clientIpSource":"custom","clientIpHeader":"X-Real-IP","clientIpSourceConfirmed":true}""")), sent.map { it })
        rule.onNodeWithTag(ClientIpTags.Answer).assertTextEquals("Saving…")
        rule.onNodeWithTag(ClientIpTags.Answer).assertIsNotEnabled()
    }

    @Test fun aSuggestionFillsTheFieldAndSavesNothing() {
        show(ClientIpFixtures.withConsole(ClientIpFixtures.ask))
        rule.onNodeWithTag(ClientIpTags.Answer).performScrollTo().performClick()
        tick(50)
        rule.onNodeWithTag(ClientIpTags.choice("custom")).performScrollTo().performClick()
        tick(50)
        rule.onNodeWithTag(ClientIpTags.Header).performScrollTo().performClick()
        rule.onNodeWithTag(ClientIpTags.Header).performTextInput("cf")
        tick(50)
        rule.onNodeWithTag(ClientIpTags.suggestion("CF-Connecting-IP")).performClick()
        tick(50)
        rule.onNodeWithTag(ClientIpTags.Header).assertTextEquals("CF-Connecting-IP", includeEditableText = true)
        assertTrue(sent.isEmpty())
    }

    @Test fun silenceForSixSecondsSaysSoAndTakesFocus() {
        show(ClientIpFixtures.withConsole(ClientIpFixtures.ask))
        rule.onNodeWithTag(ClientIpTags.Skip).performScrollTo().performClick()
        tick(100)
        tick(5_700)
        rule.onAllNodesWithTag(ClientIpTags.Note).assertCountEqualsCompat(0)
        tick(400)
        rule.onNodeWithTag(ClientIpTags.Note).assertTextEquals("Couldn't save. Try again.")
        rule.onNodeWithTag(ClientIpTags.Note).assertIsFocused()
        rule.onNodeWithTag(ClientIpTags.Skip).assertTextEquals("Skip").assertIsEnabled()
    }

    /** ta-i2fe (4): a write that was not sent leaves nothing in flight. */
    @Test fun aWriteWhileTheLinkIsDownSaysSoAndArmsNothing() {
        connected = false
        show(ClientIpFixtures.withConsole(ClientIpFixtures.ask))
        rule.onNodeWithTag(ClientIpTags.Skip).performScrollTo().performClick()
        tick(50)
        rule.onNodeWithTag(ClientIpTags.Note).assertTextEquals("The secure link is reconnecting. Your input was not sent.")
        rule.onNodeWithTag(ClientIpTags.Skip).assertTextEquals("Skip").assertIsEnabled()
        rule.onNodeWithTag(ClientIpTags.Answer).assertTextEquals("Answer").assertIsEnabled()
        tick(6_100)
        rule.onNodeWithTag(ClientIpTags.Note).assertTextEquals("The secure link is reconnecting. Your input was not sent.")
        // Not awaited: the item leaving moves no focus.
        val before = focusedTags()
        state = OverviewFixtures.populated
        tick(200)
        assertEquals(before, focusedTags())
    }

    /** ta-i2fe (1): each console item's state is its own, by its id. */
    @Test fun aConsoleItemWithAnotherIdInTheSamePlaceDoesNotInheritTheBusyState() {
        show(ClientIpFixtures.withConsole(ClientIpFixtures.ask))
        rule.onNodeWithTag(ClientIpTags.Skip).performScrollTo().performClick()
        tick(50)
        rule.onNodeWithTag(ClientIpTags.Skip).assertTextEquals("Skipping…")
        state = ClientIpFixtures.withConsole(ClientIpFixtures.ask.copy(id = "client-ip-ask-2"))
        tick(100)
        rule.onNodeWithTag(ClientIpTags.Skip).assertTextEquals("Skip").assertIsEnabled()
    }

    /** ta-i2fe (2): the drawn Skip is faded while a save is in flight (its words stay "Skip"). */
    @Test fun theDrawnSkipKeyFadesWhileASaveIsInFlight() {
        show(ClientIpFixtures.withConsole(ClientIpFixtures.askConfirm))
        rule.onNodeWithTag(ClientIpTags.Skip).performScrollTo()
        tick(100)
        fun contrast(): Float {
            val px = rule.onNodeWithTag(ClientIpTags.Skip).captureToImage().toPixelMap()
            val back = px[0, 0]
            var max = 0f
            for (x in 0 until px.width) for (y in 0 until px.height) {
                val c = px[x, y]
                max = maxOf(max, kotlin.math.abs(c.red - back.red) + kotlin.math.abs(c.green - back.green) + kotlin.math.abs(c.blue - back.blue))
            }
            return max
        }
        val idle = contrast()
        rule.onNodeWithTag(ClientIpTags.Answer).performClick()
        tick(50)
        rule.onNodeWithTag(ClientIpTags.Primary).performClick()
        tick(500)
        rule.onNodeWithTag(ClientIpTags.Answer).assertTextEquals("Saving…")
        rule.onNodeWithTag(ClientIpTags.Skip).performScrollTo()
        tick(100)
        val busy = contrast()
        assertTrue("faded to about 0.48 of $idle, got $busy", idle > 0.2f && busy < idle * 0.7f)
    }

    // ---- focus on leave (client-ip-items.tsx:32-37, 73-81) -------------------------------------

    @Test fun anAnsweredItemLeavingWithASessionRequestStillThereFocusesTheBannerHeading() {
        show(ClientIpFixtures.withConsole(ClientIpFixtures.ask))
        rule.onNodeWithTag(ClientIpTags.Skip).performScrollTo().performClick()
        tick(1_000)
        state = OverviewFixtures.populated
        tick(100)
        rule.onNodeWithTag(OverviewTags.PendingHeading).assertIsFocused()
    }

    @Test fun anAnsweredItemLeavingAnEmptiedBannerFocusesTheOverviewTitle() {
        show(ClientIpFixtures.consoleOnly(ClientIpFixtures.ask))
        rule.onNodeWithTag(ClientIpTags.Skip).performScrollTo().performClick()
        tick(1_000)
        state = OverviewFixtures.clear
        tick(100)
        rule.onNodeWithTag(OverviewTags.AllClear).assertExistsCompat()
        rule.onNodeWithTag(OverviewTags.Title).assertIsFocused()
    }

    @Test fun anItemLeavingWithNoWriteAndNoDialogMovesNoFocus() {
        show(ClientIpFixtures.withConsole(ClientIpFixtures.ask))
        val before = focusedTags()
        state = OverviewFixtures.populated
        tick(200)
        assertEquals("focus is where it was", before, focusedTags())
    }

    @Test fun anItemLeavingAfterTheTimeoutHasFiredMovesNoFocus() {
        show(ClientIpFixtures.withConsole(ClientIpFixtures.ask))
        rule.onNodeWithTag(ClientIpTags.Skip).performScrollTo().performClick()
        tick(100)
        tick(6_100)
        rule.onNodeWithTag(ClientIpTags.Note).assertIsFocused()
        state = OverviewFixtures.populated
        tick(200)
        // The note went with the item; nothing moved focus to the heading or the title in its place.
        assertEquals(emptyList<String>(), focusedTags())
    }

    @Test fun anItemLeavingUnderAnOpenDialogClosesItAndFocusesTheHeading() {
        show(ClientIpFixtures.withConsole(ClientIpFixtures.ask))
        rule.onNodeWithTag(ClientIpTags.Answer).performScrollTo().performClick()
        tick(50)
        rule.onNodeWithTag(ClientIpTags.Dialog).assertExistsCompat()
        state = OverviewFixtures.populated
        tick(200)
        rule.onAllNodesWithTag(ClientIpTags.Dialog).assertCountEqualsCompat(0)
        rule.onNodeWithTag(OverviewTags.PendingHeading).assertIsFocused()
    }

    // ---- the banner with only a console item; the warning -------------------------------------

    @Test fun aConsoleItemAloneIsTheAmberBannerNotTheAllClearStrip() {
        show(ClientIpFixtures.consoleOnly(ClientIpFixtures.ask))
        rule.onNodeWithTag(OverviewTags.Pending).assertExistsCompat()
        rule.onAllNodesWithTag(OverviewTags.AllClear).assertCountEqualsCompat(0)
        val name = rule.onNodeWithTag(OverviewTags.PendingHeading).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString()
        assertEquals("Needs your attention: 1 request", name)
    }

    /** W127 design finding 5: the server's own headline is drawn in the reader's language. */
    @Test fun theWarningHeadlineIsDrawnInPortuguese() {
        com.tether.app.protocol.i18n.I18n.use(com.tether.app.protocol.i18n.I18n.PT_BR) {
            show(ClientIpFixtures.withConsole(ClientIpFixtures.warning.copy(summary = "Your proxy isn't sending the visitor's address, so limits are shared.")))
            rule.onNodeWithText("Seu proxy não está enviando o endereço do visitante, então os limites são compartilhados.").assertExists()
        }
    }

    @Test fun theWarningNamesItsSourceAndOpensSettings() {
        show(ClientIpFixtures.withConsole(ClientIpFixtures.warning))
        rule.onNodeWithTag(ClientIpTags.Source).performScrollTo().assertCodeText("nginx")
        rule.onNodeWithTag(ClientIpTags.Fix).performScrollTo().performClick()
        assertEquals(1, opened)
        assertTrue("opening Settings writes nothing", sent.isEmpty())
    }

    @Test fun theWarningLabelsTheOverrideByItsVariable() {
        show(ClientIpFixtures.withConsole(ClientIpFixtures.warningOverride))
        rule.onNodeWithTag(ClientIpTags.Source).performScrollTo().assertCodeText("TETHER_TRUSTED_PROXY")
    }

    @Test fun theWarningLabelMapIsTheWebs() {
        val expected = mapOf("cloudflare" to "Cloudflare", "traefik" to "Traefik", "caddy" to "Caddy", "apache" to "Apache", "custom" to "your proxy", "none" to "direct", "auto" to "Auto", "weird" to "Auto")
        for ((source, label) in expected) assertEquals(source, label, com.tether.app.client.ClientIpCopy.sourceLabel(source))
        show(ClientIpFixtures.withConsole(ClientIpFixtures.warning.copy(source = "caddy")))
        rule.onNodeWithTag(ClientIpTags.Source).performScrollTo().assertCodeText("Caddy")
    }
}

private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertExistsCompat() = assertExists()
private fun androidx.compose.ui.test.SemanticsNodeInteractionCollection.assertCountEqualsCompat(n: Int) = assertCountEquals(n)
