package app.android.outlinevpntv.data.remote

import android.util.Log
import app.android.outlinevpntv.data.preferences.PreferencesManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetAddress

interface ServerIconProvider {
    suspend fun icon(serverHost: String): String?

    class FlagsApiDotCom(
        private val ipCountryCodeProvider: IpCountryCodeProvider,
        private val preferencesManager: PreferencesManager
    ) : ServerIconProvider {

        override suspend fun icon(serverHost: String): String? = withContext(Dispatchers.IO) {
            if (serverHost.isBlank()) return@withContext null

            val savedFlagUrl = preferencesManager.getFlagUrl(serverHost)
            if (savedFlagUrl != null) {
                Log.d(TAG, "Cache hit for $serverHost: $savedFlagUrl")
                return@withContext savedFlagUrl
            }

            // Determine the IP to look up
            val lookupTarget: String = when {
                isValidIp(serverHost) -> {
                    serverHost
                }
                else -> {
                    // Try to extract embedded IP from domain (sslip.io, nip.io, etc.)
                    val embeddedIp = extractEmbeddedIp(serverHost)
                    if (embeddedIp != null) {
                        Log.d(TAG, "Extracted embedded IP $embeddedIp from $serverHost")
                        embeddedIp
                    } else {
                        // Try DNS resolution
                        val resolved = runCatching {
                            InetAddress.getByName(serverHost).hostAddress
                        }.getOrNull()
                        when {
                            resolved == null -> {
                                Log.w(TAG, "DNS resolution failed for $serverHost, trying hostname directly")
                                serverHost // fallback: pass hostname to APIs (ipinfo.io supports it)
                            }
                            isFakeVpnIp(resolved) -> {
                                Log.w(TAG, "DNS returned fake VPN IP $resolved for $serverHost, using hostname")
                                serverHost // VPN fake IP — pass hostname directly to APIs
                            }
                            else -> resolved
                        }
                    }
                }
            }

            if (lookupTarget == "127.0.0.1" || lookupTarget == "0.0.0.0") {
                Log.w(TAG, "Skipping local address: $lookupTarget")
                return@withContext null
            }

            Log.d(TAG, "Looking up country for: $lookupTarget")
            val countryCode = ipCountryCodeProvider.countryCode(lookupTarget)
            if (countryCode.isNullOrBlank()) {
                Log.e(TAG, "No country code found for $lookupTarget")
                return@withContext null
            }

            val serverIconUrl = API_URL.format(countryCode.uppercase())
            Log.d(TAG, "Flag URL for $serverHost: $serverIconUrl")
            preferencesManager.saveFlagUrl(serverHost, serverIconUrl)
            return@withContext serverIconUrl
        }

        companion object {
            private const val TAG = "ServerIconProvider"
            private const val API_URL = "https://flagsapi.com/%s/flat/64.png"

            private fun isValidIp(host: String): Boolean {
                val parts = host.split(".")
                if (parts.size != 4) return false
                return parts.all { it.toIntOrNull()?.let { n -> n in 0..255 } == true }
            }

            /**
             * Extracts an IP address embedded in a domain name.
             * Handles formats like: 5.206.227.112.sslip.io, 1-2-3-4.nip.io
             */
            private fun extractEmbeddedIp(hostname: String): String? {
                val regex = Regex("""(\d{1,3})[.\-](\d{1,3})[.\-](\d{1,3})[.\-](\d{1,3})""")
                val match = regex.find(hostname) ?: return null
                val (a, b, c, d) = match.destructured
                val parts = listOf(a, b, c, d).map { it.toIntOrNull() ?: return null }
                if (parts.any { it !in 0..255 }) return null
                return "${parts[0]}.${parts[1]}.${parts[2]}.${parts[3]}"
            }

            /**
             * Returns true for 198.18.0.0/15 — reserved range used by sing-box fake DNS.
             */
            private fun isFakeVpnIp(ip: String): Boolean {
                val first = ip.substringBefore(".").toIntOrNull() ?: return false
                val second = ip.substringAfter(".").substringBefore(".").toIntOrNull() ?: return false
                return first == 198 && second in 18..19
            }
        }
    }
}
