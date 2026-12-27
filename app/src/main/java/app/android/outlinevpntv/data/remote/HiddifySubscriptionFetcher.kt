package app.android.outlinevpntv.data.remote

import android.net.Uri
import android.util.Base64
import android.util.Log
import app.android.outlinevpntv.data.model.VpnProtocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

object HiddifySubscriptionFetcher {

    private const val TAG = "HiddifyFetcher"
    private const val TIMEOUT_MS = 10_000
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
        .readTimeout(TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
        .build()

    // Возвращает список готовых proxy-URL из Hiddify-подписки
    suspend fun fetch(subscriptionUrl: String): List<String> = withContext(Dispatchers.IO) {
        val raw = httpGet(subscriptionUrl)
            ?: return@withContext emptyList<String>()

        parseResponse(raw).also { Log.d(TAG, "Fetched ${it.size} servers from subscription") }
    }

    internal fun parseResponse(raw: String): List<String> {
        val body = raw.trim().removePrefix("\uFEFF").trimStart()
        val text = tryBase64Decode(body) ?: body
        return when {
            text.startsWith("[") || text.startsWith("{") -> try {
                val configs = if (text.startsWith("[")) JSONArray(text)
                else JSONArray().put(JSONObject(text))
                buildList {
                    for (index in 0 until configs.length()) {
                        val config = configs.optJSONObject(index) ?: continue
                        val outbounds = config.optJSONArray("outbounds") ?: continue
                        for (outboundIndex in 0 until outbounds.length()) {
                            val outbound = outbounds.optJSONObject(outboundIndex) ?: continue
                            val name = config.optString("remarks")
                            val url = parseXrayHysteria2(outbound, name)
                                ?: XrayProfile.fromOutbound(outbound, name)
                            if (url != null) add(url)
                        }
                    }
                }
            } catch (_: JSONException) {
                emptyList()
            }
            else -> text.lineSequence()
                .map { it.trim() }
                .filter { VpnProtocol.isHiddifyUrl(it) }
                .toList()
        }
    }

    private fun parseXrayHysteria2(outbound: JSONObject, name: String): String? {
        if (outbound.optString("protocol") != "hysteria") return null
        val settings = outbound.optJSONObject("settings") ?: return null
        val stream = outbound.optJSONObject("streamSettings") ?: return null
        if (stream.optString("security") != "tls") return null
        val hysteria = stream.optJSONObject("hysteriaSettings") ?: return null
        if (hysteria.optInt("version", settings.optInt("version")) != 2) return null
        val password = hysteria.optString("auth").takeIf { it.isNotEmpty() } ?: return null
        val server = settings.optJSONArray("vnext")?.optJSONObject(0)
        val host = settings.optString("address").ifBlank { server?.optString("address").orEmpty() }
        val port = settings.optInt("port", server?.optInt("port") ?: 0)
        if (host.isBlank() || port !in 1..65535) return null
        val authorityHost = if (host.contains(':') && !host.startsWith("[")) "[$host]" else host
        val tls = stream.optJSONObject("tlsSettings")
        return Uri.Builder()
            .scheme("hysteria2")
            .encodedAuthority("${Uri.encode(password)}@$authorityHost:$port")
            .apply {
                tls?.optString("serverName")?.takeIf { it.isNotBlank() }?.let {
                    appendQueryParameter("sni", it)
                }
                if (tls?.optBoolean("allowInsecure") == true) {
                    appendQueryParameter("insecure", "1")
                }
                if (name.isNotBlank()) fragment(name)
            }
            .build()
            .toString()
    }

    internal fun httpGet(urlStr: String): String? {
        return try {
            // Some providers set a cookie before redirecting back to the subscription URL.
            val client = httpClient.newBuilder().cookieJar(SubscriptionCookies()).build()
            val request = Request.Builder().url(urlStr)
                .header("User-Agent", "Android")
                .header("Accept", "*/*")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "Subscription HTTP status: ${response.code}")
                    null
                } else {
                    response.body?.string()
                }
            }
        } catch (e: IOException) {
            Log.w(TAG, "Subscription request failed: ${e.javaClass.simpleName}")
            null
        } catch (_: IllegalArgumentException) {
            Log.w(TAG, "Invalid subscription URL")
            null
        }
    }

    private class SubscriptionCookies : CookieJar {
        private val stored = mutableListOf<Cookie>()

        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val now = System.currentTimeMillis()
            for (cookie in cookies) {
                stored.removeAll {
                    it.name == cookie.name && it.domain == cookie.domain && it.path == cookie.path
                }
                if (cookie.expiresAt > now) stored.add(cookie)
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val now = System.currentTimeMillis()
            stored.removeAll { it.expiresAt <= now }
            return stored.filter { it.matches(url) }.sortedByDescending { it.path.length }
        }
    }

    private fun tryBase64Decode(input: String): String? {
        return try {
            val bytes = Base64.decode(input, Base64.DEFAULT)
            val decoded = String(bytes, Charsets.UTF_8)
            // Считаем base64-декодированным только если там есть proxy-схемы
            if (decoded.contains("://")) decoded else null
        } catch (e: Exception) {
            null
        }
    }
}
