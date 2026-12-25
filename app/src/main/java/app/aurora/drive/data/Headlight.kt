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
import java.io.File
import kotlin.concurrent.thread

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
            "sysfs" -> SysfsScanner.readFile(File(source.name))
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
 * Nós do firmware Topway em /sys/class/tw (ex.: "navi" controla o abafamento do rádio). Alguns nós
 * podem travar a leitura, então cada arquivo é lido numa thread com limite de tempo.
 */
object SysfsScanner {

    data class Entry(val path: String, val readable: Boolean, val writable: Boolean, val value: String?)

    private val ROOTS = listOf("/sys/class/tw")
    private val SKIP = setOf("power", "subsystem", "uevent", "device")

    fun readFile(file: File, timeoutMs: Long = 250): String? {
        var result: String? = null
        val worker = thread(isDaemon = true) {
            result = runCatching { file.bufferedReader().use { it.readLine()?.take(80) } }.getOrNull()
        }
        worker.join(timeoutMs)
        return if (worker.isAlive) null else result
    }

    fun scan(): List<Entry> {
        val out = mutableListOf<Entry>()
        for (root in ROOTS) {
            val level1 = File(root).listFiles() ?: continue
            for (dir in level1) {
                if (out.size >= 150) break
                val items = if (dir.isDirectory) dir.listFiles()?.toList().orEmpty() else listOf(dir)
                for (file in items) {
                    if (out.size >= 150) break
                    if (file.name in SKIP || !file.isFile) continue
                    val readable = file.canRead()
                    out.add(Entry(file.path, readable, file.canWrite(), if (readable) readFile(file) else null))
                }
            }
        }
        return out
    }

    fun addTo(out: MutableMap<String, String>) {
        scan().forEach { entry -> entry.value?.let { out["sysfs:${entry.path}"] = it } }
    }

    fun describe(): String =
        scan().joinToString("\n") {
            "  ${it.path.removePrefix("/sys/class/tw/")}  leitura=${it.readable} escrita=${it.writable}  valor=${it.value ?: "-"}"
        }.ifBlank { "  (nenhum nó em /sys/class/tw)" }
}

/** Relatório em texto das diferenças entre fotografias (usado na calibragem do farol e da cor). */
object SnapshotReport {
    private val NOISE = listOf("time", "date", "uptime", "clock", "elapsed", "seed", "random", "stamp")

    fun build(title: String, labels: List<String>, snaps: List<Map<String, String>>): String {
        val sb = StringBuilder()
        sb.append(title).append('\n')
        sb.append("  Itens lidos: ")
            .append(labels.indices.joinToString { "${labels[it]}=${snaps[it].size}" })
            .append('\n')
        val first = snaps.firstOrNull().orEmpty()
        sb.append("  Por origem: ")
            .append(listOf("system", "secure", "global", "prop", "sysfs").joinToString { p ->
                "$p=${first.keys.count { it.startsWith("$p:") }}"
            })
            .append('\n')
        val keys = snaps.flatMap { it.keys }.toSet()
        val changed = keys.filter { key ->
            val values = snaps.map { it[key] }
            values.toSet().size > 1 &&
                values.all { (it?.length ?: 0) <= 64 } &&
                NOISE.none { key.lowercase().contains(it) }
        }.sorted()
        sb.append("  Chaves que mudaram: ${changed.size}\n")
        changed.take(80).forEach { key ->
            sb.append("    ").append(key).append(": ")
                .append(snaps.joinToString(" | ") { it[key] ?: "(ausente)" })
                .append('\n')
        }
        return sb.toString()
    }
}

/**
 * Descobre qual configuração do sistema muda quando o farol liga: compara três "fotografias"
 * (farol desligado, ligado, desligado) e fica com o que mudou e voltou ao valor original.
 */
class HeadlightDetector(private val context: Context) {

    data class Candidate(
        val id: String,
        val offValue: String,
        val onValue: String,
        val score: Int,
        /** true se voltou ao valor original quando o farol desligou (mais confiável). */
        val reverted: Boolean = true,
    )

    suspend fun snapshot(): Map<String, String> = withContext(Dispatchers.IO) {
        val out = HashMap<String, String>()
        readTable("system", Settings.System.CONTENT_URI, out)
        readTable("secure", Settings.Secure.CONTENT_URI, out)
        readTable("global", Settings.Global.CONTENT_URI, out)
        readProps(out)
        SysfsScanner.addTo(out)
        out
    }

    fun candidates(off1: Map<String, String>, on: Map<String, String>, off2: Map<String, String>): List<Candidate> {
        val strict = off1.keys.mapNotNull { key ->
            val a = off1[key]
            val b = on[key]
            val c = off2[key]
            if (a == null || b == null || a == b || c != a) return@mapNotNull null
            if (a.length > 32 || b.length > 32 || isNoise(key)) return@mapNotNull null
            Candidate(key, a, b, score(key, a, b), reverted = true)
        }.sortedByDescending { it.score }
        if (strict.isNotEmpty()) return strict

        // Plano B: mudou ao ligar o farol mas não voltou ao desligar (alguns firmwares gravam só o último modo).
        return off1.keys.mapNotNull { key ->
            val a = off1[key]
            val b = on[key]
            if (a == null || b == null || a == b) return@mapNotNull null
            if (a.length > 32 || b.length > 32 || isNoise(key)) return@mapNotNull null
            Candidate(key, a, b, score(key, a, b), reverted = false)
        }.sortedByDescending { it.score }.take(12)
    }

    /** Chaves que mudaram entre as duas fotografias (mesmo as que não voltaram), para diagnóstico. */
    fun changed(before: Map<String, String>, after: Map<String, String>): List<Triple<String, String, String>> =
        before.keys.mapNotNull { key ->
            val a = before[key]
            val b = after[key]
            if (a == null || b == null || a == b || a.length > 32 || b.length > 32 || isNoise(key)) null
            else Triple(key, a, b)
        }.sortedByDescending { score(it.first, it.second, it.third) }

    /** Quantas leituras vieram de cada tabela, para saber se a leitura funcionou. */
    fun counts(snapshot: Map<String, String>): String =
        listOf("system", "secure", "global", "prop").joinToString(" ") { prefix ->
            "$prefix=${snapshot.keys.count { it.startsWith("$prefix:") }}"
        }

    private fun isNoise(key: String): Boolean {
        val k = key.lowercase()
        return NOISE.any { k.contains(it) }
    }

    private fun score(key: String, a: String, b: String): Int {
        val k = key.lowercase()
        var s = 0
        if (HINTS.any { k.contains(it) }) s += 50
        if ((a == "0" && b == "1") || (a == "1" && b == "0")) s += 10
        if (key.startsWith("system:") || key.startsWith("global:") || key.startsWith("sysfs:")) s += 5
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
