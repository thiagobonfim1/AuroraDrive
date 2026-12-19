package app.aurora.drive.ui

import androidx.activity.compose.BackHandler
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

    var drawerOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(homeTick) { drawerOpen = false }
    BackHandler(enabled = drawerOpen) { drawerOpen = false }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize().padding(24.dp)) {
            Row(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                ClockWidget(Modifier.weight(0.4f).fillMaxHeight())
                MediaCard(
                    state = media,
                    repo = vm.media,
                    modifier = Modifier.weight(0.6f).fillMaxHeight(),
                )
            }
            Spacer(Modifier.height(20.dp))
            Dock(
                apps = dock,
                onLaunch = vm::launch,
                onOpenDrawer = { drawerOpen = true },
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
    }
}
