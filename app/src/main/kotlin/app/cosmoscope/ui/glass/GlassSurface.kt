package app.cosmoscope.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import app.cosmoscope.ui.theme.CosmosColors
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeBlurStyleScope
import dev.chrisbanes.haze.blur.hazeBlur

fun Modifier.hazeBlur(
    state: HazeState,
    performanceMode: HazePerformanceMode? = null,
    expandLayerBounds: Boolean = true,
    block: HazeBlurStyleScope.() -> Unit,
): Modifier = hazeBlur(
    input = HazeInput.Sources(state),
    style = HazeBlurStyle(block),
    performanceMode = performanceMode,
    expandLayerBounds = expandLayerBounds,
)

/** When true, glass panels are solid and unblurred: easier to read, and cheaper to draw. */
val LocalReduceTransparency = compositionLocalOf { false }

private val SolidPanel = Color(0xFF111827)

/**
 * Every panel, bar, button and sheet in the app goes through this, so the
 * glass look stays consistent. Content behind (marked with Modifier.hazeSource
 * using the same HazeState) is blurred, tinted, and edged with a light border.
 */
@Composable
fun GlassSurface(
    hazeState: HazeState,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    val solid = LocalReduceTransparency.current
    Box(
        modifier = modifier
            .clip(shape)
            .then(if (solid) Modifier else Modifier.hazeBlur(hazeState) { blurRadius(24.dp) })
            .background(if (solid) SolidPanel else CosmosColors.GlassTint)
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(listOf(CosmosColors.GlassEdgeHi, CosmosColors.GlassEdgeLo)),
                shape = shape,
            ),
        content = content,
    )
}
