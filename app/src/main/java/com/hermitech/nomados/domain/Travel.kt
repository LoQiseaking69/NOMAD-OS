package com.hermitech.nomados.domain

import java.time.LocalDate

data class CostEstimate(
    val accommodationMinor: Long = 0,
    val foodMinor: Long = 0,
    val transportMinor: Long = 0,
    val connectivityMinor: Long = 0,
    val otherMinor: Long = 0
) {
    val totalMonthlyMinor: Long get() = accommodationMinor + foodMinor + transportMinor + connectivityMinor + otherMinor
    val isSet: Boolean get() = totalMonthlyMinor > 0
}

/** A planned or booked stay. Arrival and departure days both count as days present. */
data class Stay(
    val country: String,
    val city: String,
    val arrive: LocalDate,
    val depart: LocalDate
) {
    val daysPresent: Long get() = depart.toEpochDay() - arrive.toEpochDay() + 1
    val nights: Long get() = depart.toEpochDay() - arrive.toEpochDay()
}

data class ItineraryIssue(val message: String)

object TravelEngine {
    private val EXCLUDED = setOf("thailand", "th", "tha", "kingdom of thailand", "siam", "ประเทศไทย")

    /** Data rule 6: no Thailand destinations or itinerary entries. */
    fun isExcludedCountry(country: String): Boolean = country.trim().lowercase() in EXCLUDED

    /** Prorates a monthly estimate over a number of nights (365/12 days per month). */
    fun prorate(monthlyMinor: Long, nights: Long): Long = if (nights <= 0) 0 else (monthlyMinor * nights * 12 + 182) / 365

    fun validate(stays: List<Stay>): List<ItineraryIssue> {
        val issues = mutableListOf<ItineraryIssue>()
        stays.forEach {
            if (it.depart.isBefore(it.arrive)) issues += ItineraryIssue("${it.city}: departure is before arrival")
            if (isExcludedCountry(it.country)) issues += ItineraryIssue("${it.city}: Thailand is excluded")
        }
        stays.sortedBy { it.arrive }.zipWithNext().forEach { (a, b) ->
            if (b.arrive.isBefore(a.depart)) issues += ItineraryIssue("${a.city} and ${b.city} overlap")
        }
        return issues
    }

    /** Distinct calendar days present in each country during [year]. Partial days count as present. */
    fun daysByCountry(stays: List<Stay>, year: Int): Map<String, Int> {
        val days = mutableMapOf<String, MutableSet<Long>>()
        stays.forEach { s ->
            var d = s.arrive
            while (!d.isAfter(s.depart)) {
                if (d.year == year) days.getOrPut(s.country) { mutableSetOf() } += d.toEpochDay()
                d = d.plusDays(1)
            }
        }
        return days.mapValues { it.value.size }.toList().sortedByDescending { it.second }.toMap()
    }
}
