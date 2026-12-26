package app.aurora.drive.data

import android.content.Context
import android.provider.Settings
import app.aurora.drive.ui.theme.accentColor
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

/** Onde a central guarda a cor dos botões ("tabela:nome") e em que formato ("TIPO:U" ou "TIPO:L"). */
data class ButtonColorSource(val id: String, val fmt: String) {
    val name: String get() = id.substringAfter(':')
}

data class ColorMatch(
    val id: String,
    val kind: String,
    val upper: Boolean,
    val red: String,
    val green: String,
    val blue: String,
) {
    val fmt: String get() = "$kind:${if (upper) "U" else "L"}"
}

/** Converte entre uma cor RGB e os formatos de texto mais comuns usados em configurações. */
object ButtonColorCodec {
    private val HEX6 = Regex("^[0-9a-fA-F]{6}$")
    private val HEX6_HASH = Regex("^#[0-9a-fA-F]{6}$")
    private val HEX8 = Regex("^[0-9a-fA-F]{8}$")
    private val HEX8_0X = Regex("^0[xX][0-9a-fA-F]{8}$")

    /** Do mais específico para o mais genérico (números só com dígitos podem parecer hexadecimal). */
    private val KINDS = listOf("HEX6_HASH", "HEX8_0X", "DEC_ARGB", "DEC_RGB", "HEX6", "HEX8")

    /** Devolve 0xRRGGBB ou null se o texto não está nesse formato. */
    fun decode(kind: String, value: String): Int? = when (kind) {
        "HEX6" -> if (HEX6.matches(value)) value.toInt(16) else null
        "HEX6_HASH" -> if (HEX6_HASH.matches(value)) value.substring(1).toInt(16) else null
        "HEX8" -> if (HEX8.matches(value)) (value.toLong(16) and 0xFFFFFF).toInt() else null
        "HEX8_0X" -> if (HEX8_0X.matches(value)) (value.substring(2).toLong(16) and 0xFFFFFF).toInt() else null
        "DEC_RGB" -> value.toLongOrNull()?.takeIf { it in 0..0xFFFFFF }?.toInt()
        "DEC_ARGB" -> value.toLongOrNull()?.takeIf { it < 0 || it > 0xFFFFFF }?.let { (it and 0xFFFFFF).toInt() }
        else -> null
    }

    fun encode(kind: String, rgb: Int, upper: Boolean): String {
        val color = rgb and 0xFFFFFF
        val hex6 = String.format("%06X", color).let { if (upper) it else it.lowercase() }
        val alpha = if (upper) "FF" else "ff"
        return when (kind) {
            "HEX6" -> hex6
            "HEX6_HASH" -> "#$hex6"
            "HEX8" -> alpha + hex6
            "HEX8_0X" -> "0x" + alpha + hex6
            "DEC_RGB" -> color.toString()
            "DEC_ARGB" -> (0xFF000000.toInt() or color).toString()
            else -> hex6
        }
    }

    private fun hueSat(rgb: Int): Pair<Float, Float> {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(0xFF000000.toInt() or rgb, hsv)
        return hsv[0] to hsv[1]
    }

    private fun nearHue(hue: Float, target: Float): Boolean {
        val diff = abs(hue - target)
        return min(diff, 360f - diff) <= 40f
    }

    /** Qual formato faz as três amostras (vermelho, verde, azul) darem cores com esses tons? */
    fun detect(red: String, green: String, blue: String): String? = KINDS.firstOrNull { kind ->
        val r = decode(kind, red)
        val g = decode(kind, green)
        val b = decode(kind, blue)
        r != null && g != null && b != null &&
            listOf(r to 0f, g to 120f, b to 240f).all { (color, target) ->
                val (hue, saturation) = hueSat(color)
                saturation > 0.4f && nearHue(hue, target)
            }
    }
}

