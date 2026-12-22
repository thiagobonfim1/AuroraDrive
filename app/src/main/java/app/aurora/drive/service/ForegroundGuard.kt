package app.aurora.drive.service

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.SystemClock
import android.os.PowerManager
import android.os.Process
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Último estado conhecido da tela do launcher; sobrevive à morte do processo. */
object AppState {
    private const val PREFS = "aurora_state"
    private const val KEY_WAS_TOP = "was_top"

    fun setTop(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_WAS_TOP, value).commit()
    }

    fun wasTop(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_WAS_TOP, false)

    /** Chamado em onPause: só "desmarca" se a tela continua ligada (o usuário foi para outro app). */
    fun onPaused(context: Context) {
        val interactive = context.getSystemService(PowerManager::class.java)?.isInteractive ?: true
        if (interactive) setTop(context, false)
    }
}

/**
 * Decide se vale a pena trazer o launcher para frente quando o sistema recria o processo.
 * Com "Acesso ao uso" liberado, olha qual app está de fato na frente; sem ele, usa o último
 * estado salvo (o Aurora Drive estava na frente quando foi encerrado?).
 */
object ForegroundGuard {
    private const val OP_USAGE_STATS = "android:get_usage_stats"
    private const val EVENT_RESUMED = 1
    private const val TOP_WINDOW_MS = 12L * 60 * 60 * 1000

    @Suppress("DEPRECATION")
    fun hasUsageAccess(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = runCatching {
            ops.checkOpNoThrow(OP_USAGE_STATS, Process.myUid(), context.packageName)
        }.getOrDefault(AppOpsManager.MODE_ERRORED)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Último app que ficou em primeiro plano e quando (millis). */
    data class TopInfo(val pkg: String?, val atMillis: Long)

    /**
     * Quem estava na frente pela última vez: o pacote do evento "ACTIVITY_RESUMED" mais recente nas últimas
     * 12 horas. A janela é longa de propósito: se a central dormiu por horas, o launcher original foi
     * colocado na frente ao desligar e nenhum evento novo existe até a central acordar.
     */
    fun topInfo(context: Context): TopInfo? {
        val manager = context.getSystemService(UsageStatsManager::class.java) ?: return null
        val now = System.currentTimeMillis()
        val events = runCatching { manager.queryEvents(now - TOP_WINDOW_MS, now) }.getOrNull() ?: return null
        val event = android.app.usage.UsageEvents.Event()
        var pkg: String? = null
        var at = 0L
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == EVENT_RESUMED) {
                pkg = event.packageName
                at = event.timeStamp
            }
        }
        return TopInfo(pkg, at)
    }

    fun topPackage(context: Context): String? = topInfo(context)?.pkg

    /** Janelas do sistema (barra de status, diálogos) que não indicam troca de app. */
    fun isTransient(pkg: String?): Boolean = pkg == "com.android.systemui"

    /** Resumo para o log: o que o app enxergou ao decidir. */
    fun describe(context: Context): String {
        val usage = hasUsageAccess(context)
        val info = if (usage) topInfo(context) else null
        val whenText = info?.atMillis?.takeIf { it > 0 }
            ?.let { SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault()).format(Date(it)) } ?: "-"
        return "uso=${if (usage) "sim" else "nao"}; topo=${info?.pkg ?: "?"} ($whenText); " +
            "estadoSalvo=${AppState.wasTop(context)}"
    }

    /** Pacotes de launchers (HOME) que não são o nosso; ignora o FallbackHome do Android. */
    @Suppress("DEPRECATION")
    fun homePackages(context: Context): Set<String> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return runCatching { context.packageManager.queryIntentActivities(intent, 0) }
            .getOrDefault(emptyList())
            .filter {
                it.priority >= 0 &&
                    !it.activityInfo.name.endsWith("FallbackHome") &&
                    it.activityInfo.packageName != context.packageName
            }
            .map { it.activityInfo.packageName }
            .toSet()
    }

    /** true se o app foi instalado/atualizado há pouco (o processo "renasce" por causa da atualização). */
    @Suppress("DEPRECATION")
    fun recentlyUpdated(context: Context, withinMillis: Long = 30_000L): Boolean = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        System.currentTimeMillis() - info.lastUpdateTime < withinMillis
    }.getOrDefault(false)

    /** Motivo para trazer o launcher de volta, ou null para não fazer nada. */
    fun decide(context: Context): String? {
        if (hasUsageAccess(context)) {
            val info = topInfo(context)
            val top = info?.pkg
            if (top != null && !isTransient(top) && top in homePackages(context)) {
                return "launcher original ($top) na frente"
            }
            // Ao acordar, o firmware também pode abrir um app DELE (música, rádio) em vez do launcher.
            // Só tomamos de volta se o Aurora estava na frente ao desligar e esse app abriu junto com o
            // recomeço do nosso processo (ou seja, foi o firmware, não você).
            val processStart = System.currentTimeMillis() -
                (SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime())
            if (info != null && top != null && info.atMillis >= processStart - 5_000 &&
                AppState.wasTop(context) && isSystemApp(context, top)
            ) {
                return "app do sistema ($top) abriu ao ligar e o Aurora estava na frente ao desligar"
            }
            return null
        }
        return if (AppState.wasTop(context)) "Aurora estava na frente quando foi encerrado" else null
    }

    private fun isSystemApp(context: Context, pkg: String): Boolean = runCatching {
        (context.packageManager.getApplicationInfo(pkg, 0).flags and ApplicationInfo.FLAG_SYSTEM) != 0
    }.getOrDefault(false)
}
