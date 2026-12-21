package app.aurora.drive.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.aurora.drive.R
import app.aurora.drive.data.AppEntry

@Composable
fun Dock(
    apps: List<AppEntry>,
    onLaunch: (String) -> Unit,
    onOpenDrawer: () -> Unit,
    onOpenSettings: () -> Unit,
    widgetsOpen: Boolean,
    onToggleWidgets: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            apps.forEach { app ->
                DockButton(label = app.label, onClick = { onLaunch(app.packageName) }) {
                    Image(app.icon, contentDescription = app.label, modifier = Modifier.size(60.dp))
                }
            }
            DockButton(
                label = stringResource(if (widgetsOpen) R.string.dock_home else R.string.dock_widgets),
                onClick = onToggleWidgets,
            ) {
                Icon(
                    if (widgetsOpen) Icons.Filled.Home else Icons.Filled.Dashboard,
                    contentDescription = null,
                    modifier = Modifier.size(60.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            DockButton(label = stringResource(R.string.all_apps), onClick = onOpenDrawer) {
                Icon(Icons.Filled.Apps, contentDescription = null, Modifier.size(60.dp),
                    tint = MaterialTheme.colorScheme.primary)
            }
            DockButton(label = stringResource(R.string.settings), onClick = onOpenSettings) {
                Icon(Icons.Filled.Settings, contentDescription = null, Modifier.size(60.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun DockButton(label: String, onClick: () -> Unit, icon: @Composable () -> Unit) {
    Column(
        modifier = Modifier.width(96.dp).clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick).padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        icon()
        Text(label, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurface)
    }
}
