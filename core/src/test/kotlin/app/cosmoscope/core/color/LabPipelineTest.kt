package app.cosmoscope.core.color

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LabPipelineTest {
    @Test fun downsampleAveragesNonZeroOnly() {
        val d = floatArrayOf(1f, 0f, 0f, 0f, 3f, 0f, 0f, 0f)         // 4 wide, 2 tall
        val (o, w, h) = LabPipeline.downsample(d, 4, 2, 2)
        assertEquals(2, w); assertEquals(1, h)
        assertEquals(2f, o[0]); assertEquals(0f, o[1])
    }
    @Test fun downsampleNoOpWhenSmallEnough() {
        val (o, w, h) = LabPipeline.downsample(floatArrayOf(1f, 2f, 3f, 4f), 2, 2, 10)
        assertEquals(2, w); assertEquals(2, h); assertEquals(4f, o[3])
    }
    private fun ch(name: String, nm: Double, bottom: Float, top: Float) = LabChannel(name, nm, 1, 2, floatArrayOf(bottom, top))

    @Test fun renderFlipsRowsAndMixesRgb() {
        val lin = LabSettings(mode = StretchMode.LINEAR, loPct = 0.0, hiPct = 100.0, ignoreZeros = false)
        val chans = listOf(ch("b", 450.0, 0f, 1f), ch("g", 550.0, 0f, 1f), ch("r", 650.0, 0f, 1f))
        val px = LabPipeline.render(chans, lin)
        assertEquals(0xFFFFFFFF.toInt(), px[0])      // top row = FITS row 1 = value 1
        assertEquals(0xFF000000.toInt(), px[1])      // bottom row = FITS row 0 = value 0
    }
    @Test fun flatChannelsShowAsBlackSoOnlyRedRemains() {
        val lin = LabSettings(mode = StretchMode.LINEAR, loPct = 0.0, hiPct = 100.0, ignoreZeros = false)
        val chans = listOf(ch("b", 450.0, 0f, 0f), ch("g", 550.0, 0f, 0f), ch("r", 650.0, 0f, 1f))
        val top = LabPipeline.render(chans, lin)[0]
        assertEquals(0xFFFF0000.toInt(), top)
    }
    @Test fun gainsScaleOneChannel() {
        val lin = LabSettings(mode = StretchMode.LINEAR, loPct = 0.0, hiPct = 100.0, ignoreZeros = false, gains = listOf(1f, 1f, 0.5f))
        val chans = listOf(ch("b", 450.0, 0f, 1f), ch("g", 550.0, 0f, 1f), ch("r", 650.0, 0f, 1f))
        val top = LabPipeline.render(chans, lin)[0]
        assertEquals(0xFF, top and 0xFF)             // blue unchanged
        assertEquals(0x80, (top shr 16) and 0xFF)    // red halved (0.5 * 255 + 0.5 -> 128)
    }
    @Test fun luptonOutputIsValidAndBlackStaysBlack() {
        val s = LabSettings(lupton = true, loPct = 0.0, hiPct = 100.0, ignoreZeros = false)
        val chans = listOf(ch("b", 450.0, 0f, 1f), ch("g", 550.0, 0f, 1f), ch("r", 650.0, 0f, 1f))
        val px = LabPipeline.render(chans, s)
        assertEquals(0xFF000000.toInt(), px[1])
        assertTrue((px[0] ushr 24) == 0xFF)
    }
}
