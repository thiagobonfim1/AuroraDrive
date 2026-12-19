package app.aurora.drive.service

import android.content.Context
import android.content.Intent
import android.provider.Settings
import app.aurora.drive.MainActivity
import app.aurora.drive.data.SettingsStore
import kotlinx.coroutines.delay

/** Marcado pela MainActivity; permite saber se uma tentativa de abrir o launcher funcionou. */
object AppVisibility {
    @Volatile
    var resumed: Boolean = false
}

object HomeLauncher {

    /**
     * Tenta trazer o Aurora Drive para frente e registra no log de Ajustes se ele ficou visível.
     * Se "visivel=nao", o Android bloqueou a abertura (normalmente falta "Sobrepor outros apps").
     */
    suspend fun bringToFront(context: Context, reason: String) {
        val app = context.applicationContext
        val intent = Intent(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        val started = runCatching { app.startActivity(intent) }.isSuccess
        delay(2500)
        val visible = AppVisibility.resumed
        SettingsStore(app).appendEvent(
            "tentativa|${System.currentTimeMillis()}|$reason; " +
                "iniciou=${if (started) "sim" else "nao"}; " +
                "visivel=${if (visible) "sim" else "nao"}; " +
                "sobrepor=${if (Settings.canDrawOverlays(app)) "sim" else "nao"}"
        )
    }
}
