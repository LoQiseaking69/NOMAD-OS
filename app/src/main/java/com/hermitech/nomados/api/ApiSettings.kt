package com.hermitech.nomados.api

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.security.SecureRandom

/**
 * What the local API may do. Each NOMAD OS area has its own read and write switch, so CortexBoard
 * can read finance without being able to record a transaction, and the wealth desk agents can file
 * proposals without touching travel. The emergency packet, which gathers personal details in one
 * place, has its own switch and starts off.
 */
enum class ApiArea(val label: String, val blurb: String) {
    OVERVIEW("Command", "Balances, runway, deadlines and the current stay"),
    FINANCE("Finance", "Transactions, budgets, recurring income, exchange rates, profile"),
    TRAVEL("Travel", "Destinations, cost estimates and the itinerary"),
    COMPLY("Comply", "Immigration and tax rules, stay checks, tax-residency days"),
    SAFETY("Safety", "Insurance, health, connectivity and contacts; document list (never file contents)"),
    REMINDERS("Reminders", "Your reminders and the ones NOMAD OS works out"),
    INTEGRATIONS("Integrations", "Gateway connections, synced events and the audit log"),
    ARBITRAGE("Arbitrage", "Opportunities and their scores; approvals stay in the app"),
    WEALTH("Wealth desk", "The wealth-strategy agents: their briefs, notes and proposals"),
}

data class ApiConfig(
    val enabled: Boolean = false,
    val port: Int = DEFAULT_PORT,
    /** One token per client, so every call is logged under who made it. */
    val tokens: Map<String, String> = emptyMap(),
    val read: Set<ApiArea> = ApiArea.entries.toSet(),
    val write: Set<ApiArea> = emptySet(),
    val emergencyPacket: Boolean = false,
    /** Keep the API running with a notification while NOMAD OS is in the background. */
    val background: Boolean = true,
) {
    fun clientFor(token: String): String? = tokens.entries.firstOrNull { java.security.MessageDigest.isEqual(it.value.toByteArray(), token.toByteArray()) }?.key
    fun mcpUrl(): String = "http://127.0.0.1:$port/mcp"

    companion object {
        const val DEFAULT_PORT = 8791
        /** The clients NOMAD OS knows. Wealth desk agents use their role id as client name. */
        const val CORTEXBOARD = "cortexboard"
    }
}

class ApiSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("nomad_api", Context.MODE_PRIVATE)
    private val _config = MutableStateFlow(load())
    val config: StateFlow<ApiConfig> = _config

    fun update(change: (ApiConfig) -> ApiConfig) {
        val next = change(_config.value)
        require(next.port in 1024..65535) { "Port must be between 1024 and 65535" }
        save(next)
        _config.value = next
    }

    /** Makes a new token for [client], replacing its old one, and returns it. */
    fun issueToken(client: String): String {
        val token = newToken()
        update { it.copy(tokens = it.tokens + (client to token)) }
        return token
    }

    fun revoke(client: String) = update { it.copy(tokens = it.tokens - client) }

    private fun load(): ApiConfig = ApiConfig(
        enabled = prefs.getBoolean("enabled", false),
        port = prefs.getInt("port", ApiConfig.DEFAULT_PORT),
        tokens = prefs.getStringSet("tokens", emptySet())!!.mapNotNull { e -> e.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap(),
        read = areas(prefs.getStringSet("read", null), ApiArea.entries.toSet()),
        write = areas(prefs.getStringSet("write", null), emptySet()),
        emergencyPacket = prefs.getBoolean("packet", false),
        background = prefs.getBoolean("background", true),
    )

    private fun save(c: ApiConfig) {
        prefs.edit()
            .putBoolean("enabled", c.enabled).putInt("port", c.port)
            .putStringSet("tokens", c.tokens.map { "${it.key}=${it.value}" }.toSet())
            .putStringSet("read", c.read.map { it.name }.toSet()).putStringSet("write", c.write.map { it.name }.toSet())
            .putBoolean("packet", c.emergencyPacket).putBoolean("background", c.background)
            .apply()
    }

    private fun areas(names: Set<String>?, default: Set<ApiArea>): Set<ApiArea> =
        names?.mapNotNull { n -> ApiArea.entries.firstOrNull { it.name == n } }?.toSet() ?: default

    companion object {
        @Volatile private var instance: ApiSettings? = null
        fun get(context: Context): ApiSettings = instance ?: synchronized(this) { instance ?: ApiSettings(context).also { instance = it } }

        fun newToken(): String = ByteArray(32).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
    }
}
