package com.hermitech.nomados.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface NomadDao {
    // Integrations and service arbitrage
    @Query("SELECT * FROM account_connections ORDER BY displayName")
    fun observeConnections(): Flow<List<AccountConnectionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveConnection(item: AccountConnectionEntity)

    @Query("SELECT * FROM account_connections")
    suspend fun allConnections(): List<AccountConnectionEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAccountEvents(items: List<AccountEventEntity>)

    @Query("SELECT * FROM account_events ORDER BY receivedAtMillis DESC")
    fun observeAccountEvents(): Flow<List<AccountEventEntity>>

    @Query("SELECT * FROM account_events")
    suspend fun allAccountEvents(): List<AccountEventEntity>

    @Query("SELECT * FROM arbitrage_opportunities ORDER BY compositeScore DESC, retrievedAtMillis DESC")
    fun observeOpportunities(): Flow<List<ArbitrageOpportunityEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveOpportunity(item: ArbitrageOpportunityEntity)

    @Query("SELECT * FROM arbitrage_opportunities")
    suspend fun allOpportunities(): List<ArbitrageOpportunityEntity>

    @Insert
    suspend fun addAudit(item: IntegrationAuditEntity)

    @Query("SELECT * FROM integration_audit ORDER BY createdAtMillis DESC")
    fun observeAudit(): Flow<List<IntegrationAuditEntity>>

    @Query("SELECT * FROM integration_audit")
    suspend fun allAudit(): List<IntegrationAuditEntity>

    @Query("DELETE FROM account_connections") suspend fun clearConnections()
    @Query("DELETE FROM account_events") suspend fun clearAccountEvents()
    @Query("DELETE FROM arbitrage_opportunities") suspend fun clearOpportunities()
    @Query("DELETE FROM integration_audit") suspend fun clearAudit()

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertConnections(items: List<AccountConnectionEntity>)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertAccountEventsForRestore(items: List<AccountEventEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertOpportunities(items: List<ArbitrageOpportunityEntity>)
    @Insert suspend fun insertAudit(items: List<IntegrationAuditEntity>)

    // Ledger
    @Query("SELECT * FROM transactions ORDER BY occurredAtEpochMillis DESC")
    fun observeTransactions(): Flow<List<TransactionEntity>>

    @Insert
    suspend fun insertTransaction(transaction: TransactionEntity): Long

    @Delete
    suspend fun deleteTransaction(transaction: TransactionEntity)

    @Query("SELECT * FROM transactions")
    suspend fun allTransactions(): List<TransactionEntity>

    // Profile
    @Query("SELECT * FROM planning_profile WHERE id = 1")
    fun observeProfile(): Flow<PlanningProfileEntity?>

    @Query("SELECT * FROM planning_profile WHERE id = 1")
    suspend fun profile(): PlanningProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveProfile(profile: PlanningProfileEntity)

    // Recurring income
    @Query("SELECT * FROM recurring_income ORDER BY label")
    fun observeRecurring(): Flow<List<RecurringIncomeEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveRecurring(item: RecurringIncomeEntity): Long

    @Delete
    suspend fun deleteRecurring(item: RecurringIncomeEntity)

    @Query("SELECT * FROM recurring_income")
    suspend fun allRecurring(): List<RecurringIncomeEntity>

    // Budgets
    @Query("SELECT * FROM budgets ORDER BY category")
    fun observeBudgets(): Flow<List<BudgetEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveBudget(item: BudgetEntity)

    @Delete
    suspend fun deleteBudget(item: BudgetEntity)

    @Query("SELECT * FROM budgets")
    suspend fun allBudgets(): List<BudgetEntity>

    // Destinations
    @Query("SELECT * FROM destinations ORDER BY country, city")
    fun observeDestinations(): Flow<List<DestinationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveDestination(item: DestinationEntity): Long

    @Delete
    suspend fun deleteDestination(item: DestinationEntity)

    @Query("SELECT * FROM destinations")
    suspend fun allDestinations(): List<DestinationEntity>

    @Query("SELECT COUNT(*) FROM destinations")
    suspend fun destinationCount(): Int

    // Itinerary
    @Query("SELECT * FROM itinerary_legs ORDER BY arriveEpochDay")
    fun observeLegs(): Flow<List<ItineraryLegEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveLeg(item: ItineraryLegEntity): Long

    @Delete
    suspend fun deleteLeg(item: ItineraryLegEntity)

    @Query("DELETE FROM itinerary_legs WHERE destinationId = :destinationId")
    suspend fun deleteLegsForDestination(destinationId: Long)

    @Query("SELECT * FROM itinerary_legs")
    suspend fun allLegs(): List<ItineraryLegEntity>

    // Sourced facts
    @Query("SELECT * FROM sourced_facts ORDER BY category, country, title")
    fun observeFacts(): Flow<List<SourcedFactEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveFact(item: SourcedFactEntity): Long

    @Delete
    suspend fun deleteFact(item: SourcedFactEntity)

    @Query("SELECT * FROM sourced_facts")
    suspend fun allFacts(): List<SourcedFactEntity>

    // Documents
    @Query("SELECT * FROM documents ORDER BY addedAtMillis DESC")
    fun observeDocuments(): Flow<List<DocumentEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveDocument(item: DocumentEntity): Long

    @Delete
    suspend fun deleteDocument(item: DocumentEntity)

    @Query("SELECT * FROM documents")
    suspend fun allDocuments(): List<DocumentEntity>

    // Readiness
    @Query("SELECT * FROM readiness_items ORDER BY kind, title")
    fun observeReadiness(): Flow<List<ReadinessItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveReadiness(item: ReadinessItemEntity): Long

    @Delete
    suspend fun deleteReadiness(item: ReadinessItemEntity)

    @Query("SELECT * FROM readiness_items")
    suspend fun allReadiness(): List<ReadinessItemEntity>

    // Reminders
    @Query("SELECT * FROM reminders ORDER BY dueEpochDay")
    fun observeReminders(): Flow<List<ReminderEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveReminder(item: ReminderEntity): Long

    @Delete
    suspend fun deleteReminder(item: ReminderEntity)

    @Query("SELECT * FROM reminders")
    suspend fun allReminders(): List<ReminderEntity>

    // Exchange rates
    @Query("SELECT * FROM fx_rates ORDER BY currency")
    fun observeFxRates(): Flow<List<FxRateEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveFxRate(item: FxRateEntity)

    @Delete
    suspend fun deleteFxRate(item: FxRateEntity)

    @Query("SELECT * FROM fx_rates")
    suspend fun allFxRates(): List<FxRateEntity>

    // Restore helpers
    @Query("DELETE FROM transactions") suspend fun clearTransactions()
    @Query("DELETE FROM planning_profile") suspend fun clearProfile()
    @Query("DELETE FROM recurring_income") suspend fun clearRecurring()
    @Query("DELETE FROM budgets") suspend fun clearBudgets()
    @Query("DELETE FROM destinations") suspend fun clearDestinations()
    @Query("DELETE FROM itinerary_legs") suspend fun clearLegs()
    @Query("DELETE FROM sourced_facts") suspend fun clearFacts()
    @Query("DELETE FROM documents") suspend fun clearDocuments()
    @Query("DELETE FROM readiness_items") suspend fun clearReadiness()
    @Query("DELETE FROM reminders") suspend fun clearReminders()
    @Query("DELETE FROM fx_rates") suspend fun clearFxRates()

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertTransactions(items: List<TransactionEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertRecurring(items: List<RecurringIncomeEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertBudgets(items: List<BudgetEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertDestinations(items: List<DestinationEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertLegs(items: List<ItineraryLegEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertFacts(items: List<SourcedFactEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertDocuments(items: List<DocumentEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertReadiness(items: List<ReadinessItemEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertReminders(items: List<ReminderEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertFxRates(items: List<FxRateEntity>)
}
