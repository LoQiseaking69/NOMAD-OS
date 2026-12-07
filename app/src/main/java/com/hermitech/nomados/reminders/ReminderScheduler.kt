package com.hermitech.nomados.reminders

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.hermitech.nomados.MainActivity
import com.hermitech.nomados.domain.Reminder
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Schedules one inexact alarm per upcoming reminder at 09:00 local time on its
 * due day. Alarms are re-registered every time the app opens or data changes.
 */
object ReminderScheduler {
    const val CHANNEL_ID = "nomad_reminders"
    private const val MAX_SCHEDULED = 40
    private const val EXTRA_TITLE = "title"
    private const val EXTRA_ID = "id"

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Deadlines and reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Stay limits, document expiry and your own reminders"
            }
        )
    }

    fun scheduleAll(context: Context, reminders: List<Reminder>, today: LocalDate = LocalDate.now()) {
        val am = context.getSystemService(AlarmManager::class.java)
        // Clear previously scheduled slots.
        for (i in 0 until MAX_SCHEDULED) {
            pendingIntent(context, i, "", PendingIntent.FLAG_NO_CREATE)?.let { am.cancel(it); it.cancel() }
        }
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        reminders.filter { !it.due.isBefore(today) }.sortedBy { it.due }.take(MAX_SCHEDULED).forEachIndexed { i, r ->
            var at = r.due.atTime(LocalTime.of(9, 0)).atZone(zone).toInstant().toEpochMilli()
            if (at < now) at = now + 60_000
            val pi = pendingIntent(context, i, r.title, PendingIntent.FLAG_UPDATE_CURRENT) ?: return@forEachIndexed
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    private fun pendingIntent(context: Context, slot: Int, title: String, flags: Int): PendingIntent? {
        val intent = Intent(context, ReminderReceiver::class.java).putExtra(EXTRA_TITLE, title).putExtra(EXTRA_ID, slot)
        return PendingIntent.getBroadcast(context, slot, intent, flags or PendingIntent.FLAG_IMMUTABLE)
    }

    internal fun show(context: Context, intent: Intent) {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        ensureChannel(context)
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "NOMAD OS reminder" }
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = android.app.Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("NOMAD OS")
            .setContentText(title)
            .setStyle(android.app.Notification.BigTextStyle().bigText(title))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java)
            .notify(1000 + intent.getIntExtra(EXTRA_ID, 0), notification)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = ReminderScheduler.show(context, intent)
}
