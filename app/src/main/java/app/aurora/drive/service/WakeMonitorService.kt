package app.aurora.drive.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import app.aurora.drive.R
import app.aurora.drive.data.ButtonColorSync
import app.aurora.drive.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Fica ouvindo os avisos de "central ligou / acordou" (tela ligou, energia conectada e avisos
 * de quickboot dos fabricantes). Cada aviso é registrado em Ajustes e, se a opção estiver ativa,
 * traz o Aurora Drive para frente. Centrais como a TS18 dormem em vez de reiniciar, então o aviso
 * de BOOT_COMPLETED não chega ao acordar.
 */
class WakeMonitorService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var lastTrigger = 0L

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val action = intent.action ?: return
            handle(action)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startAsForeground()
        val filter = IntentFilter().apply { ACTIONS.forEach { addAction(it) } }
        ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        runCatching { unregisterReceiver(receiver) }
        scope.cancel()
        super.onDestroy()
    }

    private fun handle(action: String) {
        val now = System.currentTimeMillis()
        scope.launch {
            val settings = SettingsStore(applicationContext)
            settings.appendEvent("$action|$now|ouvido")
            if (action in NO_LAUNCH) return@launch
            launch {
                delay(5_000)
                ButtonColorSync.reapply(applicationContext, "ao acordar")
            }
            if (!settings.forceHome.first()) return@launch
            if (now - lastTrigger < DEBOUNCE_MS) return@launch
            lastTrigger = now
            delay(settings.forceHomeDelay.first().coerceIn(0, 30) * 1000L)
            HomeLauncher.requestFront(applicationContext, "evento ${action.substringAfterLast('.')}")
        }
    }

    private fun startAsForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.notif_title), NotificationManager.IMPORTANCE_LOW)
            )
        }
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(getString(R.string.notif_text))
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        private const val CHANNEL_ID = "aurora_monitor"
        private const val NOTIFICATION_ID = 1001
        private const val DEBOUNCE_MS = 15_000L

        private val NO_LAUNCH = setOf(Intent.ACTION_SCREEN_OFF, Intent.ACTION_POWER_DISCONNECTED)

        private val ACTIONS = listOf(
            Intent.ACTION_SCREEN_ON,
            Intent.ACTION_SCREEN_OFF,
            Intent.ACTION_USER_PRESENT,
            Intent.ACTION_POWER_CONNECTED,
            Intent.ACTION_POWER_DISCONNECTED,
            Intent.ACTION_DREAMING_STOPPED,
            "android.intent.action.QUICKBOOT_POWERON",
            "com.htc.intent.action.QUICKBOOT_POWERON",
            "android.intent.action.ACTION_BOOT_IPO",
            "android.intent.action.ACC_ON",
            "android.intent.action.ACC_OFF",
        )

        fun start(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(context, Intent(context, WakeMonitorService::class.java))
            }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, WakeMonitorService::class.java)) }
        }
    }
}
