package app.aurora.drive.service

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import app.aurora.drive.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Diz se o usuário ativou a guarda em Configurações > Acessibilidade. */
object GuardStatus {
    fun isEnabled(context: Context): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val component = ComponentName(context, LauncherGuardService::class.java)
        return enabled.split(':').any {
            it.equals(component.flattenToString(), ignoreCase = true) ||
                it.equals(component.flattenToShortString(), ignoreCase = true)
        }
    }
}

/**
 * Guarda opcional do launcher. O sistema inicia e reinicia este serviço sozinho (ao contrário de
 * serviços comuns, que o firmware da central pode encerrar). Quando uma janela do launcher ORIGINAL
 * da central aparece, o Aurora Drive volta para frente. Só vê o nome do app dono da janela.
 */
class LauncherGuardService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var lastAction = 0L
    private var cachedHomes: Set<String> = emptySet()
    private var cachedAt = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        scope.launch {
            val settings = SettingsStore(applicationContext)
            settings.appendEvent("guarda|${System.currentTimeMillis()}|servico conectado")
            // Processo recém-criado pelo sistema e nenhuma tela nossa aberta: provavelmente a central
            // acabou de ligar e o launcher original já está na frente.
            val processAge = SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()
            if (processAge < FRESH_PROCESS_MS && !AppVisibility.resumed && settings.forceHome.first()) {
                lastAction = System.currentTimeMillis()
                HomeLauncher.assertHome(applicationContext, "guarda-conexao", respectIntentional = false)
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return
        scope.launch { handle(pkg) }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun handle(pkg: String) {
        if (pkg !in homePackages()) return
        val now = System.currentTimeMillis()
        if (now - lastAction < DEBOUNCE_MS) return
        // O usuário acabou de abrir algo por aqui (pode ser o próprio launcher original): respeita.
        if (now - AppVisibility.lastUserLaunch < USER_GRACE_MS) return
        val settings = SettingsStore(applicationContext)
        if (!settings.forceHome.first()) return
        lastAction = now
        settings.appendEvent("guarda|$now|launcher original na frente: $pkg")
        HomeLauncher.assertHome(applicationContext, "guarda", respectIntentional = false)
    }

    /** Pacotes de launchers (HOME) que não são o nosso; ignora o FallbackHome do Android. */
    @Suppress("DEPRECATION")
    private fun homePackages(): Set<String> {
        val now = SystemClock.elapsedRealtime()
        if (cachedHomes.isNotEmpty() && now - cachedAt < 60_000) return cachedHomes
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        cachedHomes = runCatching { packageManager.queryIntentActivities(intent, 0) }
            .getOrDefault(emptyList())
            .filter {
                it.priority >= 0 &&
                    !it.activityInfo.name.endsWith("FallbackHome") &&
                    it.activityInfo.packageName != packageName
            }
            .map { it.activityInfo.packageName }
            .toSet()
        cachedAt = now
        return cachedHomes
    }

    companion object {
        private const val DEBOUNCE_MS = 20_000L
        private const val USER_GRACE_MS = 15_000L
        private const val FRESH_PROCESS_MS = 30_000L
    }
}
