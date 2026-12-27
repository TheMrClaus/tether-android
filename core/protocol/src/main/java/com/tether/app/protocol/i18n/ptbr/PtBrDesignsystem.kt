package com.tether.app.protocol.i18n.ptbr

import com.tether.app.protocol.i18n.PtTable

/** pt-BR entries for core/designsystem. Keep each function at 400 entries or fewer (JVM method size). */
internal fun PtTable.ptBrDesignsystem() {
    text("Back", "Voltar")
    text("OFF", "DESATIVADO")
    text("ON", "ATIVADO")
    text("Pause", "Pausar")
    text("Show less", "Mostrar menos")
    text("Show more", "Mostrar mais")
    plural("Show {count} more line", "Show {count} more lines", "Mostrar mais {count} linha", "Mostrar mais {count} linhas", ptZero = "Mostrar mais {count} linhas")
    plural("{count} token", "{count} tokens", "{count} token", "{count} tokens", ptZero = "{count} tokens")
}
