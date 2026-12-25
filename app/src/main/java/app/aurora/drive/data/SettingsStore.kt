package app.aurora.drive.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "aurora_settings")

/** Configurações persistentes (sobrevivem a reinício da central). */
class SettingsStore(private val context: Context) {

    private val dockKey = stringPreferencesKey("dock")
    private val startupEnabledKey = booleanPreferencesKey("startup_enabled")
    private val startupSlotsKey = stringPreferencesKey("startup_slots")
    private val lastBootKey = intPreferencesKey("last_boot_count")
    private val weatherKey = stringPreferencesKey("weather_cache")
    private val locationKey = stringPreferencesKey("last_location")
    private val themeModeKey = stringPreferencesKey("theme_mode")
    private val accentKey = stringPreferencesKey("accent")
    private val forceHomeKey = booleanPreferencesKey("force_home")
    private val forceHomeDelayKey = intPreferencesKey("force_home_delay")
    private val lastBootEventKey = stringPreferencesKey("last_boot_event")
    private val eventLogKey = stringPreferencesKey("event_log")
    private val widgetIdsKey = stringPreferencesKey("widget_ids")
    private val widgetGridKey = stringPreferencesKey("widget_grid")
    private val widgetSizesKey = stringPreferencesKey("widget_spans")
    private val headlightIdKey = stringPreferencesKey("headlight_id")
    private val headlightOnKey = stringPreferencesKey("headlight_on")
    private val headlightReportKey = stringPreferencesKey("headlight_report")
    private val colorReportKey = stringPreferencesKey("color_report")
    private val buttonColorIdKey = stringPreferencesKey("button_color_id")
    private val buttonColorFmtKey = stringPreferencesKey("button_color_fmt")
    private val buttonColorSyncKey = booleanPreferencesKey("button_color_sync")
    private val pauseUntilKey = longPreferencesKey("pause_until")

    /** null = o usuário nunca configurou a barra (usa o padrão). */
    val dock: Flow<List<String>?> = context.dataStore.data.map { prefs ->
        prefs[dockKey]?.split(',')?.filter { it.isNotBlank() }
    }

    suspend fun setDock(packages: List<String>) {
        context.dataStore.edit { it[dockKey] = packages.joinToString(",") }
    }

    val startupEnabled: Flow<Boolean> = context.dataStore.data.map { it[startupEnabledKey] ?: false }

    suspend fun setStartupEnabled(enabled: Boolean) {
        context.dataStore.edit { it[startupEnabledKey] = enabled }
    }

    /** Sempre 2 posições; string vazia = slot sem app. */
    val startupSlots: Flow<List<String>> = context.dataStore.data.map { prefs ->
        val raw = prefs[startupSlotsKey].orEmpty().split(',')
        List(2) { i -> raw.getOrElse(i) { "" } }
    }

    suspend fun setStartupSlots(slots: List<String>) {
        context.dataStore.edit { it[startupSlotsKey] = slots.joinToString(",") }
    }

    val lastBootCount: Flow<Int?> = context.dataStore.data.map { it[lastBootKey] }

    suspend fun setLastBootCount(count: Int) {
        context.dataStore.edit { it[lastBootKey] = count }
    }

    val weatherCache: Flow<String?> = context.dataStore.data.map { it[weatherKey] }

    suspend fun setWeatherCache(value: String) {
        context.dataStore.edit { it[weatherKey] = value }
    }

    val lastLocation: Flow<String?> = context.dataStore.data.map { it[locationKey] }

    suspend fun setLastLocation(value: String) {
        context.dataStore.edit { it[locationKey] = value }
    }

    val themeMode: Flow<String?> = context.dataStore.data.map { it[themeModeKey] }

    suspend fun setThemeMode(value: String) {
        context.dataStore.edit { it[themeModeKey] = value }
    }

    val accent: Flow<String?> = context.dataStore.data.map { it[accentKey] }

    suspend fun setAccent(value: String) {
        context.dataStore.edit { it[accentKey] = value }
    }

    /** Trazer o launcher para frente quando a central liga (padrão: ligado). */
    val forceHome: Flow<Boolean> = context.dataStore.data.map { it[forceHomeKey] ?: true }

    suspend fun setForceHome(value: Boolean) {
        context.dataStore.edit { it[forceHomeKey] = value }
    }

    /** Segundos de espera antes de trazer o launcher para frente. */
    val forceHomeDelay: Flow<Int> = context.dataStore.data.map { it[forceHomeDelayKey] ?: 5 }

    suspend fun setForceHomeDelay(seconds: Int) {
        context.dataStore.edit { it[forceHomeDelayKey] = seconds }
    }

    /** "acao|epochMillis|sobreporPermitido" do último aviso de partida recebido. */
    val lastBootEvent: Flow<String?> = context.dataStore.data.map { it[lastBootEventKey] }

    suspend fun setLastBootEvent(value: String) {
        context.dataStore.edit { it[lastBootEventKey] = value }
    }

