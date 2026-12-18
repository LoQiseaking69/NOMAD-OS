package com.hermitech.nomados.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "account_connections")
data class AccountConnectionEntity(
    @PrimaryKey val id: String,
    val provider: String,
    val displayName: String,
    val endpoint: String,
    /** Alias for an Android Keystore-backed secret; never the secret itself. */
    val credentialAlias: String? = null,
    val scopes: String = "read",
    val status: String = ConnectionStatus.NOT_CONFIGURED,
    val lastSuccessfulSyncMillis: Long? = null,
    val lastError: String? = null,
    val staleAfterMillis: Long = 15 * 60 * 1000L,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

object ConnectionStatus {
    const val NOT_CONFIGURED = "NOT_CONFIGURED"
    const val READY = "READY"
    const val SYNCING = "SYNCING"
    const val HEALTHY = "HEALTHY"
    const val STALE = "STALE"
    const val FAILED = "FAILED"
}

@Entity(tableName = "account_events", primaryKeys = ["connectionId", "eventKey"])
data class AccountEventEntity(
    val connectionId: String,
    val eventKey: String,
    val eventType: String,
    val occurredAtMillis: Long,
    val payloadJson: String,
    val receivedAtMillis: Long = System.currentTimeMillis(),
    val provenance: String = Provenance.SOURCED
)

@Entity(tableName = "arbitrage_opportunities")
data class ArbitrageOpportunityEntity(
    @PrimaryKey val id: String,
    val category: String,
    val buyerRequirement: String,
    val providerUsername: String? = null,
    val serviceTitle: String,
    val sourceUrl: String? = null,
    val priceMinor: Long? = null,
    val currency: String = "USD",
    val deliveryDays: Int? = null,
    val ratingMicros: Long? = null,
    val reviewCount: Int? = null,
    val revisions: Int? = null,
    val estimatedResaleMinor: Long? = null,
    val riskScore: Int = 100,
    val qualityScore: Int = 0,
    val marginScore: Int = 0,
    val turnaroundScore: Int = 0,
    val compositeScore: Int = 0,
    val status: String = ArbitrageStatus.RECOMMENDED,
    val retrievedAtMillis: Long = System.currentTimeMillis(),
    val staleAfterMillis: Long = 24 * 60 * 60 * 1000L,
    val provenance: String = Provenance.SOURCED
)

object ArbitrageStatus {
    const val RECOMMENDED = "RECOMMENDED"
    const val NEEDS_REVIEW = "NEEDS_REVIEW"
    const val APPROVED_TO_CONTACT = "APPROVED_TO_CONTACT"
    const val CONTACTED = "CONTACTED"
    const val APPROVED_TO_BUY = "APPROVED_TO_BUY"
    const val PURCHASED = "PURCHASED"
    const val DISMISSED = "DISMISSED"
}

@Entity(tableName = "integration_audit")
data class IntegrationAuditEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val action: String,
    val target: String,
    val decision: String,
    val details: String,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val actor: String = "USER_OR_NOMAD_OS",
    val provenance: String = Provenance.SOURCED
)
