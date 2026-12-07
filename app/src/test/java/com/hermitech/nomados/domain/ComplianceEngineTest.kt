package com.hermitech.nomados.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ComplianceEngineTest {
    private fun d(s: String) = LocalDate.parse(s)

    @Test fun factNeedsSource() {
        assertFalse(ComplianceEngine.checkFact("http://x", "", null).valid)
        assertTrue(ComplianceEngine.checkFact("https://example.gov", "Japan", 1L).valid)
    }

    @Test fun confirmationNeedsReference() {
        assertEquals(BookingStatus.PLANNED, ComplianceEngine.effectiveStatus(BookingStatus.CONFIRMED, " "))
        assertEquals(BookingStatus.CONFIRMED, ComplianceEngine.effectiveStatus(BookingStatus.CONFIRMED, "ABC123"))
    }

    @Test fun perEntryLimitMergesContinuousStays() {
        val stays = listOf(
            Stay("Japan", "Fukuoka", d("2027-01-01"), d("2027-02-15")),
            Stay("Japan", "Kumamoto", d("2027-02-15"), d("2027-04-10"))
        )
        val a = ComplianceEngine.assess(stays, listOf(StayRule("Japan", 90, 0))).single()
        assertEquals(100, a.daysUsed)
        assertEquals(d("2027-03-31"), a.lastAllowedDay)
        assertTrue(a.overstay)
    }

    @Test fun rollingWindowCountsEarlierVisits() {
        val stays = listOf(
            Stay("Vietnam", "Hue", d("2027-01-01"), d("2027-01-30")),   // 30 days
            Stay("Vietnam", "Da Nang", d("2027-03-01"), d("2027-03-20")) // 20 days
        )
        val a = ComplianceEngine.assess(stays, listOf(StayRule("Vietnam", 45, 180)))
        assertEquals(2, a.size)
        assertEquals(50, a[1].daysUsed)
        assertTrue(a[1].overstay)
        // 30 days already used in the window, so 15 more from Mar 1: last day Mar 15
        assertEquals(d("2027-03-15"), a[1].lastAllowedDay)
        assertFalse(a[0].overstay)
    }

    @Test fun noRuleMeansNoAssessment() {
        val stays = listOf(Stay("Georgia", "Kutaisi", d("2027-01-01"), d("2027-12-31")))
        assertTrue(ComplianceEngine.assess(stays, emptyList()).isEmpty())
    }

    @Test fun reverify() {
        assertTrue(ComplianceEngine.needsReverify(d("2026-01-01"), d("2026-06-01")))
        assertFalse(ComplianceEngine.needsReverify(d("2026-05-01"), d("2026-06-01")))
    }

    @Test fun staysBecomeReminders() {
        val a = ComplianceEngine.assess(
            listOf(Stay("Japan", "Fukuoka", d("2027-01-01"), d("2027-02-01"))),
            listOf(StayRule("Japan", 90, 0))
        )
        val r = ReminderEngine.fromStays(a).single()
        assertEquals(d("2027-03-24"), r.due)
        assertEquals(1, ReminderEngine.upcoming(listOf(r), d("2027-03-01")).size)
    }
}
