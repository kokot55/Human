package com.humanai.brainbridge

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * HTTPS-only client for the private HUMAN relay.
 *
 * The relay, not this Android app, owns the OpenAI API credential.
 * Device credentials must be supplied by a Keystore-backed store and must
 * never be written to logs or source code.
 */
object OnlineChatClient {
    data class Reply(val text: String, val requestId: String?)

    suspend fun send(
        relayBaseUrl: String,
        deviceCredential: String,
        message: String
    ): Reply = withContext(Dispatchers.IO) {
        require(relayBaseUrl.startsWith("https://", ignoreCase = true)) {
            "Online režim vyžaduje HTTPS adresu relay serveru."
        }
        require(deviceCredential.isNotBlank()) {
            "Zařízení není spárováno s online relay serverem."
        }
        require(message.isNotBlank() && message.length <= 12000) {
            "Zpráva je prázdná nebo překračuje limit 12 000 znaků."
        }

        val base = relayBaseUrl.trim().trimEnd('/')
        val connection = (URL("$base/v1/chat").openConnection() as HttpURLConnection)
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 12_000
            connection.readTimeout = 45_000
            connection.doOutput = true
            connection.useCaches = false
            connection.setRequestProperty("Authorization", "Bearer $deviceCredential")
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")

            val payload = JSONObject().put("message", message).put("store", false)
            connection.outputStream.use {
                it.write(payload.toString().toByteArray(Charsets.UTF_8))
            }

            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText().take(64_000) }.orEmpty()
            if (status !in 200..299) {
                val safeMessage = when (status) {
                    401 -> "Online relay odmítl přihlašovací údaj zařízení (HTTP 401)."
                    403 -> "Zařízení nemá oprávnění k online AI (HTTP 403)."
                    429 -> "Online služba dočasně dosáhla limitu požadavků (HTTP 429)."
                    in 500..599 -> "Online relay nebo AI služba má dočasnou chybu (HTTP $status)."
                    else -> "Online požadavek selhal (HTTP $status)."
                }
                throw IllegalStateException(safeMessage)
            }

            val json = JSONObject(body)
            val text = json.optString("response").ifBlank { json.optString("text") }
            require(text.isNotBlank()) { "Online relay vrátil prázdnou odpověď." }
            Reply(text, json.optString("request_id").ifBlank { null })
        } finally {
            connection.disconnect()
        }
    }
}
