package app.aurora.drive.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.aurora.drive.ColorLearnUi
import app.aurora.drive.ColorStep
import app.aurora.drive.LauncherViewModel
import app.aurora.drive.R

/**
 * Cor dos botões da central (app "Cor", com.tw.color): atalho para abrir o app e, se o Aurora Drive
 * conseguir aprender onde a central guarda essa cor, sincroniza com a cor de destaque.
 */
@Composable
fun ButtonColorSection(vm: LauncherViewModel) {
    val context = LocalContext.current
    val source by vm.buttonColorSource.collectAsState()
    val sync by vm.syncButtonColor.collectAsState()
    val learn by vm.colorLearn.collectAsState()
    val diagnostics by vm.diagnostics.collectAsState()

    Text(
        stringResource(R.string.btncolor_title),
        fontSize = 18.sp,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 12.dp),
    )
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                stringResource(R.string.btncolor_desc),
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = vm::openColorApp, modifier = Modifier.height(56.dp)) {
                Text(stringResource(R.string.btncolor_open), fontSize = 18.sp)
            }

            val current = source
            if (current == null) {
                Button(onClick = vm::startColorLearning, modifier = Modifier.height(56.dp)) {
                    Text(stringResource(R.string.btncolor_learn), fontSize = 18.sp)
                }
            } else {
                Text(
                    stringResource(R.string.btncolor_status, current.name),
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.btncolor_sync),
                        modifier = Modifier.weight(1f),
                        fontSize = 18.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Switch(checked = sync, onCheckedChange = vm::setSyncButtonColor)
                }
                if (!diagnostics.canWriteSettings && source?.id?.startsWith("system:") == true) {
                    Text(
                        stringResource(R.string.btncolor_need_write),
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Button(
                        onClick = {
                            val intent = Intent(
                                Settings.ACTION_MANAGE_WRITE_SETTINGS,
                                Uri.parse("package:${context.packageName}"),
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            try {
                                context.startActivity(intent)
                            } catch (_: ActivityNotFoundException) {
                            }
                        },
                        modifier = Modifier.height(56.dp),
                    ) { Text(stringResource(R.string.action_allow), fontSize = 18.sp) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = vm::applyButtonColorNow, modifier = Modifier.height(56.dp)) {
                        Text(stringResource(R.string.btncolor_apply), fontSize = 18.sp)
                    }
                    OutlinedButton(onClick = vm::forgetButtonColor, modifier = Modifier.height(56.dp)) {
                        Text(stringResource(R.string.btncolor_forget), fontSize = 18.sp)
                    }
                }
            }
        }
    }

    ColorLearnDialog(
        ui = learn,
        onOpenColorApp = vm::openColorApp,
        onNext = vm::colorLearningNext,
        onCancel = vm::cancelColorLearning,
        onConfirm = vm::confirmColorMatch,
    )
}

@Composable
private fun ColorLearnDialog(
    ui: ColorLearnUi,
    onOpenColorApp: () -> Unit,
    onNext: () -> Unit,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    if (ui.step == ColorStep.CLOSED) return

    val stepNumber = when (ui.step) {
        ColorStep.RED -> 1
        ColorStep.GREEN -> 2
        ColorStep.BLUE -> 3
        else -> 0
    }
    val body = when (ui.step) {
        ColorStep.INTRO -> R.string.colorlearn_intro
        ColorStep.RED -> R.string.colorlearn_red
        ColorStep.GREEN -> R.string.colorlearn_green
        ColorStep.BLUE -> R.string.colorlearn_blue
        else -> null
    }

    Dialog(onDismissRequest = onCancel) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.widthIn(min = 440.dp),
        ) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(stringResource(R.string.colorlearn_title), fontSize = 24.sp, color = MaterialTheme.colorScheme.onSurface)
                if (stepNumber > 0) {
                    Text(stringResource(R.string.cal_step, stepNumber), fontSize = 16.sp, color = MaterialTheme.colorScheme.primary)
                }
                if (body != null) {
                    Text(stringResource(body), fontSize = 20.sp, color = MaterialTheme.colorScheme.onSurface)
                    OutlinedButton(onClick = onOpenColorApp, modifier = Modifier.height(52.dp)) {
                        Text(stringResource(R.string.btncolor_open), fontSize = 18.sp)
                    }
                }
                if (ui.busy) {
                    Text(stringResource(R.string.cal_working), fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (ui.step == ColorStep.RESULT) {
                    val match = ui.match
                    if (match != null) {
                        Text(
                            stringResource(R.string.colorlearn_found, match.id.substringAfter(':')),
                            fontSize = 18.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            stringResource(R.string.colorlearn_samples, match.red, match.green, match.blue),
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(stringResource(R.string.colorlearn_none), fontSize = 18.sp, color = MaterialTheme.colorScheme.error)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = onCancel, modifier = Modifier.height(56.dp)) {
                        Text(
                            stringResource(if (ui.step == ColorStep.RESULT) R.string.cal_close else R.string.cal_cancel),
                            fontSize = 18.sp,
                        )
                    }
                    if (ui.step == ColorStep.RESULT) {
                        if (ui.match != null) {
                            Button(onClick = onConfirm, modifier = Modifier.height(56.dp)) {
                                Text(stringResource(R.string.colorlearn_use), fontSize = 18.sp)
                            }
                        }
                    } else {
                        Button(onClick = onNext, enabled = !ui.busy, modifier = Modifier.height(56.dp)) {
                            Text(
                                stringResource(if (ui.step == ColorStep.INTRO) R.string.cal_start else R.string.cal_next),
                                fontSize = 18.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}
