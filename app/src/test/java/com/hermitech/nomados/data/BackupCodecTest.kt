package com.hermitech.nomados.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream

class BackupCodecTest {
    private val sample = BackupData(
        profile = PlanningProfileEntity(startingCapitalMinor = 123_456, baseCurrency = "USD"),
        transactions = listOf(TransactionEntity(id = 3, amountMinor = 2_500, currency = "USD", direction = "EXPENSE",
            category = "Rent", occurredAtEpochMillis = 1_700_000_000_000, note = null, reserveOverride = true)),
        recurring = listOf(RecurringIncomeEntity(id = 1, label = "Salary", amountMinor = 90_000, lastPostedMonth = "2027-02")),
        budgets = listOf(BudgetEntity("Food", 40_000)),
        destinations = listOf(DestinationEntity(id = 1, city = "Zhengzhou", country = "China", foodMinor = 30_000, costUpdatedAtMillis = 5)),
        legs = listOf(ItineraryLegEntity(id = 1, destinationId = 1, arriveEpochDay = 20_000, departEpochDay = 20_030, confirmationRef = null)),
        facts = listOf(SourcedFactEntity(id = 1, category = "IMMIGRATION", country = "China", title = "Transit", maxStayDays = 30,
            sourceUrl = "https://example.gov", jurisdiction = "China", retrievedAtMillis = 9, expiresEpochDay = 20_500)),
        documents = listOf(DocumentEntity(id = 1, title = "Passport", kind = "ID", storedFileName = "abc.enc", mimeType = "image/jpeg",
            sizeBytes = 10, addedAtMillis = 1, expiresEpochDay = null)),
        readiness = listOf(ReadinessItemEntity(id = 1, kind = "CONTACT", title = "Mum", phone = "+1 555")),
        reminders = listOf(ReminderEntity(id = 1, title = "Renew", dueEpochDay = 20_100, done = true)),
        fxRates = listOf(FxRateEntity("GEL", 364_200, 20_090, "Bank statement"))
    )

    @Test fun roundTripsEveryTable() {
        assertEquals(sample, BackupCodec.decode(BackupCodec.encode(sample, 42)))
    }

    @Test fun rejectsOtherFilesAndNewerVersions() {
        assertThrows(IllegalArgumentException::class.java) { BackupCodec.decode("""{"format":"other"}""") }
        assertThrows(IllegalArgumentException::class.java) {
            BackupCodec.decode("""{"format":"${BackupCodec.FORMAT}","version":${BackupCodec.VERSION + 1}}""")
        }
    }

    @Test fun versionOneFilesStillRestoreWithoutRates() {
        // Any current file, rewritten as version 1 (before exchange rates, connections and opportunities).
        val v1 = BackupCodec.encode(sample, 42).replace(Regex("\"version\": \\d+"), "\"version\": 1")
            .replace(Regex("\"fxRates\": \\[[^\\]]*\\]"), "\"fxRates\": []")
        assertEquals(sample.copy(fxRates = emptyList()), BackupCodec.decode(v1))
        val v1NoRates = org.json.JSONObject(v1).apply { remove("fxRates") }.toString()
        assertEquals(sample.copy(fxRates = emptyList()), BackupCodec.decode(v1NoRates))
    }

    @Test fun versionTwoFilesMustCarryTheirRates() {
        val v2NoRates = org.json.JSONObject(BackupCodec.encode(sample, 42)).apply { remove("fxRates") }.toString()
        assertThrows(IllegalArgumentException::class.java) { BackupCodec.decode(v2NoRates) }
    }

    @Test fun missingOrWrongTypedTablesAreErrorsNotEmptyLists() {
        val good = BackupCodec.encode(sample, 42)
        val wrongType = good.replace(Regex("\"transactions\": \\[[^\\]]*\\]"), "\"transactions\": {}")
        assertThrows(IllegalArgumentException::class.java) { BackupCodec.decode(wrongType) }
        val missing = org.json.JSONObject(good).apply { remove("budgets") }.toString()
        assertThrows(IllegalArgumentException::class.java) { BackupCodec.decode(missing) }
        val badEntry = good.replace(Regex("\"budgets\": \\[[^\\]]*\\]"), "\"budgets\": [5]")
        assertThrows(IllegalArgumentException::class.java) { BackupCodec.decode(badEntry) }
    }

    @Test fun readLimitedStopsOversizedInput() {
        assertEquals(10, BackupCodec.readLimited(ByteArrayInputStream(ByteArray(10)), 10).size)
        assertThrows(IllegalArgumentException::class.java) { BackupCodec.readLimited(ByteArrayInputStream(ByteArray(11)), 10) }
    }
}
