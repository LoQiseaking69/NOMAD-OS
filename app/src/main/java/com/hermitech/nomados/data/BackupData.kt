package com.hermitech.nomados.data

/** Every table, as written to and read from a JSON backup. */
data class BackupData(
    val profile: PlanningProfileEntity?,
    val transactions: List<TransactionEntity>,
    val recurring: List<RecurringIncomeEntity>,
    val budgets: List<BudgetEntity>,
    val destinations: List<DestinationEntity>,
    val legs: List<ItineraryLegEntity>,
    val facts: List<SourcedFactEntity>,
    val documents: List<DocumentEntity>,
    val readiness: List<ReadinessItemEntity>,
    val reminders: List<ReminderEntity>,
    val fxRates: List<FxRateEntity> = emptyList(),
    val connections: List<AccountConnectionEntity> = emptyList(),
    val accountEvents: List<AccountEventEntity> = emptyList(),
    val opportunities: List<ArbitrageOpportunityEntity> = emptyList(),
    val integrationAudit: List<IntegrationAuditEntity> = emptyList()
)
