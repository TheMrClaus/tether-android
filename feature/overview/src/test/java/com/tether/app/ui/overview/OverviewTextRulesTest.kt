package com.tether.app.ui.overview

import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.tether.app.protocol.model.OverviewActivity
import com.tether.app.protocol.model.OverviewAttention
import com.tether.app.protocol.model.OverviewCard
import com.tether.app.protocol.model.OverviewExcerpt
import com.tether.app.protocol.model.OverviewPending
import com.tether.app.protocol.model.OverviewPendingPanel
import com.tether.app.protocol.model.OverviewProviderFacet
import com.tether.app.protocol.model.OverviewWorkspace
import com.tether.app.protocol.model.OverviewWorkspaceFacet
import com.tether.app.protocol.overview.OverviewClientState
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * T15.2 r2: every server/agent string the Overview draws or speaks goes through its rule (T6.4 L5,
 * ta-28i): card titles, provider labels, status details, excerpts, workspace names (card, activity,
 * filter), activity lines, pending summaries and details. No raw bidi control, invisible code point
 * or line break ever reaches the screen or TalkBack; a title of invisibles is spelled out; a
 * workspace name is one-line code, so a spoof shows; the request detail is multi-line code on
 * purpose (it keeps its line break and shows the RLO as a token).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h8000dp-420dpi")
class OverviewTextRulesTest {
    @get:Rule val rule = createComposeRule()

    private val rlo = "\u202E"
    private val lri = "\u2066"
    private val zwsp = "\u200B"
    private val f = OverviewFixtures

    private val hostileTitle = "ev${rlo}il ${lri}x${zwsp}y\nline2 " + "A".repeat(157) + "😀" + "tail"
    private val hostileWsPath = "/srv/te${zwsp}ther"
    private val hostileWsName = "te${zwsp}ther$rlo"
    private val hostileWs = OverviewWorkspace(hostileWsPath, hostileWsName)
    private val detail = "cd /x\n${rlo}rm"

    private fun all(): List<SemanticsNode> =
        rule.onAllNodes(SemanticsMatcher("any") { true }, useUnmergedTree = true).fetchSemanticsNodes()

    private fun SemanticsNode.strings(): List<String> =
        config.getOrElseNullable(SemanticsProperties.Text) { null }.orEmpty().map { it.text } +
            config.getOrElseNullable(SemanticsProperties.ContentDescription) { null }.orEmpty() +
            listOfNotNull(config.getOrElseNullable(SemanticsProperties.EditableText) { null }?.text)

    private fun shown(): List<String> = all().flatMap { it.strings() }

    private fun hostileState(): OverviewClientState {
        val base = f.populated
        val pending = OverviewPending(
            "s-h", "r-h", "approval", createdAt = f.NOW - 60_000, title = hostileTitle, provider = "claude",
            summary = "Run ${rlo}rm -rf$lri\n now", detail = detail,
        )
        val card = OverviewCard(
            sessionId = "s-h", title = hostileTitle, provider = "claude", providerLabel = "Cla${rlo}ude\nCode",
            workspace = hostileWs, cwd = "/srv/tether", status = "waiting", statusSince = f.NOW - 60_000,
            attention = OverviewAttention("approval", "Approve ${lri}this$zwsp\nnow"),
            excerpt = OverviewExcerpt("assistant", "said ${rlo}this\nthat"),
            // a second request the banner (cap) does not list keeps this card on screen (E8)
            pending = listOf(pending, pending.copy(requestId = "r-h2")),
        )
        val invisible = OverviewCard(
            sessionId = "s-inv", title = "$zwsp$zwsp$rlo", provider = "codex", providerLabel = "Codex",
            workspace = hostileWs, status = "running",
        )
        val act = OverviewActivity(
            id = "h1", ts = f.NOW, sessionId = "s-h", title = hostileTitle, provider = "claude", workspace = hostileWsName,
            kind = "request", text = "text ${rlo}x\ny",
        )
        val data = base.data!!
        return base.copy(
            data = data.copy(
                cards = listOf(card, invisible) + data.cards,
                pending = OverviewPendingPanel(listOf(pending), 1, 0),
                facets = data.facets!!.copy(
                    workspaces = data.facets!!.workspaces + OverviewWorkspaceFacet(hostileWsPath, hostileWsName, 2),
                    providers = data.facets!!.providers + OverviewProviderFacet("evil", "claude", label = "Ev${rlo}il\nAI", count = 1),
                ),
            ),
            activity = listOf(act) + base.activity,
        )
    }

