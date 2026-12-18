package com.hermitech.nomados.data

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
        AccountEventEntity::class, ArbitrageOpportunityEntity::class, IntegrationAuditEntity::class
    ],
    version = 3,
    exportSchema = true
)
abstract class NomadDatabase : RoomDatabase() {
    abstract fun nomadDao(): NomadDao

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

        @Volatile private var instance: NomadDatabase? = null

        fun get(context: Context): NomadDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, NomadDatabase::class.java, "nomad.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()
                .also { instance = it }
        }
    }
}
