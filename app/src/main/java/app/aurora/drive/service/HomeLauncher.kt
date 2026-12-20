package app.aurora.drive.service

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import app.aurora.drive.MainActivity
import app.aurora.drive.data.SettingsStore
import kotlinx.coroutines.delay
import java.util.concurrent.atomic.AtomicBoolean

/** Marcado pelo app; permite saber se o launcher está na frente e se o usuário se afastou de propósito. */
object AppVisibility {
    /** true enquanto a MainActivity está em primeiro plano. */
    @Volatile
    var resumed: Boolean = false

    /**
     * true quando o próprio usuário (ou a partida automática) abriu outro app a partir do launcher.
     * Nesse caso a vigilância para de trazer o launcher de volta.
     */
    @Volatile
    var intentionalAway: Boolean = false
}

object HomeLauncher {

    private const val WATCH_MS = 40_000L
    private const val STEP_MS = 3_000L
    private val running = AtomicBoolean(false)

    /**
     * Garante que o Aurora Drive fique na frente depois que a central liga/acorda.
     * Muitas centrais abrem o launcher original alguns segundos DEPOIS do nosso, cobrindo-o;
     * por isso conferimos a cada 3 s durante 40 s e voltamos se for preciso.
     * Cada tentativa e o resultado final vão para o log em Ajustes.
     */
    suspend fun assertHome(context: Context, reason: String, respectIntentional: Boolean = true) {
        if (!running.compareAndSet(false, true)) return
        val app = context.applicationContext
        val settings = SettingsStore(app)
        try {
            AppVisibility.intentionalAway = false
            val end = SystemClock.elapsedRealtime() + WATCH_MS
            var attempts = 0
            while (SystemClock.elapsedRealtime() < end) {
                if (respectIntentional && AppVisibility.intentionalAway) {
                    settings.appendEvent("vigilancia|${System.currentTimeMillis()}|parou: outro app foi aberto pelo launcher")
                    return
                }
                if (!AppVisibility.resumed) {
                    attempts++
                    val intent = Intent(app, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                    val started = runCatching { app.startActivity(intent) }.isSuccess
                    settings.appendEvent(
                        "tentativa|${System.currentTimeMillis()}|$reason #$attempts; " +
                            "iniciou=${if (started) "sim" else "nao"}; " +
                            "sobrepor=${if (Settings.canDrawOverlays(app)) "sim" else "nao"}"
                    )
                }
                delay(STEP_MS)
            }
            settings.appendEvent(
                "vigilancia|${System.currentTimeMillis()}|fim; tentativas=$attempts; " +
                    "visivel=${if (AppVisibility.resumed) "sim" else "nao"}"
            )
        } finally {
            running.set(false)
        }
    }
}
