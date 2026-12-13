package com.hermitech.nomados.domain

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

enum class ReminderSource { STAY_LIMIT, DOCUMENT, READINESS, FACT, USER }

data class Reminder(val title: String, val due: LocalDate, val source: ReminderSource) {
    /** Stable identity used to remember which reminders were already notified. */
    val key: String get() = "${source.name}|$due|$title"
}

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

/** One notification to post at [atMillis]. */
data class PlannedAlarm(val key: String, val title: String, val atMillis: Long)

/**
 * [alarms] to register now, and [delivered] keys still worth remembering (reminders that
 * were already notified and are still pending), so the next plan does not repeat them.
 */
data class AlarmPlan(val alarms: List<PlannedAlarm>, val delivered: Set<String>)

/**
 * Decides which reminder notifications to register. Pure, so the app, the boot receiver
 * and the time-zone receiver all plan the same way and it can be unit tested.
 *
 * - Notifications go out at [NOTIFY_HOUR]:00 local time on the due day.
 * - A reminder due today whose hour has passed (phone was off, app opened late, time zone
 *   changed) is posted shortly after planning, but only once: keys in [delivered] are skipped.
 */
object AlarmPlanner {
    const val NOTIFY_HOUR = 9
    const val CATCH_UP_DELAY_MILLIS = 60_000L
    const val MAX_ALARMS = 40

    fun plan(
        reminders: List<Reminder>,
        today: LocalDate,
        nowMillis: Long,
        zone: ZoneId,
        delivered: Set<String>,
        max: Int = MAX_ALARMS
    ): AlarmPlan {
        val pending = reminders.filter { !it.due.isBefore(today) }.distinctBy { it.key }.sortedWith(compareBy({ it.due }, { it.title }))
        val pendingKeys = pending.mapTo(HashSet()) { it.key }
        val alarms = pending.asSequence()
            .filter { it.key !in delivered }
            .take(max.coerceAtLeast(0))
            .map { r ->
                val at = r.due.atTime(LocalTime.of(NOTIFY_HOUR, 0)).atZone(zone).toInstant().toEpochMilli()
                PlannedAlarm(r.key, r.title, if (at < nowMillis) nowMillis + CATCH_UP_DELAY_MILLIS else at)
            }
            .toList()
        return AlarmPlan(alarms, delivered.filterTo(HashSet()) { it in pendingKeys })
    }
}
