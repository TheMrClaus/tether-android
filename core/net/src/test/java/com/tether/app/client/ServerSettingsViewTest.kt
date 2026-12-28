package com.tether.app.client

import com.tether.app.protocol.ClientMessage
import com.tether.app.protocol.ServerMessage
import com.tether.app.protocol.TetherJson
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * ta-t7l: the typed `server-settings` view (tolerant, the web's coercions), the exact
 * `set-server-settings` / `set-advanced-settings` patches (only the changed key), and the client's
 * advanced-settings route and origin-bound writes over a real socket.
 */
class ServerSettingsViewTest {
    private val sentinel = "SENTINEL-pw-41f0"
    private val tokenSentinel = "SENTINEL-proxy-c7d2"

    private fun frame(json: String) = ServerMessage.parse(json) as ServerMessage.ServerSettings

    private fun view(settings: String, envForced: String = "{}", restart: Boolean = false) =
        ServerSettingsView.of(frame("""{"type":"server-settings","settings":$settings,"envForced":$envForced,"restartRequired":$restart,"discovered":[],"detected":{}}"""))

    private fun json(text: String): JsonObject = TetherJson.parseToJsonElement(text).jsonObject

    // ---- the view ------------------------------------------------------------------------------

    @Test fun theRecordedFrameReadsAsTheWebReadsIt() {
        val wire = File(System.getProperty("parity.corpus") ?: "../../parity-corpus", "wire/settings.jsonl")
        val raw = wire.readLines().filter { it.isNotBlank() }.map { TetherJson.parseToJsonElement(it).jsonObject }
            .filter { it["dir"]?.jsonPrimitive?.content == "s2c" }.map { it["frame"]!!.jsonObject }
            .first { it["type"]!!.jsonPrimitive.content == "server-settings" }
        val v = ServerSettingsView.of(ServerMessage.parse(raw) as ServerMessage.ServerSettings)
        assertEquals("127.0.0.1", v.text(ServerSetting.Host))
        assertEquals(0.0, v.number(ServerSetting.Port))
        // v144: no value of a credential is ever exposed; only whether the server holds one.
        assertEquals("", v.text(ServerSetting.Password))
        assertEquals(8.0, v.number(ServerSetting.WarmMaxSessions))
        assertEquals("end", v.choice(ServerSetting.MessageInterruptMode))
        assertEquals("", v.choice(ServerSetting.DefaultSandboxPolicy))
        assertEquals(emptyList<String>(), v.paths(ServerSetting.AllowedRoots))
        assertTrue(v.toggle(ServerSetting.MetadataGenerationEnabled))
        assertEquals("automatic", v.choice(ServerSetting.MetadataGenerationMode))
        // The recorded env locks (true ones only), with stateDir always forced by the server.
        assertTrue(v.forced(ServerSetting.Host) && v.forced(ServerSetting.Password) && v.forced(ServerSetting.StateDir))
        assertFalse(v.forced(ServerSetting.ProxyToken))
        assertFalse(v.restartRequired)
    }

    @Test fun missingAndOddKeysReadAsTheWebsFallbacks() {
        val v = view("""{"host":7,"port":"4173","claudePersistent":"yes","archiveOnMerge":0,"allowedRoots":"/srv","spawnExtraWritableRoots":["/a",3,"/b"],"defaultSandboxPolicy":null,"future":{"x":1}}""")
        assertEquals("7", v.text(ServerSetting.Host)) // String(7)
        assertNull(v.number(ServerSetting.Port)) // typeof "4173" !== "number"
        assertTrue(v.toggle(ServerSetting.ClaudePersistent)) // Boolean("yes")
        assertFalse(v.toggle(ServerSetting.ArchiveOnMerge)) // Boolean(0)
        assertEquals(emptyList<String>(), v.paths(ServerSetting.AllowedRoots))
        assertEquals(listOf("/a", "/b"), v.paths(ServerSetting.SpawnExtraWritableRoots))
        assertEquals("", v.choice(ServerSetting.DefaultSandboxPolicy))
        // Absent everything: no throw, the empty value.
        val empty = view("{}")
        for (s in ServerSetting.entries) {
            empty.text(s); empty.number(s); empty.toggle(s); empty.choice(s); empty.paths(s); empty.secretSet(s)
            assertFalse(empty.forced(s))
        }
        assertFalse(empty.secretSet(ServerSetting.Password))
    }

    // W117 AND-0: SH-P1 (server protocol 185) removed `sessionHost` and `sessionHostKeepBusy` from the
    // settings frame. The app (TARGET_PROTOCOL_VERSION 143) never names them; a frame without them must
    // decode and read as the web reads it, and an older server that still sends them must not break it.
    @Test fun settingsWithoutTheRemovedSessionHostFieldsDecode() {
        val without = """{"host":"127.0.0.1","claudePersistent":true,"warmMaxSessions":8,"messageInterruptMode":"end"}"""
        val with = """{"host":"127.0.0.1","claudePersistent":true,"warmMaxSessions":8,"messageInterruptMode":"end","sessionHost":true,"sessionHostKeepBusy":true}"""
        for (settings in listOf(without, with)) {
            val v = view(settings)
            assertEquals("127.0.0.1", v.text(ServerSetting.Host))
            assertTrue(v.toggle(ServerSetting.ClaudePersistent))
            assertEquals(8.0, v.number(ServerSetting.WarmMaxSessions))
            assertEquals("end", v.choice(ServerSetting.MessageInterruptMode))
            for (s in ServerSetting.entries) { v.toggle(s); v.text(s); v.has(s) }
        }
        val frame = frame("""{"type":"server-settings","settings":$without,"envForced":{},"restartRequired":false,"discovered":[],"detected":{}}""")
        assertFalse(frame.settings.containsKey("sessionHost"))
        assertFalse(frame.settings.containsKey("sessionHostKeepBusy"))
        assertTrue(ServerSetting.entries.none { it.key == "sessionHost" || it.key == "sessionHostKeepBusy" })
    }

    @Test fun onlyATrueEnvFlagLocks() {
        val v = view("{}", envForced = """{"host":true,"port":false,"password":"true"}""")
        assertEquals(setOf("host"), v.envForced)
    }

    @Test fun noSecretIsEverPrinted() {
        val v = view("""{"password":"$sentinel","proxyToken":"$tokenSentinel","host":"h"}""")
        assertFalse(v.toString(), v.toString().contains(sentinel) || v.toString().contains(tokenSentinel))
    }

    @Test fun secretsSetSaysWhetherTheServerHoldsEachCredential() {
        val v = ServerSettingsView.of(frame("""{"type":"server-settings","settings":{"password":"","proxyToken":""},"envForced":{},"restartRequired":false,"discovered":[],"detected":{},"secretsSet":{"password":true,"proxyToken":false}}"""))
        assertTrue(v.secretSet(ServerSetting.Password))
        assertFalse(v.secretSet(ServerSetting.ProxyToken))
        // A server before v139 sends none: not set.
        assertFalse(view("{}").secretSet(ServerSetting.Password))
    }

    // ---- the patches: exactly the changed key, valued as the web's row sends it ------------------

    @Test fun aTextRowSendsItsKeyOnlyWhenTheFieldChanged() {
        val v = view("""{"host":"0.0.0.0","workspaceRoot":"/srv"}""")
        assertNull(ServerSettingsPatch.text(v, ServerSetting.Host, "0.0.0.0", "0.0.0.0"))
        assertEquals(json("""{"host":"127.0.0.1"}"""), ServerSettingsPatch.text(v, ServerSetting.Host, "127.0.0.1", "0.0.0.0"))
        // `current || null`: an emptied field sends null.
        assertEquals(json("""{"workspaceRoot":null}"""), ServerSettingsPatch.text(v, ServerSetting.WorkspaceRoot, "", "/srv"))
        assertEquals(
            """{"type":"set-server-settings","settings":{"host":"127.0.0.1"}}""",
            ClientMessage.SetServerSettings(ServerSettingsPatch.text(v, ServerSetting.Host, "127.0.0.1", "0.0.0.0")!!).encode(),
        )
    }

    @Test fun aNumberRowSendsTheParsedNumberOrNull() {
        val v = view("""{"port":4173,"warmMaxSessions":8,"maxConcurrentTurns":null}""")
        assertNull(ServerSettingsPatch.number(v, ServerSetting.Port, " 4173 "))
        assertEquals(json("""{"port":4174}"""), ServerSettingsPatch.number(v, ServerSetting.Port, "4174"))
        assertEquals(json("""{"warmMaxSessions":null}"""), ServerSettingsPatch.number(v, ServerSetting.WarmMaxSessions, ""))
        assertNull(ServerSettingsPatch.number(v, ServerSetting.MaxConcurrentTurns, ""))
        assertEquals(json("""{"maxConcurrentTurns":0}"""), ServerSettingsPatch.number(v, ServerSetting.MaxConcurrentTurns, "0"))
    }

    /**
     * ta-coik.4: the browser's number input and `Number(text)` (settings-dialog.tsx:181-187), not the
     * retired "digits only" rule. Positive: exponent, sign, fraction and big numbers are sent as
     * `JSON.stringify` writes them. Negative: text the number input does not keep is its "" (null),
     * and an equal number (`===`, so -0 is 0) sends nothing.
     */
    @Test fun aNumberRowParsesAsTheBrowsersNumberInput() {
        val v = view("""{"port":4173,"warmMaxSessions":8,"maxConcurrentTurns":null,"warmSweepMs":1.5}""")
        assertEquals(json("""{"port":60000}"""), ServerSettingsPatch.number(v, ServerSetting.Port, "6e4"))
        assertEquals(json("""{"port":60000}"""), ServerSettingsPatch.number(v, ServerSetting.Port, "6E+4"))
        assertEquals(json("""{"port":-5}"""), ServerSettingsPatch.number(v, ServerSetting.Port, "-5"))
        assertEquals(json("""{"port":41.5}"""), ServerSettingsPatch.number(v, ServerSetting.Port, "41.5"))
        assertEquals(json("""{"port":0.5}"""), ServerSettingsPatch.number(v, ServerSetting.Port, ".5"))
        assertEquals(json("""{"port":100000000000000000000}"""), ServerSettingsPatch.number(v, ServerSetting.Port, "99999999999999999999"))
        assertEquals(json("""{"port":1e+21}"""), ServerSettingsPatch.number(v, ServerSetting.Port, "1e21"))
        assertEquals("JSON.stringify(Infinity) is null", json("""{"port":null}"""), ServerSettingsPatch.number(v, ServerSetting.Port, "1e400"))
        assertEquals(json("""{"port":0}"""), ServerSettingsPatch.number(v, ServerSetting.Port, "-0"))
        // Not a valid floating-point number: the input's value is "", so the setting is cleared.
        for (bad in listOf("1e", "+5", "5.", "0x10", "1,5", "Infinity", "abc", "--1")) {
            assertEquals(bad, json("""{"port":null}"""), ServerSettingsPatch.number(v, ServerSetting.Port, bad))
            assertNull(bad, ServerSettingsPatch.number(v, ServerSetting.MaxConcurrentTurns, bad))
        }
        // `===`: the same number in another spelling sends nothing.
        assertNull(ServerSettingsPatch.number(v, ServerSetting.Port, "4.173e3"))
        assertNull(ServerSettingsPatch.number(v, ServerSetting.Port, "04173"))
        assertNull(ServerSettingsPatch.number(v, ServerSetting.WarmSweepMs, "1.50"))
        assertNull(ServerSettingsPatch.number(view("""{"port":0}"""), ServerSetting.Port, "-0"))
        // The field shows the server's number as String(n).
        assertEquals("1.5", v.numberText(ServerSetting.WarmSweepMs))
        assertEquals("4173", v.numberText(ServerSetting.Port))
        assertEquals("1e+21", view("""{"port":1e21}""").numberText(ServerSetting.Port))
        assertEquals("", v.numberText(ServerSetting.MaxConcurrentTurns))
    }

    @Test fun idleCloseIsShownInWholeMinutesAndWrittenInMilliseconds() {
        val s = ServerSetting.WarmIdleEvictionMs
        val never = view("""{"warmIdleEvictionMs":null}""")
        assertEquals("", never.wholeUnitsText(s, 60_000))
        assertEquals(json("""{"warmIdleEvictionMs":900000}"""), ServerSettingsPatch.wholeUnits(never, s, "15", 60_000))
        assertNull(ServerSettingsPatch.wholeUnits(never, s, "", 60_000))
        val on = view("""{"warmIdleEvictionMs":900000}""")
        assertEquals("15", on.wholeUnitsText(s, 60_000))
        assertNull(ServerSettingsPatch.wholeUnits(on, s, "15", 60_000))
        assertEquals(json("""{"warmIdleEvictionMs":null}"""), ServerSettingsPatch.wholeUnits(on, s, "", 60_000))
        for (bad in listOf("0", "-1", "1.5", "1e", "1e300")) {
            assertEquals(bad, false, ServerSettingsPatch.isWholeUnits(bad, 60_000))
            assertNull(bad, ServerSettingsPatch.wholeUnits(on, s, bad, 60_000))
        }
        // A stored fraction of a minute is shown rounded, never as 0.
        assertEquals("1", view("""{"warmIdleEvictionMs":1000}""").wholeUnitsText(s, 60_000))
    }

    @Test fun autoArchiveIdleDaysIsANumberSettingThatDefaultsToOffAndRoundTrips() {
        val off = view("""{"autoArchiveIdleDays":0}""")
        assertEquals("0", off.numberText(ServerSetting.AutoArchiveIdleDays))
        assertEquals(0, off.autoArchiveIdleDays)
        assertEquals(json("""{"autoArchiveIdleDays":14}"""), ServerSettingsPatch.number(off, ServerSetting.AutoArchiveIdleDays, "14"))
        assertNull("unchanged writes nothing", ServerSettingsPatch.number(off, ServerSetting.AutoArchiveIdleDays, "0"))
        val on = view("""{"autoArchiveIdleDays":30}""")
        assertEquals(30, on.autoArchiveIdleDays)
        assertEquals(json("""{"autoArchiveIdleDays":0}"""), ServerSettingsPatch.number(on, ServerSetting.AutoArchiveIdleDays, "0"))
        assertEquals(json("""{"autoArchiveIdleDays":null}"""), ServerSettingsPatch.number(on, ServerSetting.AutoArchiveIdleDays, ""))
        // A server that does not know the key yet (pre-v142): the row reads empty, never an error.
        assertEquals("", view("""{"host":"x"}""").numberText(ServerSetting.AutoArchiveIdleDays))
    }

    @Test fun aToggleSendsTheFlippedValue() {
        val v = view("""{"claudePersistent":true}""")
        assertEquals(json("""{"claudePersistent":false}"""), ServerSettingsPatch.toggle(v, ServerSetting.ClaudePersistent))
        assertEquals(json("""{"archiveOnMerge":true}"""), ServerSettingsPatch.toggle(v, ServerSetting.ArchiveOnMerge))
    }

    @Test fun theHandoverChoiceRowReadsTheServersStateAndSendsItsKey() {
        assertEquals("agentHandoverChoice", ServerSetting.AgentHandoverChoice.key)
        assertEquals(SettingKind.Toggle, ServerSetting.AgentHandoverChoice.kind)
        val on = view("""{"agentHandoverChoice":true}""")
        assertTrue(on.toggle(ServerSetting.AgentHandoverChoice))
        assertEquals(json("""{"agentHandoverChoice":false}"""), ServerSettingsPatch.toggle(on, ServerSetting.AgentHandoverChoice))
        val off = view("""{"agentHandoverChoice":false}""")
        assertFalse(off.toggle(ServerSetting.AgentHandoverChoice))
        assertEquals(json("""{"agentHandoverChoice":true}"""), ServerSettingsPatch.toggle(off, ServerSetting.AgentHandoverChoice))
    }

    /** v199: the silent tool call limit round-trips as an integer, or null for the server default; no key = no row. */
    @Test fun silentToolLimitPatches() {
        assertFalse(view("""{}""").has(ServerSetting.SilentToolLimitMinutes))
        val off = view("""{"silentToolLimitMinutes":0}""")
        assertEquals("0", off.numberText(ServerSetting.SilentToolLimitMinutes))
        assertEquals(json("""{"silentToolLimitMinutes":90}"""), ServerSettingsPatch.number(off, ServerSetting.SilentToolLimitMinutes, "90"))
        assertNull(ServerSettingsPatch.number(off, ServerSetting.SilentToolLimitMinutes, "0"))
        assertEquals(json("""{"silentToolLimitMinutes":null}"""), ServerSettingsPatch.number(off, ServerSetting.SilentToolLimitMinutes, ""))
        assertEquals("90", view("""{"silentToolLimitMinutes":90}""").numberText(ServerSetting.SilentToolLimitMinutes))
    }

    @Test fun theRestartResumeRowParsesDefaultsAndWritesItsKey() {
        assertEquals("restartResumeMessage", ServerSetting.RestartResumeMessage.key)
        assertEquals(SettingKind.Toggle, ServerSetting.RestartResumeMessage.kind)
        val absent = view("""{"claudePersistent":true}""")
        assertFalse(absent.has(ServerSetting.RestartResumeMessage))
        assertFalse(restartResumeSupported(167, absent))
        val on = view("""{"restartResumeMessage":true}""")
        assertTrue(on.has(ServerSetting.RestartResumeMessage))
        assertTrue(on.toggle(ServerSetting.RestartResumeMessage))
        assertEquals(json("""{"restartResumeMessage":false}"""), ServerSettingsPatch.toggle(on, ServerSetting.RestartResumeMessage))
        val off = view("""{"restartResumeMessage":false}""")
        assertFalse(off.toggle(ServerSetting.RestartResumeMessage))
        assertEquals(json("""{"restartResumeMessage":true}"""), ServerSettingsPatch.toggle(off, ServerSetting.RestartResumeMessage))
        assertEquals(167, RESTART_RESUME_MIN_PROTOCOL)
        assertFalse(restartResumeSupported(166, on))
        assertTrue(restartResumeSupported(167, on))
    }

    @Test fun theBrowserAgentToolsRowParsesAndWritesItsKeyAndIsGated() {
        assertEquals("browserAgentTools", ServerSetting.BrowserAgentTools.key)
        assertEquals(SettingKind.Toggle, ServerSetting.BrowserAgentTools.kind)
        val absent = view("""{"claudePersistent":true}""")
        assertFalse(absent.has(ServerSetting.BrowserAgentTools))
        assertFalse(browserToolsSupported(168, absent))
        val on = view("""{"browserAgentTools":true}""")
        assertTrue(on.toggle(ServerSetting.BrowserAgentTools))
        assertEquals(json("""{"browserAgentTools":false}"""), ServerSettingsPatch.toggle(on, ServerSetting.BrowserAgentTools))
        val off = view("""{"browserAgentTools":false}""")
        assertFalse(off.toggle(ServerSetting.BrowserAgentTools))
        assertEquals(json("""{"browserAgentTools":true}"""), ServerSettingsPatch.toggle(off, ServerSetting.BrowserAgentTools))
        assertEquals(168, BROWSER_TOOLS_MIN_PROTOCOL)
        assertFalse(browserToolsSupported(167, on))
        assertTrue(browserToolsSupported(168, on))
    }

    @Test fun theClaudeTokenRotationRowIsShownOnlyWhenTheFrameCarriesItAndWritesItsKey() {
        // web settings-dialog.tsx:3075: `"claudeTokenRotation" in ss`; lib/protocol.ts v186 (ON by default, an older server never sends it).
        assertEquals("claudeTokenRotation", ServerSetting.ClaudeTokenRotation.key)
        assertEquals(SettingKind.Toggle, ServerSetting.ClaudeTokenRotation.kind)
        assertFalse(view("""{"claudePersistent":true}""").has(ServerSetting.ClaudeTokenRotation))
        val on = view("""{"claudeTokenRotation":true}""")
        assertTrue(on.has(ServerSetting.ClaudeTokenRotation))
        assertEquals(json("""{"claudeTokenRotation":false}"""), ServerSettingsPatch.toggle(on, ServerSetting.ClaudeTokenRotation))
        assertEquals(json("""{"claudeTokenRotation":true}"""), ServerSettingsPatch.toggle(view("""{"claudeTokenRotation":false}"""), ServerSetting.ClaudeTokenRotation))
    }

    @Test fun theWrapperLogPathWritesAsAHomeDoes() {
        // web settings-dialog.tsx:2872: `value || null`, written only when it differs; v153 limit 4096.
        val v = view("""{"claudeWrapperLogPath":"/var/log/w.log"}""")
        assertEquals(json("""{"claudeWrapperLogPath":"/tmp/x.log"}"""), ServerSettingsPatch.engineValue(v, ServerSetting.ClaudeWrapperLogPath, "  /tmp/x.log ", "/var/log/w.log"))
        assertEquals(json("""{"claudeWrapperLogPath":null}"""), ServerSettingsPatch.engineValue(v, ServerSetting.ClaudeWrapperLogPath, "", "/var/log/w.log"))
        assertNull(ServerSettingsPatch.engineValue(v, ServerSetting.ClaudeWrapperLogPath, "/var/log/w.log", "/var/log/w.log"))
    }

    @Test fun aSelectSendsTheNewOptionAndTheEmptyOptionAsNull() {
        val v = view("""{"defaultSandboxPolicy":"read-only","messageInterruptMode":"interrupt"}""")
        assertNull(ServerSettingsPatch.choice(v, ServerSetting.MessageInterruptMode, "interrupt"))
        assertEquals(json("""{"messageInterruptMode":"end"}"""), ServerSettingsPatch.choice(v, ServerSetting.MessageInterruptMode, "end"))
        assertEquals(json("""{"defaultSandboxPolicy":null}"""), ServerSettingsPatch.choice(v, ServerSetting.DefaultSandboxPolicy, ""))
    }

    @Test fun aRootsRowSendsTheWholeList() {
        val v = view("""{"allowedRoots":["/srv/a"]}""")
        assertEquals(json("""{"allowedRoots":["/srv/a","/srv/b"]}"""), ServerSettingsPatch.addPath(v, ServerSetting.AllowedRoots, "  /srv/b "))
        assertNull(ServerSettingsPatch.addPath(v, ServerSetting.AllowedRoots, "/srv/a"))
        assertNull(ServerSettingsPatch.addPath(v, ServerSetting.AllowedRoots, "   "))
        assertEquals(json("""{"allowedRoots":[]}"""), ServerSettingsPatch.removePath(v, ServerSetting.AllowedRoots, "/srv/a"))
        assertNull(ServerSettingsPatch.removePath(v, ServerSetting.AllowedRoots, "/nope"))
    }

    @Test fun anEnvForcedKeyIsNeverWritten() {
        val v = view(
            """{"host":"0.0.0.0","port":1,"claudePersistent":true,"messageInterruptMode":"end","allowedRoots":["/a"],"password":"p"}""",
            envForced = """{"host":true,"port":true,"claudePersistent":true,"messageInterruptMode":true,"allowedRoots":true,"password":true}""",
        )
        assertNull(ServerSettingsPatch.text(v, ServerSetting.Host, "x", "0.0.0.0"))
        assertNull(ServerSettingsPatch.text(v, ServerSetting.Password, "x", "p"))
        assertNull(ServerSettingsPatch.number(v, ServerSetting.Port, "2"))
        assertNull(ServerSettingsPatch.toggle(v, ServerSetting.ClaudePersistent))
        assertNull(ServerSettingsPatch.choice(v, ServerSetting.MessageInterruptMode, "interrupt"))
        assertNull(ServerSettingsPatch.addPath(v, ServerSetting.AllowedRoots, "/b"))
        assertNull(ServerSettingsPatch.removePath(v, ServerSetting.AllowedRoots, "/a"))
    }

    @Test fun theCliPickerSendsTheVersionOrNullAndNothingWhenForced() {
        val adv = ServerMessage.AdvancedSettings("2.1.0", emptyList(), false, null, "picker", "2.1.0")
        assertNull(ServerSettingsPatch.cliVersion(adv, "2.1.0"))
        assertEquals("""{"type":"set-advanced-settings","claudeCliVersion":null}""", ServerSettingsPatch.cliVersion(adv, "")!!.encode())
        assertEquals("""{"type":"set-advanced-settings","claudeCliVersion":"bundled"}""", ServerSettingsPatch.cliVersion(adv, "bundled")!!.encode())
        assertNull(ServerSettingsPatch.cliVersion(adv.copy(envForced = true, envPath = "/opt/claude"), "bundled"))
    }

    // ---- the client over a socket --------------------------------------------------------------

    private val h = ConnectionHarness()

    @After fun tearDown() = h.close()

    @Test fun theClientRoutesAdvancedSettingsAndSendsOriginBoundWrites() {
        h.newClient()
        h.enqueueConnect()
        h.client.start()
        val ws = h.nextSocket()
        h.handshake(ws)
        val origin = serverOrigin(h.server.url("/").toString())!!

        assertTrue(h.client.requestAdvancedSettings())
        h.expectFrame("advanced-settings")
        ws.send("""{"type":"advanced-settings","claudeCliVersion":null,"discovered":[{"version":"2.1.0"}],"envForced":false,"envPath":null,"effectiveSource":"bundled","effectiveVersion":"bundled"}""")
        h.await(h.client.advancedSettings) { it?.discovered?.singleOrNull()?.version == "2.1.0" }

        // A write drawn from ANOTHER server is not sent (nothing reaches the wire before the barrier).
        assertFalse(h.client.setServerSettings(json("""{"host":"x"}"""), "https://elsewhere.example"))
        assertFalse(h.client.setAdvancedSettings(ClientMessage.SetAdvancedSettings("bundled"), "https://elsewhere.example"))
        assertFalse("an empty patch is never sent", h.client.setServerSettings(JsonObject(emptyMap()), origin))
        assertEquals(emptyList<JsonObject>(), h.framesUntilBarrier())

        // Its own server's writes go out exactly as built.
        assertTrue(h.client.setServerSettings(json("""{"warmSweepMs":30000}"""), origin))
        assertEquals(json("""{"type":"set-server-settings","settings":{"warmSweepMs":30000}}"""), h.expectFrame("set-server-settings"))
        assertTrue(h.client.setAdvancedSettings(ClientMessage.SetAdvancedSettings("2.1.0"), origin))
        assertEquals(json("""{"type":"set-advanced-settings","claudeCliVersion":"2.1.0"}"""), h.expectFrame("set-advanced-settings"))

        // The reply carries restartRequired: the banner's source (settings-dialog.tsx:1998).
        ws.send("""{"type":"server-settings","settings":{"warmSweepMs":30000},"envForced":{},"restartRequired":true,"discovered":[],"detected":{}}""")
        h.await(h.client.serverSettings) { it?.restartRequired == true }
    }

    private val settingsFrame =
        """{"type":"server-settings","settings":{"password":"SENTINEL-pw-41f0"},"envForced":{},"restartRequired":false,"discovered":[],"detected":{}}"""
    private val advancedFrame =
        """{"type":"advanced-settings","claudeCliVersion":null,"discovered":[],"envForced":false,"envPath":null,"effectiveSource":"bundled","effectiveVersion":"bundled"}"""

    /** Connected, with both settings frames held. */
    private fun holdingSettings(): okhttp3.WebSocket {
        h.newClient()
        h.enqueueConnect()
        h.client.start()
        val ws = h.nextSocket()
        h.handshake(ws)
        ws.send(settingsFrame)
        ws.send(advancedFrame)
        h.await(h.client.serverSettings) { it != null }
        h.await(h.client.advancedSettings) { it != null }
        return ws
    }

    /** r2: a sign-out drops both frames (the plaintext password goes with them). */
    @Test fun aSignOutDropsTheSettingsFrames() {
        holdingSettings()
        h.server.enqueue(okhttp3.mockwebserver.MockResponse().setResponseCode(200).setBody("{}"))
        kotlinx.coroutines.runBlocking { h.client.logout() }
        assertNull(h.client.serverSettings.value)
        assertNull(h.client.advancedSettings.value)
    }

    /** r2: a server-side revocation (close 4001 -> auth required) drops them too. */
    @Test fun authRequiredDropsTheSettingsFrames() {
        val ws = holdingSettings()
        ws.close(4001, "device revoked")
        h.await(h.client.connection) { it == ConnectionState.AuthRequired }
        assertNull(h.client.serverSettings.value)
        assertNull(h.client.advancedSettings.value)
    }

    /** r2: `text()` never hands out a secret, whatever a (pre-v144) frame holds. */
    @Test fun textNeverReadsASecret() {
        val v = view("""{"password":"$sentinel","proxyToken":"$tokenSentinel"}""")
        assertEquals("", v.text(ServerSetting.Password))
        assertEquals("", v.text(ServerSetting.ProxyToken))
        assertEquals("", v.choice(ServerSetting.Password))
    }

    /** v144: the generic text path never carries a credential; only [ServerSettingsPatch.secret] does. */
    @Test fun theGenericPatchNeverCarriesACredentialAndTheSecretPatchIsTheOnlyWay() {
        val v = view("""{"password":"","proxyToken":""}""")
        assertNull(ServerSettingsPatch.text(v, ServerSetting.Password, "x", ""))
        assertNull(ServerSettingsPatch.text(v, ServerSetting.ProxyToken, "x", ""))
        assertNull(ServerSettingsPatch.choice(v, ServerSetting.Password, "x"))
        assertEquals(json("""{"password":"x"}"""), ServerSettingsPatch.secret(v, ServerSetting.Password, "x"))
        assertEquals(json("""{"proxyToken":""}"""), ServerSettingsPatch.secret(v, ServerSetting.ProxyToken, ""))
        assertNull("not a secret", ServerSettingsPatch.secret(v, ServerSetting.Host, "x"))
        val forced = view("{}", envForced = """{"password":true}""")
        assertNull("the environment forces it", ServerSettingsPatch.secret(forced, ServerSetting.Password, "x"))
    }

    @Test fun nothingIsSentWithoutAHandshakenSocket() {
        h.newClient(configured = false)
        assertFalse(h.client.requestAdvancedSettings())
        assertFalse(h.client.setServerSettings(json("""{"host":"x"}"""), "http://localhost"))
    }

    @Test fun clearDropsTheAdvancedSettingsWithTheRest() {
        val sync = SidebarSync()
        assertTrue(sync.onFrame(ServerMessage.AdvancedSettings(null, emptyList(), false, null, "", null)))
        sync.clear()
        assertNull(sync.advancedSettings.value)
    }

    // ---- L7c R6: the Client IP source rows ------------------------------------------------------

    private fun clientIp(vararg extra: String) = view("""{"clientIpSource":"auto","clientIpHeader":"x-real-ip"${extra.joinToString("") { ",$it" }}}""")

    @Test fun theClientIpStatusDecodesTolerantlyAndLocksOnOverride() {
        assertNull(clientIp().clientIpStatus)
        assertFalse(clientIp().clientIpLocked(ServerSetting.ClientIpSource))
        val v = clientIp(""""clientIpStatus":{"mode":"override","statusText":"x","override":true}""")
        assertTrue(v.clientIpLocked(ServerSetting.ClientIpSource) && v.clientIpLocked(ServerSetting.ClientIpHeader))
        assertNull(clientIp(""""clientIpStatus":{"mode":3}""").clientIpStatus)
        assertTrue(view("""{"clientIpSource":"auto"}""").has(ServerSetting.ClientIpSource))
        assertFalse(view("{}").has(ServerSetting.ClientIpSource))
    }

    @Test fun theClientIpSourcePatchIsTheWebsAnswer() {
        val v = clientIp()
        assertEquals(json("""{"clientIpSource":"nginx","clientIpSourceConfirmed":true}"""), ServerSettingsPatch.clientIpSource(v, "nginx"))
        assertEquals(json("""{"clientIpSource":"none","clientIpSourceConfirmed":true}"""), ServerSettingsPatch.clientIpSource(v, "none"))
        // custom with a stored header is complete; with none stored it is still a question.
        assertEquals(json("""{"clientIpSource":"custom","clientIpSourceConfirmed":true}"""), ServerSettingsPatch.clientIpSource(v, "custom"))
        val noHeader = view("""{"clientIpSource":"auto","clientIpHeader":" "}""")
        assertEquals(json("""{"clientIpSource":"custom"}"""), ServerSettingsPatch.clientIpSource(noHeader, "custom"))
        assertNull("unchanged", ServerSettingsPatch.clientIpSource(v, "auto"))
        val pinned = ServerSettingsView.of(frame("""{"type":"server-settings","settings":{"clientIpSource":"nginx"},"envForced":{"clientIpSource":true},"restartRequired":false,"discovered":[],"detected":{}}"""))
        assertNull("env-pinned", ServerSettingsPatch.clientIpSource(pinned, "auto"))
        assertNull("override", ServerSettingsPatch.clientIpSource(clientIp(""""clientIpStatus":{"mode":"override","statusText":"x","override":true}"""), "nginx"))
    }

    @Test fun theClientIpHeaderPatchIsAsTypedAndNeverNull() {
        val v = clientIp()
        assertEquals(json("""{"clientIpHeader":"X-Real-IP","clientIpSourceConfirmed":true}"""), ServerSettingsPatch.clientIpHeader(v, "X-Real-IP", "x-forwarded-for"))
        assertEquals(json("""{"clientIpHeader":""}"""), ServerSettingsPatch.clientIpHeader(v, "", "x-real-ip"))
        assertEquals(json("""{"clientIpHeader":"   "}"""), ServerSettingsPatch.clientIpHeader(v, "   ", "x-real-ip"))
        assertNull(ServerSettingsPatch.clientIpHeader(v, "x-real-ip", "x-real-ip"))
    }
}
