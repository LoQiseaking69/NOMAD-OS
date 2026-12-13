package com.hermitech.nomados.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class AlarmPlannerTest {
    private val zone: ZoneId = ZoneOffset.UTC
    private val today = LocalDate.parse("2027-03-10")
    private fun at(date: String, hour: Int) = LocalDate.parse(date).atTime(hour, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun r(title: String, due: String) = Reminder(title, LocalDate.parse(due), ReminderSource.USER)

    @Test fun schedulesAtNineOnTheDueDay() {
        val plan = AlarmPlanner.plan(listOf(r("Visa", "2027-03-12")), today, at("2027-03-10", 8), zone, emptySet())
        assertEquals(at("2027-03-12", 9), plan.alarms.single().atMillis)
    }

    @Test fun dueTodayAfterNineIsPostedSoonOnce() {
        val now = at("2027-03-10", 15)
        val reminder = r("Insurance", "2027-03-10")
        val first = AlarmPlanner.plan(listOf(reminder), today, now, zone, emptySet())
        assertEquals(now + AlarmPlanner.CATCH_UP_DELAY_MILLIS, first.alarms.single().atMillis)
        // After it was delivered, re-planning (an edit, a reboot) must not post it again.
        val again = AlarmPlanner.plan(listOf(reminder), today, now + 120_000, zone, setOf(reminder.key))
        assertTrue(again.alarms.isEmpty())
        assertEquals(setOf(reminder.key), again.delivered)
    }

    @Test fun skipsPastRemindersAndForgetsTheirKeys() {
        val past = r("Old", "2027-03-09")
        val plan = AlarmPlanner.plan(listOf(past), today, at("2027-03-10", 8), zone, setOf(past.key, "gone"))
        assertTrue(plan.alarms.isEmpty())
        assertTrue(plan.delivered.isEmpty())
    }

    @Test fun respectsTheAlarmLimitSoonestFirst() {
        val reminders = (1..50).map { r("R$it", today.plusDays(it.toLong()).toString()) }.shuffled()
        val plan = AlarmPlanner.plan(reminders, today, at("2027-03-10", 8), zone, emptySet(), max = 5)
        assertEquals(listOf("R1", "R2", "R3", "R4", "R5"), plan.alarms.map { it.title })
    }

    @Test fun duplicateRemindersBecomeOneAlarm() {
        val plan = AlarmPlanner.plan(listOf(r("Same", "2027-03-11"), r("Same", "2027-03-11")), today, at("2027-03-10", 8), zone, emptySet())
        assertEquals(1, plan.alarms.size)
    }

    @Test fun followsTheLocalTimeZone() {
        val tokyo = ZoneId.of("Asia/Tokyo")
        val plan = AlarmPlanner.plan(listOf(r("Leave", "2027-03-12")), today, 0L, tokyo, emptySet())
        assertEquals(LocalDate.parse("2027-03-12").atTime(9, 0).atZone(tokyo).toInstant().toEpochMilli(), plan.alarms.single().atMillis)
    }
}
