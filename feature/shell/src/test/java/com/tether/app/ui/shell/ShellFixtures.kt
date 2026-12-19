package com.tether.app.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.tether.app.protocol.model.AgentSession
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.ThemeMode
import com.tether.app.ui.theme.mode

/** The seeded web scenarios' sessions (tether scripts/parity-seed.mjs), as the shell sees them. */
object ShellFixtures {
    val idle = AgentSession(
        id = "ZneD77FMPxwo1g",
        provider = "claude",
        name = "Summarize the README in one line.",
        cwd = "/srv/ws/parity-app",
        status = "ready",
        startedAt = 0L,
        updatedAt = 0L,
    )

    val details = idle.copy(id = "Kq3sP0aZ9mWx2v", name = "Apply the config edits")

    /** `empty-state`: the seeded providers (ACP unavailable). */
    val providers = listOf(
        ProviderAvailability("Claude Code", true),
        ProviderAvailability("Codex", true),
        ProviderAvailability("OpenCode", true),
        ProviderAvailability("Reasonix", true),
        ProviderAvailability("Pi", true),
        ProviderAvailability("DeepSeek Harness", true),
        ProviderAvailability("ACP", false),
    )

    const val workspaceRoot = "/srv/ws"
}

const val ChatSlotTag = "slot-chat"
const val DrawerSlotTag = "slot-drawer"
const val InspectorSlotTag = "slot-inspector"

/**
 * Slot stand-ins: the shell's goldens capture the CHROME this task owns, so each hosted surface
 * is an empty, tagged area in the colour of the surface that will fill it — the phone chat frame
 * is flush `--mineral-deep` (Studio `--graphite`), the drawer and panel keep their own floors.
 */
fun placeholderSlots(): PhoneShellSlots = PhoneShellSlots(
    drawer = { Box(Modifier.fillMaxSize().testTag(DrawerSlotTag)) },
    chat = {
        val t = LocalTetherTokens.current
        Box(Modifier.fillMaxSize().background(t.graphite).testTag(ChatSlotTag))
    },
    inspector = { Box(Modifier.testTag(InspectorSlotTag)) },
    // The menu's readouts hold the dial: a fixed clock keeps the menu goldens deterministic.
    dial = { s -> com.tether.app.ui.statusline.SessionDial(s.startedAt, s.endedAt, active = s.status != "exited", clock = { ExpandedFixtures.Now }) },
)

fun choiceFor(skin: TetherSkin): ThemeMode = skin.mode

/** The phone shell in [skin] with placeholder slots and a fresh or given state. */
@Composable
fun ShellUnderTest(
    skin: TetherSkin,
    state: PhoneShellState,
    session: AgentSession?,
    emptyStage: EmptyStage = EmptyStage.Welcome(connected = true, providers = ShellFixtures.providers),
    reducedMotion: Boolean = true,
    unseenWarnings: Int = 0,
    onEvent: (String) -> Unit = {},
    /** ta-abm: the hosted surfaces (the draft's launching stage rides here). */
    slots: PhoneShellSlots = placeholderSlots(),
    /** ta-3e7: the link the top bar prints (the welcome's offline goldens). */
    link: LinkReadout = LinkReadout.Connected,
    /** #273: the links menu's Hand over row (null: not drawn). */
    handover: com.tether.app.client.Handover.MenuState? = null,
    restart: com.tether.app.protocol.helpers.RestartEngineUi.MenuRow? = null,
    onMenuOpen: () -> Unit = {},
) {
    TetherTheme(choiceFor(skin)) {
        CompositionLocalProvider(LocalReducedMotion provides reducedMotion) {
          LiveUnlessProvided(session) {
            PhoneShell(
                state = state,
                session = session,
                workspaceRoot = ShellFixtures.workspaceRoot,
                emptyStage = emptyStage,
                unseenWarnings = unseenWarnings,
                onStartSession = { onEvent("start") },
                topbar = TopbarActions(
                    onOpenDrawer = { onEvent("drawer") },
                    onOpenFiles = { onEvent("files") },
                    onOpenUsage = { onEvent("usage") },
                    onOpenUsageAnalytics = { onEvent("analytics") },
                    onOpenLog = { onEvent("log") },
                    onLogout = { onEvent("lock") },
                    onOpenSettings = { onEvent("settings") },
                    onNewSession = { onEvent("new") },
                    onNavigate = { onEvent("nav:${it.key}") },
                ),
                header = WorkspaceHeaderActions(
                    onRename = { onEvent("rename") },
                    onEndSession = { onEvent("end") },
                    onTogglePinned = { onEvent("pin") },
                    onCopyPath = { onEvent("copyPath") },
                    onCopyTetherId = { onEvent("copyId") },
                    handover = handover,
                    restart = restart,
                    onRestartEngine = { onEvent("restart") },
                    onMenuOpen = onMenuOpen,
                    onHandOver = { onEvent("handover") },
                    onStopHandover = { onEvent("stop-handover") },
                ),
                slots = slots,
                link = link,
            )
          }
        }
    }
}

/**
 * T13.2 r2: the shell's own default ([ShellFreshness.None]) claims nothing (no live list, no live
 * session). A shell under test is the live one unless the test provides its freshness itself.
 */
@Composable
fun LiveUnlessProvided(session: AgentSession?, content: @Composable () -> Unit) {
    if (LocalShellFreshness.current !== ShellFreshness.None) {
        content()
        return
    }
    CompositionLocalProvider(LocalShellFreshness provides liveShellFreshness(session?.id), content = content)
}

/** A live link with [sessionId] confirmed and Live on it. */
fun liveShellFreshness(sessionId: String?) = ShellFreshness(
    syncStates = sessionId?.let { mapOf(it to com.tether.app.client.SessionSync(com.tether.app.client.Freshness.Live, null)) }.orEmpty(),
    listLive = true,
    liveSessions = setOfNotNull(sessionId),
)

/**
 * L1a: the phone's session actions live in the bar's one `⋯` menu (topbar.tsx:466-531). Opens it when it is not open, then
 * returns the node with [tag], scrolled into view (the menu scrolls inside a short window).
 */
fun androidx.compose.ui.test.junit4.ComposeTestRule.sessionMenuNode(tag: String): androidx.compose.ui.test.SemanticsNodeInteraction {
    if (onAllNodesWithTag(ShellTags.ToolsMenu).fetchSemanticsNodes().isEmpty()) onNodeWithTag(ShellTags.LinksKey).performClick()
    waitForIdle()
    return onNodeWithTag(tag).performScrollTo()
}
