package app.aurora.drive.ui

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.aurora.drive.R
import app.aurora.drive.data.WeatherState
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ClockWidget(
    weather: WeatherState,
    hasLocation: Boolean,
    onEnableWeather: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var now by remember { mutableStateOf(Date()) }

    // Atualiza uma vez por minuto, alinhado à virada do minuto.
    LaunchedEffect(Unit) {
        while (true) {
            now = Date()
            delay(60_000 - System.currentTimeMillis() % 60_000)
        }
    }

    // Respeita a preferência 12h/24h do sistema.
    val time = remember(now) { DateFormat.getTimeFormat(context).format(now) }
    val date = remember(now) {
        val locale = Locale.getDefault()
        SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM"), locale).format(now)
    }

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(time, fontSize = 96.sp, color = MaterialTheme.colorScheme.onBackground)
        Text(
            date.replaceFirstChar { it.uppercase() },
            fontSize = 26.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(20.dp))
        WeatherLine(weather, hasLocation, onEnableWeather)
    }
}

@Composable
private fun WeatherLine(weather: WeatherState, hasLocation: Boolean, onEnableWeather: () -> Unit) {
    when {
        weather.tempC != null -> Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                weatherIcon(weather.code), null, Modifier.size(40.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Text("${weather.tempC}°", fontSize = 40.sp, color = MaterialTheme.colorScheme.onBackground)
            Text(
                stringResource(weatherLabel(weather.code)),
                fontSize = 20.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        !hasLocation -> TextButton(onClick = onEnableWeather, modifier = Modifier.height(56.dp)) {
            Text(stringResource(R.string.enable_weather), fontSize = 18.sp)
        }
        else -> Text("—", fontSize = 24.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
