package com.tether.app.ui

import com.tether.app.client.LoginResult
import com.tether.app.client.SignInRequirements
import org.junit.Assert.assertEquals
import org.junit.Test

/** W127: the English of every plural or merged sign-in sentence, unchanged. */
class AuthSentencesTest {
    private fun probe(count: Int, usable: Boolean, password: Boolean = true) = SignInRequirements(
        usernameRequired = false, passwordLoginEnabled = password, passkeyCount = count, passkeysUsable = usable,
    )

    @Test
    fun passkeyLines() {
        fun line(count: Int, usable: Boolean) = statusLines("h", probe(count, usable), probeFailed = false)[2]
        assertEquals("passkeys · none registered", line(0, true))
        assertEquals("passkeys · none registered", line(0, false))
        for (n in listOf(1, 2, 1500)) {
            assertEquals("passkeys · $n registered", line(n, true))
            assertEquals("passkeys · $n registered · needs https", line(n, false))
        }
        assertEquals("password sign-in · off", statusLines("h", probe(0, true, password = false), probeFailed = false)[3])
    }

    @Test
    fun gatewayRefusal() {
        val tail = " A sign-in gateway (SSO or a proxy) guards the password login, so the app cannot use it here. " +
            "Pair this device with a code from the browser instead."
        val head = "The server refused the sign-in before Tether checked the password (HTTP 401"
        fun copy(scheme: String?, server: String?) = gatewayRefusedCopy(LoginResult.GatewayRefused(401, scheme, server))
        assertEquals("$head).$tail", copy(null, null))
        assertEquals("$head, from nginx).$tail", copy(null, "nginx"))
        assertEquals("$head, asking for Basic authentication).$tail", copy("Basic", null))
        assertEquals("$head, from nginx, asking for Basic authentication).$tail", copy("Basic", "nginx"))
    }

    @Test
    fun passwordOffNamesPairing() {
        assertEquals(
            "Password sign-in is turned off for this console. Pair this device with a code instead.",
            validateAttempt(AuthMode.Password, "h", "", "", "", probe(0, true, password = false)),
        )
    }
}
