package com.tether.app.client

import org.junit.Assert.assertEquals
import org.junit.Test

/** AI-A1b: logic here reads structure, never the drawn words. Each case hands it other words (pt-BR) and expects the same behaviour. */
class TextIndependenceTest {
    @Test fun theProxyNameIsAFieldNotATrimmedLabel() {
        val choices = listOf(ClientIpCopy.Choice("cloudflare", "Túnel da Cloudflare", "", proxyName = "Cloudflare"))
        assertEquals("Cloudflare", ClientIpModel.proxyLabel("cloudflare", choices))
        assertEquals("Cloudflare", ClientIpModel.proxyLabel("cloudflare"))
        assertEquals("Traefik", ClientIpModel.proxyLabel("traefik"))
        assertEquals("a proxy", ClientIpModel.proxyLabel("auto"))
    }

    @Test fun eachFailedBannerTitleIsItsOwnSentence() {
        assertEquals("Server update failed", ServerUpdateCopy.bannerFailed(rolledBack = false))
        assertEquals("Server update failed, rolled back to v0.2.6", ServerUpdateCopy.bannerFailed(rolledBack = true, old = "v0.2.6"))
        assertEquals("Server update failed, rolled back to the previous version", ServerUpdateCopy.bannerFailed(rolledBack = true))
    }
}
