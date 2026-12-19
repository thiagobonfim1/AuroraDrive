package app.aurora.drive.data

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Decide "escuro/claro" pelo sensor de luz, com histerese e média móvel para não ficar
 * trocando de tema em túneis ou sombras de árvores. isDark = null quando não há sensor/leitura.
 */
class LightSensorMonitor(context: Context) : SensorEventListener {

    private val manager = context.getSystemService(SensorManager::class.java)
    private val sensor: Sensor? = manager?.getDefaultSensor(Sensor.TYPE_LIGHT)

    private val _isDark = MutableStateFlow<Boolean?>(null)
    val isDark: StateFlow<Boolean?> = _isDark.asStateFlow()

    private val recent = ArrayDeque<Float>()

    fun start() {
        val s = sensor ?: return
        manager?.registerListener(this, s, SensorManager.SENSOR_DELAY_NORMAL)
    }

    fun stop() {
        manager?.unregisterListener(this)
        recent.clear()
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.values.isEmpty()) return
        recent.addLast(event.values[0])
        if (recent.size > 8) recent.removeFirst()
        val avg = recent.average().toFloat()
        val current = _isDark.value
        _isDark.value = when {
            current == null -> avg < 40f
            current && avg > 80f -> false
            !current && avg < 20f -> true
            else -> current
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
