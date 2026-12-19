package app.aurora.drive.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class WeatherState(
    val tempC: Int? = null,
    val code: Int? = null,
    val updatedAt: Long = 0L,
) {
    fun encode(): String = "${tempC ?: ""}|${code ?: ""}|$updatedAt"

    companion object {
        fun decode(s: String): WeatherState? {
            val p = s.split('|')
            if (p.size != 3) return null
            val temp = p[0].toIntOrNull() ?: return null
            return WeatherState(temp, p[1].toIntOrNull(), p[2].toLongOrNull() ?: 0L)
        }
    }
}

/** Clima via Open-Meteo (gratuito, sem chave). Falha em silêncio quando está offline. */
class WeatherRepository(private val context: Context) {

    fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    /** Última posição conhecida (GPS da central ou rede). Não liga o GPS: só lê o que já existe. */
    @SuppressLint("MissingPermission")
    fun lastKnownLocation(): Location? {
        if (!hasLocationPermission()) return null
        val lm = context.getSystemService(LocationManager::class.java) ?: return null
        val providers = runCatching { lm.getProviders(true) }.getOrDefault(emptyList())
        return providers
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
    }

    suspend fun fetch(lat: Double, lon: Double): WeatherState? = withContext(Dispatchers.IO) {
        runCatching {
            val url = URL(
                String.format(
                    Locale.US,
                    "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m,weather_code",
                    lat, lon,
                )
            )
            val conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            try {
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val current = JSONObject(body).getJSONObject("current")
                WeatherState(
                    tempC = Math.round(current.getDouble("temperature_2m")).toInt(),
                    code = current.getInt("weather_code"),
                    updatedAt = System.currentTimeMillis(),
                )
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }
}
