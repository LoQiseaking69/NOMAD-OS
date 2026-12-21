package com.hermitech.nomados.data

import com.hermitech.nomados.wealth.WealthAgentEntity
import com.hermitech.nomados.wealth.WealthDao
import com.hermitech.nomados.wealth.WealthNoteEntity
import com.hermitech.nomados.wealth.WealthProposalEntity
import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        TransactionEntity::class, PlanningProfileEntity::class, RecurringIncomeEntity::class,
        BudgetEntity::class, DestinationEntity::class, ItineraryLegEntity::class,
        SourcedFactEntity::class, DocumentEntity::class, ReadinessItemEntity::class,
        ReminderEntity::class, FxRateEntity::class, AccountConnectionEntity::class,
        AccountEventEntity::class, ArbitrageOpportunityEntity::class, IntegrationAuditEntity::class,
        WealthAgentEntity::class, WealthNoteEntity::class, WealthProposalEntity::class
    ],
    version = 4,
    exportSchema = true
)
abstract class NomadDatabase : RoomDatabase() {
    abstract fun nomadDao(): NomadDao
    abstract fun wealthDao(): WealthDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `fx_rates` (`currency` TEXT NOT NULL, `basePerUnitMicros` INTEGER NOT NULL, `asOfEpochDay` INTEGER NOT NULL, `sourceNote` TEXT NOT NULL, `provenance` TEXT NOT NULL, PRIMARY KEY(`currency`))")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `account_connections` (`id` TEXT NOT NULL, `provider` TEXT NOT NULL, `displayName` TEXT NOT NULL, `endpoint` TEXT NOT NULL, `credentialAlias` TEXT, `scopes` TEXT NOT NULL, `status` TEXT NOT NULL, `lastSuccessfulSyncMillis` INTEGER, `lastError` TEXT, `staleAfterMillis` INTEGER NOT NULL, `updatedAtMillis` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `account_events` (`connectionId` TEXT NOT NULL, `eventKey` TEXT NOT NULL, `eventType` TEXT NOT NULL, `occurredAtMillis` INTEGER NOT NULL, `payloadJson` TEXT NOT NULL, `receivedAtMillis` INTEGER NOT NULL, `provenance` TEXT NOT NULL, PRIMARY KEY(`connectionId`, `eventKey`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `arbitrage_opportunities` (`id` TEXT NOT NULL, `category` TEXT NOT NULL, `buyerRequirement` TEXT NOT NULL, `providerUsername` TEXT, `serviceTitle` TEXT NOT NULL, `sourceUrl` TEXT, `priceMinor` INTEGER, `currency` TEXT NOT NULL, `deliveryDays` INTEGER, `ratingMicros` INTEGER, `reviewCount` INTEGER, `revisions` INTEGER, `estimatedResaleMinor` INTEGER, `riskScore` INTEGER NOT NULL, `qualityScore` INTEGER NOT NULL, `marginScore` INTEGER NOT NULL, `turnaroundScore` INTEGER NOT NULL, `compositeScore` INTEGER NOT NULL, `status` TEXT NOT NULL, `retrievedAtMillis` INTEGER NOT NULL, `staleAfterMillis` INTEGER NOT NULL, `provenance` TEXT NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `integration_audit` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `action` TEXT NOT NULL, `target` TEXT NOT NULL, `decision` TEXT NOT NULL, `details` TEXT NOT NULL, `createdAtMillis` INTEGER NOT NULL, `actor` TEXT NOT NULL, `provenance` TEXT NOT NULL)")
            }
        }

        /** The wealth desk tables (agents, their notes and proposals). */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `wealth_agents` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `focus` TEXT NOT NULL, `soul` TEXT NOT NULL, `soulVersion` INTEGER NOT NULL, `enabled` INTEGER NOT NULL, `lastSeenMillis` INTEGER, PRIMARY KEY(`id`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `wealth_notes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `agentId` TEXT NOT NULL, `state` TEXT NOT NULL, `text` TEXT NOT NULL, `ref` TEXT, `atMillis` INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `wealth_proposals` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `agentId` TEXT NOT NULL, `kind` TEXT NOT NULL, `title` TEXT NOT NULL, `detail` TEXT NOT NULL, `amountMinor` INTEGER, `currency` TEXT, `undo` TEXT NOT NULL, `status` TEXT NOT NULL, `createdAtMillis` INTEGER NOT NULL, `decidedAtMillis` INTEGER, `decisionNote` TEXT)")
            }
        }

        @Volatile private var instance: NomadDatabase? = null

        fun get(context: Context): NomadDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, NomadDatabase::class.java, "nomad.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .build()
                .also { instance = it }
        }
    }
}
