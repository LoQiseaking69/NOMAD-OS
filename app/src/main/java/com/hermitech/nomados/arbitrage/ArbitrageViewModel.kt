package com.hermitech.nomados.arbitrage

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hermitech.nomados.data.AccountConnectionEntity
import com.hermitech.nomados.data.ArbitrageOpportunityEntity
import com.hermitech.nomados.data.ArbitrageStatus
import com.hermitech.nomados.data.ConnectionStatus
import com.hermitech.nomados.data.IntegrationAuditEntity
import com.hermitech.nomados.data.NomadDatabase
import com.hermitech.nomados.domain.arbitrage.ArbitrageDomain
import com.hermitech.nomados.integration.IntegrationClient
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ArbitrageViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = NomadDatabase.get(app).nomadDao()
    private val client = IntegrationClient()
    val connections = dao.observeConnections().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val opportunities = dao.observeOpportunities().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val audit = dao.observeAudit().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        viewModelScope.launch {
            if (dao.allConnections().isEmpty()) dao.saveConnection(
                AccountConnectionEntity(
                    id = "fiverr-mcp", provider = "FIVERR_MCP", displayName = "Fiverr MCP",
                    endpoint = "https://connector-gateway.invalid", status = ConnectionStatus.NOT_CONFIGURED,
                    scopes = "discover,vett,scope"
                )
            )
        }
    }

    fun refreshHealth() = viewModelScope.launch {
        connections.value.forEach { connection ->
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

    fun markForReview(item: ArbitrageOpportunityEntity) = viewModelScope.launch {
        dao.saveOpportunity(item.copy(status = ArbitrageStatus.NEEDS_REVIEW))
        dao.addAudit(IntegrationAuditEntity("REVIEW_OPPORTUNITY", item.id, "USER_REVIEW_REQUIRED", "No marketplace action was taken."))
    }

    fun approveContact(item: ArbitrageOpportunityEntity) = viewModelScope.launch {
        dao.saveOpportunity(item.copy(status = ArbitrageStatus.APPROVED_TO_CONTACT))
        dao.addAudit(IntegrationAuditEntity("CONTACT_SELLER", item.id, "APPROVED_PENDING_EXTERNAL_ACTION", "Approval recorded; sending a Fiverr message requires a separate explicit action."))
    }

    fun saveOpportunity(item: ArbitrageOpportunityEntity) = viewModelScope.launch {
        dao.saveOpportunity(ArbitrageDomain.withScores(item, System.currentTimeMillis()))
    }
}
