package com.hermitech.nomados.api

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.hermitech.nomados.MainActivity
import com.hermitech.nomados.data.NomadDatabase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** The API's state, for the settings screen. */
data class ApiStatus(val running: Boolean = false, val detail: String = "Off")

/**
 * Runs the local API. With "keep running" on it is a foreground service with a quiet notification,
 * so CortexBoard and the wealth desk can reach NOMAD OS while it's in the background; otherwise it
 * runs only while the app is open.
 */
class NomadApiService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val settings = ApiSettings.get(this)
        val c = settings.config.value
        if (intent?.action == ACTION_STOP || !c.enabled) { stopEverything(); return START_NOT_STICKY }
        if (c.background) {
            val notification = notification(c)
            if (Build.VERSION.SDK_INT >= 34) ServiceCompat.startForeground(this, NOTE_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            else startForeground(NOTE_ID, notification)
        }
        ensure(this)
        return if (c.background) START_STICKY else START_NOT_STICKY
    }

    override fun onDestroy() { server?.stop(); _status.value = ApiStatus(false, "Off"); super.onDestroy() }

    private fun stopEverything() {
        server?.stop(); _status.value = ApiStatus(false, "Off")
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun notification(c: ApiConfig): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL, "Local API", NotificationManager.IMPORTANCE_MIN).apply { description = "Shown while NOMAD OS's local API is on" })
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL) else @Suppress("DEPRECATION") Notification.Builder(this)
        return builder.setSmallIcon(android.R.drawable.stat_sys_data_bluetooth).setContentTitle("NOMAD OS API on")
            .setContentText("127.0.0.1:${c.port} · ${c.tokens.size} client(s)").setContentIntent(open).setOngoing(true).build()
    }

    companion object {
        private const val CHANNEL = "nomad_api"
        private const val NOTE_ID = 8791
        const val ACTION_STOP = "com.hermitech.nomados.api.STOP"
        @Volatile private var server: LoopbackServer? = null
        @Volatile private var port: Int = -1
        private val _status = MutableStateFlow(ApiStatus())
        val status: StateFlow<ApiStatus> = _status

        /** Starts, restarts or stops the server to match the settings. Safe to call often. */
        @Synchronized fun ensure(context: Context) {
            val settings = ApiSettings.get(context)
            val c = settings.config.value
            if (!c.enabled) { server?.stop(); port = -1; _status.value = ApiStatus(false, "Off"); return }
            val db = NomadDatabase.get(context)
            val s = server ?: LoopbackServer(NomadApi(db.nomadDao(), db.wealthDao(), { settings.config.value }), { settings.config.value }).also { server = it }
            if (!s.running || port != c.port) {
                _status.value = try { s.start(c.port); port = c.port; ApiStatus(true, "Listening on ${c.mcpUrl()}") }
                catch (e: Exception) { ApiStatus(false, "Couldn't open port ${c.port}: ${e.message}") }
            }
        }

        /** Applies the settings: the service when "keep running" is on, the in-app server otherwise. */
        fun sync(context: Context) {
            val c = ApiSettings.get(context).config.value
            val intent = Intent(context, NomadApiService::class.java)
            when {
                !c.enabled -> { context.startService(intent.setAction(ACTION_STOP)); ensure(context) }
                c.background && Build.VERSION.SDK_INT >= 26 -> context.startForegroundService(intent)
                else -> ensure(context)
            }
        }
    }
}
