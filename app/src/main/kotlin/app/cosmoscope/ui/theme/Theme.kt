package app.cosmoscope.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object CosmosColors {
    val Void = Color(0xFF03050C)
    val GlassTint = Color.White.copy(alpha = 0.08f)
    val GlassEdgeHi = Color.White.copy(alpha = 0.55f)
    val GlassEdgeLo = Color.White.copy(alpha = 0.06f)
    val Accent = Color(0xFF8AB4FF)
    val Warn = Color(0xFFFFD27A)
    val Danger = Color(0xFFE5484D)
}

@Composable
fun CosmosTheme(content: @Composable () -> Unit) {
    // Space UI is dark-only by design: glass reads best over dark imagery.
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = CosmosColors.Accent,
            background = CosmosColors.Void,
            surface = CosmosColors.Void,
        ),
        content = content,
    )
}
