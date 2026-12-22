package app.aurora.drive.data

import android.content.Context
import android.net.Uri
import android.provider.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Onde está o sinal do farol: "tabela:nome" (system, secure, global ou prop) e o valor que significa
 * "farol ligado". Centrais como a TS18 gravam o estado do carro nas configurações do sistema.
 */
data class HeadlightSource(val id: String, val onValue: String) {
    val kind: String get() = id.substringBefore(':')
    val name: String get() = id.substringAfter(':')
}

object HeadlightReader {
    fun read(context: Context, source: HeadlightSource): String? = runCatching {
        val resolver = context.contentResolver
        when (source.kind) {
            "system" -> Settings.System.getString(resolver, source.name)
            "secure" -> Settings.Secure.getString(resolver, source.name)
            "global" -> Settings.Global.getString(resolver, source.name)
            "prop" -> getProp(source.name)
            else -> null
        }
    }.getOrNull()

    private fun getProp(name: String): String? {
        val process = Runtime.getRuntime().exec(arrayOf("getprop", name))
        return process.inputStream.bufferedReader().use { it.readLine() }?.trim()
    }
}

/** Acompanha o sinal do farol enquanto o tema automático está ativo. lightsOn = null se não der para ler. */
class HeadlightMonitor(private val context: Context) {

    private val _lightsOn = MutableStateFlow<Boolean?>(null)
    val lightsOn: StateFlow<Boolean?> = _lightsOn.asStateFlow()
    private var job: Job? = null

    fun start(scope: CoroutineScope, source: HeadlightSource) {
        stop()
        job = scope.launch(Dispatchers.IO) {
            val interval = if (source.kind == "prop") 5_000L else 2_000L
            while (isActive) {
                val value = HeadlightReader.read(context, source)
                _lightsOn.value = value?.let { it == source.onValue }
                delay(interval)
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        _lightsOn.value = null
    }
}

/**
 * Descobre qual configuração do sistema muda quando o farol liga: compara três "fotografias"
 * (farol desligado, ligado, desligado) e fica com o que mudou e voltou ao valor original.
 */
class HeadlightDetector(private val context: Context) {

    data class Candidate(val id: String, val offValue: String, val onValue: String, val score: Int)

    suspend fun snapshot(): Map<String, String> = withContext(Dispatchers.IO) {
        val out = HashMap<String, String>()
        readTable("system", Settings.System.CONTENT_URI, out)
        readTable("secure", Settings.Secure.CONTENT_URI, out)
        readTable("global", Settings.Global.CONTENT_URI, out)
        readProps(out)
        out
    }

    fun candidates(off1: Map<String, String>, on: Map<String, String>, off2: Map<String, String>): List<Candidate> =
        off1.keys.mapNotNull { key ->
            val a = off1[key]
            val b = on[key]
            val c = off2[key]
            if (a == null || b == null || a == b || c != a) return@mapNotNull null
            if (a.length > 32 || b.length > 32 || isNoise(key)) return@mapNotNull null
            Candidate(key, a, b, score(key, a, b))
        }.sortedByDescending { it.score }

    private fun isNoise(key: String): Boolean {
        val k = key.lowercase()
        return NOISE.any { k.contains(it) }
    }

    private fun score(key: String, a: String, b: String): Int {
        val k = key.lowercase()
        var s = 0
        if (HINTS.any { k.contains(it) }) s += 50
        if ((a == "0" && b == "1") || (a == "1" && b == "0")) s += 10
        if (key.startsWith("system:") || key.startsWith("global:")) s += 5
        return s
    }

    private fun readTable(prefix: String, uri: Uri, out: MutableMap<String, String>) {
        runCatching {
            context.contentResolver.query(uri, arrayOf("name", "value"), null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val name = cursor.getString(0) ?: continue
                    out["$prefix:$name"] = cursor.getString(1) ?: ""
                }
            }
        }
    }

    private fun readProps(out: MutableMap<String, String>) {
        runCatching {
            val process = Runtime.getRuntime().exec("getprop")
            process.inputStream.bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    val match = PROP.matchEntire(line)
                    if (match != null) out["prop:${match.groupValues[1]}"] = match.groupValues[2]
                }
            }
            process.waitFor()
        }
    }

    companion object {
        private val PROP = Regex("""\[(.*?)]: \[(.*)]""")
        private val HINTS = listOf(
            "illum", "_ill", "ill_", "lamp", "headlight", "head_light", "headlamp", "carlight",
            "light", "night", "backlight", "dark", "daynight", "day_night",
        )
        private val NOISE = listOf("time", "date", "uptime", "clock", "elapsed", "seed", "random")
    }
}
