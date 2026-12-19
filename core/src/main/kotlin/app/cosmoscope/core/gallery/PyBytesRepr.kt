package app.cosmoscope.core.gallery

import java.io.ByteArrayOutputStream

/**
 * ESA's JSON contains Python bytes representations as text, e.g. `b'Hubble\xe2\x80\x99s view'` or
 * `b"Hubble's view"` (seen in real esahubble.org records). This turns them back into normal text.
 * Text that is not wrapped like that is returned unchanged.
 */
internal object PyBytesRepr {
    fun decode(raw: String): String {
        val body = when {
            raw.length >= 3 && raw.startsWith("b'") && raw.endsWith("'") -> raw.substring(2, raw.length - 1)
            raw.length >= 3 && raw.startsWith("b\"") && raw.endsWith("\"") -> raw.substring(2, raw.length - 1)
            else -> return raw
        }
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < body.length) {
            val c = body[i]
            if (c == '\\' && i + 1 < body.length) {
                val n = body[i + 1]
                val simple = when (n) {
                    'n' -> '\n'; 'r' -> '\r'; 't' -> '\t'; '\\' -> '\\'; '\'' -> '\''; '"' -> '"'
                    else -> null
                }
                if (simple != null) { out.write(simple.toString().toByteArray(Charsets.UTF_8)); i += 2; continue }
                if (n == 'x' && i + 3 < body.length) {
                    val v = body.substring(i + 2, i + 4).toIntOrNull(16)
                    if (v != null) { out.write(v); i += 4; continue }
                }
            }
            val cp = body.codePointAt(i)
            out.write(StringBuilder().appendCodePoint(cp).toString().toByteArray(Charsets.UTF_8))
            i += Character.charCount(cp)
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }
}
