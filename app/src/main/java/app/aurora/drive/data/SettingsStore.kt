package app.aurora.drive.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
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
}
