package com.hermitech.nomados.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class FxTest {
    private val today = LocalDate.of(2027, 3, 10)
    private val gel = FxRate("GEL", 364_200, today.minusDays(3)) // 1 GEL = 0.3642 USD
    private val table = FxTable("USD", listOf(gel))

    @Test fun parsesAndFormatsRates() {
        assertEquals(364_200L, Fx.parseRate("0.3642"))
        assertEquals(1_250_500_000L, Fx.parseRate("1,250.5"))
        assertNull(Fx.parseRate("0"))
        assertNull(Fx.parseRate("-1"))
        assertNull(Fx.parseRate("0.12345678"))
        assertNull(Fx.parseRate("abc"))
        assertEquals("0.3642", Fx.formatRate(364_200))
    }

    @Test fun convertsWithBankersRounding() {
        assertEquals(3_642L, table.toBase(10_000, "GEL"))            // 100 GEL -> 36.42 USD
        assertEquals(2L, Fx.convert(3, 500_000))                      // 1.5 cents rounds to even: 2
        assertEquals(2L, Fx.convert(5, 500_000))                      // 2.5 cents rounds to even: 2
        assertEquals(500L, table.toBase(500, "usd"))                  // base passes through
        assertNull(table.toBase(100, "VND"))
    }

    @Test fun normalizeConvertsOnlyWhatItCan() {
        val entries = listOf(
            LedgerEntry(10_000, "GEL", Direction.EXPENSE, "Rent", today),
            LedgerEntry(5_000, "VND", Direction.EXPENSE, "Food", today),
            LedgerEntry(2_000, "USD", Direction.INCOME, "Gig", today)
        )
        val n = table.normalize(entries)
        assertEquals(1, n.convertedCount)
        assertEquals(listOf("USD", "VND", "USD"), n.entries.map { it.currency })
        val snap = FinanceEngine.snapshot(100_000, 0, 0, n.entries, "USD", today)
        assertEquals(100_000 - 3_642 + 2_000, snap.balanceMinor)
        assertEquals(1, snap.excludedForeignCount)
    }

    @Test fun ignoresRatesForTheBaseCurrencyAndNonPositiveRates() {
        val t = FxTable("USD", listOf(FxRate("USD", 2_000_000, today), FxRate("JPY", 0, today)))
        assertTrue(t.rates.isEmpty())
        assertTrue(t.canConvert("USD"))
        assertFalse(t.canConvert("JPY"))
    }

    @Test fun ratesGoStaleAfterThirtyDays() {
        assertFalse(Fx.isStale(gel, today))
        assertTrue(Fx.isStale(gel.copy(asOf = today.minusDays(31)), today))
    }

    @Test fun monthlyFlowsCoverSixMonthsOldestFirst() {
        val entries = listOf(
            LedgerEntry(1_000, "USD", Direction.INCOME, "Gig", LocalDate.of(2027, 3, 1)),
            LedgerEntry(400, "USD", Direction.EXPENSE, "Food", LocalDate.of(2027, 3, 2)),
            LedgerEntry(700, "USD", Direction.EXPENSE, "Rent", LocalDate.of(2026, 11, 5)),
            LedgerEntry(999, "GEL", Direction.EXPENSE, "Skipped", LocalDate.of(2027, 3, 2)),
            LedgerEntry(50, "USD", Direction.EXPENSE, "Too old", LocalDate.of(2026, 9, 30))
        )
        val flows = FinanceEngine.monthlyFlows(entries, "USD", today)
        assertEquals(6, flows.size)
        assertEquals(YearMonth.of(2026, 10), flows.first().month)
        assertEquals(YearMonth.of(2027, 3), flows.last().month)
        assertEquals(600L, flows.last().netMinor)
        assertEquals(700L, flows[1].expenseMinor)
    }
}
