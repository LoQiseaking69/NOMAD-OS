package com.hermitech.nomados.data

import androidx.room.withTransaction

class NomadRepository(private val db: NomadDatabase) {
    val dao: NomadDao = db.nomadDao()

    suspend fun seedIfEmpty() {
        db.withTransaction {
            if (dao.profile() == null) {
                dao.saveProfile(Seed.profile)
                dao.insertRecurring(Seed.recurringIncome)
                dao.insertReadiness(Seed.readiness)
            }
            if (dao.destinationCount() == 0) dao.insertDestinations(Seed.destinations)
        }
    }

    suspend fun snapshot(): BackupData = BackupData(
        profile = dao.profile(),
        transactions = dao.allTransactions(),
        recurring = dao.allRecurring(),
        budgets = dao.allBudgets(),
        destinations = dao.allDestinations(),
        legs = dao.allLegs(),
        facts = dao.allFacts(),
        documents = dao.allDocuments(),
        readiness = dao.allReadiness(),
        reminders = dao.allReminders(),
        fxRates = dao.allFxRates()
    )

    /** Replaces every table with the backup contents in one transaction. */
    suspend fun restore(data: BackupData) {
        db.withTransaction {
            dao.clearTransactions(); dao.clearProfile(); dao.clearRecurring(); dao.clearBudgets()
            dao.clearDestinations(); dao.clearLegs(); dao.clearFacts(); dao.clearDocuments()
            dao.clearReadiness(); dao.clearReminders(); dao.clearFxRates()
            data.profile?.let { dao.saveProfile(it) }
            dao.insertTransactions(data.transactions)
            dao.insertRecurring(data.recurring)
            dao.insertBudgets(data.budgets)
            dao.insertDestinations(data.destinations)
            dao.insertLegs(data.legs)
            dao.insertFacts(data.facts)
            dao.insertDocuments(data.documents)
            dao.insertReadiness(data.readiness)
            dao.insertReminders(data.reminders)
            dao.insertFxRates(data.fxRates)
        }
    }
}
