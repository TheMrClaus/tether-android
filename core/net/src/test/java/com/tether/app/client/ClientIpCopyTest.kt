package com.tether.app.client

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Client IP copy (components/client-ip-copy.ts) and the read-only status decode, line for line. */
class ClientIpCopyTest {
    private fun status(json: String) = ClientIpStatus.decode(Json.parseToJsonElement(json))

    @Test fun formatSignInLimitsIsTheWebsOneFormatter() {
        assertEquals("checking…", ClientIpCopy.formatSignInLimits(null, null))
        assertEquals("per visitor", ClientIpCopy.formatSignInLimits(true, null))
        assertEquals("per visitor (Cloudflare)", ClientIpCopy.formatSignInLimits(true, "Cloudflare"))
        assertEquals("shared by all visitors", ClientIpCopy.formatSignInLimits(false, "Cloudflare"))
    }

    @Test fun signInLimitsFromStatusStripsTheLeadAndNamesYourProxy() {
        assertEquals("checking…", ClientIpCopy.signInLimitsFromStatus(null))
        val s = status("""{"mode":"auto","statusText":"Sign-in limits:   per visitor (proxy)","perVisitor":true,"label":"x"}""")
        assertEquals("per visitor (your proxy)", ClientIpCopy.signInLimitsFromStatus(s))
        val lower = status("""{"mode":"auto","statusText":"sign-in limits: shared by all visitors"}""")
        assertEquals("shared by all visitors", ClientIpCopy.signInLimitsFromStatus(lower))
        val empty = status("""{"mode":"auto","statusText":"","perVisitor":true,"label":"Caddy"}""")
        assertEquals("per visitor (Caddy)", ClientIpCopy.signInLimitsFromStatus(empty))
    }

    @Test fun theStatusIsKeptOnlyWhenModeAndStatusTextAreStrings() {
        assertNull(status("""{"mode":"auto"}"""))
        assertNull(status("""{"statusText":"x"}"""))
        assertNull(status("""{"mode":1,"statusText":"x"}"""))
        assertNull(status("""[]"""))
        val s = status("""{"mode":"override","statusText":"x","override":true,"perVisitor":null,"warning":"no_visitor_address","warningSince":1700000000000}""")!!
        assertTrue(s.override && s.noVisitorAddress)
        assertNull(s.perVisitor)
        assertEquals(1700000000000L, s.warningSince)
    }

    @Test fun theFixLineFollowsTheMode() {
        assertEquals("Point the tunnel straight at Tether so nothing in between replaces Cloudflare's address field.", ClientIpCopy.fix("cloudflare"))
        assertEquals("Add `proxy_set_header X-Real-IP \$remote_addr;` to the block that proxies Tether, then reload nginx.", ClientIpCopy.fix("nginx"))
        for (m in listOf("traefik", "caddy", "apache")) assertEquals("Check that nothing in your proxy config strips the forwarded address.", ClientIpCopy.fix(m))
        assertEquals("Make your proxy add the header you named, set to the visitor's address.", ClientIpCopy.fix("custom"))
        assertEquals("Check that the proxy named by TETHER_TRUSTED_PROXY adds the visitor's address.", ClientIpCopy.fix("override"))
        assertEquals("Pick your proxy under Client IP source.", ClientIpCopy.fix("auto"))
        assertEquals("Pick your proxy under Client IP source.", ClientIpCopy.fix(null))
    }

    @Test fun backtickPartsAreCodeSpans() {
        val spans = ClientIpCopy.spans(ClientIpCopy.fix("nginx"))
        assertEquals(listOf("Add ", "proxy_set_header X-Real-IP \$remote_addr;", " to the block that proxies Tether, then reload nginx."), spans.map { it.text })
        assertEquals(listOf(false, true, false), spans.map { it.code })
    }

    @Test fun labelsInstructionsHeadersAndOptionsAreTheWebsTables() {
        assertEquals("Auto", ClientIpCopy.sourceLabel("auto"))
        assertEquals("your proxy", ClientIpCopy.sourceLabel("custom"))
        assertEquals("direct", ClientIpCopy.sourceLabel("none"))
        assertEquals("Auto", ClientIpCopy.sourceLabel("weird"))
        assertEquals("Needs one line in your nginx config: `proxy_set_header X-Real-IP \$remote_addr;`", ClientIpCopy.instruction("nginx", settings = true))
        assertEquals("Needs one line in your nginx config. It's under Technical details.", ClientIpCopy.instruction("nginx"))
        assertEquals("", ClientIpCopy.instruction("auto", settings = true))
        assertEquals("(name the header)", ClientIpCopy.preferredHeaders("custom", ""))
        assertEquals("X-Real-IP, then X-Forwarded-For", ClientIpCopy.preferredHeaders("nginx", ""))
        assertEquals(listOf("auto", "cloudflare", "traefik", "caddy", "nginx", "apache", "custom", "none"), ClientIpCopy.SETTINGS_OPTIONS.map { it.value })
        assertEquals("No proxy", ClientIpCopy.SETTINGS_OPTIONS.last().label)
        assertEquals(listOf("cloudflare", "traefik", "caddy", "nginx", "apache", "custom", "none"), ClientIpCopy.CHOICES.map { it.value })
        assertEquals("Your proxy isn't sending the visitor's address, so limits are shared.", ClientIpCopy.NO_VISITOR_ADDRESS)
    }
}
