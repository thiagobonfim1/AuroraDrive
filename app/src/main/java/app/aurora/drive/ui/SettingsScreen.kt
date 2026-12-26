package app.aurora.drive.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import app.aurora.drive.CalibrationUi
import app.aurora.drive.Diagnostics
import app.aurora.drive.EditorUi
import app.aurora.drive.ExportStatus
import app.aurora.drive.R
import app.aurora.drive.data.AppEntry
import app.aurora.drive.data.HeadlightDetector
import app.aurora.drive.ui.theme.AccentOptions
import app.aurora.drive.ui.theme.accentColor
import app.aurora.drive.ui.theme.accentToHex
import app.aurora.drive.ui.theme.isHexAccent
import app.aurora.drive.ui.theme.ThemeMode

/** Abre uma tela do sistema; algumas centrais removem essas telas, então nunca deixa o app cair. */
private fun Context.startSafely(intent: Intent): Boolean = try {
    startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}

@Composable
fun SettingsScreen(
    diagnostics: Diagnostics,
    notificationAccess: Boolean,
    startupEnabled: Boolean,
    startupSlots: List<String>,
    apps: List<AppEntry>,
    onStartupEnabledChange: (Boolean) -> Unit,
    onPickStartupApp: (slot: Int, packageName: String?) -> Unit,
    onRunStartupNow: () -> Unit,
    onRequestLocation: () -> Unit,
    themeMode: ThemeMode,
    accentId: String,
    onThemeMode: (ThemeMode) -> Unit,
    onAccent: (String) -> Unit,
    headlightId: String?,
    lightsOn: Boolean?,
    calibration: CalibrationUi,
    onCalibrate: () -> Unit,
    onClearHeadlight: () -> Unit,
    onCalNext: () -> Unit,
    onCalCancel: () -> Unit,
    onCalChoose: (HeadlightDetector.Candidate) -> Unit,
    extra: @Composable () -> Unit,
    editor: EditorUi,
    onStartEditor: () -> Unit,
    onStopEditor: () -> Unit,
    forceHome: Boolean,
    forceHomeDelay: Int,
    events: List<String>,
    versionText: String,
    exportStatus: ExportStatus,
    onExportReport: (Uri) -> Unit,
    onExportUnavailable: () -> Unit,
    onForceHome: (Boolean) -> Unit,
    onForceHomeDelay: (Int) -> Unit,
    onTestForceHome: () -> Unit,
    pauseUntil: Long,
    onPauseAuto: () -> Unit,
    onResumeAuto: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    var pickerSlot by remember { mutableStateOf<Int?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri -> if (uri != null) onExportReport(uri) }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(24.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.settings_title),
                modifier = Modifier.weight(1f),
                fontSize = 28.sp,
                color = MaterialTheme.colorScheme.onBackground,
            )
            IconButton(onClick = onClose, Modifier.size(64.dp)) {
                Icon(Icons.Filled.Close, stringResource(R.string.close), Modifier.size(36.dp))
            }
        }

        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SectionTitle(stringResource(R.string.theme_title))
            AppearanceCard(
                themeMode = themeMode,
                accentId = accentId,
                headlightId = headlightId,
                lightsOn = lightsOn,
                onThemeMode = onThemeMode,
                onAccent = onAccent,
                onCalibrate = onCalibrate,
                onClearHeadlight = onClearHeadlight,
            )

            extra()

            SectionTitle(stringResource(R.string.editor_title))
            EditorCard(editor, onStartEditor, onStopEditor)

            SectionTitle(stringResource(R.string.diag_title))
            Text(
                stringResource(R.string.version_label, versionText),
                fontSize = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val systemUp = remember { formatDuration(SystemClock.elapsedRealtime()) }
            val processUp = remember {
                formatDuration(SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime())
            }
            Text(
                stringResource(R.string.uptime_label, systemUp, processUp),
                fontSize = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            StatusRow(
                label = stringResource(R.string.diag_default_home),
                description = stringResource(R.string.diag_default_home_desc),
                ok = diagnostics.isDefaultHome,
                actionLabel = stringResource(R.string.action_set),
            ) {
                if (!context.startSafely(Intent(Settings.ACTION_HOME_SETTINGS))) {
                    context.startSafely(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
                }
            }
            StatusRow(
                label = stringResource(R.string.diag_notification),
                description = stringResource(R.string.diag_notification_desc),
                ok = notificationAccess,
                actionLabel = stringResource(R.string.action_allow),
            ) {
                context.startSafely(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
            StatusRow(
                label = stringResource(R.string.diag_overlay),
                description = stringResource(R.string.diag_overlay_desc),
                ok = diagnostics.canOverlay,
                actionLabel = stringResource(R.string.action_allow),
            ) {
                context.startSafely(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                )
            }
            StatusRow(
                label = stringResource(R.string.diag_usage),
                description = stringResource(R.string.diag_usage_desc),
                ok = diagnostics.usageAccess,
                actionLabel = stringResource(R.string.action_allow),
            ) {
                if (!context.startSafely(
                        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${context.packageName}"))
                    )
                ) {
                    context.startSafely(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                }
            }
            StatusRow(
                label = stringResource(R.string.diag_location),
                description = stringResource(R.string.diag_location_desc),
                ok = diagnostics.locationGranted,
                actionLabel = stringResource(R.string.action_allow),
                onAction = onRequestLocation,
            )

            SectionTitle(stringResource(R.string.boot_title))
            BootCard(
                forceHome = forceHome,
                delaySeconds = forceHomeDelay,
                events = events,
                canOverlay = diagnostics.canOverlay,
                onForceHome = onForceHome,
                onDelay = onForceHomeDelay,
                onTest = onTestForceHome,
                pauseUntil = pauseUntil,
                onPause = onPauseAuto,
                onResumeAuto = onResumeAuto,
            )

            SectionTitle(stringResource(R.string.report_title))
            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        stringResource(R.string.report_desc),
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        onClick = {
                            try {
                                val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
                                exportLauncher.launch("aurora-relatorio-$stamp.txt")
                            } catch (_: ActivityNotFoundException) {
                                onExportUnavailable()
                            }
                        },
                        modifier = Modifier.height(56.dp),
                    ) {
                        Text(stringResource(R.string.report_export), fontSize = 18.sp)
                    }
                    when (exportStatus) {
                        ExportStatus.OK -> Text(stringResource(R.string.report_ok), fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.primary)
                        ExportStatus.ERROR -> Text(stringResource(R.string.report_error), fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.error)
                        ExportStatus.NO_PICKER -> Text(stringResource(R.string.report_no_picker), fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.error)
                        ExportStatus.NONE -> Unit
                    }
                }
            }

            SectionTitle(stringResource(R.string.startup_title))

            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.startup_enable),
                            modifier = Modifier.weight(1f),
                            fontSize = 20.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Switch(checked = startupEnabled, onCheckedChange = onStartupEnabledChange)
                    }
                    Text(
                        stringResource(R.string.startup_desc),
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SlotRow(
                        label = stringResource(R.string.startup_slot1),
                        current = apps.firstOrNull { it.packageName == startupSlots.getOrNull(0) }?.label,
                        onChoose = { pickerSlot = 0 },
                    )
                    SlotRow(
                        label = stringResource(R.string.startup_slot2),
                        current = apps.firstOrNull { it.packageName == startupSlots.getOrNull(1) }?.label,
                        onChoose = { pickerSlot = 1 },
                    )
                    OutlinedButton(onClick = onRunStartupNow, modifier = Modifier.height(56.dp)) {
                        Text(stringResource(R.string.run_now), fontSize = 18.sp)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    pickerSlot?.let { slot ->
        AppPickerDialog(
            apps = apps,
            onPick = { pkg ->
                onPickStartupApp(slot, pkg)
                pickerSlot = null
            },
            onDismiss = { pickerSlot = null },
        )
    }

    CalibrationDialog(
        ui = calibration,
        onNext = onCalNext,
        onCancel = onCalCancel,
        onChoose = onCalChoose,
    )
}

@Composable
private fun AppearanceCard(
    themeMode: ThemeMode,
    accentId: String,
    headlightId: String?,
    lightsOn: Boolean?,
    onThemeMode: (ThemeMode) -> Unit,
    onAccent: (String) -> Unit,
    onCalibrate: () -> Unit,
    onClearHeadlight: () -> Unit,
) {
    var showCustom by remember { mutableStateOf(false) }
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ModeButton(R.string.theme_dark, themeMode == ThemeMode.DARK) { onThemeMode(ThemeMode.DARK) }
                ModeButton(R.string.theme_light, themeMode == ThemeMode.LIGHT) { onThemeMode(ThemeMode.LIGHT) }
                ModeButton(R.string.theme_auto, themeMode == ThemeMode.AUTO) { onThemeMode(ThemeMode.AUTO) }
            }
            Text(
                stringResource(R.string.theme_auto_hint),
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Sinal do farol: o jeito mais preciso de saber se é noite para a central.
            Text(stringResource(R.string.headlight_title), fontSize = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (headlightId == null) {
                Text(
                    stringResource(R.string.headlight_hint),
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = onCalibrate, modifier = Modifier.height(56.dp)) {
                    Text(stringResource(R.string.headlight_calibrate), fontSize = 18.sp)
                }
            } else {
                val state = stringResource(
                    when (lightsOn) {
                        true -> R.string.headlight_on
                        false -> R.string.headlight_off
                        null -> R.string.headlight_unknown
                    }
                )
                Text(
                    stringResource(R.string.headlight_status, headlightId.substringAfter(':'), state),
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = onCalibrate, modifier = Modifier.height(56.dp)) {
                        Text(stringResource(R.string.headlight_recalibrate), fontSize = 18.sp)
                    }
                    OutlinedButton(onClick = onClearHeadlight, modifier = Modifier.height(56.dp)) {
                        Text(stringResource(R.string.headlight_remove), fontSize = 18.sp)
                    }
                }
            }

            Text(stringResource(R.string.accent_title), fontSize = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                AccentOptions.forEach { option ->
                    val selected = option.id == accentId
                    Box(
                        Modifier.size(56.dp)
                            .clip(CircleShape)
                            .background(option.color)
                            .then(
                                if (selected) Modifier.border(4.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                else Modifier
                            )
                            .clickable { onAccent(option.id) }
                    )
                }
                // Último círculo: cor personalizada (arco-íris com "+" ou a cor escolhida).
                val custom = isHexAccent(accentId)
                Box(
                    Modifier.size(56.dp)
                        .clip(CircleShape)
                        .then(
                            if (custom) Modifier.background(accentColor(accentId))
                            else Modifier.background(
                                Brush.sweepGradient(
                                    listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)
                                )
                            )
                        )
                        .then(
                            if (custom) Modifier.border(4.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                            else Modifier
                        )
                        .clickable { showCustom = true },
                    contentAlignment = Alignment.Center,
                ) {
                    if (!custom) Text("+", fontSize = 28.sp, color = Color.White)
                }
            }
            Text(
                stringResource(R.string.accent_custom_hint),
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (showCustom) {
        CustomColorDialog(
            initial = accentColor(accentId),
            onPick = {
                onAccent(accentToHex(it))
                showCustom = false
            },
            onDismiss = { showCustom = false },
        )
    }
}

@Composable
private fun ModeButton(labelRes: Int, selected: Boolean, onClick: () -> Unit) {
    if (selected) {
        Button(onClick = onClick, modifier = Modifier.height(56.dp)) {
            Text(stringResource(labelRes), fontSize = 18.sp)
        }
    } else {
        OutlinedButton(onClick = onClick, modifier = Modifier.height(56.dp)) {
            Text(stringResource(labelRes), fontSize = 18.sp)
        }
    }
}

@Composable
private fun EditorCard(editor: EditorUi, onStart: () -> Unit, onStop: () -> Unit) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                stringResource(R.string.editor_desc),
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (editor.running) {
                if (editor.urls.isEmpty()) {
                    Text(stringResource(R.string.editor_no_network), fontSize = 18.sp,
                        color = MaterialTheme.colorScheme.error)
                }
                editor.urls.forEach { url ->
                    Text(url, fontSize = 26.sp, color = MaterialTheme.colorScheme.primary)
                }
                Text(stringResource(R.string.editor_pin, editor.pin), fontSize = 32.sp,
                    color = MaterialTheme.colorScheme.onSurface)
                OutlinedButton(onClick = onStop, modifier = Modifier.height(56.dp)) {
                    Text(stringResource(R.string.editor_stop), fontSize = 18.sp)
                }
            } else {
                if (editor.error) {
                    Text(stringResource(R.string.editor_error), fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.error)
                }
                Button(onClick = onStart, modifier = Modifier.height(56.dp)) {
                    Text(stringResource(R.string.editor_start), fontSize = 18.sp)
                }
            }
        }
    }
}

@Composable
private fun BootCard(
    forceHome: Boolean,
    delaySeconds: Int,
    events: List<String>,
    canOverlay: Boolean,
    onForceHome: (Boolean) -> Unit,
    onDelay: (Int) -> Unit,
    onTest: () -> Unit,
    pauseUntil: Long,
    onPause: () -> Unit,
    onResumeAuto: () -> Unit,
) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.boot_force),
                    modifier = Modifier.weight(1f),
                    fontSize = 20.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Switch(checked = forceHome, onCheckedChange = onForceHome)
            }
            Text(
                stringResource(R.string.boot_desc),
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                stringResource(R.string.boot_sleep_tip),
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.primary,
            )
            if (!canOverlay) {
                Text(
                    stringResource(R.string.boot_need_overlay),
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { onDelay(delaySeconds - 1) }, modifier = Modifier.size(56.dp)) {
                    Text("−", fontSize = 22.sp)
                }
                Text(
                    stringResource(R.string.boot_delay, delaySeconds),
                    modifier = Modifier.weight(1f),
                    fontSize = 18.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                OutlinedButton(onClick = { onDelay(delaySeconds + 1) }, modifier = Modifier.size(56.dp)) {
                    Text("+", fontSize = 22.sp)
                }
            }
            Text(
                text = eventsText(events),
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (pauseUntil > System.currentTimeMillis()) {
                val until = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(pauseUntil))
                Text(
                    stringResource(R.string.boot_paused, until),
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.primary,
                )
                OutlinedButton(onClick = onResumeAuto, modifier = Modifier.height(56.dp)) {
                    Text(stringResource(R.string.boot_resume), fontSize = 18.sp)
                }
            } else {
                OutlinedButton(onClick = onPause, modifier = Modifier.height(56.dp)) {
                    Text(stringResource(R.string.boot_pause), fontSize = 18.sp)
                }
            }
            Text(
                stringResource(R.string.boot_pause_hint),
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = onTest, modifier = Modifier.height(56.dp)) {
                Text(stringResource(R.string.boot_test), fontSize = 18.sp)
            }
            Text(
                stringResource(R.string.boot_test_hint),
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun formatDuration(millis: Long): String {
    val totalSeconds = (millis / 1000).coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    return when {
        hours > 0 -> "${hours} h ${minutes} min"
        minutes > 0 -> "${minutes} min"
        else -> "${totalSeconds} s"
    }
}

@Composable
private fun eventsText(events: List<String>): String {
    if (events.isEmpty()) return stringResource(R.string.boot_none)
    val format = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault())
    val lines = events.takeLast(10).map { line ->
        val parts = line.split('|', limit = 3)
        val time = parts.getOrNull(1)?.toLongOrNull()?.let { format.format(Date(it)) } ?: "--"
        val what = parts.getOrNull(0).orEmpty().substringAfterLast('.')
        val note = parts.getOrNull(2).orEmpty()
        "$time  $what  $note".trim()
    }
    return stringResource(R.string.boot_log_title) + "\n" + lines.joinToString("\n")
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        fontSize = 18.sp,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 12.dp),
    )
}

