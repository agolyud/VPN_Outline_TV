package app.android.outlinevpntv.domain

import android.util.Log
import app.android.outlinevpntv.data.model.VpnProtocol
import app.android.outlinevpntv.data.remote.ParseUrlHiddify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL

object PingHelper {

    private const val TAG = "PingHelper"
    private const val TIMEOUT_MS = 3000

    data class PingResult(val url: String, val pingMs: Long) {
        val isReachable: Boolean get() = pingMs != Long.MAX_VALUE
    }

    suspend fun pingHost(host: String, port: Int): Long = tcpPing(host, port)

    private suspend fun tcpPing(host: String, port: Int): Long = withContext(Dispatchers.IO) {
        try {
            val address = InetAddress.getByName(host) // DNS вне таймера
            val start = System.currentTimeMillis()
            withTimeoutOrNull(TIMEOUT_MS.toLong()) {
                Socket().use { it.connect(InetSocketAddress(address, port), TIMEOUT_MS) }
                    (System.currentTimeMillis() - start).coerceAtLeast(1)
            } ?: Long.MAX_VALUE
        } catch (e: Exception) {
            Long.MAX_VALUE
        }
    }

    // UDP-протоколы: TCP-пинг недоступен, показываем их с условным пингом
    private val UDP_PROTOCOLS = setOf("hysteria2", "hy2", "tuic")
    private const val UDP_FALLBACK_PING_MS = 9999L

    private fun isUdpProtocol(url: String): Boolean {
        val scheme = url.substringBefore("://").lowercase()
        return scheme in UDP_PROTOCOLS
    }

    suspend fun pingAll(urls: List<String>): List<PingResult> = coroutineScope {
        urls.map { url ->
            async {
                if (!ParseUrlHiddify.isTransportSupported(url)) {
                    Log.d(TAG, "Skipping unsupported transport")
                    return@async PingResult(url, Long.MAX_VALUE)
                }
                val (host, port) = ParseUrlHiddify.extractEndpoint(url)
                    ?: return@async PingResult(url, Long.MAX_VALUE)
                val ping = tcpPing(host, port)
                if (ping == Long.MAX_VALUE && isUdpProtocol(url)) {
                    // UDP-протокол — TCP недоступен, включаем в список с условным пингом
                    Log.d(TAG, "$host:$port = UDP protocol, no TCP ping")
                    PingResult(url, UDP_FALLBACK_PING_MS)
                } else {
                    PingResult(url, ping).also {
                        Log.d(TAG, "$host:$port = ${if (it.isReachable) "${ping}ms" else "unreachable"}")
                    }
                }
            }
        }.map { it.await() }
    }

    // Разбивает строку на отдельные URL Hiddify (поддержка многострочного ввода)
    fun extractHiddifyUrls(input: String): List<String> =
        input.lines()
            .map { it.trim() }
            .filter { VpnProtocol.isHiddifyUrl(it) }

    /**
     * Проверяет реальную передачу трафика через HTTP-запрос.
     * Возвращает true если HTTP-ответ получен успешно.
     * Используется после подключения VPN чтобы убедиться что пакеты реально идут.
     */
    suspend fun httpCheck(timeoutMs: Int = 5000): Boolean = withContext(Dispatchers.IO) {
        try {
            val conn = URL("https://connectivitycheck.gstatic.com/generate_204")
                .openConnection() as HttpURLConnection
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.instanceFollowRedirects = false
            val code = conn.responseCode
            conn.disconnect()
            val ok = code == 204 || code == 200
            Log.d(TAG, "HTTP check: $code → ${if (ok) "OK" else "FAIL"}")
            ok
        } catch (e: Exception) {
            Log.d(TAG, "HTTP check failed: ${e.message}")
            false
        }
    }

    // Placeholder-ответ от серверов когда ключ недействителен (host=0.0.0.0, UUID=нули и т.п.)
    private fun isPlaceholderUrl(url: String): Boolean {
        val host = ParseUrlHiddify.extractHost(url)
        return host == "0.0.0.0" || host == "127.0.0.1" || host.isNullOrEmpty()
    }

    suspend fun selectBest(urls: List<String>): String? {
        if (urls.isEmpty()) return null
        val supported = urls.filter { ParseUrlHiddify.isTransportSupported(it) && !isPlaceholderUrl(it) }
        if (supported.isEmpty()) return null
        if (supported.size == 1) return supported.first()
        val results = pingAll(supported)
        val best = results.filter { it.isReachable }.minByOrNull { it.pingMs }
            ?: results.minByOrNull { it.pingMs }
        Log.d(TAG, "Best server ping: ${best?.pingMs}ms")
        return best?.url
    }
}
