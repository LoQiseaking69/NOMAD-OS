package com.hermitech.nomados.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyTest {
    @Test fun formatsUsd() {
        assertEquals("$10,000.00", Money.format(1_000_000))
        assertEquals("-$5.05", Money.format(-505))
        assertEquals("$0.99", Money.format(99))
        assertEquals("1,234.50 GEL", Money.format(123_450, "GEL"))
        assertEquals("$1,200", Money.formatWhole(120_000))
    }

    @Test fun parsesInput() {
        assertEquals(125_050L, Money.parseToMinor("1,250.50"))
        assertEquals(9_000L, Money.parseToMinor("$90"))
        assertEquals(10L, Money.parseToMinor("0.1"))
        assertNull(Money.parseToMinor("-5"))
        assertNull(Money.parseToMinor("1.234"))
        assertNull(Money.parseToMinor("abc"))
        assertNull(Money.parseToMinor(""))
    }

    @Test fun roundTripsInput() {
        assertEquals("12.30", Money.toInput(1_230))
    }
}
