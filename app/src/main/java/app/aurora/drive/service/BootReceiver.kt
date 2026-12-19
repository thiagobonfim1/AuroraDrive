package app.aurora.drive.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import app.aurora.drive.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Recebe o aviso de que a central ligou. Registra o evento (aparece em Ajustes, para diagnóstico)
 * e, se a opção estiver ativa, pede ao BootStartService para trazer o launcher para frente.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in BOOT_ACTIONS) return

        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                val settings = SettingsStore(app)
                val overlay = Settings.canDrawOverlays(app)
                settings.appendEvent("$action|${System.currentTimeMillis()}|sobrepor=${if (overlay) "sim" else "nao"}")
                if (settings.forceHome.first()) {
                    runCatching { app.startService(Intent(app, BootStartService::class.java)) }
                    WakeMonitorService.start(app)
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private val BOOT_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            "android.intent.action.QUICKBOOT_POWERON",
            "com.htc.intent.action.QUICKBOOT_POWERON",
            "android.intent.action.ACTION_BOOT_IPO",
        )
    }
}
