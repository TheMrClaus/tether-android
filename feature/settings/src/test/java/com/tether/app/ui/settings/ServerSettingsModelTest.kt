package com.tether.app.ui.settings

import com.tether.app.client.ServerSetting
import com.tether.app.protocol.ClaudeCliVersion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ta-t7l: the Metadata provider list, the Claude CLI picker's words and options, and the binding's send guard. */
class ServerSettingsModelTest {
    @Test fun theProviderListParsesAsTheWebParsesIt() {
        assertEquals(
            listOf(MetadataRows.ProviderEntry("anthropic", "claude-3-5-haiku-latest"), MetadataRows.ProviderEntry("ollama", "")),
            MetadataRows.parseProviders("""[{"provider":"anthropic","model":"claude-3-5-haiku-latest","thinkingOptionId":"x"},{"provider":"ollama","model":""}]"""),
        )
        // Any shape error: null (the free-text row).
        for (bad in listOf("", "{not json", "{}", "[]", "[1]", """[{"provider":""}]""", """[{"provider":"a"}]""", """[{"provider":"a","model":1}]""")) {
            assertNull(bad, MetadataRows.parseProviders(bad))
        }
    }

    @Test fun theProviderOptionsAddACustomRowOnlyForAnUnlistedValue() {
        val list = MetadataRows.parseProviders(ServerFixtures.PROVIDERS)!!
        val listed = MetadataRows.providerOptions(ServerFixtures.view(), list)
        assertEquals(listOf("", "anthropic:claude-3-5-haiku-latest", "openai:gpt-4o-mini", "ollama"), listed.map { it.value })
        assertEquals(listOf("Default order", "anthropic / claude-3-5-haiku-latest", "openai / gpt-4o-mini", "ollama / (default)"), listed.map { it.label })
        val custom = MetadataRows.providerOptions(ServerFixtures.view(ServerFixtures.settingsJson(overrides = mapOf("metadataGenerationProvider" to "groq:llama"))), list)
        assertEquals(ServerChoice("groq:llama", "Custom: groq:llama"), custom[1])
    }

    @Test fun theCliPickerNamesWhatAutoResolvesTo() {
        assertEquals("Auto resolves to 2.1.225 (newest installed)", ClaudeCliCopy.caption(ServerFixtures.ADVANCED))
        assertEquals("No host versions installed — using the bundled CLI", ClaudeCliCopy.caption(ServerFixtures.ADVANCED.copy(effectiveSource = "bundled", effectiveVersion = "bundled")))
        assertEquals("Applies to sessions started after the change", ClaudeCliCopy.caption(null))
        assertEquals("Applies to sessions started after the change", ClaudeCliCopy.caption(ServerFixtures.ADVANCED.copy(effectiveSource = "picker")))
        assertEquals(
            listOf("" to "Auto — newest installed (2.1.225)", "bundled" to "Bundled (SDK)", "2.1.225" to "2.1.225", "2.1.220" to "2.1.220"),
            ClaudeCliCopy.options(ServerFixtures.ADVANCED).map { it.value to it.label },
        )
        assertEquals(listOf("" to "Auto — newest installed", "bundled" to "Bundled (SDK)"), ClaudeCliCopy.options(null).map { it.value to it.label })
    }

    @Test fun aHostileVersionIsSpelledOutNotDrawn() {
        val adv = ServerFixtures.ADVANCED.copy(discovered = listOf(ClaudeCliVersion("2.1.0‮x")))
        val label = ClaudeCliCopy.options(adv).last().label
        assertFalse(label.contains("‮"))
        assertEquals("2.1.0\\u{202E}x", label)
        // The value sent back is the server's own string, untouched.
        assertEquals("2.1.0‮x", ClaudeCliCopy.options(adv).last().value)
    }

    /**
     * ta-coik.17 (ta-coik.5 verifier F4): the Default sandbox tier row's words are the web's, byte for
     * byte (tether 90fbb9f components/settings-dialog.tsx:2355, its label, description and tooltip).
     */
    @Test fun theDefaultSandboxTierRowSaysWhatTheWebSays() {
        val web = ServerRow(
            ServerSetting.DefaultSandboxPolicy,
            "Default sandbox tier",
            "Preselected sandbox for new sessions",
            "The sandbox tier a fresh session starts under when the create dialog omits it, and the tier a resumed Claude conversation opens " +
                "under ('Provider default' resumes it as workspace-write). 'Provider default' keeps each engine's own default for new sessions. " +
                "In containers, 'Full access' is recommended — nested sandboxing fail-closes. Requires restart.",
        )
        assertEquals(web, AdvancedRows.defaultSandboxPolicy)
    }

