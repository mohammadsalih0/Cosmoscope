package app.cosmoscope.ui.sky

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer

/** Approximate default lens coefficients (barrel pre-distortion for a pincushion viewer lens); the user scales them. */
private const val K1 = 0.34f
private const val K2 = 0.55f

private const val AGSL = """
uniform shader content;
uniform float2 size;
uniform float2 outL;
uniform float2 outR;
uniform float2 srcL;
uniform float2 srcR;
uniform float radius;
uniform float k1;
uniform float k2;
half4 main(float2 p) {
    bool left = p.x < size.x * 0.5;
    float2 oc = left ? outL : outR;
    float2 sc = left ? srcL : srcR;
    float2 d = (p - oc) / radius;
    float r2 = dot(d, d);
    if (r2 > 1.0) { return half4(0.0, 0.0, 0.0, 1.0); }
    float f = (1.0 + k1 * r2 + k2 * r2 * r2) / (1.0 + k1 + k2);
    float2 s = sc + d * f * radius;
    bool ok = (left == (s.x < size.x * 0.5)) && s.x >= 0.0 && s.x < size.x && s.y >= 0.0 && s.y < size.y;
    return ok ? content.eval(s) : half4(0.0, 0.0, 0.0, 1.0);
}
"""

@RequiresApi(33)
private class LensShader {
    private val shader = RuntimeShader(AGSL)

    /** Each eye shows a disc as tall as the screen; [shift] (fraction of an eye's width) moves the two discs apart. */
    fun effect(w: Float, h: Float, shift: Float, strength: Float): androidx.compose.ui.graphics.RenderEffect {
        val half = w / 2f
        shader.setFloatUniform("size", w, h)
        shader.setFloatUniform("outL", half * 0.5f - shift * half, h / 2f)
        shader.setFloatUniform("outR", half * 1.5f + shift * half, h / 2f)
        shader.setFloatUniform("srcL", half * 0.5f, h / 2f)
        shader.setFloatUniform("srcR", half * 1.5f, h / 2f)
        shader.setFloatUniform("radius", h / 2f)
        shader.setFloatUniform("k1", K1 * strength)
        shader.setFloatUniform("k2", K2 * strength)
        return RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
    }
}

/** True when this phone can run the lens shader (Android 13+). */
val lensCorrectionSupported: Boolean get() = Build.VERSION.SDK_INT >= 33

/** Barrel-distorts the two eye views for a viewer lens. Does nothing below Android 13 or when [strength] is 0. */
@Composable
internal fun Modifier.lensCorrection(enabled: Boolean, strength: Float, shift: Float): Modifier {
    if (!enabled || strength <= 0f || !lensCorrectionSupported) return this
    return lensCorrection33(strength, shift)
}

@RequiresApi(33)
@Composable
private fun Modifier.lensCorrection33(strength: Float, shift: Float): Modifier {
    val lens = remember { LensShader() }
    return this.graphicsLayer { renderEffect = lens.effect(size.width, size.height, shift, strength) }
}
