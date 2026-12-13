package com.hermitech.nomados.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        TransactionEntity::class,
        PlanningProfileEntity::class,
        RecurringIncomeEntity::class,
        BudgetEntity::class,
        DestinationEntity::class,
        ItineraryLegEntity::class,
        SourcedFactEntity::class,
        DocumentEntity::class,
        ReadinessItemEntity::class,
        ReminderEntity::class,
        FxRateEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class NomadDatabase : RoomDatabase() {
    abstract fun nomadDao(): NomadDao

    companion object {
        /** v0.3.0: exchange rates you record, so other-currency transactions can be counted. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `fx_rates` (`currency` TEXT NOT NULL, `basePerUnitMicros` INTEGER NOT NULL, " +
                        "`asOfEpochDay` INTEGER NOT NULL, `sourceNote` TEXT NOT NULL, `provenance` TEXT NOT NULL, PRIMARY KEY(`currency`))"
                )
            }
        }

        @Volatile private var instance: NomadDatabase? = null

        fun get(context: Context): NomadDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, NomadDatabase::class.java, "nomad.db")
                .addMigrations(MIGRATION_1_2)
                .build()
                .also { instance = it }
        }
    }
}
