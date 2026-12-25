package com.tether.app.client

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderCliHttpTest {
    /** The page shows the server's own sentence on the account's row, so the owner refusal keeps it. */
    @Test fun anOwnerRefusalKeepsTheServersSentence() = runBlocking {
        val sentence = "This needs an owner sign-in. Sign in with the password."
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(403).setHeader("Content-Type", "application/json").setBody("""{"error":"$sentence"}"""))
        server.start()
        try {
            val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build()
            val cli = HttpProviderCli(http, authority = { FilesAuthority.Paired(server.url("/")) { it } })
            val res = cli.logoutAccount(server.url("/").toString().trimEnd('/'), "codex", "work")
            assertEquals(sentence, (res as SecurityResult.OwnerSignInNeeded).message)
        } finally {
            server.shutdown()
        }
    }

    /** PROV-125: a Pi or OpenCode sign-out names its sign-in, as the web's `{subProvider}`; the others send `{}`. */
    @Test fun aSignOutSendsTheSignInItRemoves() = runBlocking {
        val server = MockWebServer()
        repeat(2) { server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody("""{"ok":true}""")) }
        server.start()
        try {
            val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build()
            val cli = HttpProviderCli(http, authority = { FilesAuthority.Paired(server.url("/")) { it } })
            val origin = server.url("/").toString().trimEnd('/')
            cli.logoutAccount(origin, "pi", "work", "anthropic")
            cli.logoutAccount(origin, "codex", "work")
            val named = server.takeRequest(5, TimeUnit.SECONDS)!!
            assertEquals("/api/providers/pi/accounts/work/logout", named.path)
            assertEquals("""{"subProvider":"anthropic"}""", named.body.readUtf8())
            assertEquals("{}", server.takeRequest(5, TimeUnit.SECONDS)!!.body.readUtf8())
        } finally {
            server.shutdown()
        }
    }

    /** The server answers a model refresh only when it is done: OkHttp's 10 s read timeout must not cut it. */
    @Test fun aSlowRefreshIsNotAFailure() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setHeader("Content-Type", "application/json").setBody("""{"providers":[]}""")
                .setHeadersDelay(12, TimeUnit.SECONDS),
        )
        server.start()
        try {
            val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build()
            val cli = HttpProviderCli(http, authority = { FilesAuthority.Paired(server.url("/")) { it } })
            val res = cli.refreshModels(server.url("/").toString().trimEnd('/'), null)
            assertTrue(res.toString(), res is SecurityResult.Ok)
        } finally {
            server.shutdown()
        }
    }
}
