package app.aurora.drive.service

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import app.aurora.drive.MainActivity
import app.aurora.drive.data.SettingsStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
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

    /** Momento (millis) do último app aberto pelo usuário a partir do launcher. */
    @Volatile
    var lastUserLaunch: Long = 0L
}

object HomeLauncher {

    private const val WATCH_MS = 40_000L
    private const val STEP_MS = 3_000L
    private val running = AtomicBoolean(false)

    /**
     * Chamado quando o sistema reconecta o serviço de mídia, o que acontece logo depois que o
     * firmware encerra o app (por exemplo, ao desligar o carro) e o Android o recria sozinho.
     * Se o usuário abriu o app, ele já estará visível e nada é feito.
     */
    suspend fun onSystemRevived(context: Context) {
        val app = context.applicationContext
        val settings = SettingsStore(app)
        if (!settings.forceHome.first()) return
        delay(maxOf(settings.forceHomeDelay.first(), 3) * 1000L)
        if (AppVisibility.resumed) {
            settings.appendEvent("revive|${System.currentTimeMillis()}|ignorado: o launcher ja esta na frente")
            return
        }
        val reason = ForegroundGuard.decide(app)
        if (reason == null) {
            settings.appendEvent("revive|${System.currentTimeMillis()}|ignorado: nada indica que a central acabou de ligar")
            return
        }
        settings.appendEvent("revive|${System.currentTimeMillis()}|$reason")
        assertHome(app, "revive", respectIntentional = false)
    }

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
                    // Tentativas pares usam uma janela invisível de 1 px (permitida pela permissão de
                    // sobreposição), que costuma liberar a abertura a partir do segundo plano. As
                    // ímpares abrem direto; assim o log mostra qual método funciona nesta central.
                    val anchor = if (attempts % 2 == 0) addAnchor(app) else null
                    val intent = Intent(app, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                    val started = runCatching { app.startActivity(intent) }.isSuccess
                    delay(1500)
                    val visible = AppVisibility.resumed
                    removeAnchor(app, anchor)
                    settings.appendEvent(
                        "tentativa|${System.currentTimeMillis()}|$reason #$attempts; " +
                            "ancora=${if (anchor != null) "sim" else "nao"}; " +
                            "iniciou=${if (started) "sim" else "nao"}; " +
                            "visivel=${if (visible) "sim" else "nao"}; " +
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

    private fun addAnchor(app: Context): View? {
        if (!Settings.canDrawOverlays(app)) return null
        return runCatching {
            val manager = app.getSystemService(WindowManager::class.java)
            val params = WindowManager.LayoutParams(
                1, 1, overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT,
            )
            val view = View(app)
            manager.addView(view, params)
            view
        }.getOrNull()
    }

    private fun removeAnchor(app: Context, view: View?) {
        if (view == null) return
        runCatching { app.getSystemService(WindowManager::class.java).removeViewImmediate(view) }
    }

    @Suppress("DEPRECATION")
    private fun overlayType(): Int =
        if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else WindowManager.LayoutParams.TYPE_PHONE
}
