package com.tether.app.ui.chat

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.model.TurnBlock
import com.tether.app.ui.theme.TetherTokens

/**
 * w114-A (tether W110 V1, tth-tzaz; lib/peer-message-text.mjs and components/chat-view.tsx at f9ac19b4): a user_message
 * block another Tether session sent. [name] is the sender's shown name (null: "Another session"); [shownText] is the
 * text without the server's "Message from session <name> (<id>): " prefix (display only: Copy keeps the whole text).
 */
@Immutable
internal data class PeerSender(val sessionId: String, val name: String?, val shownText: String?)

internal const val PEER_SENDER_TAG = "peer-sender"
internal val PEER_SENDER_SUFFIX: String get() = tr(" · agent")
internal val PEER_SENDER_UNNAMED: String get() = tr("Another session")
private const val PEER_NAME_MAX_CHARS = 80

/** sanitizePeerName: one line, no control characters or square brackets, bounded (codepoints); empty -> "unnamed session". */
internal fun sanitizePeerName(name: String?): String {
    val oneLine = (name ?: "").replace(Regex("[\\u0000-\\u001f\\u007f\\u0085\\u00a0\\u2028\\u2029\\[\\]]+"), " ").replace(Regex("\\s+"), " ").trim()
    val count = oneLine.codePointCount(0, oneLine.length)
    val bounded = if (count <= PEER_NAME_MAX_CHARS) oneLine else oneLine.substring(0, oneLine.offsetByCodePoints(0, PEER_NAME_MAX_CHARS - 1)) + "…"
    return bounded.ifEmpty { "unnamed session" }
}

private fun peerDisplayPrefix(sessionId: String, name: String?): String = "Message from session ${sanitizePeerName(name)} ($sessionId): "

// legacyPeerFromText: anchored to the FIRST prefix, non-greedy name, an id that looks like a Tether session id, and the
// round trip must rebuild the same prefix (display only; never used to classify a row anywhere else).
private val LEGACY_PEER_PREFIX = Regex("^Message from session (.+?) \\(([A-Za-z0-9_-]{8,64})\\): ")

/** The block's sender: its structured `from`, else (a legacy row) the sender its server-built text prefix names; null for the operator. */
internal fun peerSender(block: TurnBlock): PeerSender? {
    if (block.kind != "user_message") return null
    val text = block.text
    val structured = block.from?.takeIf { it.sessionId.isNotEmpty() }
    val (id, rawName) = when {
        structured != null -> structured.sessionId to structured.name
        text != null -> {
            val m = LEGACY_PEER_PREFIX.find(text) ?: return null
            val name = m.groupValues[1]
            if (sanitizePeerName(name) != name || !text.startsWith(peerDisplayPrefix(m.groupValues[2], name))) return null
            m.groupValues[2] to name
        }
        else -> return null
    }
    val prefix = peerDisplayPrefix(id, rawName)
    val shown = if (text != null && text.startsWith(prefix)) text.substring(prefix.length) else text
    return PeerSender(id, rawName.trim().ifEmpty { null }, shown)
}

/**
 * The peer well (tokens.css f9ac19b4 :80-82 light, :131-133 dark: --peer, --peer-bg, --peer-border). The app's generated
 * token set predates these three (it is vendored at tether v174), so they live here, named after the web's tokens.
 */
@Immutable
internal class PeerLook(val ink: Color, val background: Color, val border: Color)

internal fun peerLook(t: TetherTokens): PeerLook =
    if (t.skin.isDark) PeerLook(ink = Color(0xFFC4B5FD), background = Color(0xFF1A1730), border = Color(0xFF4C3D87))
    else PeerLook(ink = Color(0xFF6D28D9), background = Color(0xFFF5F3FF), border = Color(0xFFC4B5FD))
