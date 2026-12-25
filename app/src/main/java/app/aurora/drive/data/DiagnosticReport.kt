package app.aurora.drive.data

import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import app.aurora.drive.service.AppState
import app.aurora.drive.service.ForegroundGuard
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Relatório em texto simples com tudo o que ajuda a entender por que o launcher não abre ao ligar. */
object DiagnosticReport {

    @Suppress("DEPRECATION")
    fun build(
        context: Context,
        version: String,
        config: List<String>,
        events: List<String>,
        apps: List<AppEntry>,
        extra: String = "",
    ): String {
        val sb = StringBuilder()
        val dateFormat = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault())
        fun line(text: String = "") {
            sb.append(text).append('\n')
        }

        line("=== Relatório do Aurora Drive ===")
        line("Gerado em: ${dateFormat.format(Date())}")
        line("Versão do app: $version")
        line()

        line("--- Dispositivo ---")
        line("Fabricante / marca: ${Build.MANUFACTURER} / ${Build.BRAND}")
        line("Modelo / device / produto: ${Build.MODEL} / ${Build.DEVICE} / ${Build.PRODUCT}")
        line("Hardware / placa: ${Build.HARDWARE} / ${Build.BOARD}")
        line("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        line("Compilação: ${Build.DISPLAY}")
        line("Fingerprint: ${Build.FINGERPRINT}")
        val metrics = context.resources.displayMetrics
        line("Tela: ${metrics.widthPixels}x${metrics.heightPixels} px, ${metrics.densityDpi} dpi")
        line()

        line("--- Tempo ---")
        line("Central ligada há: ${SystemClock.elapsedRealtime() / 1000} s")
        line("Processo do Aurora Drive em execução há: " +
            "${(SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()) / 1000} s")
        line("Contador de boots do Android: " +
            "${Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)}")
        line()

        line("--- Permissões e restrições ---")
        line("Sobrepor outros apps: ${Settings.canDrawOverlays(context)}")
        line("Acesso a notificações (mídia): " +
            "${NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)}")
        line("Acesso ao uso (detectar app na frente): ${ForegroundGuard.hasUsageAccess(context)}")
        line("App na frente agora (precisa de acesso ao uso): ${runCatching { ForegroundGuard.topPackage(context) }.getOrNull() ?: "?"}")
        line("Aurora estava na frente quando foi encerrado (último estado salvo): ${AppState.wasTop(context)}")
        line("O que o app enxerga agora: ${runCatching { ForegroundGuard.describe(context) }.getOrDefault("?")}")
        val power = context.getSystemService(PowerManager::class.java)
        line("Ignorando otimização de bateria: ${runCatching { power?.isIgnoringBatteryOptimizations(context.packageName) }.getOrNull()}")
        if (Build.VERSION.SDK_INT >= 28) {
            val usage = context.getSystemService(UsageStatsManager::class.java)
            line("Faixa de standby do app (10=ativo, 50=restrito): ${runCatching { usage?.appStandbyBucket }.getOrNull()}")
        }
        line()

        line("--- Launchers (HOME) conhecidos pelo sistema ---")
        val pm = context.packageManager
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val defaultHome = runCatching {
            pm.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.let { "${it.packageName}/${it.name}" }
        }.getOrNull()
        line("Launcher padrão atual: ${defaultHome ?: "?"}")
        runCatching { pm.queryIntentActivities(home, 0) }.getOrDefault(emptyList()).forEach {
            line("  ${it.activityInfo.packageName}/${it.activityInfo.name} (prioridade ${it.priority})")
        }
        line()

        line("--- Configuração do Aurora Drive ---")
        config.forEach { line(it) }
        line()

        line("--- Log completo (mais antigo primeiro) ---")
        if (events.isEmpty()) line("(vazio)")
        events.forEach { raw ->
            val parts = raw.split('|', limit = 3)
            val time = parts.getOrNull(1)?.toLongOrNull()?.let { dateFormat.format(Date(it)) } ?: "--"
            line("$time  ${parts.getOrNull(0).orEmpty()}  ${parts.getOrNull(2).orEmpty()}")
        }
        line()

        line("--- Última aprendizagem (farol / cor dos botões) ---")
        line(extra.ifBlank { "(ainda não feita)" })
        line()

        line("--- Nós do firmware Topway em /sys/class/tw ---")
        line(runCatching { SysfsScanner.describe() }.getOrDefault("  (erro ao ler)"))
        line()

        line("--- Apps instaláveis com ícone (pacote — nome) ---")
        apps.take(120).forEach { line("${it.packageName} — ${it.label}") }
        return sb.toString()
    }
}
