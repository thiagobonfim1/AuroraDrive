package app.aurora.drive

import android.app.Application
import app.aurora.drive.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Registra no log de Ajustes cada vez que o processo do Aurora Drive nasce. Se aparecer um
 * "iniciado" que você não provocou, o sistema da central encerrou o app antes (comum em centrais
 * que matam apps ao desligar o carro).
 */
class AuroraApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            SettingsStore(this@AuroraApp).appendEvent("processo|${System.currentTimeMillis()}|iniciado")
        }
    }
}
