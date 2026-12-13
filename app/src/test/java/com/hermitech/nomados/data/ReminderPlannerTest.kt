package com.hermitech.nomados.data

import com.hermitech.nomados.domain.ReminderSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ReminderPlannerTest {
    private val today = LocalDate.parse("2027-03-10")

    @Test fun buildsStayExpiryAndUserReminders() {
        val dest = DestinationEntity(id = 1, city = "Fukuoka", country = "Japan")
        val leg = ItineraryLegEntity(id = 1, destinationId = 1, arriveEpochDay = LocalDate.parse("2027-03-01").toEpochDay(),
            departEpochDay = LocalDate.parse("2027-06-30").toEpochDay())
        val fact = SourcedFactEntity(id = 1, category = "IMMIGRATION", country = "Japan", title = "Visa-free", maxStayDays = 90,
            sourceUrl = "https://example.go.jp", jurisdiction = "Japan", retrievedAtMillis = today.toEpochMillis())
        val doc = DocumentEntity(id = 1, title = "Passport", kind = "ID", storedFileName = "a.enc", mimeType = "x", sizeBytes = 1,
            addedAtMillis = 0, expiresEpochDay = LocalDate.parse("2027-12-01").toEpochDay())
        val mine = listOf(ReminderEntity(id = 1, title = "Call bank", dueEpochDay = today.plusDays(3).toEpochDay()),
            ReminderEntity(id = 2, title = "Done already", dueEpochDay = today.toEpochDay(), done = true))

        val assessments = ReminderPlanner.assessments(listOf(leg), listOf(dest), listOf(fact))
        val all = ReminderPlanner.build(assessments, listOf(fact), listOf(doc), emptyList(), mine, today)

        assertEquals(setOf(ReminderSource.STAY_LIMIT, ReminderSource.DOCUMENT, ReminderSource.USER), all.map { it.source }.toSet())
        val stay = all.single { it.source == ReminderSource.STAY_LIMIT }
        assertTrue(stay.title.contains("exceeds 90 days"))
        assertEquals(LocalDate.parse("2027-11-01"), all.single { it.source == ReminderSource.DOCUMENT }.due)
        assertTrue(all.none { it.title == "Done already" })
    }

    @Test fun oldFactsAskForReverification() {
        val fact = SourcedFactEntity(id = 1, category = "TAX", country = "Georgia", title = "Residency", sourceUrl = "https://x.ge",
            jurisdiction = "Georgia", retrievedAtMillis = today.minusDays(120).toEpochMillis())
        val all = ReminderPlanner.build(emptyList(), listOf(fact), emptyList(), emptyList(), emptyList(), today)
        assertEquals("Re-verify Georgia: Residency", all.single().title)
    }
}
