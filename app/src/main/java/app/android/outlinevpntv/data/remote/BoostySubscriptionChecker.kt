package app.android.outlinevpntv.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object BoostySubscriptionChecker {

    private const val SERVER_URL = "https://subscriptions.alexgolyud.workers.dev"

    sealed class CheckResult {
        data class Active(val token: String) : CheckResult()
        object Inactive : CheckResult()
        data class Error(val message: String) : CheckResult()
    }

    suspend fun checkEmail(email: String): CheckResult = withContext(Dispatchers.IO) {
        try {
            val url = URL("$SERVER_URL/check")
            val connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "POST"
            connection.setRequestProperty("Content-Type", "application/json")
            connection.doOutput = true
            connection.connectTimeout = 15_000
            connection.readTimeout = 15_000

            val body = """{"email":"${email.trim().lowercase()}"}"""
            OutputStreamWriter(connection.outputStream).use { it.write(body) }

            val responseCode = connection.responseCode
            val responseText = if (responseCode == HttpURLConnection.HTTP_OK) {
                connection.inputStream.bufferedReader().use { it.readText() }
            } else {
                connection.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
            }

            val json = JSONObject(responseText)
            when {
                json.optBoolean("active") && json.has("token") ->
                    CheckResult.Active(json.getString("token"))
                json.has("error") ->
                    CheckResult.Error(json.getString("error"))
                else ->
                    CheckResult.Inactive
            }
        } catch (e: Exception) {
            CheckResult.Error(e.message ?: "Ошибка соединения")
        }
    }

    suspend fun verifyToken(token: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val url = URL("$SERVER_URL/verify?token=$token")
            val connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "GET"
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000

            if (connection.responseCode != HttpURLConnection.HTTP_OK) return@withContext false

            val responseText = connection.inputStream.bufferedReader().use { it.readText() }
            JSONObject(responseText).optBoolean("active")
        } catch (e: Exception) {
            false
        }
    }
}
