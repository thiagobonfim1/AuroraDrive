package app.aurora.drive.data

import android.os.Handler
import android.os.Looper
import android.os.Message
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Sonda da placa do carro (MCU) das centrais Topway (TS10/TS18...). Esses aparelhos têm no firmware a
 * classe `android.tw.john.TWUtil`, com a qual os apps da central (Cor, Rádio, Ajustes) conversam com a
 * placa por mensagens numéricas. Aqui só ESCUTAMOS e registramos no log o que chega (nunca escrevemos),
 * para descobrir qual mensagem muda quando o farol liga. Tudo por reflexão: se a classe não existir
 * ou for bloqueada pelo Android, o status explica o motivo e o app segue normal.
 */
class TwBridge {

    private val _status = MutableStateFlow("desligada")
    val status: StateFlow<String> = _status.asStateFlow()

    private var util: Any? = null
    private val lastSeen = HashMap<Int, String>()
    private var windowStart = 0L
    private var windowCount = 0

    fun start(onLine: (String) -> Unit) {
        stop()
        try {
            val cls = Class.forName("android.tw.john.TWUtil")
            val instance = cls.getConstructor().newInstance()
            val open = cls.methods.firstOrNull { it.name == "open" && it.parameterTypes.size == 1 }
                ?: error("método open não encontrado")
            val addHandler = cls.methods.firstOrNull { it.name == "addHandler" && it.parameterTypes.size == 2 }
                ?: error("método addHandler não encontrado")

            val handler = Handler(Looper.getMainLooper(), Handler.Callback { msg ->
                handle(msg, onLine)
                true
            })

            // Pede para receber um intervalo largo de mensagens; se o firmware recusar, tenta um menor.
            var openResult: Any? = null
            var opened = false
            for (range in listOf(0..4095, 256..1100)) {
                try {
                    openResult = open.invoke(instance, idsFor(open.parameterTypes[0], range))
                    opened = true
                    break
                } catch (_: Throwable) {
                    // tenta a próxima faixa
                }
            }
            if (!opened) error("open recusou as faixas de mensagens")

            addHandler.invoke(instance, "aurora", handler)
            cls.methods.firstOrNull { it.name == "start" && it.parameterTypes.isEmpty() }?.invoke(instance)
            util = instance
            _status.value = "escutando (open=$openResult)"
            onLine("mcu|${System.currentTimeMillis()}|sonda ligada (open=$openResult)")
        } catch (e: Throwable) {
            val cause = e.cause ?: e
            _status.value = "indisponível: ${cause.javaClass.simpleName}: ${cause.message?.take(80)}"
            onLine("mcu|${System.currentTimeMillis()}|sonda indisponivel: ${cause.javaClass.simpleName}: ${cause.message?.take(80)}")
        }
    }

    fun stop() {
        val instance = util ?: run {
            _status.value = "desligada"
            return
        }
        val cls = instance.javaClass
        runCatching {
            cls.methods.firstOrNull { it.name == "removeHandler" && it.parameterTypes.size == 1 }
                ?.invoke(instance, "aurora")
        }
        runCatching { cls.methods.firstOrNull { it.name == "stop" && it.parameterTypes.isEmpty() }?.invoke(instance) }
        runCatching { cls.methods.firstOrNull { it.name == "close" && it.parameterTypes.isEmpty() }?.invoke(instance) }
        util = null
        lastSeen.clear()
        _status.value = "desligada"
    }

    private fun idsFor(type: Class<*>, range: IntRange): Any =
        if (type == IntArray::class.java) IntArray(range.count()) { range.first + it }
        else ShortArray(range.count()) { (range.first + it).toShort() }

    /** Registra só mudanças (o mesmo valor repetido é ignorado) e limita o volume do log. */
    private fun handle(msg: Message, onLine: (String) -> Unit) {
        val text = "a1=${msg.arg1} a2=${msg.arg2} obj=${describe(msg.obj)}"
        if (lastSeen[msg.what] == text) return
        lastSeen[msg.what] = text

        val now = System.currentTimeMillis()
        if (now - windowStart > 10_000) {
            windowStart = now
            windowCount = 0
        }
        if (++windowCount > 40) return
        onLine("mcu|$now|what=${msg.what} $text")
    }

    private fun describe(obj: Any?): String = when (obj) {
        null -> "-"
        is ByteArray -> obj.take(12).joinToString("") { "%02x".format(it) }
        is IntArray -> obj.take(8).joinToString(",")
        else -> obj.toString().take(40)
    }
}
