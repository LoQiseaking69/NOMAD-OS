package com.hermitech.nomados.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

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
        ReminderEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class NomadDatabase : RoomDatabase() {
    abstract fun nomadDao(): NomadDao

    companion object {
        @Volatile private var instance: NomadDatabase? = null

        fun get(context: Context): NomadDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, NomadDatabase::class.java, "nomad.db")
                .build()
                .also { instance = it }
        }
    }
}
