package app.cosmoscope.core.catalog

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Fixture is SYNTHETIC: built from the column list in OpenNGC's NGC_guide.txt, not copied from NGC.csv. */
class OpenNgcCsvTest {
    private val header = "Name;Type;RA;Dec;Const;MajAx;MinAx;PosAng;B-Mag;V-Mag;J-Mag;H-Mag;K-Mag;SurfBr;Hubble;" +
        "Pax;Pm-RA;Pm-Dec;RadVel;Redshift;Cstar U-Mag;Cstar B-Mag;Cstar V-Mag;M;NGC;IC;Cstar Names;" +
        "Identifiers;Common names;NED Notes;OpenNGC Notes;Sources"

    private fun row(name: String, type: String, ra: String, dec: String, maj: String, b: String, v: String,
                    m: String, ngc: String, ic: String, ident: String, common: String): String {
        val c = MutableList(header.split(';').size) { "" }
        val h = header.split(';')
        fun set(n: String, value: String) { c[h.indexOf(n)] = value }
        set("Name", name); set("Type", type); set("RA", ra); set("Dec", dec); set("MajAx", maj)
        set("B-Mag", b); set("V-Mag", v); set("M", m); set("NGC", ngc); set("IC", ic)
        set("Identifiers", ident); set("Common names", common)
        return c.joinToString(";")
    }

    private val data = sequenceOf(
        header,
        row("NGC0224", "G", "00:42:44.33", "+41:16:07.5", "177.83", "4.36", "3.44", "031", "", "", "MCG +07-02-016,UGC 454", "Andromeda Galaxy"),
        row("NGC1976", "HII", "05:35:16.46", "-05:23:22.8", "90.0", "", "4.0", "042", "", "", "", "Great Orion Nebula,Orion Nebula"),
        row("NGC0999", "NonEx", "02:00:00.00", "+10:00:00.0", "", "", "", "", "", "", "", ""),
        row("IC0001", "G", "", "", "", "", "", "", "", "", "", ""),
        row("IC0002", "*", "00:00:00.00", "-00:12:00.0", "", "", "", "", "", "", "", ""),
        "",
    )

    @Test fun parsesSexagesimal() {
        assertEquals(0.7120, OpenNgcCsv.parseSexagesimal("00:42:44.33")!!, 1e-3)
        assertEquals(-5.39, OpenNgcCsv.parseSexagesimal("-05:23:22.8")!!, 1e-2)
        assertEquals(-0.2, OpenNgcCsv.parseSexagesimal("-00:12:00.0")!!, 1e-9) // negative zero degrees
        assertEquals(41.2687, OpenNgcCsv.parseSexagesimal("+41d16m07.5s")!!, 1e-3)
        assertNull(OpenNgcCsv.parseSexagesimal("")); assertNull(OpenNgcCsv.parseSexagesimal("abc"))
    }

    @Test fun parsesAndSkipsBadRows() {
        val r = OpenNgcCsv.parse(data)
        assertEquals(3, r.entries.size)         // M31, M42, IC0002
        assertEquals(2, r.skippedRows)          // NonEx, and the row with no coordinates
        val m31 = r.entries.first { it.id == "NGC0224" }
        assertEquals("Andromeda Galaxy", m31.name)
        assertEquals(10.68, m31.raDeg, 0.01); assertEquals(41.27, m31.decDeg, 0.01)
        assertEquals(3.44, m31.magnitude); assertEquals(177.83, m31.sizeArcmin)
        assertTrue("M31" in m31.aliases && "UGC 454" in m31.aliases && "NGC0224" in m31.aliases)
        assertTrue("Andromeda Galaxy" !in m31.aliases)
    }

    @Test fun fallsBackToBMagAndPrettyName() {
        val e = OpenNgcCsv.parse(data).entries.first { it.id == "IC0002" }
        assertEquals("IC 2", e.name)
        assertEquals(-0.2, e.decDeg, 1e-9)
    }

    @Test fun searchableThroughTheIndexEndToEnd() {
        val index = CatalogIndex(OpenNgcCsv.parse(data).entries)
        assertEquals("NGC0224", index.search("m31").first().id)
        assertEquals("NGC0224", index.search("NGC 224").first().id)
        assertEquals("NGC1976", index.search("orion nebula").first().id)
        assertEquals("NGC1976", index.search("M 042").first().id)
    }

    @Test fun missingRequiredColumnFailsLoudly() {
        assertFailsWith<IllegalArgumentException> { OpenNgcCsv.parse(sequenceOf("Name;Type;RA", "x;y;z")) }
        assertNotNull(OpenNgcCsv.parse(sequenceOf("Name;Type;RA;Dec;Extra", "NGC0001;G;00:00:00;+00:00:00;q")))
    }
}
