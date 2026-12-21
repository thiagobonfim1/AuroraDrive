package app.aurora.drive.ui

import android.app.Activity
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.view.View
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.core.graphics.drawable.toBitmap
import app.aurora.drive.R
import app.aurora.drive.data.WidgetHostManager

/** Segunda "página" da tela inicial: widgets de outros apps, com adicionar e remover. */
@Composable
fun WidgetsPage(
    ids: List<Int>,
    host: WidgetHostManager,
    onAdded: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var editing by remember { mutableStateOf(false) }
    var showPicker by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<Pair<Int, AppWidgetProviderInfo>?>(null) }
    var message by remember { mutableStateOf<Int?>(null) }

    // 3) Tela de configuração do widget (se ele tiver uma). Só vale se o resultado for OK.
    val configLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val current = pending
        pending = null
        if (current != null) {
            if (result.resultCode == Activity.RESULT_OK) onAdded(current.first) else host.delete(current.first)
        }
    }

    // Depois de vinculado: abre a configuração, se existir, ou conclui.
    val proceed: (Int, AppWidgetProviderInfo) -> Unit = { id, info ->
        val configure = info.configure
        if (configure != null) {
            pending = id to info
            val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
                .setComponent(configure)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            try {
                configLauncher.launch(intent)
            } catch (e: Exception) {
                host.delete(id)
                pending = null
                message = R.string.widget_config_error
            }
        } else {
            onAdded(id)
        }
    }

    // 2) Se o Android pedir confirmação para vincular o widget, ela vem por esta tela do sistema.
    val bindLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val current = pending
        if (current != null) {
            if (result.resultCode == Activity.RESULT_OK) {
                pending = null
                proceed(current.first, current.second)
            } else {
                host.delete(current.first)
                pending = null
            }
        }
    }

    // 1) Escolheu um widget na lista.
    val start: (AppWidgetProviderInfo) -> Unit = { info ->
        val id = host.allocateId()
        if (host.bindIfAllowed(id, info.provider)) {
            proceed(id, info)
        } else {
            pending = id to info
            val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
            try {
                bindLauncher.launch(intent)
            } catch (e: Exception) {
                host.delete(id)
                pending = null
                message = R.string.widget_bind_error
            }
        }
    }

    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.widgets_title),
                modifier = Modifier.weight(1f),
                fontSize = 26.sp,
                color = MaterialTheme.colorScheme.onBackground,
            )
            OutlinedButton(
                onClick = { editing = !editing },
                modifier = Modifier.height(52.dp),
            ) {
                Text(stringResource(if (editing) R.string.widgets_done else R.string.widgets_edit), fontSize = 18.sp)
            }
            Spacer(Modifier.width(12.dp))
            Button(onClick = { showPicker = true }, modifier = Modifier.height(52.dp)) {
                Text(stringResource(R.string.widgets_add), fontSize = 18.sp)
            }
        }

        message?.let {
            Text(stringResource(it), fontSize = 16.sp, color = MaterialTheme.colorScheme.error)
        }

        if (ids.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(R.string.widgets_empty),
                    fontSize = 20.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyRow(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                items(ids, key = { it }) { id ->
                    WidgetCard(id = id, host = host, editing = editing, onRemove = { onRemove(id) })
                }
            }
        }
    }

    if (showPicker) {
        WidgetPickerDialog(
            providers = remember { host.providers() },
            onPick = {
                showPicker = false
                message = null
                start(it)
            },
            onDismiss = { showPicker = false },
        )
    }
}

@Composable
private fun WidgetCard(id: Int, host: WidgetHostManager, editing: Boolean, onRemove: () -> Unit) {
    val density = LocalContext.current.resources.displayMetrics.density
    val info = remember(id) { host.info(id) }
    val widthDp = ((info?.minWidth ?: 0) / density).toInt().coerceIn(260, 640)

    BoxWithConstraints(
        Modifier.width(widthDp.dp).fillMaxHeight()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surface)
    ) {
        val heightDp = maxHeight.value.toInt()
        if (info == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.widget_unavailable), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            AndroidView(
                factory = { ctx -> host.createView(ctx, id) ?: View(ctx) },
                update = { view ->
                    (view as? AppWidgetHostView)?.updateAppWidgetSize(null, widthDp, heightDp, widthDp, heightDp)
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (editing || info == null) {
            IconButton(
                onClick = onRemove,
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(56.dp)
                    .background(MaterialTheme.colorScheme.error, RoundedCornerShape(28.dp)),
            ) {
                Icon(Icons.Filled.Close, stringResource(R.string.widget_remove), tint = MaterialTheme.colorScheme.onError)
            }
        }
    }
}

private class ProviderRow(val info: AppWidgetProviderInfo, val label: String, val appName: String, val icon: ImageBitmap?)

@Composable
private fun WidgetPickerDialog(
    providers: List<AppWidgetProviderInfo>,
    onPick: (AppWidgetProviderInfo) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val rows = remember(providers) {
        val pm = context.packageManager
        val dpi = context.resources.displayMetrics.densityDpi
        providers.map { info ->
            val appName = runCatching {
                pm.getApplicationLabel(pm.getApplicationInfo(info.provider.packageName, 0)).toString()
            }.getOrDefault(info.provider.packageName)
            ProviderRow(
                info = info,
                label = runCatching { info.loadLabel(pm) }.getOrNull() ?: info.provider.shortClassName,
                appName = appName,
                icon = runCatching { info.loadIcon(context, dpi)?.toBitmap(96, 96)?.asImageBitmap() }.getOrNull(),
            )
        }.sortedWith(compareBy({ it.appName.lowercase() }, { it.label.lowercase() }))
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
            Column(Modifier.padding(8.dp)) {
                Text(
                    stringResource(R.string.widgets_pick_title),
                    fontSize = 22.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(12.dp),
                )
                if (rows.isEmpty()) {
                    Text(
                        stringResource(R.string.widgets_none_found),
                        fontSize = 18.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp),
                    )
                }
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(rows, key = { it.info.provider.flattenToString() }) { row ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onPick(row.info) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            if (row.icon != null) {
                                Image(row.icon, contentDescription = null, modifier = Modifier.size(44.dp))
                            } else {
                                Spacer(Modifier.size(44.dp))
                            }
                            Column {
                                Text(row.label, fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurface)
                                Text(row.appName, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}
