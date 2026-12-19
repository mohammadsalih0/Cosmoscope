package app.cosmoscope.errors

/**
 * What the person sees when something goes wrong: a sentence in plain words, plus the original technical text
 * (exception name, HTTP status, parser complaint) kept aside so it can be shown on request or copied into a bug report.
 */
data class FriendlyError(val message: String, val details: String? = null)

/**
 * Turns technical failure text into plain words. The original text is never thrown away: it becomes [FriendlyError.details].
 *
 * Text that is already a plain sentence (for example "The server sent an empty file.") is passed through as it is,
 * so writing a clear message at the source is still the best fix; this only rescues what cannot be made clear there.
 */
object Friendly {
    /** "java.net.UnknownHostException: example.org", or just the class name when there is no message. Use as the raw text of a failure. */
    fun raw(t: Throwable): String {
        val parts = ArrayList<String>(3)
        var cur: Throwable? = t
        var depth = 0
        while (cur != null && depth < 3) {
            parts += listOfNotNull(cur.javaClass.name, cur.message?.takeIf { it.isNotBlank() }).joinToString(": ")
            cur = cur.cause?.takeIf { it !== cur }
            depth++
        }
        return parts.joinToString("\n  caused by ")
    }

    fun explain(t: Throwable, lead: String? = null): FriendlyError = explain(raw(t), lead)

    /** [lead] says what was being attempted ("Couldn't load this survey."); the reason is added after it. */
    fun explain(raw: String?, lead: String? = null): FriendlyError {
        val text = raw?.trim().orEmpty()
        val reason = reasonFor(text)
        val sentence = when {
            reason != null -> reason
            text.isNotEmpty() && looksHuman(text) -> text
            else -> "Something went wrong."
        }
        val message = if (lead.isNullOrBlank()) sentence else "${lead.trim()} $sentence"
        // Show details only when they say more than the message does.
        val details = text.takeIf { it.isNotEmpty() && it != sentence }
        return FriendlyError(message, details)
    }

    /** Several technical lines (for example one per failed server) as one block of details. */
    fun explainAll(lines: List<String>, lead: String? = null): FriendlyError =
        explain(lines.filter { it.isNotBlank() }.joinToString("\n"), lead)

    /** True for a short, finished sentence written for people rather than an exception dump. */
    private fun looksHuman(s: String): Boolean =
        s.length <= 200 && s.first().isUpperCase() && (s.endsWith(".") || s.endsWith("!")) &&
            !s.contains("Exception") && !s.contains("->") && !s.contains("://") && !s.contains("\n")

    private val HTTP = Regex("""\bHTTP\s+(\d{3})\b""", RegexOption.IGNORE_CASE)

    private fun reasonFor(text: String): String? {
        if (text.isEmpty()) return null
        val l = text.lowercase()
        fun any(vararg k: String) = k.any { it in l }

        if (any("wi-fi only is on")) return "Wi-Fi only is on and this connection is metered. Connect to Wi-Fi, or switch Wi-Fi only off under Data in the \u25BE menu."
        if (any("unknownhost", "unable to resolve host", "no address associated")) return "Couldn't reach the server. Check that the phone is online, then try again."
        if (any("sockettimeout", "timed out", "timeout")) return "The server took too long to answer. Try again in a moment."
        if (any("connectexception", "connection refused", "failed to connect", "econnrefused", "network is unreachable", "enetunreach")) return "Couldn't connect to the server. It may be down, or the connection may be blocked."
        if (any("sslhandshake", "sslexception", "sslpeer", "certpath", "trust anchor", "certificate")) return "A secure connection couldn't be set up. Check that the phone's date and time are right."
        if (any("connection reset", "socketexception", "unexpected end of stream", "eofexception", "connection abort", "broken pipe", "stream was reset")) return "The connection dropped while loading. Try again."
        HTTP.find(text)?.groupValues?.get(1)?.toIntOrNull()?.let { code ->
            return when {
                code == 401 || code == 403 -> "The server refused the request."
                code == 404 -> "The server couldn't find what was asked for. The service may have moved or be having problems."
                code == 408 -> "The server took too long to answer. Try again in a moment."
                code == 429 -> "The server says it has had too many requests. Wait a minute and try again."
                code in 500..599 -> "The server is having problems right now. Try again later."
                else -> "The server answered with an unexpected error."
            }
        }
        if (any("not json", "unexpected response", "unexpected page", "incomplete sesame", "top-level json", "no \"collection\"", "no \"items\"", "image list", "no image id", "record has no id")) {
            return "The service sent back something Cosmoscope couldn't read. It may be having problems; try again later."
        }
        if (any("survey is missing required", "unsupported coordinate frame", "no displayable tile format", "invalid hips_")) {
            return "This survey's description isn't something Cosmoscope can use yet. Try another survey."
        }
        if (any("image too large for memory")) return "This image is too large to open on this phone."
        if (any("outofmemory", "out of memory")) return "The phone ran out of memory. Close other apps and try again."
        if (any("bitpix", "naxis", "hdu ", "end card", "file is truncated", "bad axis length", "fitsformat")) return "This isn't a FITS image Cosmoscope can read, or the file is damaged."
        if (any("no space left", "enospc", "not enough free space", "disk full")) return "There isn't enough free space on the phone."
        if (any("permission denied", "securityexception", "eacces")) return "Cosmoscope isn't allowed to do that. Check the app's permissions in the phone's settings."
        if (any("filenotfound", "enoent", "no such file")) return "A file Cosmoscope needed couldn't be found."
        if (any("catalogue files not found")) return "Cosmoscope's built-in object catalogue couldn't be loaded. Reinstalling the app should fix this."
        return null
    }
}
