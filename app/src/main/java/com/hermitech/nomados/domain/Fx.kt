package com.hermitech.nomados.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

/**
 * An exchange rate sourced through a configured provider or entered by the user:
 * [basePerUnitMicros] is how many base-currency units one unit of [currency] is worth, times
 * 1,000,000 (so 0.364 becomes 364000). Every rate carries its source day (data rules 2 and 7).
 */
data class FxRate(val currency: String, val basePerUnitMicros: Long, val asOf: LocalDate, val sourceNote: String = "")

data class FxNormalized(val entries: List<LedgerEntry>, val convertedCount: Int)

class FxTable(val baseCurrency: String, rates: List<FxRate>) {
    private val byCurrency = rates.filter { it.basePerUnitMicros > 0 && !it.currency.equals(baseCurrency, true) }
        .associateBy { it.currency.uppercase() }

    val rates: List<FxRate> get() = byCurrency.values.sortedBy { it.currency }

    fun rate(currency: String): FxRate? = byCurrency[currency.uppercase()]

    fun canConvert(currency: String): Boolean = currency.equals(baseCurrency, true) || rate(currency) != null

    /** Amount in base minor units, or null when no rate is recorded for [currency]. */
    fun toBase(amountMinor: Long, currency: String): Long? {
        if (currency.equals(baseCurrency, true)) return amountMinor
        val r = rate(currency) ?: return null
        return Fx.convert(amountMinor, r.basePerUnitMicros)
    }

    /**
     * Rewrites entries that have a recorded rate into the base currency. Entries without a rate
     * stay in their own currency, so the finance engine still leaves them out and counts them.
     */
    fun normalize(entries: List<LedgerEntry>): FxNormalized {
        var converted = 0
        val out = entries.map { e ->
            if (e.currency.equals(baseCurrency, true)) return@map e.copy(currency = baseCurrency)
            val base = toBase(e.amountMinor, e.currency) ?: return@map e
            converted++
            e.copy(amountMinor = base, currency = baseCurrency)
        }
        return FxNormalized(out, converted)
    }

    companion object {
        val EMPTY = FxTable("USD", emptyList())
    }
}

object Fx {
    const val MICROS = 1_000_000L
    /** A rate older than this is shown as stale and should be re-checked. */
    const val STALE_AFTER_DAYS = 30L
    private val CODE = Regex("^[A-Z]{3}$")

    fun isCurrencyCode(text: String): Boolean = CODE.matches(text)

    fun convert(amountMinor: Long, basePerUnitMicros: Long): Long =
        BigDecimal.valueOf(amountMinor).multiply(BigDecimal.valueOf(basePerUnitMicros))
            .divide(BigDecimal.valueOf(MICROS), 0, RoundingMode.HALF_EVEN).longValueExact()

    /** Parses "0.3642" or "1,250.5" into micros. Up to 6 decimals, must be above zero. */
    fun parseRate(text: String): Long? {
        val v = text.trim().replace(",", "").toBigDecimalOrNull() ?: return null
        if (v.signum() <= 0 || v.stripTrailingZeros().scale() > 6) return null
        return runCatching { v.movePointRight(6).setScale(0, RoundingMode.UNNECESSARY).longValueExact() }.getOrNull()
    }

    fun formatRate(micros: Long): String = BigDecimal.valueOf(micros, 6).stripTrailingZeros().toPlainString()

    fun isStale(rate: FxRate, today: LocalDate): Boolean = today.toEpochDay() - rate.asOf.toEpochDay() > STALE_AFTER_DAYS
}
