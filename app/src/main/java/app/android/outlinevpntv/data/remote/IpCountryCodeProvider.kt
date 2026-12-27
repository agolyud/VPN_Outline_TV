package app.android.outlinevpntv.data.remote

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

interface IpCountryCodeProvider {
    suspend fun countryCode(serverIp: String): String?

    /** Пробует провайдеры по порядку, возвращает первый успешный результат */
    class WithFallback(private val providers: List<IpCountryCodeProvider>) : IpCountryCodeProvider {
        override suspend fun countryCode(serverIp: String): String? {
            for (provider in providers) {
                val code = runCatching { provider.countryCode(serverIp) }
                    .onFailure { Log.w("IpCountryCodeProvider", "${provider::class.simpleName} failed", it) }
                    .getOrNull()
                if (!code.isNullOrBlank()) {
                    Log.d("IpCountryCodeProvider", "${provider::class.simpleName} returned: $code")
                    return code
                }
            }
            Log.e("IpCountryCodeProvider", "All providers failed for $serverIp")
            return null
        }
    }

    /** api.country.is — поле country */
    class CountryIsDotApi(private val fetch: RemoteJSONFetch) : IpCountryCodeProvider {
        override suspend fun countryCode(serverIp: String): String? = withContext(Dispatchers.IO) {
            val response = runCatching { fetch.fetch(API_URL.format(serverIp)) }
            if (response.isFailure) {
                Log.w("CountryIsDotApi", "fetch failed: ${response.exceptionOrNull()?.message}")
                return@withContext null
            }
            val json = JSONObject(response.getOrThrow())
            return@withContext if (json.has("country")) json.getString("country") else null
        }

        companion object {
            private const val API_URL = "https://api.country.is/%s"
        }
    }

    /** ifconfig.co — поле country_iso */
    class IfConfigDotCo(private val fetch: RemoteJSONFetch) : IpCountryCodeProvider {
        override suspend fun countryCode(serverIp: String): String? = withContext(Dispatchers.IO) {
            val response = runCatching { fetch.fetch(API_URL.format(serverIp)) }
            if (response.isFailure) {
                Log.w("IfConfigDotCo", "fetch failed: ${response.exceptionOrNull()?.message}")
                return@withContext null
            }
            val json = JSONObject(response.getOrThrow())
            return@withContext if (json.has("country_iso")) json.getString("country_iso") else null
        }

        companion object {
            private const val API_URL = "https://ifconfig.co/json?ip=%s"
        }
    }

    /** ipinfo.io — поле country */
    class IpInfoDotIo(private val fetch: RemoteJSONFetch) : IpCountryCodeProvider {
        override suspend fun countryCode(serverIp: String): String? = withContext(Dispatchers.IO) {
            val response = runCatching { fetch.fetch(API_URL.format(serverIp)) }
            if (response.isFailure) {
                Log.w("IpInfoDotIo", "fetch failed: ${response.exceptionOrNull()?.message}")
                return@withContext null
            }
            val json = JSONObject(response.getOrThrow())
            return@withContext if (json.has("country")) json.getString("country") else null
        }

        companion object {
            private const val API_URL = "https://ipinfo.io/%s/json"
        }
    }

    /** ipapi.co — поле country_code */
    class IpApiDotCo(private val fetch: RemoteJSONFetch) : IpCountryCodeProvider {
        override suspend fun countryCode(serverIp: String): String? = withContext(Dispatchers.IO) {
            val response = runCatching { fetch.fetch(API_URL.format(serverIp)) }
            if (response.isFailure) {
                Log.w("IpApiDotCo", "fetch failed: ${response.exceptionOrNull()?.message}")
                return@withContext null
            }
            val json = JSONObject(response.getOrThrow())
            return@withContext if (json.has("country_code")) json.getString("country_code") else null
        }

        companion object {
            private const val API_URL = "https://ipapi.co/%s/json/"
        }
    }
}
