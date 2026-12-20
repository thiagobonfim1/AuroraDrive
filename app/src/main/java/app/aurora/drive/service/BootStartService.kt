package app.aurora.drive.service

import android.app.Service
import android.content.Intent
import android.os.IBinder
import app.aurora.drive.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Serviço de vida curta: espera o tempo configurado (para o launcher original da central
 * terminar de abrir) e então traz o Aurora Drive para frente. Em Android 10+ isso só é
 * permitido a um app em segundo plano se ele tiver a permissão "Sobrepor outros apps".
 */
class BootStartService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        scope.launch {
            val delaySeconds = SettingsStore(applicationContext).forceHomeDelay.first().coerceIn(0, 30)
            delay(delaySeconds * 1000L)
            val isTest = intent?.getBooleanExtra(EXTRA_TEST, false) == true
            HomeLauncher.assertHome(
                applicationContext,
                if (isTest) "teste" else "partida",
                respectIntentional = !isTest,
            )
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_TEST = "test"
    }
}
