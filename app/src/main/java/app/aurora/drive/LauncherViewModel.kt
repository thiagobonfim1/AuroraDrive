package app.aurora.drive

import android.app.Application
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.aurora.drive.data.AppEntry
import app.aurora.drive.data.AppRepository
import app.aurora.drive.data.MediaRepository
import app.aurora.drive.data.SettingsStore
import app.aurora.drive.data.WeatherRepository
import app.aurora.drive.data.WeatherState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Estado dos requisitos para o launcher funcionar bem (mostrado em Ajustes). */
data class Diagnostics(
    val isDefaultHome: Boolean = false,
    val canOverlay: Boolean = false,
    val locationGranted: Boolean = false,
)

class LauncherViewModel(app: Application) : AndroidViewModel(app) {

    private val appRepo = AppRepository(app)
    private val settings = SettingsStore(app)
    private val weatherRepo = WeatherRepository(app)
    val media = MediaRepository(app)

    private val _allApps = MutableStateFlow<List<AppEntry>>(emptyList())
    val allApps: StateFlow<List<AppEntry>> = _allApps.asStateFlow()

    /** Pacotes fixados na barra. Se o usuário nunca mexeu, usa um padrão sensato. */
    val dockPackages: StateFlow<List<String>> =
        combine(allApps, settings.dock) { all, saved -> saved ?: defaultDock(all) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val dock: StateFlow<List<AppEntry>> =
        combine(allApps, dockPackages) { all, pkgs ->
            pkgs.mapNotNull { p -> all.firstOrNull { it.packageName == p } }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Incrementa a cada toque no HOME; a UI usa para fechar gaveta e ajustes. */
    private val _homeTick = MutableStateFlow(0)
    val homeTick: StateFlow<Int> = _homeTick.asStateFlow()

    // ---------- Partida automática ----------
    val startupEnabled: StateFlow<Boolean> =
        settings.startupEnabled.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val startupSlots: StateFlow<List<String>> =
        settings.startupSlots.stateIn(viewModelScope, SharingStarted.Eagerly, listOf("", ""))

    fun setStartupEnabled(enabled: Boolean) {
        viewModelScope.launch { settings.setStartupEnabled(enabled) }
    }

    fun setStartupApp(slot: Int, packageName: String?) {
        viewModelScope.launch {
            val slots = startupSlots.value.toMutableList()
            slots[slot] = packageName.orEmpty()
            settings.setStartupSlots(slots)
        }
    }

    fun runStartupNow() = appRepo.launchAll(startupSlots.value.filter { it.isNotBlank() })

    /**
     * Roda uma vez por reinício do sistema (contador de boot do Android).
     * Como o launcher é o app de tela inicial, ele já está em primeiro plano nesse momento,
     * o que permite abrir os outros apps sem o bloqueio do Android.
     */
    private suspend fun runStartupIfNeeded() {
        val boot = Settings.Global.getInt(
            getApplication<Application>().contentResolver, Settings.Global.BOOT_COUNT, -1
        )
        if (boot == -1 || boot == settings.lastBootCount.first()) return
        settings.setLastBootCount(boot)
        if (settings.startupEnabled.first()) runStartupNow()
    }

    // ---------- Clima ----------
    private val _weather = MutableStateFlow(WeatherState())
    val weather: StateFlow<WeatherState> = _weather.asStateFlow()
    private var weatherJob: Job? = null

    fun refreshWeather(force: Boolean = false) {
        if (weatherJob?.isActive == true) return
        weatherJob = viewModelScope.launch {
            val now = System.currentTimeMillis()
            val current = _weather.value
            if (!force && current.tempC != null && now - current.updatedAt < WEATHER_TTL_MS) return@launch

            val loc = weatherRepo.lastKnownLocation()
            val coords = if (loc != null) {
                settings.setLastLocation("${loc.latitude},${loc.longitude}")
                loc.latitude to loc.longitude
            } else {
                parseLocation(settings.lastLocation.first()) ?: return@launch
            }
            weatherRepo.fetch(coords.first, coords.second)?.let { fresh ->
                _weather.value = fresh
                settings.setWeatherCache(fresh.encode())
            }
        }
    }

    fun onLocationResult() {
        refreshDiagnostics()
        refreshWeather(force = true)
    }

    private fun parseLocation(raw: String?): Pair<Double, Double>? {
        val parts = raw?.split(',') ?: return null
        if (parts.size != 2) return null
        val lat = parts[0].toDoubleOrNull() ?: return null
        val lon = parts[1].toDoubleOrNull() ?: return null
        return lat to lon
    }

    // ---------- Diagnóstico ----------
    private val _diagnostics = MutableStateFlow(Diagnostics())
    val diagnostics: StateFlow<Diagnostics> = _diagnostics.asStateFlow()

    private fun refreshDiagnostics() {
        _diagnostics.value = Diagnostics(
            isDefaultHome = appRepo.isDefaultHome(),
            canOverlay = Settings.canDrawOverlays(getApplication<Application>()),
            locationGranted = weatherRepo.hasLocationPermission(),
        )
    }

    init {
        // Mostra o último clima salvo imediatamente (útil quando a central está sem internet).
        viewModelScope.launch {
            settings.weatherCache.first()?.let(WeatherState::decode)?.let { cached ->
                if (_weather.value.tempC == null) _weather.value = cached
            }
        }
    }

    fun onResume() {
        viewModelScope.launch {
            _allApps.value = appRepo.loadApps()
            runStartupIfNeeded()
        }
        media.refresh()
        refreshDiagnostics()
        refreshWeather()
    }

    fun onHomePressed() = _homeTick.update { it + 1 }

    fun launch(packageName: String) = appRepo.launch(packageName)

    fun toggleDock(packageName: String) {
        viewModelScope.launch {
            val current = dockPackages.value.toMutableList()
            if (!current.remove(packageName)) {
                if (current.size >= MAX_DOCK) current.removeAt(0)
                current.add(packageName)
            }
            settings.setDock(current)
        }
    }

    private fun defaultDock(all: List<AppEntry>): List<String> {
        if (all.isEmpty()) return emptyList()
        val installed = all.map { it.packageName }.toSet()
        val preferred = PREFERRED_DEFAULTS.filter { it in installed }
        return (preferred.ifEmpty { all.map { it.packageName } }).take(MAX_DOCK)
    }

    override fun onCleared() {
        media.stop()
        super.onCleared()
    }

    companion object {
        const val MAX_DOCK = 6
        private const val WEATHER_TTL_MS = 30 * 60 * 1000L
        private val PREFERRED_DEFAULTS = listOf(
            "com.google.android.apps.maps",
            "com.waze",
            "com.spotify.music",
            "com.google.android.apps.youtube.music",
            "com.google.android.youtube",
            "com.android.dialer",
            "com.google.android.dialer",
        )
    }
}
