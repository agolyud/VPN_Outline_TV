package app.android.outlinevpntv

import app.android.outlinevpntv.data.remote.HiddifySubscriptionFetcher
import fi.iki.elonen.NanoHTTPD
import org.junit.Assert.assertEquals
import org.junit.Test

class HiddifySubscriptionDownloadTest {
    @Test
    fun sendsCookieWhenRedirectedToSameSubscriptionUrl() {
        val body = "dmxlc3M6Ly90ZXN0QHZwbi5leGFtcGxlOjQ0Mw=="
        val server = object : NanoHTTPD("127.0.0.1", 0) {
            override fun serve(session: IHTTPSession): Response {
                if (session.headers["cookie"] == "session=accepted") {
                    return newFixedLengthResponse(Response.Status.OK, MIME_PLAINTEXT, body)
                }
                return newFixedLengthResponse(Response.Status.TEMPORARY_REDIRECT, MIME_PLAINTEXT, "").apply {
                    addHeader("Set-Cookie", "session=accepted; Path=/subscription")
                    addHeader("Location", "/subscription")
                }
            }
        }
        server.start()
        try {
            val url = "http://127.0.0.1:${server.listeningPort}/subscription"
            assertEquals(body, HiddifySubscriptionFetcher.httpGet(url))
        } finally {
            server.stop()
        }
    }
}
