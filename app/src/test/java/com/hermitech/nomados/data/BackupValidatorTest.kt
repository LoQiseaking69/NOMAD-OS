package com.hermitech.nomados.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupValidatorTest {
    private val zhengzhou = DestinationEntity(id = 1, city = "Zhengzhou", country = "China")

    private fun backup(
        transactions: List<TransactionEntity> = emptyList(),
        destinations: List<DestinationEntity> = listOf(zhengzhou),
        legs: List<ItineraryLegEntity> = emptyList(),
        facts: List<SourcedFactEntity> = emptyList(),
        documents: List<DocumentEntity> = emptyList(),
        readiness: List<ReadinessItemEntity> = emptyList(),
        budgets: List<BudgetEntity> = emptyList()
    ) = BackupData(PlanningProfileEntity(), transactions, emptyList(), budgets, destinations, legs, facts, documents, readiness, emptyList())

    private fun tx(id: Long, amount: Long = 1_000, direction: String = "EXPENSE", currency: String = "USD") =
        TransactionEntity(id = id, amountMinor = amount, currency = currency, direction = direction, category = "Food", occurredAtEpochMillis = 0)

    @Test fun cleanBackupPassesUnchanged() {
        val input = backup(transactions = listOf(tx(1), tx(2, direction = "INCOME")))
        val check = BackupValidator.check(input)
        assertTrue(check.ok)
        assertTrue(check.fixes.isEmpty())
        assertEquals(input, check.data)
    }

    @Test fun blocksStructuralDamage() {
        val check = BackupValidator.check(
            backup(
                transactions = listOf(tx(1), tx(1), tx(2, amount = -5), tx(3, direction = "TRANSFER"), tx(4, currency = "usd")),
                budgets = listOf(BudgetEntity("Food", 100), BudgetEntity("Food", 200))
            )
        )
        assertFalse(check.ok)
        assertEquals(5, check.problems.size)
    }

    @Test fun keepsCaseVariantBudgetsAndZeroIncome() {
        val check = BackupValidator.check(
            backup(transactions = listOf(tx(1, amount = 0, direction = "INCOME")), budgets = listOf(BudgetEntity("Food", 1), BudgetEntity("food", 2)))
        )
        assertTrue(check.problems.toString(), check.ok)
    }

    @Test fun requiredDestinationNeverAdoptsARemovedDestinationsLegs() {
        // Bangkok (id 2) is removed; Zhengzhou must not come back as id 2 and inherit its leg.
        val dests = listOf(DestinationEntity(id = 1, city = "Hue", country = "Vietnam"), DestinationEntity(id = 2, city = "Bangkok", country = "Thailand"))
        val legs = listOf(ItineraryLegEntity(id = 9, destinationId = 2, arriveEpochDay = 1, departEpochDay = 2))
        val check = BackupValidator.check(backup(destinations = dests, legs = legs))
        assertEquals(3L, check.data.destinations.single { it.city == "Zhengzhou" }.id)
        assertTrue(check.data.legs.isEmpty())
    }

    @Test fun reportsUnknownVerificationValues() {
        val fact = SourcedFactEntity(id = 1, category = "TAX", country = "Japan", title = "Residency", sourceUrl = "https://x.go.jp",
            jurisdiction = "Japan", retrievedAtMillis = 5, verification = "TYPO")
        val check = BackupValidator.check(backup(facts = listOf(fact)))
        assertEquals("UNVERIFIED", check.data.facts.single().verification)
        assertTrue(check.fixes.any { it.contains("unknown verification") })
    }

    @Test fun blocksVaultNamesOutsideTheVault() {
        val doc = DocumentEntity(id = 1, title = "Passport", kind = "ID", storedFileName = "../databases/nomad.db",
            mimeType = "application/pdf", sizeBytes = 1, addedAtMillis = 0)
        assertFalse(BackupValidator.check(backup(documents = listOf(doc))).ok)
    }

    @Test fun removesThailandAndItsLegs() {
        val bkk = DestinationEntity(id = 2, city = "Bangkok", country = "Thailand")
        val legs = listOf(ItineraryLegEntity(id = 1, destinationId = 2, arriveEpochDay = 10, departEpochDay = 20))
        val check = BackupValidator.check(backup(destinations = listOf(zhengzhou, bkk), legs = legs))
        assertTrue(check.ok)
        assertEquals(listOf("Zhengzhou"), check.data.destinations.map { it.city })
        assertTrue(check.data.legs.isEmpty())
        assertEquals(2, check.fixes.size) // Thailand removed, orphan leg removed
    }

    @Test fun addsBackRequiredZhengzhou() {
        val check = BackupValidator.check(backup(destinations = listOf(DestinationEntity(id = 7, city = "Hue", country = "Vietnam"))))
        val added = check.data.destinations.single { it.city == "Zhengzhou" }
        assertEquals(8L, added.id)
    }

    @Test fun downgradesConfirmationsWithoutReference() {
        val legs = listOf(
            ItineraryLegEntity(id = 1, destinationId = 1, arriveEpochDay = 1, departEpochDay = 2, bookingStatus = "CONFIRMED", confirmationRef = " "),
            ItineraryLegEntity(id = 2, destinationId = 1, arriveEpochDay = 3, departEpochDay = 4, bookingStatus = "CONFIRMED", confirmationRef = "ABC1")
        )
        val items = listOf(ReadinessItemEntity(id = 1, kind = "INSURANCE", title = "Cover", status = "CONFIRMED"))
        val check = BackupValidator.check(backup(legs = legs, readiness = items))
        assertEquals(listOf("PLANNED", "CONFIRMED"), check.data.legs.map { it.bookingStatus })
        assertNull(check.data.legs[0].confirmationRef)
        assertEquals("PLANNED", check.data.readiness.single().status)
    }

    @Test fun neverKeepsUnsourcedFactsVerifiedOrUnknownWorkValues() {
        val fact = SourcedFactEntity(id = 1, category = "IMMIGRATION", country = "Japan", title = "Visa-free stay",
            sourceUrl = "http://example.com", jurisdiction = "", retrievedAtMillis = 0, verification = "VERIFIED", workPermission = "MAYBE")
        val out = BackupValidator.check(backup(facts = listOf(fact))).data.facts.single()
        assertEquals("UNVERIFIED", out.verification)
        assertEquals("UNKNOWN", out.workPermission)
    }

    @Test fun checksExchangeRates() {
        val bad = backup().copy(fxRates = listOf(FxRateEntity("GEL", 0, 1), FxRateEntity("gel", 5, 1), FxRateEntity("X", 5, 1)))
        assertFalse(BackupValidator.check(bad).ok)
        val baseRate = backup().copy(fxRates = listOf(FxRateEntity("USD", 1_000_000, 1), FxRateEntity("GEL", 364_200, 1)))
        val check = BackupValidator.check(baseRate)
        assertTrue(check.ok)
        assertEquals(listOf("GEL"), check.data.fxRates.map { it.currency })
    }
}