    /** Últimos avisos recebidos/tentativas ("rotulo|epochMillis|nota"), mais antigo primeiro. */
    val eventLog: Flow<List<String>> = context.dataStore.data.map { prefs ->
        prefs[eventLogKey]?.split('\n')?.filter { it.isNotBlank() } ?: emptyList()
    }

    suspend fun appendEvent(line: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[eventLogKey]?.split('\n')?.filter { it.isNotBlank() } ?: emptyList()
            prefs[eventLogKey] = (current + line.replace('\n', ' ')).takeLast(30).joinToString("\n")
        }
    }

    /** Até quando a abertura automática está pausada pelo usuário (millis; 0 = não pausada). */
    val pauseUntil: Flow<Long> = context.dataStore.data.map { it[pauseUntilKey] ?: 0L }

    suspend fun setPauseUntil(value: Long) {
        context.dataStore.edit { it[pauseUntilKey] = value }
    }

    /** IDs dos widgets adicionados, na ordem de exibição. */
    val widgetIds: Flow<List<Int>> = context.dataStore.data.map { prefs ->
        prefs[widgetIdsKey]?.split(',')?.mapNotNull { it.toIntOrNull() } ?: emptyList()
    }

    suspend fun setWidgetIds(ids: List<Int>) {
        context.dataStore.edit { it[widgetIdsKey] = ids.joinToString(",") }
    }

    /** Tamanho de cada widget em células (largura, altura). Sem entrada = tamanho natural do widget. */
    val widgetSizes: Flow<Map<Int, Pair<Int, Int>>> = context.dataStore.data.map { prefs ->
        prefs[widgetSizesKey]?.split(',')?.mapNotNull { entry ->
            val parts = entry.split(':')
            val id = parts.getOrNull(0)?.toIntOrNull()
            val w = parts.getOrNull(1)?.toIntOrNull()
            val h = parts.getOrNull(2)?.toIntOrNull()
            if (id != null && w != null && h != null) id to (w to h) else null
        }?.toMap() ?: emptyMap()
    }

    suspend fun setWidgetSizes(sizes: Map<Int, Pair<Int, Int>>) {
        context.dataStore.edit { prefs ->
            prefs[widgetSizesKey] = sizes.entries.joinToString(",") { entry ->
                "${entry.key}:${entry.value.first}:${entry.value.second}"
            }
        }
    }

    /** Sinal do farol aprendido na calibragem ("tabela:nome") e o valor de "farol ligado". */
    val headlightId: Flow<String?> = context.dataStore.data.map { it[headlightIdKey] }
    val headlightOn: Flow<String?> = context.dataStore.data.map { it[headlightOnKey] }

    suspend fun setHeadlight(id: String, onValue: String) {
        context.dataStore.edit { prefs ->
            prefs[headlightIdKey] = id
            prefs[headlightOnKey] = onValue
        }
    }

    suspend fun clearHeadlight() {
        context.dataStore.edit { prefs ->
            prefs.remove(headlightIdKey)
            prefs.remove(headlightOnKey)
        }
    }

    /** Grade escolhida para a página de widgets, "colunas:linhas". null = padrão (calculado pela tela). */
    val widgetGrid: Flow<Pair<Int, Int>?> = context.dataStore.data.map { prefs ->
        val parts = prefs[widgetGridKey]?.split(':')
        val cols = parts?.getOrNull(0)?.toIntOrNull()
        val rows = parts?.getOrNull(1)?.toIntOrNull()
        if (cols != null && rows != null) cols to rows else null
    }

    suspend fun setWidgetGrid(cols: Int, rows: Int) {
        context.dataStore.edit { it[widgetGridKey] = "$cols:$rows" }
    }

    /** Texto com o que foi observado na última calibragem (vai para o relatório de diagnóstico). */
    val headlightReport: Flow<String> = context.dataStore.data.map { it[headlightReportKey].orEmpty() }
    val colorReport: Flow<String> = context.dataStore.data.map { it[colorReportKey].orEmpty() }

    suspend fun setHeadlightReport(text: String) {
        context.dataStore.edit { it[headlightReportKey] = text }
    }

    suspend fun setColorReport(text: String) {
        context.dataStore.edit { it[colorReportKey] = text }
    }

    /** Configuração onde a central guarda a cor dos botões (aprendida com o app "Cor"). */
    val buttonColorId: Flow<String?> = context.dataStore.data.map { it[buttonColorIdKey] }
    val buttonColorFmt: Flow<String?> = context.dataStore.data.map { it[buttonColorFmtKey] }
    val buttonColorSync: Flow<Boolean> = context.dataStore.data.map { it[buttonColorSyncKey] ?: false }

    suspend fun setButtonColor(id: String, fmt: String) {
        context.dataStore.edit { prefs ->
            prefs[buttonColorIdKey] = id
            prefs[buttonColorFmtKey] = fmt
        }
    }

    suspend fun setButtonColorSync(enabled: Boolean) {
        context.dataStore.edit { it[buttonColorSyncKey] = enabled }
    }

    suspend fun clearButtonColor() {
        context.dataStore.edit { prefs ->
            prefs.remove(buttonColorIdKey)
            prefs.remove(buttonColorFmtKey)
            prefs[buttonColorSyncKey] = false
        }
    }
}
