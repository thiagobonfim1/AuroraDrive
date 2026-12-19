package app.aurora.drive

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.aurora.drive.data.AppEntry
import app.aurora.drive.data.AppRepository
import app.aurora.drive.data.MediaRepository
import app.aurora.drive.data.SettingsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class LauncherViewModel(app: Application) : AndroidViewModel(app) {

    private val appRepo = AppRepository(app)
    private val settings = SettingsStore(app)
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

    /** Incrementa a cada toque no HOME; a UI usa para fechar a gaveta de apps. */
    private val _homeTick = MutableStateFlow(0)
    val homeTick: StateFlow<Int> = _homeTick.asStateFlow()

    fun onResume() {
        viewModelScope.launch { _allApps.value = appRepo.loadApps() }
        media.refresh()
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
