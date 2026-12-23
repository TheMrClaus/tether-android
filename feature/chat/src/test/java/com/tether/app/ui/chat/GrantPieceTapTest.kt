package com.tether.app.ui.chat

import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import com.tether.app.client.ConsentResult
import com.tether.app.ui.theme.TetherSkin
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ta-hkix: the web's `<label>` wraps the whole path (chat-view.tsx:1285-1293), so a tap on any line of a long one toggles its
 * row; the tap keeps the row's enabled rule and its refusal of a touch that came through another window.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-420dpi")
class GrantPieceTapTest {
    @get:Rule val rule = createComposeRule()

    private val store = CardStateStore()
    private var hostView: android.view.View? = null
    private val deep = "/srv/" + "shared/fixtures/archive/2026/".repeat(70) + "tether"

    /** A short read and a short write, then one long path (drawn in two or more pieces) that is a read or a write. */
    private fun request(subset: Boolean, longWrite: Boolean) = ChatFixtures.fold(
        *ApprovalFixtures.prompt("t1", "Run the migration.", null).toTypedArray(),
        ApprovalFixtures.approval("t1", "req-g", "perm-1", "permissions") {
            putJsonArray("choices") {
                addJsonObject { put("choiceId", "all"); put("label", "Allow all"); put("permissionGrant", "exact") }
                if (subset) addJsonObject { put("choiceId", "some"); put("label", "Allow selected"); put("permissionGrant", "subset") }
            }
            putJsonObject("metadata") {
                put("provider", "codex"); put("kind", "permissions")
                putJsonObject("requestedPermissions") {
                    putJsonObject("fileSystem") {
                        putJsonArray("read") { add("/srv/fixtures"); if (!longWrite) add(deep) }
                        putJsonArray("write") { add("/w/report"); if (longWrite) add(deep) }
                    }
                }
            }
        },
    )

    private lateinit var cfp: String

    private fun show(subset: Boolean = true, longWrite: Boolean = false, lock: ConsentLock? = null) {
        val f = request(subset, longWrite)
        cfp = pendingApprovals(f.tree).single().contentFp
        rule.setContent {
            ChatHost(TetherSkin.Studio, wellHeight = 800.dp) {
                CompositionLocalProvider(LocalCardStates provides store) {
                    ChatTranscript(
                        projection = f.projection, tree = f.tree, showThinking = false, onFetchTurns = { _, _ -> },
                        zone = ChatFixtures.zone, listState = LazyListState(),
                        consent = ConsentActions(
                            sessionId = "s1", origin = TEST_ORIGIN, lock = lock, decided = emptySet(), questionUnavailable = null,
                            onApproval = { _, _, _, _, _ -> ConsentResult.Sent }, onAnswer = { _, _, _, _ -> ConsentResult.Sent }, onOpenRun = {},
                        ),
                    )
                }
            }
            hostView = LocalView.current
        }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(SETTLE_MS)
        rule.waitForIdle()
    }

    /** Tap the last piece of the long path (the transcript opens at its end, where that piece is drawn). */
    private fun tapPiece(flags: Int = 0) {
        rule.onNodeWithTag("chat-transcript").performScrollToNode(hasTestTag("grant-confirm"))
        rule.waitForIdle()
        val b = rule.onAllNodesWithTag("grant-path-piece").fetchSemanticsNodes().last().boundsInRoot
        rule.runOnUiThread {
            val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER })
            // Near the left edge: the empty strip under the box is the label's too.
            val coords = arrayOf(MotionEvent.PointerCoords().apply { x = b.left + 6f; y = b.center.y; pressure = 1f; size = 1f })
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val e = MotionEvent.obtain(0L, 10L, action, 1, props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, flags)
                checkNotNull(hostView).dispatchTouchEvent(e)
                e.recycle()
            }
        }
        rule.waitForIdle()
    }

    private fun off() = store.grant(cfp).let { it.offRead to it.offWrite }

    @Test fun aTapOnALaterPieceTogglesItsOwnPathAndBack() {
        show()
        tapPiece()
        assertEquals("the long read alone is off", setOf(1) to emptySet<Int>(), off())
        tapPiece()
        assertEquals("and on again", emptySet<Int>() to emptySet<Int>(), off())
    }

    @Test fun aTapOnAWritesPieceTogglesTheWrite() {
        show(longWrite = true)
        tapPiece()
        assertEquals("the long write alone is off", emptySet<Int>() to setOf(1), off())
    }

    /** ta-nm8u/ta-hkix: the tap is for a finger only; the row is the one checkbox, a piece is no control of its own. */
    @Test fun aLaterPieceCarriesNoRoleAndNoClickAction() {
        show()
        rule.onNodeWithTag("chat-transcript").performScrollToNode(hasTestTag("grant-confirm"))
        rule.waitForIdle()
        val pieces = rule.onAllNodesWithTag("grant-path-piece", useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue("a later piece is drawn", pieces.isNotEmpty())
        for (piece in pieces) {
            assertNull("role", piece.config.getOrNull(SemanticsProperties.Role))
            assertNull("click action", piece.config.getOrNull(SemanticsActions.OnClick))
            assertNull("toggle state", piece.config.getOrNull(SemanticsProperties.ToggleableState))
        }
    }

    @Test fun aCoveredTouchOnAPieceIsRefusedAndExplained() {
        show()
        tapPiece(flags = MotionEvent.FLAG_WINDOW_IS_OBSCURED)
        tapPiece(flags = FLAG_PARTIALLY_OBSCURED)
        assertEquals(emptySet<Int>() to emptySet<Int>(), off())
        rule.onNodeWithTag("chat-transcript").performScrollToNode(hasTestTag("consent-overlay"))
        rule.onNodeWithTag("consent-overlay").assertIsDisplayed()
        tapPiece()
        assertEquals("the same touch, uncovered, is a tap", setOf(1) to emptySet<Int>(), off())
    }

    @Test fun aFrozenCardIgnoresIt() {
        show(lock = ConsentLock.Offline)
        tapPiece()
        assertEquals(emptySet<Int>() to emptySet<Int>(), off())
    }

    @Test fun anExactOnlyRequestIgnoresIt() {
        show(subset = false)
        tapPiece()
        assertEquals(emptySet<Int>() to emptySet<Int>(), off())
        assertTrue(rule.onAllNodesWithTag("grant-path-piece").fetchSemanticsNodes().isNotEmpty())
    }
}
