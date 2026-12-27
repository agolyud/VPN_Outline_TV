package app.android.outlinevpntv.data.remote

import android.net.Uri
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject

internal object XrayProfile {
    private const val OUTBOUND_PARAMETER = "xray_outbound"
    private const val BASE64_FLAGS = Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
    private val transports = setOf("xhttp", "splithttp")

    fun fromOutbound(outbound: JSONObject, name: String): String? {
        val stream = outbound.optJSONObject("streamSettings") ?: return null
        val transport = stream.optString("network")
        if (outbound.optString("protocol") != "vless" || transport !in transports) return null
        val settings = outbound.optJSONObject("settings") ?: return null
        val server = settings.optJSONArray("vnext")?.optJSONObject(0) ?: settings
        val user = server.optJSONArray("users")?.optJSONObject(0) ?: settings
        val host = server.optString("address")
        val port = server.optInt("port")
        val id = user.optString("id")
        if (host.isBlank() || port !in 1..65535 || id.isBlank()) return null
        val authorityHost = if (host.contains(':') && !host.startsWith("[")) "[$host]" else host
        val encoded = Base64.encodeToString(outbound.toString().toByteArray(), BASE64_FLAGS)
        return Uri.Builder()
            .scheme("vless")
            .encodedAuthority("${Uri.encode(id)}@$authorityHost:$port")
            .appendQueryParameter("type", transport)
            .appendQueryParameter(OUTBOUND_PARAMETER, encoded)
            .fragment(name.ifBlank { host })
            .build()
            .toString()
    }

    fun usesXray(url: String): Boolean {
        if (!url.startsWith("vless://")) return false
        val uri = Uri.parse(url)
        return uri.getQueryParameter("type") in transports
    }

    fun buildConfig(url: String, mtu: Int): String {
        require(usesXray(url))
        val uri = Uri.parse(url)
        val encoded = uri.getQueryParameter(OUTBOUND_PARAMETER)
        val source = if (encoded.isNullOrEmpty()) {
            outboundFromLink(uri)
        } else {
            JSONObject(String(Base64.decode(encoded, BASE64_FLAGS), Charsets.UTF_8))
        }
        val stream = source.getJSONObject("streamSettings")
        val transport = stream.getString("network")
        require(source.getString("protocol") == "vless" && transport in transports)

        // Keep the subscription's proxy settings and let the app define the TUN and routing.
        val outbound = JSONObject()
            .put("protocol", "vless")
            .put("settings", source.getJSONObject("settings"))
            .put("streamSettings", stream)
        val tun = JSONObject()
            .put("protocol", "tun")
            .put("settings", JSONObject().put("name", "xray0").put("mtu", mtu))
        return JSONObject()
            .put("log", JSONObject().put("loglevel", "none"))
            .put("inbounds", JSONArray().put(tun))
            .put("outbounds", JSONArray().put(outbound))
            .toString()
    }

    private fun outboundFromLink(uri: Uri): JSONObject {
        val address = requireNotNull(uri.host?.takeIf { it.isNotBlank() })
        val id = requireNotNull(uri.userInfo?.takeIf { it.isNotBlank() })
        val port = if (uri.port == -1) 443 else uri.port
        require(port in 1..65535)
        val user = JSONObject()
            .put("id", id)
            .put("encryption", uri.getQueryParameter("encryption").orEmpty().ifBlank { "none" })
        uri.getQueryParameter("flow")?.takeIf { it.isNotBlank() }?.let { user.put("flow", it) }
        val server = JSONObject()
            .put("address", address.removeSurrounding("[", "]"))
            .put("port", port)
            .put("users", JSONArray().put(user))

        val extra = uri.getQueryParameter("extra")?.takeIf { it.isNotBlank() }?.let { JSONObject(it) }
        val xhttp = JSONObject()
            .put("host", uri.getQueryParameter("host") ?: extra?.optString("host").orEmpty())
            .put("path", uri.getQueryParameter("path") ?: extra?.optString("path").orEmpty())
            .put("mode", uri.getQueryParameter("mode") ?: extra?.optString("mode").orEmpty())
        if (extra != null) xhttp.put("extra", extra)

        val security = uri.getQueryParameter("security").orEmpty().ifBlank { "none" }
        val stream = JSONObject()
            .put("network", uri.getQueryParameter("type"))
            .put("security", security)
            .put("xhttpSettings", xhttp)
        val sni = uri.getQueryParameter("sni").orEmpty().ifBlank { address.removeSurrounding("[", "]") }
        val fingerprint = uri.getQueryParameter("fp").orEmpty()
        when (security) {
            "reality" -> stream.put("realitySettings", JSONObject()
                .put("serverName", sni)
                .put("fingerprint", fingerprint.ifBlank { "chrome" })
                .put("publicKey", requireNotNull(uri.getQueryParameter("pbk")?.takeIf { it.isNotBlank() }))
                .put("shortId", uri.getQueryParameter("sid").orEmpty())
                .put("spiderX", uri.getQueryParameter("spx").orEmpty())
                .put("mldsa65Verify", uri.getQueryParameter("pqv").orEmpty()))
            "tls" -> {
                val tls = JSONObject()
                    .put("serverName", sni)
                    .put("fingerprint", fingerprint)
                    .put("echConfigList", uri.getQueryParameter("ech").orEmpty())
                    .put("pinnedPeerCertSha256", uri.getQueryParameter("pcs").orEmpty())
                    .put("verifyPeerCertByName", uri.getQueryParameter("vcn").orEmpty())
                uri.getQueryParameter("alpn")?.takeIf { it.isNotBlank() }?.let {
                    tls.put("alpn", JSONArray(it.split(',')))
                }
                stream.put("tlsSettings", tls)
            }
            "none" -> Unit
            else -> throw IllegalArgumentException("Unsupported XHTTP security")
        }
        return JSONObject()
            .put("protocol", "vless")
            .put("settings", JSONObject().put("vnext", JSONArray().put(server)))
            .put("streamSettings", stream)
    }
}
