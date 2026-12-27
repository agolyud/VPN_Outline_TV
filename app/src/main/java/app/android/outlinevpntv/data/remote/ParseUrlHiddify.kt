package app.android.outlinevpntv.data.remote

import android.net.Uri
import android.util.Base64
import android.util.Log
import app.android.outlinevpntv.data.model.VpnProtocol
import org.json.JSONObject

object ParseUrlHiddify {

    private const val TAG = "ParseUrlHiddify"

    // Транспорты, не поддерживаемые sing-box (xray-only)
    private val UNSUPPORTED_TRANSPORTS = setOf("xhttp", "splithttp")

    fun validate(url: String): Boolean = VpnProtocol.fromUrl(url) != null

    /**
     * Проверяет, поддерживает ли транспорт один из VPN-движков приложения.
     */
    fun isTransportSupported(url: String): Boolean {
        return try {
            when {
                url.startsWith("vmess://") -> {
                    val encoded = url.removePrefix("vmess://").split("#").first()
                    val padded = encoded.let {
                        val rem = it.length % 4
                        if (rem > 0) it + "=".repeat(4 - rem) else it
                    }
                    val json = JSONObject(String(Base64.decode(padded, Base64.DEFAULT or Base64.URL_SAFE)))
                    val net = json.optString("net", "tcp")
                    net !in UNSUPPORTED_TRANSPORTS
                }
                url.startsWith("vless://") || url.startsWith("trojan://") -> {
                    val type = Uri.parse(url).getQueryParameter("type") ?: "tcp"
                    type !in UNSUPPORTED_TRANSPORTS || XrayProfile.usesXray(url)
                }
                else -> true
            }
        } catch (e: Exception) {
            true // при ошибке парсинга не фильтруем
        }
    }

    fun extractHost(url: String): String? = extractEndpoint(url)?.first

    internal fun extractEndpoint(url: String): Pair<String, Int>? = try {
        if (url.startsWith("vmess://")) {
            val config = parseVmess(url)
            config.host to config.port
        } else {
            val uri = Uri.parse(url)
            val port = uri.port.takeIf { it > 0 } ?: 443
            uri.host?.let { it to port }
        }
    } catch (e: Exception) {
        null
    }

    sealed class Config {
        data class Transport(
            val type: String,        // tcp, ws, grpc, http
            val path: String = "/",
            val host: String = "",
            val serviceName: String = ""
        )

        data class Vless(
            val uuid: String,
            val host: String,
            val port: Int,
            val flow: String,
            val security: String,    // none, tls, reality
            val sni: String,
            val fingerprint: String,
            val publicKey: String,   // reality
            val shortId: String,     // reality
            val transport: Transport,
            val insecure: Boolean
        ) : Config()

        data class Vmess(
            val uuid: String,
            val host: String,
            val port: Int,
            val alterId: Int,
            val security: String,
            val tlsEnabled: Boolean,
            val sni: String,
            val transport: Transport
        ) : Config()

        data class Trojan(
            val password: String,
            val host: String,
            val port: Int,
            val sni: String,
            val insecure: Boolean,
            val transport: Transport
        ) : Config()

        data class Hysteria2(
            val password: String,
            val host: String,
            val port: Int,
            val sni: String,
            val insecure: Boolean
        ) : Config()

        data class Tuic(
            val uuid: String,
            val password: String,
            val host: String,
            val port: Int,
            val sni: String,
            val alpn: List<String>,
            val congestionControl: String,
            val insecure: Boolean
        ) : Config()
    }

    fun parse(url: String): Config {
        return when (VpnProtocol.fromUrl(url)) {
            VpnProtocol.VLESS -> parseVless(url)
            VpnProtocol.VMESS -> parseVmess(url)
            VpnProtocol.TROJAN -> parseTrojan(url)
            VpnProtocol.HYSTERIA2 -> parseHysteria2(url)
            VpnProtocol.TUIC -> parseTuic(url)
            else -> throw IllegalArgumentException("Not a Hiddify URL: $url")
        }
    }

    private fun parseVless(url: String): Config.Vless {
        val uri = Uri.parse(url)
        val uuid = uri.userInfo ?: throw IllegalArgumentException("No UUID in VLESS URL")
        val host = uri.host ?: throw IllegalArgumentException("No host in VLESS URL")
        val port = uri.port.takeIf { it > 0 } ?: 443

        val params = uri.queryParameterNames.associateWith { uri.getQueryParameter(it) ?: "" }
        val transportType = params["type"] ?: "tcp"
        val security = params["security"] ?: "none"

        Log.d(TAG, "VLESS: uuid=$uuid host=$host port=$port security=$security transport=$transportType")

        return Config.Vless(
            uuid = uuid,
            host = host,
            port = port,
            flow = params["flow"] ?: "",
            security = security,
            sni = params["sni"] ?: params["host"] ?: host,
            fingerprint = params["fp"] ?: "chrome",
            publicKey = params["pbk"] ?: "",
            shortId = params["sid"] ?: "",
            transport = Config.Transport(
                type = transportType,
                path = params["path"] ?: "/",
                host = params["host"] ?: "",
                serviceName = params["serviceName"] ?: ""
            ),
            insecure = params["allowInsecure"] == "1"
        )
    }