object ButtonColorLearner {
    /** Procura uma configuração que, nas três amostras, guarde as cores vermelha, verde e azul. */
    fun find(red: Map<String, String>, green: Map<String, String>, blue: Map<String, String>): ColorMatch? {
        val matches = red.keys.mapNotNull { key ->
            val g = green[key] ?: return@mapNotNull null
            val b = blue[key] ?: return@mapNotNull null
            val r = red.getValue(key)
            if (r == g || g == b || r == b) return@mapNotNull null
            val kind = ButtonColorCodec.detect(r, g, b) ?: return@mapNotNull null
            val upper = listOf(r, g, b).none { value -> value.any { it in 'a'..'f' } }
            ColorMatch(key, kind, upper, r, g, b)
        }
        // O app Cor escreve no nó do LED (sysfs); COLOR_VALUE em Settings.System é só uma cópia.
        return matches.sortedBy {
            when {
                it.id.startsWith("sysfs:") -> 0
                it.id.startsWith("system:") -> 1
                else -> 2
            }
        }.firstOrNull()
    }
}

object ButtonColorApplier {
    /** Único nó de sysfs em que o Aurora Drive escreve: é onde o app Cor da central grava a cor dos botões. */
    private const val LED_NODE = "/sys/class/tw/misc/led"

    /** O app Cor troca o branco puro por este tom (branco "quente" dos botões). */
    private const val WHITE_RGB = 0x78B4D2

    /** Grava a cor na configuração aprendida. Devolve um texto curto com o resultado, para o log. */
    fun apply(context: Context, source: ButtonColorSource, rgb: Int): String {
        val table = source.id.substringBefore(':')
        if (table == "sysfs") return applyToLed(context, source, rgb)
        val kind = source.fmt.substringBefore(':')
        val upper = source.fmt.substringAfter(':', "U") != "L"
        val value = ButtonColorCodec.encode(kind, rgb, upper)
        return try {
            when (table) {
                "system" -> when {
                    !Settings.System.canWrite(context) -> "sem permissao para alterar configuracoes"
                    Settings.System.putString(context.contentResolver, source.name, value) -> "gravado ${source.name}=$value"
                    else -> "o sistema recusou gravar ${source.name}"
                }
                else -> "tabela $table ainda nao suportada para gravar"
            }
        } catch (e: Exception) {
            "erro ao gravar: ${e.javaClass.simpleName}"
        }
    }

    /** Faz o mesmo que o app Cor: escreve "0x00RRGGBB" no nó do LED e mantém a cópia COLOR_VALUE. */
    private fun applyToLed(context: Context, source: ButtonColorSource, rgb: Int): String {
        if (source.name != LED_NODE) return "so e permitido gravar em $LED_NODE"
        val color = rgb and 0xFFFFFF
        val led = if (color == 0xFFFFFF) WHITE_RGB else color
        val text = String.format(Locale.US, "0x%08x", led)
        val result = try {
            FileOutputStream(LED_NODE).use { it.write(text.toByteArray()) }
            "gravado $LED_NODE=$text"
        } catch (e: Exception) {
            "erro ao gravar $LED_NODE: ${e.javaClass.simpleName} ${e.message?.take(60).orEmpty()}"
        }
        runCatching {
            if (Settings.System.canWrite(context)) {
                Settings.System.putInt(context.contentResolver, "COLOR_VALUE", color)
            }
        }
        return result
    }
}

/**
 * O app Cor devolve a cor dele aos botões a cada ligada da central. Por isso o Aurora Drive reaplica a cor
 * de destaque depois que a central liga ou acorda (quando a sincronização está ligada).
 */
object ButtonColorSync {
    suspend fun reapply(context: Context, reason: String) {
        val app = context.applicationContext
        val settings = SettingsStore(app)
        if (!settings.buttonColorSync.first()) return
        val id = settings.buttonColorId.first() ?: return
        val fmt = settings.buttonColorFmt.first() ?: return
        val rgb = accentColor(settings.accent.first()).toArgb() and 0xFFFFFF
        val result = withContext(Dispatchers.IO) { ButtonColorApplier.apply(app, ButtonColorSource(id, fmt), rgb) }
        settings.appendEvent("cor|${System.currentTimeMillis()}|$reason: $result")
    }
}
