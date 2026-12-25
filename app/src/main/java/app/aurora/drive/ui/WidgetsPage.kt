package app.aurora.drive.ui

import android.app.Activity
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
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
import androidx.compose.ui.graphics.Color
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
import kotlin.math.ceil
import app.aurora.drive.data.WidgetHostManager

/** Uma grade possível para a tela: colunas × linhas que cabem na área medida. */
private data class GridOption(val cols: Int, val rows: Int)

/** Tamanho aproximado (dp) de cada célula, do maior para o menor. */
private val GridTargets = listOf(300f, 220f, 170f, 130f, 100f)
private val GridLabels = listOf(
    R.string.grid_xl, R.string.grid_l, R.string.grid_m, R.string.grid_s, R.string.grid_xs,
)

private fun gridOptions(areaW: Float, areaH: Float): List<GridOption> =
    GridTargets.map { target ->
        GridOption(
            cols = (areaW / target).toInt().coerceAtLeast(1),
            rows = (areaH / target).toInt().coerceAtLeast(1),
        )
    }

private const val GAP_DP = 12f
private const val CHROME_DP = 96f // cabeçalho + espaçamentos

/** Segunda "página" da tela inicial: widgets de outros apps, com adicionar, mover, redimensionar e remover. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WidgetsPage(
    ids: List<Int>,
    sizes: Map<Int, Pair<Int, Int>>,
    grid: Pair<Int, Int>?,
    onGrid: (cols: Int, rows: Int) -> Unit,
    host: WidgetHostManager,
    onAdded: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onResize: (id: Int, cellsW: Int, cellsH: Int) -> Unit,
    onMove: (id: Int, delta: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var editing by remember { mutableStateOf(false) }
    var showPicker by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<Pair<Int, AppWidgetProviderInfo>?>(null) }
    var message by remember { mutableStateOf<Int?>(null) }
    var gridMenu by remember { mutableStateOf(false) }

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

    BoxWithConstraints(modifier.fillMaxSize()) {
        // O launcher mede a área útil da tela e sugere grades que cabem nela.
        val areaW = maxWidth.value
        val areaH = (maxHeight.value - CHROME_DP).coerceAtLeast(120f)
        val options = remember(areaW, areaH) { gridOptions(areaW, areaH) }
        val current = if (grid != null) GridOption(grid.first, grid.second) else options[2]
        val cellW = (areaW - GAP_DP * (current.cols - 1)) / current.cols
        val cellH = (areaH - GAP_DP * (current.rows - 1)) / current.rows

        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.widgets_title),
                    modifier = Modifier.weight(1f),
                    fontSize = 26.sp,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                OutlinedButton(onClick = { gridMenu = !gridMenu }, modifier = Modifier.height(52.dp)) {
                    Icon(Icons.Filled.Apps, contentDescription = null, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.grid_button, current.cols, current.rows), fontSize = 18.sp)
                }
                Spacer(Modifier.width(12.dp))
                OutlinedButton(onClick = { editing = !editing }, modifier = Modifier.height(52.dp)) {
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
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(GAP_DP.dp),
                        verticalArrangement = Arrangement.spacedBy(GAP_DP.dp),
                    ) {
                        ids.forEachIndexed { index, id ->
                            WidgetCard(
                                id = id,
                                host = host,
                                span = sizes[id],
                                cellW = cellW,
                                cellH = cellH,
                                cols = current.cols,
                                rows = current.rows,
                                editing = editing,
                                isFirst = index == 0,
                                isLast = index == ids.lastIndex,
                                onRemove = { onRemove(id) },
                                onResize = { w, h -> onResize(id, w, h) },
                                onMove = { delta -> onMove(id, delta) },
                            )
                        }
                    }
                }
            }
        }

        if (gridMenu) {
            GridMenu(
                options = options,
                current = current,
                areaW = areaW,
                areaH = areaH,
                onPick = onGrid,
                onClose = { gridMenu = false },
                modifier = Modifier.align(Alignment.CenterEnd),
            )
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

/** Menu lateral: grades sugeridas pela medida da tela e a opção personalizada (colunas × linhas). */
@Composable
private fun GridMenu(
    options: List<GridOption>,
    current: GridOption,
    areaW: Float,
    areaH: Float,
    onPick: (cols: Int, rows: Int) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.width(340.dp).fillMaxHeight(),
        shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shadowElevation = 16.dp,
    ) {
        Column(
            Modifier.padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.grid_menu_title),
                    modifier = Modifier.weight(1f),
                    fontSize = 22.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.Close, stringResource(R.string.cal_close))
                }
            }
            Text(
                stringResource(R.string.grid_title, areaW.toInt(), areaH.toInt()),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            options.forEachIndexed { index, option ->
                val selected = option == current
                Column(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else Color.Transparent
                        )
                        .clickable { onPick(option.cols, option.rows) }
                        .padding(12.dp)
                ) {
                    Text(
                        stringResource(GridLabels[index]),
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "${option.cols} × ${option.rows}",
                        fontSize = 22.sp,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            Text(
                stringResource(R.string.grid_custom_title),
                fontSize = 18.sp,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 8.dp),
            )
            SizeRow(
                label = stringResource(R.string.grid_cols),
                value = current.cols,
                max = 24,
                onLess = { onPick(current.cols - 1, current.rows) },
                onMore = { onPick(current.cols + 1, current.rows) },
            )
            SizeRow(
                label = stringResource(R.string.grid_rows),
                value = current.rows,
                max = 12,
                onLess = { onPick(current.cols, current.rows - 1) },
                onMore = { onPick(current.cols, current.rows + 1) },
            )
            Text(
                stringResource(
                    R.string.grid_cell_size,
                    (areaW / current.cols).toInt(),
                    (areaH / current.rows).toInt(),
                ),
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                stringResource(R.string.grid_custom_hint),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun WidgetCard(
    id: Int,
    host: WidgetHostManager,
    span: Pair<Int, Int>?,
    cellW: Float,
    cellH: Float,
    cols: Int,
    rows: Int,
    editing: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    onRemove: () -> Unit,
    onResize: (Int, Int) -> Unit,
    onMove: (Int) -> Unit,
) {
    val density = LocalContext.current.resources.displayMetrics.density
    val info = remember(id) { host.info(id) }

    // Tamanho "de projeto" do widget (o que ele pediria num celular), em dp.
    val naturalW = (info?.minWidth ?: 0).let { if (it > 0) it / density else 250f }
    val naturalH = (info?.minHeight ?: 0).let { if (it > 0) it / density else 110f }

    // Quantas células ocupa: o que o usuário escolheu ou o suficiente para caber o tamanho de projeto.
    val spanW = (span?.first ?: ceil(naturalW / cellW).toInt()).coerceIn(1, cols)
    val spanH = (span?.second ?: ceil(naturalH / cellH).toInt()).coerceIn(1, maxOf(rows, 1))
    val targetW = spanW * cellW + (spanW - 1) * GAP_DP
    val targetH = spanH * cellH + (spanH - 1) * GAP_DP

    // Ampliação uniforme: o conteúdo do widget cresce para preencher a célula.
    val scale = minOf(targetW / naturalW, targetH / naturalH).coerceIn(0.5f, 3f)
    val logicalW = (targetW / scale).toInt()
    val logicalH = (targetH / scale).toInt()

    Column(
        Modifier.width(maxOf(targetW, if (editing) 280f else 0f).dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier.size(targetW.dp, targetH.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surface)
        ) {
            if (info == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.widget_unavailable), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                AndroidView(
                    factory = { ctx ->
                        ScaledWidgetFrame(ctx).also { frame ->
                            host.createView(ctx, id)?.let { frame.setContent(it) }
                        }
                    },
                    update = { frame ->
                        frame.contentScale = scale
                        (frame.getChildAt(0) as? AppWidgetHostView)
                            ?.updateAppWidgetSize(null, logicalW, logicalH, logicalW, logicalH)
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (editing || info == null) {
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(48.dp)
                        .background(MaterialTheme.colorScheme.error, RoundedCornerShape(24.dp)),
                ) {
                    Icon(Icons.Filled.Close, stringResource(R.string.widget_remove), tint = MaterialTheme.colorScheme.onError)
                }
            }
        }

        if (editing) {
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SizeRow(
                        label = stringResource(R.string.widget_width),
                        value = spanW,
                        max = cols,
                        onLess = { onResize(spanW - 1, spanH) },
                        onMore = { onResize(spanW + 1, spanH) },
                    )
                    SizeRow(
                        label = stringResource(R.string.widget_height),
                        value = spanH,
                        max = maxOf(rows, 1),
                        onLess = { onResize(spanW, spanH - 1) },
                        onMore = { onResize(spanW, spanH + 1) },
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SmallButton(enabled = !isFirst, onClick = { onMove(-1) }) {
                            Icon(Icons.Filled.ArrowBack, stringResource(R.string.widget_move_earlier))
                        }
                        Text(
                            stringResource(R.string.widget_order),
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        SmallButton(enabled = !isLast, onClick = { onMove(1) }) {
                            Icon(Icons.Filled.ArrowForward, stringResource(R.string.widget_move_later))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SizeRow(label: String, value: Int, max: Int, onLess: () -> Unit, onMore: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurface)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallButton(enabled = value > 1, onClick = onLess) {
                Icon(Icons.Filled.Remove, stringResource(R.string.widget_size_less))
            }
            Text("$value", fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurface)
            SmallButton(enabled = value < max, onClick = onMore) {
                Icon(Icons.Filled.Add, stringResource(R.string.widget_size_more))
            }
        }
    }
}

@Composable
private fun SmallButton(enabled: Boolean, onClick: () -> Unit, icon: @Composable () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(0.dp),
        modifier = Modifier.size(width = 52.dp, height = 44.dp),
    ) {
        icon()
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
