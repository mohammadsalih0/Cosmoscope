package app.cosmoscope.core.hips

/**
 * Parsed HiPS `properties` file (IVOA HiPS 1.0, section 4.4.1): one "keyword = value" per line,
 * '#' lines and blank lines ignored, keywords may repeat (e.g. obs_regime).
 */
class HipsProperties private constructor(private val map: Map<String, List<String>>) {
    fun first(key: String): String? = map[key]?.firstOrNull()?.takeIf { it.isNotEmpty() }
    fun all(key: String): List<String> = map[key].orEmpty()
    fun double(key: String): Double? = first(key)?.toDoubleOrNull()
    fun int(key: String): Int? = first(key)?.toIntOrNull()

    companion object {
        fun parse(text: String): HipsProperties {
            val map = LinkedHashMap<String, MutableList<String>>()
            for (raw in text.lineSequence()) {
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#")) continue
                val eq = line.indexOf('=')
                if (eq <= 0) continue
                val key = line.substring(0, eq).trim()
                val value = line.substring(eq + 1).trim() // values may contain '=' or ' = '
                if (key.isEmpty()) continue
                map.getOrPut(key) { mutableListOf() }.add(value)
            }
            return HipsProperties(map)
        }
    }
}
