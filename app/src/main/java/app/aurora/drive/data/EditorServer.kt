package app.aurora.drive.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket

/**
 * Mini servidor HTTP para editar o launcher pelo navegador do celular (mesma rede/hotspot).
 * Protegido por PIN de 4 dígitos (bloqueio de 60 s após 5 erros) e desligado pelo ViewModel
 * depois de alguns minutos. Sem dependências externas.
 */
class EditorServer(
    private val scope: CoroutineScope,
    private val pin: String,
    private val loadPage: () -> ByteArray,
    private val getState: () -> String,
    private val getReport: () -> String,
    private val getApk: (String) -> ByteArray?,
    private val applyState: suspend (String) -> Boolean,
) {
    private enum class PinResult { OK, WRONG, LOCKED }

    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private var failures = 0
    private var lockedUntil = 0L

    /** Abre numa das portas; devolve a porta usada ou -1 se todas estiverem ocupadas. */
    suspend fun start(ports: List<Int>): Int = withContext(Dispatchers.IO) {
        for (port in ports) {
            val ss = try {
                ServerSocket(port)
            } catch (_: IOException) {
                continue
            }
            serverSocket = ss
            acceptJob = scope.launch(Dispatchers.IO) {
                while (isActive) {
                    val client = try {
                        ss.accept()
                    } catch (_: IOException) {
                        break
                    }
                    launch { handle(client) }
                }
            }
            return@withContext port
        }
        -1
    }

    fun stop() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptJob?.cancel()
        acceptJob = null
    }

    private suspend fun handle(socket: Socket) {
        try {
            socket.soTimeout = 5000
            val input = BufferedInputStream(socket.getInputStream())
            val out = socket.getOutputStream()

            val requestLine = readLine(input) ?: return
            val parts = requestLine.split(' ')
            if (parts.size < 2) return
            val method = parts[0]
            val target = parts[1]

            var contentLength = 0
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
                if (line.startsWith("content-length:", ignoreCase = true)) {
                    contentLength = line.substringAfter(':').trim().toIntOrNull() ?: 0
                }
            }
            val path = target.substringBefore('?')
            val query = target.substringAfter('?', "")

            when {
                method == "GET" && path == "/" ->
                    respond(out, 200, "OK", "text/html; charset=utf-8", loadPage())

                path == "/api/apk" -> when (checkPin(query)) {
                    PinResult.LOCKED -> respondText(out, 429, "Too Many Requests", "{\"error\":\"locked\"}")
                    PinResult.WRONG -> respondText(out, 401, "Unauthorized", "{\"error\":\"pin\"}")
                    PinResult.OK -> {
                        val pkg = query.split('&').firstOrNull { it.startsWith("pkg=") }?.substringAfter('=').orEmpty()
                        val bytes = if (PACKAGE_NAME.matches(pkg)) getApk(pkg) else null
                        if (bytes == null) {
                            respondText(out, 404, "Not Found", "{\"error\":\"apk\"}")
                        } else {
                            respond(
                                out, 200, "OK", "application/vnd.android.package-archive", bytes,
                                "Content-Disposition: attachment; filename=\"$pkg.apk\"\r\n",
                            )
                        }
                    }
                }

                path == "/api/report" -> when (checkPin(query)) {
                    PinResult.LOCKED -> respondText(out, 429, "Too Many Requests", "{\"error\":\"locked\"}")
                    PinResult.WRONG -> respondText(out, 401, "Unauthorized", "{\"error\":\"pin\"}")
                    PinResult.OK -> respond(
                        out, 200, "OK", "text/plain; charset=utf-8", getReport().toByteArray(Charsets.UTF_8)
                    )
                }

                path == "/api/state" -> when (checkPin(query)) {
                    PinResult.LOCKED -> respondText(out, 429, "Too Many Requests", "{\"error\":\"locked\"}")
                    PinResult.WRONG -> respondText(out, 401, "Unauthorized", "{\"error\":\"pin\"}")
                    PinResult.OK -> when (method) {
                        "GET" -> respondText(out, 200, "OK", getState())
                        "POST" -> {
                            val body = readBody(input, contentLength)
                            val ok = body != null && applyState(body)
                            respondText(
                                out, if (ok) 200 else 400, if (ok) "OK" else "Bad Request",
                                if (ok) "{\"ok\":true}" else "{\"ok\":false}",
                            )
                        }
                        else -> respondText(out, 405, "Method Not Allowed", "{}")
                    }
                }

                else -> respondText(out, 404, "Not Found", "{}")
            }
        } catch (_: Exception) {
            // Conexão caiu ou pedido inválido: ignora.
        } finally {
            runCatching { socket.close() }
        }
    }

    @Synchronized
    private fun checkPin(query: String): PinResult {
        val now = System.currentTimeMillis()
        if (now < lockedUntil) return PinResult.LOCKED
        val given = query.split('&').firstOrNull { it.startsWith("pin=") }?.substringAfter('=')
        return if (given == pin) {
            failures = 0
            PinResult.OK
        } else {
            failures++
            if (failures >= 5) {
                lockedUntil = now + 60_000
                failures = 0
            }
            PinResult.WRONG
        }
    }

    private fun respondText(out: OutputStream, code: Int, status: String, json: String) =
        respond(out, code, status, "application/json; charset=utf-8", json.toByteArray(Charsets.UTF_8))

    private fun respond(
        out: OutputStream, code: Int, status: String, type: String, body: ByteArray, extraHeaders: String = "",
    ) {
        val head = "HTTP/1.1 $code $status\r\n" +
            "Content-Type: $type\r\n" +
            "Content-Length: ${body.size}\r\n" +
            "Cache-Control: no-store\r\n" +
            extraHeaders +
            "Connection: close\r\n\r\n"
        out.write(head.toByteArray(Charsets.ISO_8859_1))
        out.write(body)
        out.flush()
    }

    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (sb.length < MAX_LINE) {
            val b = input.read()
            if (b < 0) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(b.toChar())
        }
        return null
    }

    private fun readBody(input: InputStream, length: Int): String? {
        if (length !in 1..MAX_BODY) return null
        val buf = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val n = input.read(buf, offset, length - offset)
            if (n < 0) return null
            offset += n
        }
        return String(buf, Charsets.UTF_8)
    }

    companion object {
        private const val MAX_LINE = 8192
        private const val MAX_BODY = 200_000
        private val PACKAGE_NAME = Regex("^[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+$")

        /** Endereços IPv4 da central (Wi-Fi, hotspot...). O celular precisa estar na mesma rede. */
        fun localAddresses(): List<String> = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { ni ->
                    ni.inetAddresses.toList()
                        .filter { it is Inet4Address && !it.isLoopbackAddress }
                        .mapNotNull { it.hostAddress }
                }
        }.getOrDefault(emptyList())
    }
}
