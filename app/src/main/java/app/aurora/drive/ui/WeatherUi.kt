package app.aurora.drive.ui

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Grain
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.ui.graphics.vector.ImageVector
import app.aurora.drive.R

/** Códigos WMO usados pelo Open-Meteo. */
@StringRes
fun weatherLabel(code: Int?): Int = when (code) {
    0 -> R.string.w_clear
    1, 2 -> R.string.w_partly
    3 -> R.string.w_cloudy
    45, 48 -> R.string.w_fog
    in 51..57 -> R.string.w_drizzle
    in 61..67, in 80..82 -> R.string.w_rain
    in 71..77, 85, 86 -> R.string.w_snow
    in 95..99 -> R.string.w_storm
    else -> R.string.w_unknown
}

fun weatherIcon(code: Int?): ImageVector = when (code) {
    0, 1 -> Icons.Filled.WbSunny
    2, 3, 45, 48 -> Icons.Filled.Cloud
    in 51..67, in 80..82 -> Icons.Filled.Grain
    in 71..77, 85, 86 -> Icons.Filled.AcUnit
    in 95..99 -> Icons.Filled.FlashOn
    else -> Icons.Filled.Cloud
}