@Composable
private fun StatusRow(
    label: String,
    description: String,
    ok: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(
                if (ok) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                contentDescription = null,
                modifier = Modifier.size(36.dp),
                tint = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
            Column(Modifier.weight(1f)) {
                Text(label, fontSize = 20.sp, color = MaterialTheme.colorScheme.onSurface)
                Text(description, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!ok) {
                Button(onClick = onAction, modifier = Modifier.height(56.dp)) {
                    Text(actionLabel, fontSize = 18.sp)
                }
            }
        }
    }
}

@Composable
private fun SlotRow(label: String, current: String?, onChoose: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                current ?: stringResource(R.string.none),
                fontSize = 20.sp,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        OutlinedButton(onClick = onChoose, modifier = Modifier.height(56.dp)) {
            Text(stringResource(R.string.choose), fontSize = 18.sp)
        }
    }
}

@Composable
private fun AppPickerDialog(
    apps: List<AppEntry>,
    onPick: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
            LazyColumn(Modifier.heightIn(max = 440.dp).padding(8.dp)) {
                item { PickerRow(stringResource(R.string.none), null) { onPick(null) } }
                items(apps, key = { it.packageName }) { app ->
                    PickerRow(app.label, app) { onPick(app.packageName) }
                }
            }
        }
    }
}

@Composable
private fun PickerRow(label: String, app: AppEntry?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (app != null) {
            Image(app.icon, contentDescription = null, modifier = Modifier.size(44.dp))
        } else {
            Spacer(Modifier.size(44.dp))
        }
        Text(label, fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurface)
    }
}
