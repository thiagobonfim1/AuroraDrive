package app.aurora.drive.service

import android.service.notification.NotificationListenerService
import app.aurora.drive.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * O Android só permite ler as sessões de mídia ativas de apps que têm um NotificationListenerService
 * habilitado. Também registramos quando o sistema o reconecta (ajuda a entender quando o processo
 * é recriado pelo sistema).
 */
class MediaNotificationListener : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            SettingsStore(applicationContext).appendEvent("listener|${System.currentTimeMillis()}|conectado")
        }
    }
}
