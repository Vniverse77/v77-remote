package dev.ccpocket.app.ui

/**
 * Display-only decoding of JSON string escapes that leaked into transcript text.
 *
 * The daemon replays a tool's input as the JSON object's `toString()` (daemon TranscriptReplay), and a
 * live approval's `inputPreview` can be the same JSON, so a multi-line plan or command arrives as
 * `...(both ACP).\n  - These 4 items go first` with a literal backslash + n. A person reads that as
 * a bug: show the real line break. Only the escapes JSON itself produces are touched (`\n \r \t \" \\ \/
 * \uXXXX`); a lone backslash or any other `\x` stays exactly as written, so a Windows path or a regex
 * is never mangled. Text with no backslash returns the same instance.
 */
fun unescapeJsonDisplay(text: String): String {
    if ('\\' !in text) return text
    // Only text that IS a JSON payload, or a single-line string holding "\n" escapes, is decoded; a
    // multi-line shell command that happens to contain `\n` (printf, sed) is already real text.
    val t = text.trimStart()
    val jsonish = t.startsWith("{") || t.startsWith("[") || t.startsWith("\"")
    if (!jsonish && '\n' in text) return text
    val out = StringBuilder(text.length)
    var i = 0
    while (i < text.length) {
        val c = text[i]
        if (c != '\\' || i + 1 >= text.length) { out.append(c); i++; continue }
        when (val n = text[i + 1]) {
            'n' -> { out.append('\n'); i += 2 }
            'r' -> { i += 2 } // CRLF pairs collapse to the \n that follows
            't' -> { out.append('\t'); i += 2 }
            '"' -> { out.append('"'); i += 2 }
            '\\' -> { out.append('\\'); i += 2 }
            '/' -> { out.append('/'); i += 2 }
            'u' -> {
                val hex = if (i + 6 <= text.length) text.substring(i + 2, i + 6) else null
                val code = hex?.toIntOrNull(16)
                if (code != null && hex.length == 4) { out.append(code.toChar()); i += 6 } else { out.append(c); i++ }
            }
            else -> { out.append(c).append(n); i += 2 }
        }
    }
    return out.toString()
}
