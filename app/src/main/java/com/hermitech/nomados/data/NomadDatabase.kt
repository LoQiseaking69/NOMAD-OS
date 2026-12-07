package com.hermitech.nomados.data

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [TransactionEntity::class, PlanningProfileEntity::class],
    version = 1,
    exportSchema = true
)
abstract class NomadDatabase : RoomDatabase() {
    abstract fun nomadDao(): NomadDao
}
