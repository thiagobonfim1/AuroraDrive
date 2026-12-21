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

    /** A abertura automática pode ser pausada pelo usuário (por exemplo, para atualizar o app). */
    suspend fun isPaused(context: Context): Boolean =
        SettingsStore(context.applicationContext).pauseUntil.first() > System.currentTimeMillis()

    /**
     * Chamado quando o sistema reconecta o serviço de mídia, o que acontece logo depois que o
     * firmware encerra o app (por exemplo, ao desligar o carro) e o Android o recria sozinho.
     * Se o usuário abriu o app, ele já estará visível e nada é feito.
     */
    suspend fun onSystemRevived(context: Context) {
        val app = context.applicationContext
        val settings = SettingsStore(app)
        if (!settings.forceHome.first()) return
        delay(maxOf(settings.forceHomeDelay.first(), 2) * 1000L)
        if (AppVisibility.resumed) {
            settings.appendEvent("decisao|${System.currentTimeMillis()}|revive ignorado: o launcher ja esta na frente")
            return
        }
        requestFront(app, "revive", respectIntentional = false)
    }

    /**
     * Pede para trazer o launcher para frente SE fizer sentido: respeita a pausa e só age quando o
     * launcher original está na frente (com Acesso ao uso) ou quando o Aurora estava na frente ao ser
     * encerrado (sem Acesso ao uso). Nunca tira o usuário de um app que ele abriu.
     */
    suspend fun requestFront(context: Context, reason: String, respectIntentional: Boolean = true) {
        val app = context.applicationContext
        val settings = SettingsStore(app)
        if (isPaused(app)) {
            settings.appendEvent("decisao|${System.currentTimeMillis()}|$reason ignorado: abertura automatica pausada")
            return
        }
        if (ForegroundGuard.recentlyUpdated(app)) {
            settings.appendEvent("decisao|${System.currentTimeMillis()}|$reason ignorado: o app acabou de ser instalado/atualizado (menos de 30 s)")
            return
        }
        val why = ForegroundGuard.decide(app)
        if (why == null) {
            settings.appendEvent(
                "decisao|${System.currentTimeMillis()}|$reason ignorado: nada indica que a central acabou de ligar " +
                    "[${ForegroundGuard.describe(app)}]"
            )
            return
        }
        settings.appendEvent("decisao|${System.currentTimeMillis()}|$reason: $why [${ForegroundGuard.describe(app)}]")
        assertHome(app, reason, respectIntentional)
    }

    /**
     * Traz o Aurora Drive para frente e vigia por 40 s. Com "Acesso ao uso", só insiste se o app na
     * frente for o launcher original; se for outro app (instalador, Waze, Ajustes...), desiste.
     * Sem esse acesso, não insiste depois da primeira tentativa.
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
                if (isPaused(app)) {
                    settings.appendEvent("vigilancia|${System.currentTimeMillis()}|parou: abertura automatica pausada")
                    return
                }
                if (respectIntentional && AppVisibility.intentionalAway) {
                    settings.appendEvent("vigilancia|${System.currentTimeMillis()}|parou: outro app foi aberto pelo launcher")
                    return
                }
                if (!AppVisibility.resumed) {
                    if (attempts > 0) {
                        if (!ForegroundGuard.hasUsageAccess(app)) {
                            settings.appendEvent("vigilancia|${System.currentTimeMillis()}|parou: sem Acesso ao uso, nao insisto")
                            return
                        }
                        val top = ForegroundGuard.topPackage(app)
                        if (ForegroundGuard.isTransient(top)) {
                            delay(STEP_MS)
                            continue
                        }
                        if (top == null || top !in ForegroundGuard.homePackages(app)) {
                            settings.appendEvent("vigilancia|${System.currentTimeMillis()}|parou: outro app na frente (${top ?: "?"})")
                            return
                        }
                    }
                    attempts++
                    // Tentativas pares usam uma janela invisível de 1 px (permitida pela permissão de
                    // sobreposição); as ímpares abrem direto. O log mostra qual método funciona.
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
