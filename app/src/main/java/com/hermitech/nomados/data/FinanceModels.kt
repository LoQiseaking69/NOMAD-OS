package com.hermitech.nomados.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "transactions")
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amountMinor: Long,
    val currency: String,
    val direction: String, // INCOME or EXPENSE
    val category: String,
    val occurredAtEpochMillis: Long,
    val note: String? = null,
    val isRecurring: Boolean = false
)

@Entity(tableName = "planning_profile")
data class PlanningProfileEntity(
    @PrimaryKey val id: Int = 1,
    val startingCapitalMinor: Long = 1_000_000,
    val monthlyIncomeMinor: Long = 90_000,
    val protectedReserveMinor: Long = 500_000,
    val baseCurrency: String = "USD"
)
