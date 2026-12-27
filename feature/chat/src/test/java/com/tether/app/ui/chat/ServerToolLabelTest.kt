package com.tether.app.ui.chat

import com.tether.app.protocol.tree.JsCodec
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.i18n.I18n
import org.junit.Assert.assertEquals
import org.junit.Test

/** W127-A12: the server's own labels standing as a tool name are drawn in the language; real tool names are not. */
class ServerToolLabelTest {
    private fun row(name: String): StepRowView =
        stepRowView(JsCodec.parse("""{"blockId":"b","kind":"tool","name":"$name","input":{},"done":true}""") as JsObj)

    private fun drawn(name: String) = row(name).let { it.head + it.tail }

    @Test fun inEnglishAsSent() {
        assertEquals("File change", drawn("File change"))
        assertEquals("Frobnicate", drawn("Frobnicate"))
    }

    @Test fun inPortuguese() {
        I18n.use("pt-BR") {
            assertEquals("Comando", drawn("Command"))
            assertEquals("Alteração de arquivo", drawn("File change"))
            assertEquals("Frobnicate", drawn("Frobnicate"))
            assertEquals("Cancel", drawn("Cancel"))
            // The row keeps the raw name for icons, grouping and logic.
            assertEquals("File change", row("File change").name)
        }
    }
}
