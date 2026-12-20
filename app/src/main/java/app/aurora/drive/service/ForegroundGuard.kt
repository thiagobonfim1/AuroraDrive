package app.aurora.drive.service

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.os.Process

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
    private const val EVENT_PAUSED = 2

    @Suppress("DEPRECATION")
    fun hasUsageAccess(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = runCatching {
            ops.checkOpNoThrow(OP_USAGE_STATS, Process.myUid(), context.packageName)
        }.getOrDefault(AppOpsManager.MODE_ERRORED)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Pacote do app na frente, pelos eventos dos últimos 2 minutos; null se não houver como saber. */
    fun topPackage(context: Context): String? {
        val manager = context.getSystemService(UsageStatsManager::class.java) ?: return null
        val now = System.currentTimeMillis()
        val events = runCatching { manager.queryEvents(now - 120_000, now) }.getOrNull() ?: return null
        val event = android.app.usage.UsageEvents.Event()
        var top: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            when (event.eventType) {
                EVENT_RESUMED -> top = event.packageName
                EVENT_PAUSED -> if (event.packageName == top) top = null
            }
        }
        return top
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
    fun recentlyUpdated(context: Context, withinMillis: Long = 120_000L): Boolean = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        System.currentTimeMillis() - info.lastUpdateTime < withinMillis
    }.getOrDefault(false)

    /** Motivo para trazer o launcher de volta, ou null para não fazer nada. */
    fun decide(context: Context): String? {
        if (hasUsageAccess(context)) {
            val top = topPackage(context)
            return if (top != null && top in homePackages(context)) "launcher original ($top) na frente" else null
        }
        return if (AppState.wasTop(context)) "Aurora estava na frente quando foi encerrado" else null
    }
}
