package app.aurora.drive.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AppEntry(
    val packageName: String,
    val label: String,
    val icon: ImageBitmap,
)

class AppRepository(private val context: Context) {

    suspend fun loadApps(): List<AppEntry> = withContext(Dispatchers.Default) {
        val pm = context.packageManager
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        queryLaunchables(pm, query)
            .asSequence()
            .filter { it.activityInfo.packageName != context.packageName }
            .distinctBy { it.activityInfo.packageName }
            .map { ri ->
                AppEntry(
                    packageName = ri.activityInfo.packageName,
                    label = ri.loadLabel(pm).toString(),
                    // 128px: nítido em tela de 9" e leve em RAM.
                    icon = ri.loadIcon(pm).toBitmap(128, 128).asImageBitmap(),
                )
            }
            .sortedBy { it.label.lowercase() }
            .toList()
    }

    fun launch(packageName: String) {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    /**
     * Abre vários apps de uma vez, na ordem dada (o último fica por cima).
     * Usar startActivities numa única chamada evita o bloqueio do Android a apps em segundo plano.
     */
    fun launchAll(packageNames: List<String>) {
        val intents = packageNames.mapNotNull { pkg ->
            context.packageManager.getLaunchIntentForPackage(pkg)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (intents.isEmpty()) return
        runCatching { context.startActivities(intents.toTypedArray()) }
    }

    /** true se o Aurora Drive é hoje o app de tela inicial escolhido no sistema. */
    @Suppress("DEPRECATION")
    fun isDefaultHome(): Boolean {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = context.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
        return resolved?.activityInfo?.packageName == context.packageName
    }

    /** Ex.: "0.3.3 (7) — 19/12/2026 20:15" (versão, código e quando foi instalada/atualizada). */
    @Suppress("DEPRECATION")
    fun installedVersion(): String {
        val pm = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            pm.getPackageInfo(context.packageName, 0)
        }
        val code = PackageInfoCompat.getLongVersionCode(info)
        val time = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(info.lastUpdateTime))
        return "${info.versionName} ($code) — $time"
    }

    @Suppress("DEPRECATION")
    private fun queryLaunchables(pm: PackageManager, intent: Intent): List<ResolveInfo> =
        if (Build.VERSION.SDK_INT >= 33) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            pm.queryIntentActivities(intent, 0)
        }
}
