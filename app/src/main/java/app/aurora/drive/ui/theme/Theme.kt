package app.aurora.drive.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val AuroraColors = darkColorScheme(
    primary = Color(0xFF4DD0E1),
    onPrimary = Color(0xFF00363D),
    background = Color(0xFF0B0F14),
    onBackground = Color(0xFFE6EDF3),
    surface = Color(0xFF141A21),
    onSurface = Color(0xFFE6EDF3),
    surfaceVariant = Color(0xFF1C242D),
    onSurfaceVariant = Color(0xFFA9B6C3),
)

@Composable
fun AuroraTheme(content: @Composable () -> Unit) {
    // TODO: modo claro/escuro automático (sinal do farol / sensor de luz) e temas do usuário.
    MaterialTheme(colorScheme = AuroraColors, content = content)
}
