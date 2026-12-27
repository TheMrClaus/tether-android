package com.tether.app.protocol.helpers

import com.tether.app.protocol.tree.JsCodec
import com.tether.app.protocol.tree.obj
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneOffset

/** English pins of the counted words of the interrupt notice, background rows and sidebar. */
class RowWordsPluralTest {
    private val counts = listOf(0, 1, 2, 1500)

    private fun pin(expected: List<String>, make: (Int) -> String) = assertEquals(expected, counts.map(make))

    private fun tree(json: String) = JsCodec.parse(json).obj!!

    @Test
    fun interruptNotice() {
        pin(
            listOf(
                "Interrupted",
                "Interrupted · 1 tool stopped · 1 background task killed",
                "Interrupted · 2 tools stopped · 2 background tasks killed",
                "Interrupted · 1500 tools stopped · 1500 background tasks killed",
            ),
        ) { InterruptNotice.interruptedNoticeCopy(tree("""{"stoppedTools":$it,"stoppedBackground":$it}"""), ZoneOffset.UTC) }
        assertEquals("Interrupted at 00:00:00 by Stop", InterruptNotice.interruptedNoticeCopy(tree("""{"at":0,"by":"operator-stop"}"""), ZoneOffset.UTC))
        assertEquals("Interrupted at 00:00:00", InterruptNotice.interruptedNoticeCopy(tree("""{"at":0}"""), ZoneOffset.UTC))
        assertEquals("Interrupted by your message", InterruptNotice.interruptedNoticeCopy(tree("""{"by":"message-send"}"""), ZoneOffset.UTC))
    }

    @Test
    fun codexTerminalsRow() {
        fun row(n: Int) = BackgroundWork.rows(tree("""{"backgroundTerminals":$n}"""), "codex", engineGeneration = "codex-app-server-v2").singleOrNull()
        pin(listOf("", "1 background terminal", "2 background terminals", "1500 background terminals")) { row(it)?.label.orEmpty() }
        pin(listOf("", "Stop the background terminal", "Stop all 2 background terminals", "Stop all 1500 background terminals")) {
            row(it)?.stopName.orEmpty()
        }
    }

    @Test
    fun sidebar() {
        pin(listOf("0 earlier sessions", "1 earlier session", "2 earlier sessions", "1500 earlier sessions")) { SidebarOrder.chainToggleLabel(it) }
        for ((kind, word) in listOf(
            SidebarOrder.ChainSuffixKind.Waiting to "needs you",
            SidebarOrder.ChainSuffixKind.Active to "active",
            SidebarOrder.ChainSuffixKind.New to "new",
        )) {
            pin(listOf("0 $word", "1 $word", "2 $word", "1500 $word")) { SidebarOrder.chainSuffixText(SidebarOrder.ChainSuffix(kind, it)) }
        }
        assertEquals("", SidebarOrder.chainSuffixText(null))
        pin(listOf("0 new turns", "1 new turn", "2 new turns", "99+ new turns")) { SidebarRowModel.newTurnsText(it) }
    }
}
