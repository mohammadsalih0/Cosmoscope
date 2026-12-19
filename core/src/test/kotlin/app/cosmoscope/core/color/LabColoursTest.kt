package app.cosmoscope.core.color

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LabColoursTest {
    private fun ch(name: String, nm: Double) = LabChannel(name, nm, 1, 2, floatArrayOf(0f, 1f))
    private val lin = LabSettings(mode = StretchMode.LINEAR, loPct = 0.0, hiPct = 100.0, ignoreZeros = false)

    @Test fun chosenColoursReplaceWavelengthColours() {
        val chans = listOf(ch("a", 500.0), ch("b", 700.0))
        val px = LabPipeline.render(chans, lin.copy(colors = listOf(0xFF0000, 0x00FF00)))
        assertEquals(0xFFFFFF00.toInt(), px[0])   // top row: both channels at 1 -> red + green = yellow
        assertEquals(0xFF000000.toInt(), px[1])
    }

    @Test fun wrongNumberOfColoursIsIgnored() {
        val chans = listOf(ch("a", 500.0), ch("b", 700.0))
        val withBad = LabPipeline.render(chans, lin.copy(colors = listOf(0xFF0000)))
        assertTrue(withBad.contentEquals(LabPipeline.render(chans, lin)))
    }

    @Test fun exportSaysTheColoursWereChosen() {
        val lines = LabExport.attributionLines(listOf(ch("a", 500.0), ch("b", 700.0)), lin.copy(colors = listOf(0xFF0000, 0x00FF00)))
        assertTrue(lines[2].contains("chosen by the person"))
        assertTrue(!lines[1].contains("(blue)"))
    }

    @Test fun exportMentionsAlignmentOnlyWhenResampled() {
        val plain = LabExport.attributionLines(listOf(ch("a", 500.0), ch("b", 700.0)), lin)
        assertTrue(plain.none { it.startsWith("Alignment") })
        val moved = LabChannel("b", 700.0, 1, 2, floatArrayOf(0f, 1f), null, null, resampled = true)
        val lines = LabExport.attributionLines(listOf(ch("a", 500.0), moved), lin)
        assertTrue(lines.any { it.startsWith("Alignment") })
    }

    @Test fun downsampleFactorMatchesDownsample() {
        assertEquals(1, LabPipeline.downsampleFactor(600, 400, 640))
        assertEquals(4, LabPipeline.downsampleFactor(2048, 1000, 640))
    }
}
