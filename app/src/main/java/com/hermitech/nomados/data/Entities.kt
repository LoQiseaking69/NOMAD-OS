package com.hermitech.nomados.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Provenance values (data rule 7): user-entered data stays distinguishable from sourced data. */
object Provenance {
    const val USER_ENTERED = "USER_ENTERED"
    const val SOURCED = "SOURCED"
}

/** Actual transactions only. Estimates live in destinations and budgets (data rule 1). */
@Entity(tableName = "transactions")
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amountMinor: Long,
    val currency: String,
    val direction: String, // INCOME or EXPENSE
    val category: String,
    val occurredAtEpochMillis: Long,
    val note: String? = null,
    val isRecurring: Boolean = false,
    /** Set when an expense was allowed to dip into the protected reserve. */
    val reserveOverride: Boolean = false,
    val provenance: String = Provenance.USER_ENTERED
)

@Entity(tableName = "planning_profile")
data class PlanningProfileEntity(
    @PrimaryKey val id: Int = 1,
    val startingCapitalMinor: Long = 1_000_000,
    val monthlyIncomeMinor: Long = 90_000,
    val protectedReserveMinor: Long = 500_000,
    val baseCurrency: String = "USD",
    val reserveLocked: Boolean = true,
    /** Comma-separated monthly income milestones in minor units. */
    val milestonesCsv: String = "120000,180000,250000"
)

@Entity(tableName = "recurring_income")
data class RecurringIncomeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    val amountMinor: Long,
    val currency: String = "USD",
    val dayOfMonth: Int = 1,
    val active: Boolean = true,
    /** yyyy-MM of the last month this income was recorded as an actual transaction. */
    val lastPostedMonth: String? = null
)

@Entity(tableName = "budgets")
data class BudgetEntity(
    @PrimaryKey val category: String,
    val monthlyLimitMinor: Long
)

/** Destination with a user-entered monthly cost estimate (0 = not set). */
@Entity(tableName = "destinations")
data class DestinationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val city: String,
    val country: String,
    val note: String = "",
    val accommodationMinor: Long = 0,
    val foodMinor: Long = 0,
    val transportMinor: Long = 0,
    val connectivityMinor: Long = 0,
    val otherMinor: Long = 0,
    val costCurrency: String = "USD",
    val costSourceNote: String = "",
    val costUpdatedAtMillis: Long? = null,
    val provenance: String = Provenance.USER_ENTERED
)

@Entity(tableName = "itinerary_legs")
data class ItineraryLegEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val destinationId: Long,
    val arriveEpochDay: Long,
    val departEpochDay: Long,
    val transportMode: String = "",
    val bookingStatus: String = "PLANNED",
    val confirmationRef: String? = null,
    val note: String = ""
)

/**
 * External immigration or tax fact (data rule 2). Carries source, jurisdiction,
 * retrieval time, effective date and verification status.
 */
@Entity(tableName = "sourced_facts")
data class SourcedFactEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val category: String, // IMMIGRATION or TAX
    val country: String,
    val title: String,
    val detail: String = "",
    val maxStayDays: Int? = null,
    val windowDays: Int? = null,
    val workPermission: String = "UNKNOWN",
    val sourceUrl: String,
    val jurisdiction: String,
    val retrievedAtMillis: Long,
    val effectiveEpochDay: Long? = null,
    val expiresEpochDay: Long? = null,
    val verification: String = "UNVERIFIED",
    val provenance: String = Provenance.SOURCED
)

/** Metadata for an encrypted file kept in the app's private vault folder. */
@Entity(tableName = "documents")
data class DocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val kind: String,
    val storedFileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val addedAtMillis: Long,
    val expiresEpochDay: Long? = null,
    val inEmergencyPacket: Boolean = true
)

/** Insurance, health, connectivity and emergency-contact items. */
@Entity(tableName = "readiness_items")
data class ReadinessItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String, // INSURANCE, HEALTH, CONNECTIVITY, CONTACT
    val title: String,
    val provider: String = "",
    val reference: String = "",
    val phone: String = "",
    val status: String = "PLANNED",
    val confirmationRef: String? = null,
    val expiresEpochDay: Long? = null,
    val notes: String = ""
)

/**
 * An exchange rate the user recorded (data rule 7: user-entered). [basePerUnitMicros] is how
 * many base-currency units one unit of [currency] is worth, times 1,000,000.
 */
@Entity(tableName = "fx_rates")
data class FxRateEntity(
    @PrimaryKey val currency: String,
    val basePerUnitMicros: Long,
    val asOfEpochDay: Long,
    val sourceNote: String = "",
    val provenance: String = Provenance.USER_ENTERED
)

@Entity(tableName = "reminders")
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val dueEpochDay: Long,
    val done: Boolean = false
)
