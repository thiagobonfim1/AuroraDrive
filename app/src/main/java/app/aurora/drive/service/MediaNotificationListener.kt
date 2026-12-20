package app.aurora.drive.service

import android.service.notification.NotificationListenerService
import app.aurora.drive.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * O Android só permite ler as sessões de mídia ativas de apps que têm um NotificationListenerService
 * habilitado. Este serviço é religado pelo próprio sistema sempre que o processo morre, o que o torna
 * o gancho confiável para saber que a central acabou de ligar: ao reconectar, decidimos se o
 * launcher precisa voltar para frente.
 */
class MediaNotificationListener : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onListenerConnected() {
        super.onListenerConnected()
        scope.launch {
            SettingsStore(applicationContext).appendEvent("listener|${System.currentTimeMillis()}|conectado")
            HomeLauncher.onSystemRevived(applicationContext)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