    /** settings-dialog.tsx 29537e0 :2351 (tether #244 part D): the web's words, verbatim, between the model fallback and Archive on merge. */
    @Test fun autoArchiveIdleDaysHasTheWebsWordsAndSitsWhereTheWebPutsIt() {
        val web = ServerRow(
            ServerSetting.AutoArchiveIdleDays,
            "Auto-archive idle sessions (days)",
            "Archive sessions idle longer than this (0 = off)",
            "Unattended version of Archive idle sessions. Skips pinned sessions and any with a turn in progress, a pending approval or question, " +
                "or background work. Each archived session gets a journal notice and stays restorable. Archived sessions beyond the newest 100 are " +
                "still pruned by retention.",
            "0",
        )
        assertEquals(web, AdvancedRows.autoArchiveIdleDays)
        assertEquals("autoArchiveIdleDays", ServerSetting.AutoArchiveIdleDays.key)
        assertEquals(com.tether.app.client.SettingKind.Number, ServerSetting.AutoArchiveIdleDays.kind)
    }

    @Test fun aBindingWithoutAServerSendsNothing() {
        val writer = RecordingWriter()
        assertFalse(ServerFixtures.binding(origin = null, writer = writer).send(ServerFixtures.json("""{"host":"x"}""")))
        assertFalse(ServerFixtures.binding(writer = writer).send(null))
        assertTrue(ServerFixtures.binding(writer = writer).send(ServerFixtures.json("""{"host":"x"}""")))
        assertEquals(listOf(ServerFixtures.json("""{"host":"x"}""") to ServerFixtures.ORIGIN), writer.patches)
    }

    @Test fun everyAdvancedAndMetadataKeyHasItsWebLabel() {
        val rows = listOf(
            AdvancedRows.host, AdvancedRows.port, AdvancedRows.password, AdvancedRows.proxyToken, AdvancedRows.stateDir, AdvancedRows.workspaceRoot,
            AdvancedRows.claudePersistent, AdvancedRows.claudeTaskTelemetry, AdvancedRows.warmMaxSessions, AdvancedRows.maxConcurrentTurns,
            AdvancedRows.warmIdleEvictionMs, AdvancedRows.warmSweepMs, AdvancedRows.shutdownDrainMs,
            AdvancedRows.claudeModelFallback, AdvancedRows.autoArchiveIdleDays, AdvancedRows.archiveOnMerge, AdvancedRows.defaultPermissionMode,
            AdvancedRows.defaultSandboxPolicy, AdvancedRows.defaultUseWorktree, AdvancedRows.preferSpawnAgent, AdvancedRows.agentHandoverChoice, AdvancedRows.queueSteerMode, AdvancedRows.restartResumeMessage, AdvancedRows.silentToolLimitMinutes, AdvancedRows.promptSuggestions, AdvancedRows.browserAgentTools, AdvancedRows.claudeTokenRotation, MetadataRows.enabled, MetadataRows.mode,
        ).map { it.setting } + listOf(AdvancedRows.allowedRoots.setting, AdvancedRows.spawnExtraWritableRoots.setting, ServerSetting.MetadataGenerationProvider, ServerSetting.MetadataGenerationProviders)
        // ta-dh1: the Engines tab's keys: each card's home, command and launch command, the switches'
        // list, and Host config's toggle.
        val engines = com.tether.app.client.EngineCard.entries.flatMap { listOfNotNull(it.home, it.command, it.launch) } +
            listOf(ServerSetting.HeadlessModes, ServerSetting.ClaudeWrapperLogPath, HostConfigRows.shareHostConfig.setting)
        // D3-11: WarmBgHardCapMs likewise (the web has no such row, settings-dialog.tsx:3064-3079).
        // A7: MessageInterruptMode stays in the enum (an old server reply still decodes) but has no row.
        // D3-03: the retired Reasonix engine keeps its two server keys (an old server still sends them) but has no card.
        assertEquals(ServerSetting.entries.toSet(), (rows + engines + ServerSetting.MessageInterruptMode + ServerSetting.WarmBgHardCapMs + ServerSetting.ReasonixHome + ServerSetting.ReasonixCommand + listOf(ServerSetting.ClientIpSource, ServerSetting.ClientIpHeader)).toSet())
    }

    /** Q4 (claude-token-rotation-pure.ts:289-290, settings-dialog.tsx:2866): the web's ASCII apostrophes, and the web's one `managed by environment` sentence (D3-16). */
    @Test fun theRotationAndWrapperLogCopyUsesAsciiApostrophesAndTheManagedSentence() {
        val rotation = AdvancedRows.claudeTokenRotation
        assertEquals("Refreshes each account's login shortly before it expires, using the Claude CLI.", rotation.description)
        assertTrue(rotation.tip.contains("Claude CLI's own token refresh"))
        assertFalse(rotation.tip.contains("\u2019"))
        assertEquals("Absolute path to the launch command's log file. If Claude dies before any output, the error shows its last 10 lines. Empty turns it off.", EngineRows.WRAPPER_LOG_CAPTION)
        assertEquals("Managed by environment.", ServerRowCopy.SET_BY_ENV)
    }
}
