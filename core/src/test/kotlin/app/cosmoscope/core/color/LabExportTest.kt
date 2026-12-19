package app.cosmoscope.core.color

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LabExportTest {
    private fun ch(n: String, nm: Double, src: String? = null) = LabChannel(n, nm, 1, 1, floatArrayOf(1f), src)

    @Test fun threeFiltersNamedByWavelengthRank() {
        val lines = LabExport.attributionLines(listOf(ch("F673N", 673.2), ch("F502N", 501.3), ch("F656N", 656.4)), LabSettings())
        assertTrue(lines[0].contains("Modified"))
        assertEquals("Filters: F502N 501 nm (blue), F656N 656 nm (green), F673N 673 nm (red).", lines[1])
        assertTrue(lines[3].contains("asinh stretch") && lines[3].contains("0.5%") && lines[3].contains("99.5%"))
    }
    @Test fun missingSourceIsSaidNotInvented() {
        val lines = LabExport.attributionLines(listOf(ch("a", 500.0), ch("b", 700.0)), LabSettings())
        assertTrue(lines.last().startsWith("Source: not recorded"))
        assertTrue(lines[1].contains("(blue)") && lines[1].contains("(red)"))
    }
    @Test fun sourceFromHeadersIsShownOnce() {
        val lines = LabExport.attributionLines(listOf(ch("a", 500.0, "HST WFPC2"), ch("b", 700.0, "HST WFPC2")), LabSettings(lupton = true))
        assertEquals("Source (from file headers): HST WFPC2. Credit the original data provider when sharing.", lines.last())
        assertTrue(lines[3].contains("asinh stretch"))   // 2 channels: Lupton does not apply
    }
}
