package com.hermitech.nomados.domain

import java.time.LocalDate

/** Data rule 3: work permission is never inferred from entry or residence permission. */
enum class WorkPermission { UNKNOWN, NOT_PERMITTED, PERMITTED }

enum class Verification { UNVERIFIED, VERIFIED, OUTDATED }

enum class BookingStatus { PLANNED, CONFIRMED }

/** A stay limit from a sourced fact. windowDays = 0 means the limit applies per entry. */
data class StayRule(val country: String, val maxStayDays: Int, val windowDays: Int)

data class StayAssessment(
    val country: String,
    val city: String,
    val arrive: LocalDate,
    val depart: LocalDate,
    val daysUsed: Int,
    val limitDays: Int,
    val lastAllowedDay: LocalDate,
    val overstay: Boolean
)

data class SourcedFactCheck(val valid: Boolean, val problems: List<String>)

object ComplianceEngine {
    const val REVERIFY_AFTER_DAYS = 90L

    /** Data rule 2: an external fact needs a source URL, jurisdiction and retrieval time. */
    fun checkFact(sourceUrl: String, jurisdiction: String, retrievedAtMillis: Long?): SourcedFactCheck {
        val problems = mutableListOf<String>()
        if (!sourceUrl.trim().startsWith("https://")) problems += "Source URL must start with https://"
        if (jurisdiction.isBlank()) problems += "Jurisdiction is required"
        if (retrievedAtMillis == null || retrievedAtMillis <= 0) problems += "Retrieval time is required"
        return SourcedFactCheck(problems.isEmpty(), problems)
    }

    fun needsReverify(retrievedOn: LocalDate, today: LocalDate): Boolean =
        today.toEpochDay() - retrievedOn.toEpochDay() > REVERIFY_AFTER_DAYS

    /** Data rule 4: nothing is confirmed without a confirmation record. */
    fun effectiveStatus(requested: BookingStatus, confirmationRef: String?): BookingStatus =
        if (requested == BookingStatus.CONFIRMED && !confirmationRef.isNullOrBlank()) BookingStatus.CONFIRMED else BookingStatus.PLANNED

    fun assess(stays: List<Stay>, rules: List<StayRule>): List<StayAssessment> {
        val byCountry = rules.groupBy { it.country.trim().lowercase() }
        val result = mutableListOf<StayAssessment>()
        stays.groupBy { it.country.trim().lowercase() }.forEach { (key, countryStays) ->
            val rule = byCountry[key]?.minByOrNull { it.maxStayDays } ?: return@forEach
            if (rule.maxStayDays <= 0) return@forEach
            val sorted = countryStays.sortedBy { it.arrive }
            if (rule.windowDays <= 0) {
                mergeContinuous(sorted).forEach { s ->
                    val used = s.daysPresent.toInt()
                    val last = s.arrive.plusDays(rule.maxStayDays - 1L)
                    result += StayAssessment(s.country, s.city, s.arrive, s.depart, used, rule.maxStayDays, last, used > rule.maxStayDays)
                }
            } else {
                val present = sorted.flatMap { s -> (s.arrive.toEpochDay()..s.depart.toEpochDay()).toList() }.toSortedSet()
                sorted.forEach { s ->
                    val windowStart = s.depart.toEpochDay() - rule.windowDays + 1
                    val used = present.count { it in windowStart..s.depart.toEpochDay() }
                    val last = lastAllowedRolling(present, s.arrive.toEpochDay(), rule)
                    result += StayAssessment(s.country, s.city, s.arrive, s.depart, used, rule.maxStayDays, LocalDate.ofEpochDay(last), used > rule.maxStayDays)
                }
            }
        }
        return result.sortedBy { it.arrive }
    }

    /** Joins stays where the next arrival is the same day as, or the day after, the previous departure. */
    private fun mergeContinuous(sorted: List<Stay>): List<Stay> {
        val out = mutableListOf<Stay>()
        sorted.forEach { s ->
            val prev = out.lastOrNull()
            if (prev != null && s.arrive.toEpochDay() <= prev.depart.toEpochDay() + 1) {
                out[out.lastIndex] = prev.copy(depart = maxOf(prev.depart, s.depart), city = "${prev.city} → ${s.city}")
            } else {
                out += s
            }
        }
        return out
    }

    /**
     * Last day you could stay if you arrived on [arriveDay] and stayed every day after,
     * counting earlier presence in the rolling window.
     */
    private fun lastAllowedRolling(present: Set<Long>, arriveDay: Long, rule: StayRule): Long {
        val before = present.filter { it < arriveDay }
        var day = arriveDay
        val limit = arriveDay + rule.maxStayDays + rule.windowDays
        while (day <= limit) {
            val start = day - rule.windowDays + 1
            val used = before.count { it >= start } + (day - maxOf(arriveDay, start) + 1).toInt()
            if (used > rule.maxStayDays) return day - 1
            day++
        }
        return limit
    }
}