    /** A raw hostile code point (a break opportunity, MARK + ZWSP, is inserted by the code rule and is not content). */
    private fun raw(s: String, lineBreaks: Boolean = true): Boolean {
        val t = s.replace("\u2060\u200B", "")
        return t.contains(rlo) || t.contains(lri) || t.contains(zwsp) || (lineBreaks && t.contains('\n'))
    }

    private fun openSelect(name: String) {
        // m03: the Workspace / Provider selects sit behind the one "Filters" control (old: on the page).
        rule.onNodeWithTag(OverviewTags.Filters).performClick()
        rule.waitForIdle()
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(name))).performClick()
        rule.waitForIdle()
    }

    private fun render(state: OverviewClientState, choice: OverviewChoice = OverviewChoice()) {
        rule.setContent { OverviewUnderTest(TetherSkin.Studio, state, choice = choice) }
        rule.waitForIdle()
    }

    @Test fun hostileServerTextNeverReachesTheScreenOrTalkBackRaw() {
        render(hostileState())
        openSelect("Provider")
        val shown = shown()
        // The request detail is multi-line code on purpose: its line break stays, the RLO is a token.
        val (details, rest) = shown.partition { it.replace("\u2060\u200B", "").startsWith("\$ cd /x") }
        assertTrue("the request detail is drawn: $shown", details.isNotEmpty())
        for (d in details) {
            assertFalse("detail keeps no raw bidi: $d", raw(d, lineBreaks = false))
            assertTrue("detail keeps its line break: $d", d.contains('\n'))
            assertTrue("detail spells the RLO out: $d", d.contains("⟨U+202E⟩"))
        }
        val bad = rest.filter { raw(it) }
        assertTrue("no raw hostile code point: $bad", bad.isEmpty())
        for (s in shown) for (i in s.indices) {
            if (s[i].isHighSurrogate()) assertTrue("lone high surrogate in $s", i + 1 < s.length && s[i + 1].isLowSurrogate())
            if (s[i].isLowSurrogate()) assertTrue("lone low surrogate in $s", i > 0 && s[i - 1].isHighSurrogate())
        }
        // Each hostile surface is drawn at all (so the check above looked at it).
        assertTrue("card title, bounded to the web's 160: $shown", shown.any { it.startsWith("evil xy line2 AAA") && it.endsWith("…") && it.length <= 160 })
        assertTrue("provider label: $shown", shown.any { it == "Claude Code" })
        assertTrue("provider filter label: $shown", shown.any { it == "Evil AI" })
        assertTrue("status detail: $shown", shown.any { it == "Approve thisnow" || it == "Approve this now" })
        assertTrue("excerpt: $shown", shown.any { it == "said this that" })
        // The pending entry's one preview line is the command (drawn above); its summary shows only when there is no command.
        assertTrue("activity line: $shown", shown.any { it == "text x y" })
        assertTrue("activity row speaks the workspace as code: $shown", shown.any { it.contains(", in workspace te\u2060⟨U+200B⟩ther") })
    }

    @Test fun workspaceNamesAreOneLineCodeLikeTheSidebar() {
        render(hostileState())
        openSelect("Workspace")
        val shown = shown()
        val spelled = "te\u2060⟨U+200B⟩ther\u2060⟨U+202E⟩"
        val spelledPath = "/srv/te\u2060⟨U+200B⟩ther"
        // Two cards' meta and the activity row spell the ZWSP and the RLO out, so "te?ther" never
        // passes for "tether"; so does the workspace filter's option, and its path is code too.
        assertEquals("card and activity workspace: $shown", 3, shown.count { it == spelled })
        assertTrue("the filter option speaks name and path as code: $shown", shown.contains("$spelled, $spelledPath"))
    }

    @Test fun anAllInvisibleTitleIsSpelledOutOnTheCardAndItsButton() {
        render(hostileState())
        val nodes = all()
        val card = nodes.single { it.config.getOrElseNullable(SemanticsProperties.TestTag) { null } == OverviewTags.card("s-inv") }
        val inside = nodes.filter { n -> generateSequence(n) { it.parent }.any { it.id == card.id } }.flatMap { it.strings() }
        val spelled = "\\u{200B}\\u{200B}\\u{202E}"
        assertTrue("heading spells the title out: $inside", inside.contains(spelled))
        assertTrue("TalkBack hears the spelled title: $inside", inside.contains("Open session: $spelled"))
    }

    /** The spoken request ages with one pending request created at [createdAt] (overview-panels.tsx:41). */
    private fun agesFor(createdAt: Long): List<String> {
        val pend = listOf(OverviewPending("s-a", "r-a", "question", createdAt = createdAt, title = "ta", summary = "sa"))
        render(f.populated.copy(data = f.populated.data!!.copy(pending = OverviewPendingPanel(pend, 1, 0))))
        return shown().filter { it.contains(", waiting ") }.map { "waiting " + it.substringAfter(", waiting ") }
    }

    @Test fun aZeroCreatedAtShowsNoAgeLikeTheWeb() {
        assertEquals("web: createdAt 0 is falsy, no age", emptyList<String>(), agesFor(0L))
    }

    @Test fun aNegativeCreatedAtIsTruthyAndAgedLikeTheWeb() {
        assertEquals("web: now - (-5)", listOf("waiting 20724 days"), agesFor(-5L))
    }

    @Test fun aFutureCreatedAtIsLessThanAMinuteLikeTheWeb() {
        assertEquals("web: Math.max(0, …)", listOf("waiting less than a minute"), agesFor(f.NOW + 86_400_000))
    }

    @Test fun anExtremeCreatedAtNeverWrapsToNoTime() {
        // Web: now - (-2^63) is a huge positive double; a Long difference must not wrap to "<1m".
        val ages = agesFor(Long.MIN_VALUE)
        assertTrue("a days count, not less than a minute: $ages", ages.size == 1 && ages.single().matches(Regex("waiting \\d{10,} days")))
    }

    // T15.2 r2 (security review L1): an oversized feed never grows what the screen composes.

    @Test fun anOversizedSnapshotIsDrawnWithinTheServersCaps() {
        val huge = "cd /x && " + "y".repeat(4_000_000)
        val hugeExcerpt = "Bash: " + "z".repeat(4_000_000)
        val ws = OverviewWorkspace("/srv/w", "w" + "q".repeat(1_000_000))
        val branch = "b" + "r".repeat(1_000_000)
        val items = (0 until 300).map { OverviewPending("c$it", "r$it", "approval", createdAt = f.NOW, title = "t$it", summary = "s$it", detail = huge) }
        val cards = (0 until 500).map {
            OverviewCard(
                sessionId = "c$it", title = "t$it", provider = "claude", providerLabel = "Claude", workspace = ws, status = "running",
                branch = branch, excerpt = OverviewExcerpt("tool", hugeExcerpt),
            )
        }
        val snapshot = com.tether.app.protocol.ServerMessage.OverviewSnapshot(
            feedId = "feed_1", cursor = 1, page = 0, pageSize = 24, pageCount = 21, totalCards = 500,
            counts = f.populatedData.counts, facets = f.populatedData.facets, cards = cards,
            pending = OverviewPendingPanel(items, 300, 0),
        )
        val folded = com.tether.app.protocol.overview.OverviewClient.applyFrame(
            com.tether.app.protocol.overview.OverviewClient.requested(com.tether.app.protocol.overview.OverviewClient.initial()), snapshot, f.NOW,
        ).state
        render(folded)
        val nodes = all()
        fun tagged(prefix: String) = nodes.count { it.config.getOrElseNullable(SemanticsProperties.TestTag) { null }?.startsWith(prefix) == true }
        assertEquals("pageSizeMax cards", 48, tagged("overview-card:"))
        assertEquals("pendingItems", 20, tagged("overview-review-pending:"))
        val shown = shown().map { it.replace("\u2060\u200B", "") }
        val details = shown.filter { it.startsWith("\$ cd /x") }
        assertEquals(20, details.size)
        assertTrue("detail cut to detailChars: ${details[0].length}", details.all { it.length == OverviewPresentation.DETAIL_CHARS + 2 && it.endsWith("…") })
        val excerpts = shown.filter { it.startsWith("Bash: ") }
        assertTrue("excerpt cut to excerptChars", excerpts.isNotEmpty() && excerpts.all { it.length == OverviewPresentation.EXCERPT_CHARS && it.endsWith("…") })
        assertTrue("workspace and branch cut to labelChars", shown.filter { it.startsWith("wqqq") || it.startsWith("brrr") }.all { it.length == OverviewPresentation.LABEL_CHARS })
        assertTrue("every string bounded", shown.all { it.length < 1_000 })
    }
}
