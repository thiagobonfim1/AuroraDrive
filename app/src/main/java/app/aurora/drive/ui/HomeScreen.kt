package app.aurora.drive.ui

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.aurora.drive.LauncherViewModel

@Composable
fun HomeScreen(vm: LauncherViewModel) {
    val media by vm.media.state.collectAsState()
    val dock by vm.dock.collectAsState()
    val allApps by vm.allApps.collectAsState()
    val pinned by vm.dockPackages.collectAsState()
    val homeTick by vm.homeTick.collectAsState()
    val weather by vm.weather.collectAsState()
    val diagnostics by vm.diagnostics.collectAsState()
    val startupEnabled by vm.startupEnabled.collectAsState()
    val startupSlots by vm.startupSlots.collectAsState()
    val themeMode by vm.themeMode.collectAsState()
    val accentId by vm.accentId.collectAsState()
    val editor by vm.editor.collectAsState()
    val forceHome by vm.forceHome.collectAsState()
    val forceHomeDelay by vm.forceHomeDelay.collectAsState()
    val eventLog by vm.eventLog.collectAsState()
    val exportStatus by vm.exportStatus.collectAsState()
    val pauseUntil by vm.pauseUntil.collectAsState()
    val widgetIds by vm.widgetIds.collectAsState()
    val widgetSizes by vm.widgetSizes.collectAsState()
    val widgetGrid by vm.widgetGrid.collectAsState()
    val headlightSource by vm.headlightSource.collectAsState()
    val lightsOn by vm.lightsOn.collectAsState()
    val calibration by vm.calibration.collectAsState()

    var drawerOpen by rememberSaveable { mutableStateOf(false) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var widgetsOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(homeTick) {
        drawerOpen = false
        settingsOpen = false
        widgetsOpen = false
    }
    BackHandler(enabled = drawerOpen || settingsOpen || widgetsOpen) {
        drawerOpen = false
        settingsOpen = false
        widgetsOpen = false
    }

    val locationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { vm.onLocationResult() }
    val requestLocation: () -> Unit = {
        locationLauncher.launch(
            arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)
        )
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize().padding(24.dp)) {
            if (widgetsOpen) {
                WidgetsPage(
                    ids = widgetIds,
                    sizes = widgetSizes,
                    grid = widgetGrid,
                    onGrid = vm::setWidgetGrid,
                    host = vm.widgets,
                    onAdded = vm::addWidget,
                    onRemove = vm::removeWidget,
                    onResize = vm::setWidgetSize,
                    onMove = vm::moveWidget,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            } else {
                Row(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    ClockWidget(
                        weather = weather,
                        hasLocation = diagnostics.locationGranted,
                        onEnableWeather = requestLocation,
                        modifier = Modifier.weight(0.4f).fillMaxHeight(),
                    )
                    MediaCard(
                        state = media,
                        repo = vm.media,
                        modifier = Modifier.weight(0.6f).fillMaxHeight(),
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            Dock(
                apps = dock,
                onLaunch = vm::launch,
                onOpenDrawer = { drawerOpen = true },
                onOpenSettings = { settingsOpen = true },
                widgetsOpen = widgetsOpen,
                onToggleWidgets = { widgetsOpen = !widgetsOpen },
            )
        }

        if (drawerOpen) {
            AppDrawer(
                apps = allApps,
                pinned = pinned.toSet(),
                onLaunch = { drawerOpen = false; vm.launch(it) },
                onTogglePin = vm::toggleDock,
                onClose = { drawerOpen = false },
            )
        }

        if (settingsOpen) {
            SettingsScreen(
                diagnostics = diagnostics,
                notificationAccess = media.hasAccess,
                startupEnabled = startupEnabled,
                startupSlots = startupSlots,
                apps = allApps,
                onStartupEnabledChange = vm::setStartupEnabled,
                onPickStartupApp = vm::setStartupApp,
                onRunStartupNow = vm::runStartupNow,
                onRequestLocation = requestLocation,
                themeMode = themeMode,
                accentId = accentId,
                onThemeMode = vm::setThemeMode,
                onAccent = vm::setAccent,
                headlightId = headlightSource?.id,
                lightsOn = lightsOn,
                calibration = calibration,
                onCalibrate = vm::startCalibration,
                onClearHeadlight = vm::clearHeadlight,
                onCalNext = vm::calibrationNext,
                onCalCancel = vm::cancelCalibration,
                onCalChoose = vm::chooseHeadlight,
                extra = { ButtonColorSection(vm) },
                editor = editor,
                onStartEditor = vm::startEditor,
                onStopEditor = vm::stopEditor,
                forceHome = forceHome,
                forceHomeDelay = forceHomeDelay,
                events = eventLog,
                versionText = vm.versionText,
                exportStatus = exportStatus,
                onExportReport = vm::exportReport,
                onExportUnavailable = vm::onExportUnavailable,
                onForceHome = vm::setForceHome,
                onForceHomeDelay = vm::setForceHomeDelay,
                onTestForceHome = vm::testForceHome,
                pauseUntil = pauseUntil,
                onPauseAuto = vm::pauseAutoOpen,
                onResumeAuto = vm::resumeAutoOpen,
                onClose = { settingsOpen = false },
            )
        }
    }
}
