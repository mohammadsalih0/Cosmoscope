package app.cosmoscope.core.color

import kotlin.math.roundToInt

/** Text that travels with an exported Lab image: what it is, that it was modified, and what is (not) known about the source. */
object LabExport {

    private fun colourWord(rank: Int, n: Int): String = when {
        rank == 0 -> "blue"
        rank == n - 1 -> "red"
        n == 3 -> "green"
        else -> "colour ${rank + 1} of $n"
    }

    fun attributionLines(channels: List<LabChannel>, s: LabSettings): List<String> {
        require(channels.size >= 2) { "need at least 2 channels" }
        val ranks = channels.indices.sortedBy { channels[it].wavelengthNm }
        val rankOf = IntArray(channels.size).also { r -> ranks.forEachIndexed { rank, idx -> r[idx] = rank } }
        val custom = s.colors?.takeIf { it.size == channels.size } != null
        val filters = channels.indices.sortedBy { rankOf[it] }.joinToString(", ") {
            val c = channels[it]
            if (custom) "${c.name} ${c.wavelengthNm.roundToInt()} nm"
            else "${c.name} ${c.wavelengthNm.roundToInt()} nm (${colourWord(rankOf[it], channels.size)})"
        }
        val stretch = if (s.lupton && channels.size == 3 && !custom) "Lupton asinh" else
            when (s.mode) { StretchMode.LINEAR -> "linear"; StretchMode.SQRT -> "square-root"; StretchMode.LOG -> "log"; StretchMode.ASINH -> "asinh" } + " stretch"
        val sources = channels.mapNotNull { it.source?.trim()?.takeIf { t -> t.isNotEmpty() } }.distinct()
        val aligned = channels.any { it.resampled }
        return listOfNotNull(
            "Colour composite made with Cosmoscope. Modified from the original data.",
            "Filters: $filters.",
            if (custom) "Representative colour: the colour of each filter was chosen by the person who made this image. This is not what an eye would see."
            else "Representative colour: each filter is coloured by its wavelength. This is not what an eye would see.",
            "Processing: $stretch, black point ${fmt(s.loPct)}%, white point ${fmt(s.hiPct)}%.",
            if (aligned) "Alignment: files were lined up on the sky using the coordinates stored in them (resampled, so fine detail is slightly softened)." else null,
            if (sources.isEmpty()) "Source: not recorded in the files. Credit the original data provider when sharing."
            else "Source (from file headers): ${sources.joinToString("; ")}. Credit the original data provider when sharing.",
        )
    }

    private fun fmt(d: Double): String = ((d * 10).roundToInt() / 10.0).toString()
}
