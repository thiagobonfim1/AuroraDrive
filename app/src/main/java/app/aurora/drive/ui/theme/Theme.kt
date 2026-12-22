package app.aurora.drive.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb

enum class ThemeMode {
    DARK, LIGHT, AUTO;

    companion object {
        fun from(raw: String?): ThemeMode = values().firstOrNull { it.name == raw } ?: DARK
    }
}

data class AccentOption(val id: String, val color: Color)

val AccentOptions = listOf(
    AccentOption("cyan", Color(0xFF4DD0E1)),
    AccentOption("amber", Color(0xFFFFB74D)),
    AccentOption("green", Color(0xFF81C784)),
    AccentOption("purple", Color(0xFFBA68C8)),
    AccentOption("red", Color(0xFFEF5350)),
    AccentOption("blue", Color(0xFF64B5F6)),
)

private val HexAccent = Regex("^#[0-9A-Fa-f]{6}$")

/** Cor personalizada guardada como "#RRGGBB". */
fun isHexAccent(id: String?): Boolean = id != null && HexAccent.matches(id)

fun isValidAccent(id: String?): Boolean = isHexAccent(id) || AccentOptions.any { it.id == id }

fun accentColor(id: String?): Color = when {
    isHexAccent(id) -> Color(android.graphics.Color.parseColor(id!!))
    else -> AccentOptions.firstOrNull { it.id == id }?.color ?: AccentOptions.first().color
}

fun accentToHex(color: Color): String = String.format("#%06X", 0xFFFFFF and color.toArgb())

/** Texto escuro sobre cores claras e branco sobre cores escuras. */
private fun onColorFor(color: Color): Color =
    if (color.luminance() > 0.5f) Color(0xFF0B0F14) else Color.White

@Composable
fun AuroraTheme(
    dark: Boolean = true,
    accent: Color = AccentOptions.first().color,
    content: @Composable () -> Unit,
) {
    val scheme = if (dark) {
        // Cor personalizada muito escura some no fundo escuro: clareia um pouco.
        val primary = if (accent.luminance() < 0.15f) lerp(accent, Color.White, 0.4f) else accent
        darkColorScheme(
            primary = primary,
            onPrimary = onColorFor(primary),
            background = Color(0xFF0B0F14),
            onBackground = Color(0xFFE6EDF3),
            surface = Color(0xFF141A21),
            onSurface = Color(0xFFE6EDF3),
            surfaceVariant = Color(0xFF1C242D),
            onSurfaceVariant = Color(0xFFA9B6C3),
        )
    } else {
        // Escurece o destaque para manter contraste sobre fundo claro.
        val primary = lerp(accent, Color.Black, 0.35f)
        lightColorScheme(
            primary = primary,
            onPrimary = onColorFor(primary),
            background = Color(0xFFF2F5F8),
            onBackground = Color(0xFF10161C),
            surface = Color.White,
            onSurface = Color(0xFF10161C),
            surfaceVariant = Color(0xFFE2E8EE),
            onSurfaceVariant = Color(0xFF45515E),
        )
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
