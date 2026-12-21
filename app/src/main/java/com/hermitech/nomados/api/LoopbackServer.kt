package com.hermitech.nomados.api

import android.util.Log
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.util.UUID
import java.util.concurrent.Executors

/**
 * The NOMAD OS API on this phone only: MCP over HTTP (JSON responses) at 127.0.0.1:<port>/mcp.
 * It never listens on Wi-Fi or mobile data. Apps on the phone, such as CortexBoard, reach it
 * directly; a computer reaches it with `adb forward tcp:8791 tcp:8791`. Every request needs a
 * client's bearer token, and each client sees only the tools its switches allow.
 */
class LoopbackServer(private val api: NomadApi, private val config: () -> ApiConfig) {
    @Volatile private var socket: ServerSocket? = null
    private val pool = Executors.newFixedThreadPool(4)
    private val session = UUID.randomUUID().toString()
    val running: Boolean get() = socket?.isClosed == false
    @Volatile var lastError: String? = null; private set

    @Synchronized fun start(port: Int) {
        stop()
        try {
            val ss = ServerSocket(port, 16, InetAddress.getByName("127.0.0.1"))
            socket = ss
            lastError = null
            Thread({
                while (!ss.isClosed) {
                    val s = try { ss.accept() } catch (_: Exception) { break }
                    pool.execute { runCatching { handle(s) }.onFailure { Log.w(TAG, "request: ${it.message}") } }
                }
            }, "nomad-api").apply { isDaemon = true }.start()
        } catch (e: Exception) {
            lastError = "Port $port: ${e.message}"
            throw e
        }
    }

    @Synchronized fun stop() { runCatching { socket?.close() }; socket = null }

    private fun handle(sock: Socket) = sock.use { s ->
        s.soTimeout = 30_000
        val input = BufferedInputStream(s.getInputStream())
        val out = s.getOutputStream()
        val head = readHead(input) ?: return respond(out, 400, "bad request")
        if (head.path == "/health" && head.method == "GET") return respond(out, 200, """{"status":"ok","server":"nomad-os"}""", "application/json")
        if (head.path != "/mcp") return respond(out, 404, "not found")
        if (!originAllowed(head.headers["origin"])) return respond(out, 403, "origin not allowed")
        val client = bearer(head.headers["authorization"])?.let { config().clientFor(it) }
            ?: return respond(out, 401, """{"error":"unauthorized"}""", "application/json", "WWW-Authenticate: Bearer\r\n")
        when (head.method) {
            "DELETE" -> return respond(out, 204, "")
            "POST" -> Unit
            else -> return respond(out, 405, "method not allowed", extra = "Allow: POST, DELETE\r\n")
        }
        val len = head.headers["content-length"]?.toIntOrNull() ?: return respond(out, 411, "Content-Length required")
        if (len <= 0 || len > MAX_BODY) return respond(out, 413, "body must be 1 byte to 1 MB")
        val body = ByteArray(len)
        var read = 0
        while (read < len) { val n = input.read(body, read, len - read); if (n < 0) return respond(out, 400, "body ended early"); read += n }
        val rpc = runCatching { JSONObject(String(body, Charsets.UTF_8)) }.getOrNull()
            ?: return respond(out, 400, """{"jsonrpc":"2.0","id":null,"error":{"code":-32700,"message":"parse error"}}""", "application/json")
        val res = try { runBlocking { api.handle(rpc, client) } } catch (e: Exception) {
            JSONObject().put("jsonrpc", "2.0").put("id", rpc.opt("id")).put("error", JSONObject().put("code", -32603).put("message", e.message ?: "internal error"))
        }
        if (res == null) respond(out, 202, "", extra = "Mcp-Session-Id: $session\r\n") else respond(out, 200, res.toString(), "application/json", "Mcp-Session-Id: $session\r\n")
    }

    private data class Head(val method: String, val path: String, val headers: Map<String, String>)

    private fun readHead(input: InputStream): Head? {
        val first = line(input) ?: return null
        val parts = first.split(' ')
        if (parts.size < 3 || !parts[2].startsWith("HTTP/1.")) return null
        val headers = HashMap<String, String>()
        repeat(64) {
            val l = line(input) ?: return null
            if (l.isEmpty()) return Head(parts[0].uppercase(), parts[1].substringBefore('?'), headers)
            val i = l.indexOf(':')
            if (i > 0) headers[l.substring(0, i).trim().lowercase()] = l.substring(i + 1).trim()
        }
        return null
    }

    private fun line(input: InputStream): String? {
        val buf = ByteArrayOutputStream()
        var n = 0
        while (true) {
            val b = input.read()
            if (b < 0) return if (buf.size() == 0) null else buf.toString("UTF-8")
            if (++n > 8194) return null
            if (b == '\n'.code) return buf.toString("UTF-8")
            if (b != '\r'.code) buf.write(b)
        }
    }

    private fun respond(out: OutputStream, code: Int, body: String, type: String = "text/plain", extra: String = "") {
        val bytes = body.toByteArray()
        val reason = mapOf(200 to "OK", 202 to "Accepted", 204 to "No Content", 400 to "Bad Request", 401 to "Unauthorized", 403 to "Forbidden", 404 to "Not Found", 405 to "Method Not Allowed", 411 to "Length Required", 413 to "Payload Too Large")[code] ?: "Error"
        out.write("HTTP/1.1 $code $reason\r\nContent-Type: $type\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n$extra\r\n".toByteArray())
        out.write(bytes); out.flush()
    }

    companion object {
        private const val TAG = "NomadApi"
        const val MAX_BODY = 1 shl 20

        fun bearer(h: String?): String? = h?.trim()?.takeIf { it.length > 7 && it.substring(0, 7).equals("bearer ", true) }?.substring(7)?.trim()?.ifEmpty { null }

        /** Blocks DNS rebinding: a browser may call only from a loopback page; tools without Origin are fine. */
        fun originAllowed(origin: String?): Boolean {
            if (origin.isNullOrBlank()) return true
            val host = runCatching { URI(origin.trim()).host }.getOrNull()?.lowercase() ?: return false
            return host == "127.0.0.1" || host == "localhost" || host == "[::1]" || host == "::1"
        }
    }
}
