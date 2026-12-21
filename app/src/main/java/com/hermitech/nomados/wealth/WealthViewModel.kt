package com.hermitech.nomados.wealth

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hermitech.nomados.api.ApiArea
import com.hermitech.nomados.api.ApiConfig
import com.hermitech.nomados.api.ApiSettings
import com.hermitech.nomados.api.NomadApiService
import com.hermitech.nomados.data.IntegrationAuditEntity
import com.hermitech.nomados.data.NomadDatabase
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONArray

/** The Agents tab: the local API's settings and the wealth desk. */
class WealthViewModel(app: Application) : AndroidViewModel(app) {
    private val db = NomadDatabase.get(app)
    private val wealth = db.wealthDao()
    private val dao = db.nomadDao()
    val settings = ApiSettings.get(app)
    val config: StateFlow<ApiConfig> = settings.config
    val status = NomadApiService.status
    val agents = wealth.observeAgents().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val notes = wealth.observeNotes().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val proposals = wealth.observeProposals().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val apiCalls = dao.observeAudit().map { list -> list.filter { it.actor.startsWith("API:") }.take(40) }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init { viewModelScope.launch { seedAgents(app) } }

    /** Adds any desk agent that ships with the app and isn't saved yet. Saved ones keep their edits. */
    private suspend fun seedAgents(app: Application) {
        runCatching {
            val index = JSONArray(app.assets.open("wealth/agents.json").bufferedReader().use { it.readText() })
            val list = (0 until index.length()).map { i ->
                val o = index.getJSONObject(i)
                val id = o.getString("id")
                WealthAgentEntity(id, o.getString("title"), o.getString("focus"), app.assets.open("wealth/$id.md").bufferedReader().use { it.readText() })
            }
            wealth.insertAgentsIfMissing(list)
        }
    }

    // ---- API settings
    fun setEnabled(on: Boolean) = change { it.copy(enabled = on) }
    fun setBackground(on: Boolean) = change { it.copy(background = on) }
    fun setPacket(on: Boolean) = change { it.copy(emergencyPacket = on) }
    fun setRead(area: ApiArea, on: Boolean) = change { it.copy(read = if (on) it.read + area else it.read - area, write = if (on) it.write else it.write - area) }
    fun setWrite(area: ApiArea, on: Boolean) = change { it.copy(write = if (on) it.write + area else it.write - area, read = if (on) it.read + area else it.read) }
    fun setPort(text: String): String? {
        val port = text.trim().toIntOrNull() ?: return "Enter a port number"
        if (port !in 1024..65535) return "Port must be between 1024 and 65535"
        change { it.copy(port = port) }
        return null
    }

    /** A new token for [client]; the old one stops working at once. */
    fun issueToken(client: String): String {
        val token = settings.issueToken(client)
        audit("API_TOKEN_ISSUED", client, "Issued in the app.")
        NomadApiService.sync(getApplication())
        return token
    }

    fun revoke(client: String) { settings.revoke(client); audit("API_TOKEN_REVOKED", client, "Revoked in the app.") }

    private fun change(f: (ApiConfig) -> ApiConfig) {
        settings.update(f)
        runCatching { NomadApiService.sync(getApplication()) }
    }

    // ---- wealth desk
    fun decide(p: WealthProposalEntity, approve: Boolean, note: String) = viewModelScope.launch {
        val status = if (approve) ProposalStatus.APPROVED else ProposalStatus.REJECTED
        wealth.saveProposal(p.copy(status = status, decidedAtMillis = System.currentTimeMillis(), decisionNote = note.trim().ifBlank { if (approve) "Approved in NOMAD OS" else "Rejected in NOMAD OS" }))
        audit("WEALTH_DECISION", "proposal ${p.id}", "$status: ${p.title}".take(300))
    }

    fun setAgentEnabled(a: WealthAgentEntity, on: Boolean) = viewModelScope.launch {
        wealth.saveAgent(a.copy(enabled = on))
        if (!on) settings.revoke(a.id)
    }

    fun saveSoul(a: WealthAgentEntity, text: String): String? {
        if (text.trim().length < 200) return "A soul.md this short can't carry the agent's limits; keep the full brief"
        if (text.trim() == a.soul.trim()) return null
        viewModelScope.launch { wealth.saveAgent(a.copy(soul = text.trim() + "\n", soulVersion = a.soulVersion + 1)); audit("WEALTH_SOUL", a.id, "soul.md v${a.soulVersion + 1}") }
        return null
    }

    private fun audit(action: String, target: String, details: String) = viewModelScope.launch {
        dao.addAudit(IntegrationAuditEntity(action = action, target = target, decision = "USER", details = details, actor = "USER"))
    }
}
