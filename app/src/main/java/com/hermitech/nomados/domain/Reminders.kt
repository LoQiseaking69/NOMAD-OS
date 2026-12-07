package com.hermitech.nomados.domain

import java.time.LocalDate

enum class ReminderSource { STAY_LIMIT, DOCUMENT, READINESS, FACT, USER }

data class Reminder(val title: String, val due: LocalDate, val source: ReminderSource)

object ReminderEngine {
    const val STAY_LEAD_DAYS = 7L
    const val EXPIRY_LEAD_DAYS = 30L

    fun fromStays(assessments: List<StayAssessment>): List<Reminder> = assessments.map {
        val title = if (it.overstay) "Planned stay in ${it.country} exceeds ${it.limitDays} days"
        else "Leave ${it.country} by ${it.lastAllowedDay}"
        Reminder(title, it.lastAllowedDay.minusDays(STAY_LEAD_DAYS), ReminderSource.STAY_LIMIT)
    }

    fun fromExpiry(title: String, expires: LocalDate, source: ReminderSource): Reminder =
        Reminder("$title expires $expires", expires.minusDays(EXPIRY_LEAD_DAYS), source)

    /** Reminders due from [today] - 1 day onward, soonest first, limited to [horizonDays]. */
    fun upcoming(all: List<Reminder>, today: LocalDate, horizonDays: Long = 365): List<Reminder> =
        all.filter { !it.due.isBefore(today.minusDays(1)) && !it.due.isAfter(today.plusDays(horizonDays)) }
            .sortedBy { it.due }

    fun overdue(all: List<Reminder>, today: LocalDate): List<Reminder> = all.filter { it.due.isBefore(today) }.sortedBy { it.due }
}
