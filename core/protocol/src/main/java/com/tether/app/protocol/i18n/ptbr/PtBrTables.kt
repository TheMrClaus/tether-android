package com.tether.app.protocol.i18n.ptbr

import com.tether.app.protocol.i18n.PtTable

/** Every module's table, by module path. */
internal val PT_BR_TABLES: List<Pair<String, PtTable.() -> Unit>> = listOf(
    "app" to PtTable::ptBrApp,
    "core/protocol" to PtTable::ptBrProtocol,
    "core/reducer" to PtTable::ptBrReducer,
    "core/net" to PtTable::ptBrNet,
    "core/data" to PtTable::ptBrData,
    "core/designsystem" to PtTable::ptBrDesignsystem,
    "feature/auth" to PtTable::ptBrAuth,
    "feature/chat" to PtTable::ptBrChat,
    "feature/files" to PtTable::ptBrFiles,
    "feature/office" to PtTable::ptBrOffice,
    "feature/overview" to PtTable::ptBrOverview,
    "feature/scheduled" to PtTable::ptBrScheduled,
    "feature/settings" to PtTable::ptBrSettings,
    "feature/setup" to PtTable::ptBrSetup,
    "feature/shell" to PtTable::ptBrShell,
    "feature/sidebar" to PtTable::ptBrSidebar,
)
