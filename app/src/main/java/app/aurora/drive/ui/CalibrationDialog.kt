package app.aurora.drive.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.aurora.drive.CalStep
import app.aurora.drive.CalibrationUi
import app.aurora.drive.R
import app.aurora.drive.data.HeadlightDetector

/** Assistente de 3 passos para a central "aprender" qual sinal indica o farol ligado. */
@Composable
fun CalibrationDialog(
    ui: CalibrationUi,
    onNext: () -> Unit,
    onCancel: () -> Unit,
    onChoose: (HeadlightDetector.Candidate) -> Unit,
) {
    if (ui.step == CalStep.CLOSED) return

    val stepNumber = when (ui.step) {
        CalStep.OFF1 -> 1
        CalStep.ON -> 2
        CalStep.OFF2 -> 3
        else -> 0
    }

    Dialog(onDismissRequest = onCancel) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.widthIn(min = 420.dp),
        ) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    stringResource(R.string.cal_title),
                    fontSize = 24.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (stepNumber > 0) {
                    Text(
                        stringResource(R.string.cal_step, stepNumber),
                        fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                val body = when (ui.step) {
                    CalStep.INTRO -> R.string.cal_intro
                    CalStep.OFF1 -> R.string.cal_off1
                    CalStep.ON -> R.string.cal_on
                    CalStep.OFF2 -> R.string.cal_off2
                    else -> null
                }
                if (body != null) {
                    Text(stringResource(body), fontSize = 20.sp, color = MaterialTheme.colorScheme.onSurface)
                }
                if (ui.busy) {
                    Text(
                        stringResource(R.string.cal_working),
                        fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (ui.step == CalStep.RESULT) {
                    if (ui.candidates.isEmpty()) {
                        Text(stringResource(R.string.cal_none), fontSize = 18.sp, color = MaterialTheme.colorScheme.error)
                    } else {
                        Text(
                            stringResource(R.string.cal_found),
                            fontSize = 18.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        LazyColumn(Modifier.heightIn(max = 260.dp)) {
                            itemsIndexed(ui.candidates.take(8)) { index, candidate ->
                                Column(
                                    Modifier.fillMaxWidth().clickable { onChoose(candidate) }
                                        .padding(vertical = 10.dp, horizontal = 4.dp),
                                ) {
                                    Text(
                                        candidate.id.substringAfter(':') +
                                            if (index == 0) "  " + stringResource(R.string.cal_likely) else "",
                                        fontSize = 18.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        stringResource(R.string.cal_values, candidate.offValue, candidate.onValue) +
                                            if (candidate.reverted) "" else "  " + stringResource(R.string.cal_not_reverted),
                                        fontSize = 14.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = onCancel, modifier = Modifier.height(56.dp)) {
                        Text(
                            stringResource(if (ui.step == CalStep.RESULT) R.string.cal_close else R.string.cal_cancel),
                            fontSize = 18.sp,
                        )
                    }
                    if (ui.step != CalStep.RESULT) {
                        Button(onClick = onNext, enabled = !ui.busy, modifier = Modifier.height(56.dp)) {
                            Text(
                                stringResource(
                                    when (ui.step) {
                                        CalStep.INTRO -> R.string.cal_start
                                        CalStep.OFF2 -> R.string.cal_finish
                                        else -> R.string.cal_next
                                    }
                                ),
                                fontSize = 18.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}
