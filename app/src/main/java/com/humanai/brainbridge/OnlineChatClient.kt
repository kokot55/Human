package com.humanai.brainbridge

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object OnlineChatClient {
    data class Reply(val text: String, val requestId: String?)
    fun interface Callback { fun onComplete(reply: Reply?, error: String?) }

    fun sendAsync(relayBaseUrl: String, deviceCredential: String, message: String, callback: Callback) {
        CoroutineScope(SupervisorJob() + Dispatchers.Main).launch {
            try { callback.onComplete(send(relayBaseUrl, deviceCredential, message), null) }
            catch (e: Exception) { callback.onComplete(null, e.message ?: "Neznámá chyba online připojení.") }
        }
    }

    private suspend fun send(relayBaseUrl: String, deviceCredential: String, message: String): Reply =
        withContext(Dispatchers.IO) {
            require(relayBaseUrl.startsWith("https://", ignoreCase = true)) { "Online režim vyžaduje HTTPS adresu relay serveru." }
            require(deviceCredential.isNotBlank()) { "Zařízení není spárováno s online relay serverem." }
            require(message.isNotBlank() && message.length <= 12000) { "Zpráva je prázdná nebo překračuje limit 12 000 znaků." }
            val connection = URL(relayBaseUrl.trim().trimEnd('/') + "/v1/chat").openConnection() as HttpURLConnection
            try {
                connection.requestMethod = "POST"
                connection.connectTimeout = 12000
                connection.readTimeout = 60000
                connection.doOutput = true
                connection.useCaches = false
                connection.setRequestProperty("Authorization", "Bearer $deviceCredential")
                connection.setRequestProperty("Accept", "application/json")
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                val payload = JSONObject().put("message", message).put("store", false)
                connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText().take(64000) }.orEmpty()
                if (status !in 200..299) {
                    val json = try { JSONObject(body) } catch (_: Exception) { JSONObject() }
                    val upstreamCode = json.optString("code").takeIf { it.isNotBlank() && it != "null" }
                    val upstreamType = json.optString("type").takeIf { it.isNotBlank() && it != "null" }
                    val upstreamStatus = if (json.has("status")) json.optInt("status") else 0
                    val details = buildString {
                        if (upstreamStatus > 0) append("OpenAI HTTP ").append(upstreamStatus)
                        if (upstreamCode != null) { if (isNotEmpty()) append("; "); append("code=").append(upstreamCode) }
                        if (upstreamType != null) { if (isNotEmpty()) append("; "); append("type=").append(upstreamType) }
                    }
                    val error = when (status) {
                        401 -> "Cloudflare odmítl DEVICE_TOKEN (HTTP 401)."
                        403 -> "Cloudflare zakázal přístup (HTTP 403)."
                        429 -> "Příliš mnoho požadavků (HTTP 429)."
                        502 -> "OpenAI API požadavek selhal (HTTP 502)." + if (details.isNotBlank()) " $details" else ""
                        503 -> "Na Workeru chybí OPENAI_API_KEY nebo konfigurace modelu (HTTP 503)."
                        else -> "Online požadavek selhal (HTTP $status): " + json.optString("error")
                    }
                    throw IllegalStateException(error)
                }
                val json = JSONObject(body)
                val answer = json.optString("response").ifBlank { json.optString("text") }
                require(answer.isNotBlank()) { "Online relay vrátil prázdnou odpověď." }
                Reply(answer, json.optString("request_id").takeIf { it.isNotBlank() })
            } finally { connection.disconnect() }
        }
}
