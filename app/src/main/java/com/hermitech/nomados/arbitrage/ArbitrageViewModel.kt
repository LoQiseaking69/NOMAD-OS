package com.hermitech.nomados.arbitrage

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hermitech.nomados.data.AccountConnectionEntity
import com.hermitech.nomados.data.AccountEventEntity
import com.hermitech.nomados.data.ArbitrageOpportunityEntity
import com.hermitech.nomados.data.ArbitrageStatus
import com.hermitech.nomados.data.ConnectionStatus
import com.hermitech.nomados.data.IntegrationAuditEntity
import com.hermitech.nomados.data.NomadDatabase
import com.hermitech.nomados.domain.arbitrage.ArbitrageDomain
import com.hermitech.nomados.integration.IntegrationClient
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONArray

class ArbitrageViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = NomadDatabase.get(app).nomadDao()
    private val client = IntegrationClient()
    val connections = dao.observeConnections().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val opportunities = dao.observeOpportunities().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val audit = dao.observeAudit().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun saveGateway(id: String, displayName: String, endpoint: String, scopes: String): String? {
        val cleanEndpoint = endpoint.trim().trimEnd('/')
        if (id.isBlank() || displayName.isBlank()) return "Enter a gateway name"
        if (!cleanEndpoint.startsWith("https://")) return "Gateway endpoint must use HTTPS"
        viewModelScope.launch {
            val existing = dao.allConnections().firstOrNull { it.id == id }
            dao.saveConnection(
                (existing ?: AccountConnectionEntity(id = id.trim(), provider = "USER_GATEWAY", displayName = displayName.trim(), endpoint = cleanEndpoint))
                    .copy(displayName = displayName.trim(), endpoint = cleanEndpoint, scopes = scopes.trim().ifBlank { "read" }, status = ConnectionStatus.READY, lastError = null, updatedAtMillis = System.currentTimeMillis())
            )
            dao.addAudit(IntegrationAuditEntity(action = "CONFIGURE_GATEWAY", target = id, decision = "USER_SAVED", details = "Endpoint stored without credentials."))
        }
        return null
    }

    fun refreshHealth() = viewModelScope.launch {
        connections.value.forEach { connection ->
            if (connection.endpoint.isBlank()) return@forEach
            dao.saveConnection(connection.copy(status = ConnectionStatus.SYNCING, lastError = null))
            val result = client.health(connection)
            val now = System.currentTimeMillis()
            if (result.isSuccess) {
                dao.saveConnection(connection.copy(status = ConnectionStatus.HEALTHY, lastSuccessfulSyncMillis = now, updatedAtMillis = now))
                dao.addAudit(IntegrationAuditEntity(action = "HEALTH_CHECK", target = connection.id, decision = "READ_ONLY_SUCCESS", details = result.getOrNull().orEmpty()))
            } else {
                dao.saveConnection(connection.copy(status = ConnectionStatus.FAILED, lastError = result.exceptionOrNull()?.message?.take(300), updatedAtMillis = now))
                dao.addAudit(IntegrationAuditEntity(action = "HEALTH_CHECK", target = connection.id, decision = "FAILED", details = result.exceptionOrNull()?.message?.take(300).orEmpty()))
            }
        }
    }

    fun syncRemoteEvents() = viewModelScope.launch {
        connections.value.forEach { connection ->
            if (connection.endpoint.isBlank()) return@forEach
            dao.saveConnection(connection.copy(status = ConnectionStatus.SYNCING, lastError = null))
            val result = client.sync(connection, null)
            val now = System.currentTimeMillis()
            result.onSuccess { synced ->
                val events = runCatching {
                    val array = JSONArray(synced.eventsJson)
                    (0 until array.length()).mapNotNull { index ->
                        val item = array.optJSONObject(index) ?: return@mapNotNull null
                        val key = item.optString("eventKey").ifBlank { return@mapNotNull null }
                        AccountEventEntity(connection.id, key, item.optString("eventType", "UNKNOWN"), item.optLong("occurredAtMillis", now), item.toString())
                    }
                }.getOrElse { emptyList() }
                if (events.isNotEmpty()) dao.insertAccountEvents(events)
                dao.saveConnection(connection.copy(status = ConnectionStatus.HEALTHY, lastSuccessfulSyncMillis = now, lastError = null, updatedAtMillis = now))
                dao.addAudit(IntegrationAuditEntity(action = "SYNC_EVENTS", target = connection.id, decision = "READ_ONLY_SUCCESS", details = "Received ${events.size} event(s). Cursor: ${synced.cursor ?: "none"}"))
            }.onFailure { error ->
                dao.saveConnection(connection.copy(status = ConnectionStatus.FAILED, lastError = error.message?.take(300), updatedAtMillis = now))
                dao.addAudit(IntegrationAuditEntity(action = "SYNC_EVENTS", target = connection.id, decision = "FAILED", details = error.message?.take(300).orEmpty()))
            }
        }
    }

    fun markForReview(item: ArbitrageOpportunityEntity) = viewModelScope.launch {
        dao.saveOpportunity(item.copy(status = ArbitrageStatus.NEEDS_REVIEW))
        dao.addAudit(IntegrationAuditEntity(action = "REVIEW_OPPORTUNITY", target = item.id, decision = "USER_REVIEW_REQUIRED", details = "No marketplace action was taken."))
    }

    fun approveContact(item: ArbitrageOpportunityEntity) = viewModelScope.launch {
        dao.saveOpportunity(item.copy(status = ArbitrageStatus.APPROVED_TO_CONTACT))
        dao.addAudit(IntegrationAuditEntity(action = "CONTACT_SELLER", target = item.id, decision = "APPROVED_PENDING_EXTERNAL_ACTION", details = "Approval recorded; sending a Fiverr message requires a separate explicit action."))
    }

    fun saveOpportunity(item: ArbitrageOpportunityEntity) = viewModelScope.launch {
        dao.saveOpportunity(ArbitrageDomain.withScores(item, System.currentTimeMillis()))
    }
}
