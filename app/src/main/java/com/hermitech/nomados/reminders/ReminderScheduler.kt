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
import android.util.Log
import com.hermitech.nomados.MainActivity
import com.hermitech.nomados.data.NomadDatabase
import com.hermitech.nomados.data.ReminderPlanner
import com.hermitech.nomados.domain.AlarmPlanner
import com.hermitech.nomados.domain.PlanGate
import com.hermitech.nomados.domain.Reminder
import com.hermitech.nomados.domain.ReminderEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/**
 * Schedules one inexact alarm per upcoming reminder at 09:00 local time on its due day.
 * Alarms are re-registered when the app opens or data changes, and by [ReminderResyncReceiver]
 * after a reboot, an app update or a time or time-zone change.
 *
 * Each reminder is notified once: delivered keys are remembered, so re-planning after an
 * edit or a reboot does not post the same reminder again.
 */
object ReminderScheduler {
    const val CHANNEL_ID = "nomad_reminders"
    private const val TAG = "NomadReminders"
    private const val EXTRA_TITLE = "title"
    private const val EXTRA_KEY = "key"
    private const val PREFS = "nomad_reminders"
    private const val PREF_DELIVERED = "delivered_keys"
    /** One lock for planning and delivery; also stops an older database snapshot replacing a newer plan. */
    private val gate = PlanGate()

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Deadlines and reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Stay limits, document expiry and your own reminders"
            }
        )
    }

    fun scheduleAll(context: Context, reminders: List<Reminder>, today: LocalDate = LocalDate.now()) {
        gate.apply { applyPlan(context, reminders, today) }
    }

    private fun applyPlan(context: Context, reminders: List<Reminder>, today: LocalDate) {
        val am = context.getSystemService(AlarmManager::class.java)
        // Clear previously scheduled slots.
        for (i in 0 until AlarmPlanner.MAX_ALARMS) {
            pendingIntent(context, i, "", "", PendingIntent.FLAG_NO_CREATE)?.let { am.cancel(it); it.cancel() }
        }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val delivered = prefs.getStringSet(PREF_DELIVERED, null)?.toSet().orEmpty()
        val plan = AlarmPlanner.plan(reminders, today, System.currentTimeMillis(), ZoneId.systemDefault(), delivered)
        prefs.edit().putStringSet(PREF_DELIVERED, plan.delivered).apply()
        plan.alarms.forEachIndexed { i, a ->
            val pi = pendingIntent(context, i, a.title, a.key, PendingIntent.FLAG_UPDATE_CURRENT) ?: return@forEachIndexed
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, a.atMillis, pi)
        }
    }

    /** Rebuilds every reminder from the database and re-registers the alarms. */
    suspend fun rescheduleFromDatabase(context: Context, today: LocalDate = LocalDate.now()) {
        // If the app plans from its live state while this read runs, that plan is newer: keep it.
        val ticket = gate.ticket()
        val dao = NomadDatabase.get(context).nomadDao()
        val facts = dao.allFacts()
        val assessments = ReminderPlanner.assessments(dao.allLegs(), dao.allDestinations(), facts)
        val all = ReminderPlanner.build(assessments, facts, dao.allDocuments(), dao.allReadiness(), dao.allReminders(), today)
        val upcoming = ReminderEngine.upcoming(all, today)
        if (gate.applyIfCurrent(ticket) { applyPlan(context, upcoming, today) } == null) {
            Log.i(TAG, "Skipped a database resync: a newer plan was applied while it read")
        }
    }

    private fun pendingIntent(context: Context, slot: Int, title: String, key: String, flags: Int): PendingIntent? {
        val intent = Intent(context, ReminderReceiver::class.java).putExtra(EXTRA_TITLE, title).putExtra(EXTRA_KEY, key)
        return PendingIntent.getBroadcast(context, slot, intent, flags or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun markDelivered(context: Context, key: String) = gate.locked {
        if (key.isEmpty()) return@locked
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val delivered = prefs.getStringSet(PREF_DELIVERED, null)?.toMutableSet() ?: mutableSetOf()
        if (delivered.add(key)) prefs.edit().putStringSet(PREF_DELIVERED, delivered).apply()
    }

    internal fun show(context: Context, intent: Intent) {
        val key = intent.getStringExtra(EXTRA_KEY).orEmpty()
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        ensureChannel(context)
        val nm = context.getSystemService(NotificationManager::class.java)
        // If notifications or this channel are switched off, nothing would show: don't record it
        // as delivered, so it is posted once they are switched back on and alarms are re-planned.
        if (!nm.areNotificationsEnabled() || nm.getNotificationChannel(CHANNEL_ID)?.importance == NotificationManager.IMPORTANCE_NONE) return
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
        // The full key is the notification tag, so two reminders never replace each other.
        nm.notify(key.ifEmpty { title }, 0, notification)
        markDelivered(context, key)
    }

    internal fun resyncAsync(receiver: BroadcastReceiver, context: Context) {
        val pending = receiver.goAsync()
        val app = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                rescheduleFromDatabase(app)
            } catch (e: Exception) {
                Log.w(TAG, "Could not re-register reminders", e)
            } finally {
                pending.finish()
            }
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = ReminderScheduler.show(context, intent)
}

/**
 * Alarms are cleared when the phone restarts and are set in local time, so they are
 * re-registered after a reboot, an app update, a clock change or a time-zone change
 * (crossing time zones is routine for this app's user).
 */
class ReminderResyncReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in ACTIONS) return
        ReminderScheduler.resyncAsync(this, context)
    }

    companion object {
        val ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_TIME_CHANGED
        )
    }
}
