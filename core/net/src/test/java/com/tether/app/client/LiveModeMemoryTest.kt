package com.tether.app.client

import com.tether.app.protocol.model.AgentSession
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

/** W142: when an in-chat Mode pick becomes the remembered start Mode, for Claude, Codex, OpenCode and custom ACP. */
class LiveModeMemoryTest {

    private var now = 0L
    private val remembered = mutableListOf<Pair<String, String>>()
    private val memory = LiveModeMemory({ now }) { key, mode -> remembered += key to mode }

    private fun row(
        provider: String,
        id: String = "s1",
        permissionMode: String? = null,
        approvalPolicy: String? = null,
        sandboxPolicy: String? = null,
        reviewer: String? = null,
        profileId: String? = null,
    ) = AgentSession(
        id = id, provider = provider, name = "n", cwd = "/w", status = "ready", startedAt = 1, updatedAt = 1,
        permissionMode = permissionMode, approvalPolicy = approvalPolicy, sandboxPolicy = sandboxPolicy,
        approvalsReviewer = reviewer?.let(::JsonPrimitive), profileId = profileId,
    )

    private fun auto(on: Boolean) = SessionControl.CodexAutoApprove(on, "r")

    @Test
    fun claudeIsStoredOnlyWhenTheRowShowsItUnderTheAccount() {
        memory.sent("s1", SessionControl.Mode("plan"), "q1")
        memory.row(row("claude", permissionMode = "default", profileId = "acct"))
        memory.row(row("claude", id = "s2", permissionMode = "plan"))
        assertEquals(emptyList<Pair<String, String>>(), remembered)
        memory.row(row("claude", permissionMode = "plan", profileId = "acct"))
        memory.row(row("claude", permissionMode = "plan", profileId = "acct"))
        assertEquals(listOf("acct" to "plan"), remembered)
    }

    @Test
    fun aRowWithNoPickWaitingStoresNothing() {
        // An old chat opened, another device's change, an agent's change.
        memory.row(row("claude", permissionMode = "bypassPermissions"))
        memory.row(row("codex", approvalPolicy = "never", sandboxPolicy = "off"))
        memory.row(row("opencode", permissionMode = "plan"))
        memory.row(row("acp", approvalPolicy = "never"))
        assertEquals(emptyList<Pair<String, String>>(), remembered)
    }

    @Test
    fun refusedUnansweredAndDisconnectedPicksStoreNothing() {
        for (provider in listOf("claude", "opencode", "acp")) {
            val shows = row(provider, permissionMode = "plan", approvalPolicy = "never")
            val picked = SessionControl.Mode(if (provider == "claude") "plan" else "bypassPermissions")
            memory.sent("s1", picked, "q1")
            memory.refused("q1")
            memory.row(shows)
            memory.sent("s1", picked, "q2")
            memory.clear()
            memory.row(shows)
            memory.sent("s1", picked, "q3")
            now += LiveModeMemory.TTL_MS
            memory.row(shows)
        }
        memory.sent("s1", auto(true), "q4")
        memory.controlFailed("s1")
        memory.row(row("codex", approvalPolicy = "never", sandboxPolicy = "off"))
        assertEquals(emptyList<Pair<String, String>>(), remembered)
    }

    @Test
    fun aSupersededPickStoresNothing() {
        memory.sent("s1", SessionControl.Mode("acceptEdits"), "q1")
        memory.sent("s1", SessionControl.Mode("plan"), "q2")
        memory.row(row("claude", permissionMode = "plan"))
        memory.row(row("claude", permissionMode = "acceptEdits"))
        assertEquals(listOf("claude" to "plan"), remembered)
    }

    @Test
    fun codexAutoStoresFullAccessAndOffStoresWhatTheChatShows() {
        memory.sent("s1", auto(true), "q1")
        memory.row(row("codex", approvalPolicy = "never", sandboxPolicy = "workspace-write"))
        assertEquals(emptyList<Pair<String, String>>(), remembered)
        memory.row(row("codex", approvalPolicy = "never", sandboxPolicy = "off"))
        memory.sent("s1", auto(false), "q2")
        memory.row(row("codex", sandboxPolicy = "workspace-write", reviewer = "auto_review"))
        memory.sent("s1", auto(false), "q3")
        memory.row(row("codex", sandboxPolicy = "read-only"))
        assertEquals(listOf("codex" to "full-access", "codex" to "auto-review", "codex" to "default"), remembered)
    }

    @Test
    fun openCodeAndAcpAutoAreReadFromTheApprovalPolicy() {
        memory.sent("s1", SessionControl.Mode("bypassPermissions"), "q1")
        memory.row(row("acp", permissionMode = "bypassPermissions"))
        assertEquals(emptyList<Pair<String, String>>(), remembered)
        memory.row(row("acp", approvalPolicy = "never", profileId = "agent"))
        memory.sent("s1", SessionControl.Mode("default"), "q2")
        memory.row(row("acp", permissionMode = "bypassPermissions", profileId = "agent"))
        memory.sent("s1", SessionControl.Mode("bypassPermissions"), "q3")
        memory.row(row("opencode", approvalPolicy = "never"))
        memory.sent("s1", SessionControl.OpencodeMode("plan", "r"), "q4")
        memory.row(row("opencode", permissionMode = "plan"))
        assertEquals(
            listOf("agent" to "bypassPermissions", "agent" to "default", "opencode" to "bypassPermissions", "opencode" to "plan"),
            remembered,
        )
    }

    @Test
    fun aModeWithNoNewChatRowStoresNothingAndAFailedControlKeepsTheModeRowPick() {
        memory.sent("s1", SessionControl.OpencodeMode("custom-agent", "r"), "q1")
        memory.row(row("opencode", permissionMode = "custom-agent"))
        assertEquals(emptyList<Pair<String, String>>(), remembered)
        memory.sent("s1", SessionControl.Mode("plan"), "q2")
        memory.controlFailed("s1")
        memory.row(row("claude", permissionMode = "plan"))
        assertEquals(listOf("claude" to "plan"), remembered)
    }
}
