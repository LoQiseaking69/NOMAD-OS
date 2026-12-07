package com.hermitech.nomados.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class FinanceEngineTest {
    private val today = LocalDate.of(2026, 12, 7)
    private fun exp(amount: Long, date: LocalDate, cat: String = "Food", cur: String = "USD") =
        LedgerEntry(amount, cur, Direction.EXPENSE, cat, date)
    private fun inc(amount: Long, date: LocalDate) = LedgerEntry(amount, "USD", Direction.INCOME, "Income", date)

    @Test fun baselineMatchesProfile() {
        val s = FinanceEngine.snapshot(1_000_000, 500_000, 90_000, emptyList(), "USD", today)
        assertEquals(1_000_000, s.balanceMinor)
        assertEquals(500_000, s.spendableMinor)
        assertEquals(BurnBasis.NONE, s.burnBasis)
        assertNull("no burn means no runway limit", s.runwayMonths)
        assertTrue(s.reserveIntact)
    }

    @Test fun foreignCurrencyIsExcludedNotConverted() {
        val s = FinanceEngine.snapshot(1_000_000, 500_000, 0, listOf(exp(10_000, today, cur = "GEL")), "USD", today)
        assertEquals(1_000_000, s.balanceMinor)
        assertEquals(1, s.excludedForeignCount)
    }

    @Test fun runwayFromHistory() {
        val entries = listOf(
            exp(150_000, LocalDate.of(2026, 9, 10)),
            exp(150_000, LocalDate.of(2026, 10, 10)),
            exp(150_000, LocalDate.of(2026, 11, 10)),
            inc(90_000, LocalDate.of(2026, 11, 1))
        )
        val s = FinanceEngine.snapshot(1_000_000, 500_000, 90_000, entries, "USD", today)
        // balance 10,000 - 4,500 + 900 = 6,400; spendable 1,400; net burn 1,500 - 900 = 600
        assertEquals(640_000, s.balanceMinor)
        assertEquals(140_000, s.spendableMinor)
        assertEquals(BurnBasis.HISTORY, s.burnBasis)
        assertEquals(150_000, s.monthlyBurnMinor)
        assertEquals(140_000.0 / 60_000.0, s.runwayMonths!!, 1e-9)
    }

    @Test fun plannedEstimateOverridesHistory() {
        val s = FinanceEngine.snapshot(1_000_000, 500_000, 90_000, emptyList(), "USD", today, plannedMonthlyCostMinor = 140_000)
        assertEquals(BurnBasis.PLANNED_ESTIMATE, s.burnBasis)
        assertEquals(10.0, s.runwayMonths!!, 1e-9)
    }

    @Test fun runwayZeroWhenReserveTouched() {
        val s = FinanceEngine.snapshot(1_000_000, 500_000, 0, listOf(exp(600_000, today)), "USD", today)
        assertEquals(0.0, s.runwayMonths!!, 0.0)
        assertFalse(s.reserveIntact)
        assertEquals(-100_000, s.spendableMinor)
    }

    @Test fun reserveLockBlocksBreach() {
        assertEquals(ReserveCheck.Allowed, FinanceEngine.reserveCheck(500_000, 500_000))
        assertEquals(ReserveCheck.WouldBreach(1), FinanceEngine.reserveCheck(500_000, 500_001))
    }

    @Test fun budgetsCountOnlyThisMonthAndCategory() {
        val entries = listOf(
            exp(20_000, today, "food"),
            exp(5_000, today, "Transport"),
            exp(99_999, today.minusMonths(1), "Food")
        )
        val st = FinanceEngine.budgetStatuses(listOf(Budget("Food", 15_000)), entries, "USD", YearMonth.from(today)).single()
        assertEquals(20_000, st.spentMinor)
        assertTrue(st.overBudget)
        assertEquals(1f, st.fraction)
    }

    @Test fun milestones() {
        val p = FinanceEngine.milestoneProgress(90_000, listOf(250_000, 120_000, 180_000))
        assertEquals(listOf(120_000L, 180_000L, 250_000L), p.map { it.targetMinor })
        assertEquals(0.75f, p[0].fraction, 1e-6f)
        assertFalse(p.any { it.reached })
    }
}
