package com.tether.app.ui.settings

import com.tether.app.client.ClaudeAccount
import com.tether.app.protocol.i18n.I18n
import org.junit.Assert.assertEquals
import org.junit.Test

/** W127-A12: the two names Tether gives the host login are drawn in the language; a nickname passes through. */
class AccountNameLanguageTest {
    private fun title(label: String) = ClaudeAccountsPresentation.card(
        ClaudeAccount("claude-default", label, true, null, false, false, false, false, null),
        null,
    ).title

    @Test fun inEnglishAsSent() {
        assertEquals("Claude Code (default)", title("Claude Code (default)"))
        assertEquals("Host default", title("Host default"))
    }

    @Test fun inPortuguese() {
        I18n.use("pt-BR") {
            assertEquals("Claude Code (padrão)", title("Claude Code (default)"))
            assertEquals("Padrão do host", title("Host default"))
            assertEquals("Work", title("Work"))
        }
    }
}
