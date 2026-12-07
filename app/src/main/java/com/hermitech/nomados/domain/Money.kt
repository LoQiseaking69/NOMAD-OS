package com.hermitech.nomados.domain

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

/**
 * All amounts are stored as Long minor units (cents). Currencies without
 * minor units are still stored x100 so every amount uses one scale.
 */
object Money {
    fun format(minor: Long, currency: String = "USD"): String {
        val sign = if (minor < 0) "-" else ""
        val a = abs(minor)
        val grouped = (a / 100).toString().reversed().chunked(3).joinToString(",").reversed()
        val cents = (a % 100).toString().padStart(2, '0')
        return if (currency == "USD") "$sign\$$grouped.$cents" else "$sign$grouped.$cents $currency"
    }

    /** Whole-unit format for dashboards: $10,000 */
    fun formatWhole(minor: Long, currency: String = "USD"): String {
        val sign = if (minor < 0) "-" else ""
        val grouped = (abs(minor) / 100).toString().reversed().chunked(3).joinToString(",").reversed()
        return if (currency == "USD") "$sign\$$grouped" else "$sign$grouped $currency"
    }

    /** Parses user input such as "1,250.50" or "$90" into minor units. Rejects negatives. */
    fun parseToMinor(text: String): Long? {
        val cleaned = text.trim().replace(",", "").removePrefix("$").trim()
        if (cleaned.isEmpty()) return null
        val value = cleaned.toBigDecimalOrNull() ?: return null
        if (value.signum() < 0 || value.scale() > 2) return null
        return try {
            value.movePointRight(2).setScale(0, RoundingMode.UNNECESSARY).longValueExact()
        } catch (e: ArithmeticException) {
            null
        }
    }

    fun toInput(minor: Long): String = BigDecimal.valueOf(minor, 2).toPlainString()
}
