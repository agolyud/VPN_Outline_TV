package app.android.outlinevpntv

import android.net.Uri
import android.util.Base64
import app.android.outlinevpntv.data.remote.HiddifySubscriptionFetcher
import app.android.outlinevpntv.data.remote.ParseUrlHiddify
import app.android.outlinevpntv.data.remote.XrayProfile
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HiddifySubscriptionFetcherTest {
    @Test
    fun importsHysteria2FromXraySubscription() {
        val response = """
            [
              {"outbounds":[{"protocol":"vless","streamSettings":{"network":"xhttp"}}]},
              {"remarks":"Test node","outbounds":[
                {"protocol":"hysteria","settings":{"address":"vpn.example","port":4443,"version":2},
                 "streamSettings":{"network":"hysteria","security":"tls",
                   "hysteriaSettings":{"version":2,"auth":"pass@word:#%"},
                   "tlsSettings":{"serverName":"tls.example"}}},
                {"protocol":"freedom"}
              ]}
            ]
        """.trimIndent()

        val url = HiddifySubscriptionFetcher.parseResponse(response).single()
        assertEquals(
            ParseUrlHiddify.Config.Hysteria2(
                password = "pass@word:#%",
                host = "vpn.example",
                port = 4443,
                sni = "tls.example",
                insecure = false
            ),
            ParseUrlHiddify.parse(url)
        )
    }

    @Test
    fun keepsBothProtocolsInMixedSubscription() {
        val response = """
            [
              {"remarks":"XHTTP node","outbounds":[{
                "protocol":"vless",
                "settings":{"vnext":[{"address":"vpn.example","port":2083,
                  "users":[{"id":"f7876346-4e16-4079-915b-1e4b4879abb3","encryption":"none"}]}]},
                "streamSettings":{"network":"xhttp","security":"reality",
                  "xhttpSettings":{"path":"/proxy","mode":"auto"},
                  "realitySettings":{"serverName":"tls.example","shortId":"abcdef"}}
              }]},
              {"outbounds":[{
                "protocol":"hysteria","settings":{"address":"udp.example","port":4443,"version":2},
                "streamSettings":{"network":"hysteria","security":"tls",
                  "hysteriaSettings":{"version":2,"auth":"password"}}
              }]}
            ]
        """.trimIndent()

        val (vless, hysteria) = HiddifySubscriptionFetcher.parseResponse(response)
        assertEquals("XHTTP node", Uri.parse(vless).fragment)
        assertTrue(ParseUrlHiddify.isTransportSupported(vless))
        val config = JSONObject(XrayProfile.buildConfig(vless, 1500))
        val stream = config.getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        assertEquals("/proxy", stream.getJSONObject("xhttpSettings").getString("path"))
        assertEquals("tls.example", stream.getJSONObject("realitySettings").getString("serverName"))
        assertEquals("hysteria2", Uri.parse(hysteria).scheme)
    }

    @Test
    fun buildsXhttpRealityConfigFromDirectLink() {
        val url = "vless://f7876346-4e16-4079-915b-1e4b4879abb3@vpn.example:2083" +
            "?type=xhttp&security=reality&sni=tls.example&fp=chrome&pbk=test-key&sid=abcdef" +
            "&path=%2Fproxy%3Ftest%3D1&spx=%2Fspider&extra=%7B%22mode%22%3A%22auto%22%7D"

        assertTrue(ParseUrlHiddify.isTransportSupported(url))
        assertEquals(listOf(url), HiddifySubscriptionFetcher.parseResponse(url))
        val outbound = JSONObject(XrayProfile.buildConfig(url, 1500))
            .getJSONArray("outbounds").getJSONObject(0)
        val server = outbound.getJSONObject("settings").getJSONArray("vnext").getJSONObject(0)
        val stream = outbound.getJSONObject("streamSettings")
        val xhttp = stream.getJSONObject("xhttpSettings")
        val reality = stream.getJSONObject("realitySettings")
        assertEquals("vpn.example", server.getString("address"))
        assertEquals(2083, server.getInt("port"))
        assertEquals("none", server.getJSONArray("users").getJSONObject(0).getString("encryption"))
        assertEquals("/proxy?test=1", xhttp.getString("path"))
        assertEquals("auto", xhttp.getString("mode"))
        assertEquals("tls.example", reality.getString("serverName"))
        assertEquals("test-key", reality.getString("publicKey"))
        assertEquals("abcdef", reality.getString("shortId"))
        assertEquals("/spider", reality.getString("spiderX"))
    }

    @Test
    fun readsVmessEndpointFromEncodedConfig() {
        val json = """{"add":"vpn.example","port":8443,"id":"test-id","net":"ws"}"""
        val url = "vmess://" + Base64.encodeToString(json.toByteArray(), Base64.NO_WRAP)
        assertEquals("vpn.example" to 8443, ParseUrlHiddify.extractEndpoint(url))
    }
}
