package app.aurora.drive.data

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context

/**
 * Hospeda widgets de outros apps (Maps, clima, relógio...). O Aurora Drive é o "host": o Android guarda
 * o estado de cada widget, e aqui só criamos a View de cada um e controlamos vincular/remover.
 */
class WidgetHostManager(context: Context) {

    private val app = context.applicationContext
    private val host = AppWidgetHost(app, HOST_ID)
    private val manager: AppWidgetManager = AppWidgetManager.getInstance(app)

    /** Recebe as atualizações dos widgets; chamar quando a tela fica visível. */
    fun startListening() {
        runCatching { host.startListening() }
    }

    fun stopListening() {
        runCatching { host.stopListening() }
    }

    /** Widgets disponíveis nos apps instalados que podem ficar na tela inicial. */
    fun providers(): List<AppWidgetProviderInfo> =
        runCatching { manager.installedProviders }.getOrDefault(emptyList())
            .filter { (it.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN) != 0 }

    fun allocateId(): Int = host.allocateAppWidgetId()

    /** false se o Android exigir a confirmação do usuário (tela de permissão do sistema). */
    fun bindIfAllowed(id: Int, provider: ComponentName): Boolean =
        runCatching { manager.bindAppWidgetIdIfAllowed(id, provider) }.getOrDefault(false)

    fun info(id: Int): AppWidgetProviderInfo? = runCatching { manager.getAppWidgetInfo(id) }.getOrNull()

    fun delete(id: Int) {
        runCatching { host.deleteAppWidgetId(id) }
    }

    /** null se o app dono do widget foi desinstalado. */
    fun createView(context: Context, id: Int): AppWidgetHostView? {
        val info = info(id) ?: return null
        return runCatching { host.createView(context, id, info) }.getOrNull()
    }

    companion object {
        private const val HOST_ID = 0x4155
    }
}
