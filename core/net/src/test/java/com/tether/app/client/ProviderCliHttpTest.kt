package com.tether.app.client

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderCliHttpTest {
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