    private fun parseVmess(url: String): Config.Vmess {
        val encoded = url.removePrefix("vmess://").split("#").first()
        // VMess base64 often lacks padding
        val padded = encoded.let {
            val rem = it.length % 4
            if (rem > 0) it + "=".repeat(4 - rem) else it
        }
        val decoded = String(Base64.decode(padded, Base64.DEFAULT or Base64.URL_SAFE))
        val json = JSONObject(decoded)

        val netType = json.optString("net", "tcp")
        val add = json.getString("add")
        return Config.Vmess(
            uuid = json.getString("id"),
            host = add,
            port = json.optInt("port", 443).let {
                if (it == 0) json.optString("port", "443").toIntOrNull() ?: 443 else it
            },
            alterId = json.optInt("aid", 0),
            security = json.optString("scy", "auto").ifEmpty { "auto" },
            tlsEnabled = json.optString("tls") == "tls",
            sni = json.optString("sni").ifEmpty { json.optString("host") }.ifEmpty { add },
            transport = Config.Transport(
                type = netType,
                path = json.optString("path", "/").ifEmpty { "/" },
                host = json.optString("host", ""),
                serviceName = json.optString("path", "").trimStart('/')
            )
        )
    }

    private fun parseTrojan(url: String): Config.Trojan {
        val uri = Uri.parse(url)
        val password = uri.userInfo ?: throw IllegalArgumentException("No password in Trojan URL")
        val host = uri.host ?: throw IllegalArgumentException("No host in Trojan URL")
        val port = uri.port.takeIf { it > 0 } ?: 443

        val params = uri.queryParameterNames.associateWith { uri.getQueryParameter(it) ?: "" }
        val transportType = params["type"] ?: "tcp"

        Log.d(TAG, "Trojan: host=$host port=$port transport=$transportType")

        return Config.Trojan(
            password = password,
            host = host,
            port = port,
            sni = params["sni"] ?: params["host"] ?: host,
            insecure = params["allowInsecure"] == "1",
            transport = Config.Transport(
                type = transportType,
                path = params["path"] ?: "/",
                host = params["host"] ?: "",
                serviceName = params["serviceName"] ?: ""
            )
        )
    }

    private fun parseHysteria2(url: String): Config.Hysteria2 {
        val uri = Uri.parse(url)
        val password = uri.userInfo ?: throw IllegalArgumentException("No password in Hysteria2 URL")
        val host = uri.host ?: throw IllegalArgumentException("No host in Hysteria2 URL")
        val port = uri.port.takeIf { it > 0 } ?: 443

        Log.d(TAG, "Hysteria2: host=$host port=$port")

        return Config.Hysteria2(
            password = password,
            host = host,
            port = port,
            sni = uri.getQueryParameter("sni") ?: host,
            insecure = uri.getQueryParameter("insecure") == "1"
        )
    }

    private fun parseTuic(url: String): Config.Tuic {
        val uri = Uri.parse(url)
        val userInfo = uri.userInfo ?: throw IllegalArgumentException("No credentials in TUIC URL")
        val colonIdx = userInfo.indexOf(':')
        val uuid = if (colonIdx >= 0) userInfo.substring(0, colonIdx) else userInfo
        val password = if (colonIdx >= 0) userInfo.substring(colonIdx + 1) else ""
        val host = uri.host ?: throw IllegalArgumentException("No host in TUIC URL")
        val port = uri.port.takeIf { it > 0 } ?: 443

        val alpn = uri.getQueryParameter("alpn")?.split(",")?.filter { it.isNotBlank() }
            ?: listOf("h3")

        Log.d(TAG, "TUIC: host=$host port=$port uuid=$uuid")

        return Config.Tuic(
            uuid = uuid,
            password = password,
            host = host,
            port = port,
            sni = uri.getQueryParameter("sni") ?: host,
            alpn = alpn,
            congestionControl = uri.getQueryParameter("congestion_control") ?: "bbr",
            insecure = uri.getQueryParameter("allowInsecure") == "1"
        )
    }
}
