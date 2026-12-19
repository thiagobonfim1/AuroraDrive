package app.aurora.drive.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "aurora_settings")

/** Configurações persistentes (sobrevivem a reinício da central). */
class SettingsStore(private val context: Context) {

    private val dockKey = stringPreferencesKey("dock")

    /** null = o usuário nunca configurou a barra (usa o padrão). */
    val dock: Flow<List<String>?> = context.dataStore.data.map { prefs ->
        prefs[dockKey]?.split(',')?.filter { it.isNotBlank() }
    }

    suspend fun setDock(packages: List<String>) {
        context.dataStore.edit { it[dockKey] = packages.joinToString(",") }
    }
}
