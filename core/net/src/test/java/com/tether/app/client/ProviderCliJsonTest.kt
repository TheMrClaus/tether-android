package com.tether.app.client

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderCliJsonTest {
    @Test
    fun parsesOverviewWithUpdateBadgesAndAccounts() {
        val raw = """
            {
              "providers": [
                {
                  "id": "codex",
                  "label": "Codex",
                  "binaryName": "codex",
                  "installHint": "npm install -g @openai/codex@latest",
                  "supportsAutoInstall": true,
                  "enabled": true,
                  "detected": {
                    "found": true,
                    "version": "0.177.4",
                    "source": "user PATH",
                    "binPath": "/home/user/.local/bin/codex",
                    "configDir": "/home/user/.codex",
                    "configPresent": true
                  },
                  "latestVersion": "0.178.0",
                  "updateStatus": "update_available",
                  "updatable": true,
                  "statusLabel": "Update available (v0.178.0)",
                  "lastUpdatedAt": null,
                  "lastCheckedAt": 1750000000000,
                  "checkError": null,
                  "installJob": {
                    "provider": "codex",
                    "action": "install",
                    "phase": "idle",
                    "startedAt": null,
                    "finishedAt": null,
                    "exitCode": null,
                    "reason": null,
                    "output": []
                  },
                  "supportsOAuth": true,
                  "oauthMode": "device",
                  "supportsApiKey": true,
                  "defaultApiKeyVar": "OPENAI_API_KEY",
                  "apiKeyVars": ["OPENAI_API_KEY"],
                  "subProviders": [],
                  "accounts": [
                    {
                      "id": "codex-host-default",
                      "provider": "codex",
                      "label": "Host default",
                      "authKind": "host",
                      "enabled": true,
                      "managed": false,
                      "imported": true,
                      "configDir": "/home/user/.codex",
                      "hasConfigDir": true,
                      "hasApiKey": false,
                      "apiKeyHint": null,
                      "apiKeyEnvVar": null,
                      "subProvider": null,
                      "loggedIn": true,
                      "email": null,
                      "planLabel": null
                    }
                  ],
                  "modelCount": 5,
                  "modelsStatus": "ready"
                },
                {
                  "id": "gemini",
                  "label": "Gemini CLI",
                  "binaryName": "gemini",
                  "installHint": "npm install -g @google/gemini-cli@latest",
                  "supportsAutoInstall": true,
                  "enabled": false,
                  "detected": {
                    "found": false,
                    "version": null,
                    "source": "not found",
                    "binPath": null,
                    "configDir": "/home/user/.gemini",
                    "configPresent": false
                  },
                  "latestVersion": "0.65.0",
                  "updateStatus": "not_installed",
                  "updatable": false,
                  "statusLabel": "Not installed",
                  "lastUpdatedAt": null,
                  "lastCheckedAt": 1750000000000,
                  "checkError": null,
                  "installJob": {
                    "provider": "gemini",
                    "action": "install",
                    "phase": "idle",
                    "startedAt": null,
                    "finishedAt": null,
                    "exitCode": null,
                    "reason": null,
                    "output": []
                  },
                  "supportsOAuth": true,
                  "oauthMode": "code",
                  "supportsApiKey": true,
                  "defaultApiKeyVar": "GEMINI_API_KEY",
                  "apiKeyVars": ["GEMINI_API_KEY"],
                  "subProviders": [],
                  "accounts": [],
                  "modelCount": 0,
                  "modelsStatus": null
                }
              ],
              "lastVersionCheckAt": 1750000000000,
              "lastModelRefreshAt": 1750000000000,
              "nextModelRefreshAt": 1750021600000,
              "modelRefreshCadenceMs": 21600000
            }
        """.trimIndent()

        val obj = Json.parseToJsonElement(raw) as JsonObject
        val overview = ProviderCliJson.overview(obj)!!

        assertEquals(2, overview.providers.size)
        assertEquals(21_600_000L, overview.modelRefreshCadenceMs)

        val codex = overview.providers[0]
        assertTrue(codex.installed)
        assertTrue(codex.updatable)
        assertEquals("update_available", codex.updateStatus)
        assertEquals("0.178.0", codex.latestVersion)
        assertEquals("device", codex.oauthMode)
        assertEquals(1, codex.accounts.size)
        assertEquals(5, codex.modelCount)

        val gemini = overview.providers[1]
        assertFalse(gemini.installed)
        assertEquals("not_installed", gemini.updateStatus)
    }
}
