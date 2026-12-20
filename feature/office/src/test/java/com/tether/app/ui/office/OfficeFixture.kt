package com.tether.app.ui.office

import android.content.Context
import com.tether.app.protocol.office.OfficeCard
import com.tether.app.protocol.office.OfficeCardSubagent
import com.tether.app.protocol.office.OfficeCardWorkspace
import com.tether.app.protocol.office.OfficeCatalogEntry
import com.tether.app.protocol.office.OfficeCollator
import com.tether.app.protocol.office.OfficeKind
import com.tether.app.ui.theme.TetherSkin

/** The office-subagents fake instance of the web captures (53-office-a): five accounts, one Claude lead with subagents. */
object OfficeFixture {
    const val NOW = 1_800_000_000_000.0
    val providers = listOf(
        OfficeProvider("claude", "Claude Code", true), OfficeProvider("codex", "Codex", true), OfficeProvider("pi", "Pi", true),
        OfficeProvider("dsh", "DeepSeek Harness", true), OfficeProvider("antigravity", "Antigravity", true),
    )
    val catalog = providers.mapIndexed { i, p -> OfficeCatalogEntry(p.id, p.label, null, i.toDouble()) }
    val collator = OfficeCollator { a, b -> a.compareTo(b, ignoreCase = true) }

    fun lead(id: String, provider: String = "claude", status: String = "running", title: String = "Lead $id", agoMs: Double = 60_000.0, ws: String = "/work/app", subs: List<OfficeCardSubagent> = emptyList()) = OfficeCard(
        sessionId = id, title = title, provider = provider, status = status, statusSince = NOW - agoMs, turnStartedAt = NOW - agoMs, startedAt = NOW - agoMs, lastActivityAt = NOW - agoMs,
        attention = if (status == "attention") OfficeKind("error") else null, pending = if (status == "waiting") listOf(OfficeKind("approval")) else emptyList(),
        workspace = OfficeCardWorkspace(ws, ws.substringAfterLast('/')), subagents = subs, subagentsRunning = subs.count { it.status == "running" },
    )

    fun sub(id: String, status: String = "running") = OfficeCardSubagent(id, "spawned", "Agent $id", status, "working", "claude", NOW - 30_000.0)

    val whole = listOf(lead("c1", subs = listOf(sub("s1"), sub("s2"), sub("s3", "done"))))

    fun input(cards: List<OfficeCard>, search: String = "view=office", skin: TetherSkin = TetherSkin.Studio, total: Int = cards.size, pinned: List<String> = emptyList(), still: Boolean = true, now: Double = NOW) = OfficeSceneInput(
        cards, total, catalog, providers, pinned, search, skin.isDark, now, skin.tokens.sceneDim.toCssHex(), collator, still,
    )

    fun art(context: Context): OfficeArt = (loadOfficeArt(context) as OfficeArtLoad.Ready).art

    fun scene(context: Context, cards: List<OfficeCard> = whole, search: String = "view=office", skin: TetherSkin = TetherSkin.Studio, total: Int = cards.size, pinned: List<String> = emptyList()): OfficeScene =
        OfficeSceneModel().build(input(cards, search, skin, total, pinned), art(context).sprites.set)
}
