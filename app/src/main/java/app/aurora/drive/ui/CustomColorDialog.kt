package app.aurora.drive.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.aurora.drive.R
import app.aurora.drive.ui.theme.accentToHex

private fun hsv(hue: Float, saturation: Float, value: Float): Color =
    Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, value)))

private val QuickColors = listOf(
    0xFFEF5350, 0xFFFF7043, 0xFFFFB74D, 0xFFFFEE58, 0xFF9CCC65, 0xFF26A69A,
    0xFF4DD0E1, 0xFF42A5F5, 0xFF7E57C2, 0xFFBA68C8, 0xFFEC407A, 0xFFFFFFFF,
)

/** Escolha de cor em 3 gestos: toque numa cor pronta, deslize no arco-íris ou ajuste intensidade e brilho. */
@Composable
fun CustomColorDialog(initial: Color, onPick: (Color) -> Unit, onDismiss: () -> Unit) {
    val start = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(initial.toArgb(), it) } }
    var hue by remember { mutableFloatStateOf(start[0]) }
    var saturation by remember { mutableFloatStateOf(if (start[1] < 0.15f) 0.85f else start[1]) }
    var brightness by remember { mutableFloatStateOf(if (start[2] < 0.35f) 0.9f else start[2]) }

    val color = hsv(hue, saturation, brightness)
    val rainbow = remember { (0..6).map { hsv(it * 60f, 1f, 1f) } }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.widthIn(min = 460.dp),
        ) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.color_title), fontSize = 24.sp, color = MaterialTheme.colorScheme.onSurface)

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Box(Modifier.size(72.dp).clip(CircleShape).background(color))
                    Text(accentToHex(color), fontSize = 22.sp, color = MaterialTheme.colorScheme.onSurface)
                }

                Text(stringResource(R.string.color_quick), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    QuickColors.forEach { argb ->
                        Box(
                            Modifier.size(30.dp).clip(CircleShape).background(Color(argb))
                                .border(1.dp, MaterialTheme.colorScheme.onSurfaceVariant, CircleShape)
                                .clickable {
                                    val arr = FloatArray(3)
                                    android.graphics.Color.colorToHSV(Color(argb).toArgb(), arr)
                                    hue = arr[0]
                                    saturation = arr[1]
                                    brightness = arr[2]
                                }
                        )
                    }
                }

                Text(stringResource(R.string.color_hue), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                BoxWithConstraints(Modifier.fillMaxWidth().height(48.dp)) {
                    Box(
                        Modifier.fillMaxSize()
                            .clip(RoundedCornerShape(24.dp))
                            .background(Brush.horizontalGradient(rainbow))
                            .pointerInput(Unit) {
                                detectTapGestures { offset ->
                                    hue = (offset.x / size.width).coerceIn(0f, 1f) * 359f
                                }
                            }
                            .pointerInput(Unit) {
                                detectHorizontalDragGestures { change, _ ->
                                    hue = (change.position.x / size.width).coerceIn(0f, 1f) * 359f
                                }
                            }
                    )
                    Box(
                        Modifier.align(Alignment.CenterStart)
                            .offset(x = maxWidth * (hue / 359f) - 14.dp)
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(hsv(hue, 1f, 1f))
                            .border(3.dp, Color.White, CircleShape)
                    )
                }

                Text(stringResource(R.string.color_intensity), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Slider(value = saturation, onValueChange = { saturation = it }, valueRange = 0.15f..1f)

                Text(stringResource(R.string.color_brightness), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Slider(value = brightness, onValueChange = { brightness = it }, valueRange = 0.35f..1f)

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.height(56.dp)) {
                        Text(stringResource(R.string.cal_cancel), fontSize = 18.sp)
                    }
                    Button(onClick = { onPick(color) }, modifier = Modifier.height(56.dp)) {
                        Text(stringResource(R.string.color_use), fontSize = 18.sp)
                    }
                }
            }
        }
    }
}
