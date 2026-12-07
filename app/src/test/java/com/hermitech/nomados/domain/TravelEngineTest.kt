package com.hermitech.nomados.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TravelEngineTest {
    private fun d(s: String) = LocalDate.parse(s)

    @Test fun thailandExcluded() {
        assertTrue(TravelEngine.isExcludedCountry(" Thailand "))
        assertTrue(TravelEngine.isExcludedCountry("TH"))
        assertFalse(TravelEngine.isExcludedCountry("Georgia"))
    }

    @Test fun prorateMonthlyCost() {
        assertEquals(0, TravelEngine.prorate(100_000, 0))
        assertEquals(1_200_000, TravelEngine.prorate(100_000, 365))
        assertEquals(98_630, TravelEngine.prorate(100_000, 30))
    }

    @Test fun overlapAndOrderIssues() {
        val stays = listOf(
            Stay("Georgia", "Kutaisi", d("2027-01-01"), d("2027-01-20")),
            Stay("Georgia", "Tbilisi", d("2027-01-15"), d("2027-02-01")),
            Stay("Japan", "Fukuoka", d("2027-03-10"), d("2027-03-01"))
        )
        val issues = TravelEngine.validate(stays).map { it.message }
        assertTrue(issues.any { "overlap" in it })
        assertTrue(issues.any { "before arrival" in it })
    }

    @Test fun sameDayTransferIsNotOverlap() {
        val stays = listOf(
            Stay("Georgia", "Kutaisi", d("2027-01-01"), d("2027-01-20")),
            Stay("Georgia", "Tbilisi", d("2027-01-20"), d("2027-02-01"))
        )
        assertTrue(TravelEngine.validate(stays).isEmpty())
    }

    @Test fun taxDaysCountDistinctDaysInYear() {
        val stays = listOf(
            Stay("Georgia", "Kutaisi", d("2026-12-30"), d("2027-01-02")),
            Stay("Georgia", "Tbilisi", d("2027-01-02"), d("2027-01-05")),
            Stay("Vietnam", "Hue", d("2027-01-05"), d("2027-01-06"))
        )
        val days = TravelEngine.daysByCountry(stays, 2027)
        assertEquals(5, days["Georgia"]) // Jan 1-5, Jan 2 counted once
        assertEquals(2, days["Vietnam"])
    }
}
