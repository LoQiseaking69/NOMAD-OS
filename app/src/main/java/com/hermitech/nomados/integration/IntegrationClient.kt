package com.hermitech.nomados.integration

import com.hermitech.nomados.data.AccountConnectionEntity
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Thin API boundary for user-owned finance and operations gateways.
 * Android stores only a Keystore alias; credentials are resolved at request time.
 * The gateway owns provider-specific schemas and must return JSON with explicit freshness.
 */
class IntegrationClient(private val credentialProvider: (String?) -> String? = { null }) {
    fun health(connection: AccountConnectionEntity): Result<String> = runCatching {
        val body = request(connection, "/health")
        JSONObject(body).optString("status", "ok")
    }

    fun sync(connection: AccountConnectionEntity, cursor: String?): Result<SyncResult> = runCatching {
        val path = "/stream/snapshot" + (cursor?.let { "?cursor=${URLEncoder.encode(it, "UTF-8")}" } ?: "")
        val json = JSONObject(request(connection, path))
        SyncResult(
            cursor = json.optString("nextCursor").ifBlank { cursor },
            eventsJson = json.optJSONArray("events")?.toString() ?: "[]"
        )
    }

    /** Explicit operation boundary for user-approved routine actions. */
    fun runRoutine(connection: AccountConnectionEntity, operation: String, params: JSONObject): Result<String> = runCatching {
        require(operation.matches(Regex("[a-zA-Z0-9._-]{1,80}"))) { "Invalid routine operation" }
        customMcpCall(connection, "routine.$operation", params).getOrThrow()
    }

    fun customMcpCall(connection: AccountConnectionEntity, method: String, params: JSONObject): Result<String> = runCatching {
        val body = JSONObject().put("jsonrpc", "2.0").put("id", System.currentTimeMillis())
            .put("method", method).put("params", params)
        request(connection, "/mcp", "POST", body.toString())
    }

    private fun request(connection: AccountConnectionEntity, path: String, method: String = "GET", body: String? = null): String {
        val endpoint = connection.endpoint.trim()
        require(endpoint.startsWith("https://")) { "Configure an HTTPS gateway endpoint first" }
        val url = URL(endpoint.trimEnd('/') + path)
        val c = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/json")
            credentialProvider(connection.credentialAlias)?.let { setRequestProperty("Authorization", "Bearer $it") }
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
        }
        c.connect()
        if (body != null) c.outputStream.use { it.write(body.toByteArray()) }
        val response = if (c.responseCode in 200..299) c.inputStream else c.errorStream
        val text = response?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (c.responseCode !in 200..299) error("${c.responseCode}: ${text.take(300)}")
        return text
    }

    data class SyncResult(val cursor: String?, val eventsJson: String)
}
