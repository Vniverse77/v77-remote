package dev.ccpocket.app.pairing

/** The scheme every link parser in this package works on internally (kept to leave the parsers and their bytes untouched). */
private const val LEGACY_SCHEME = "ccpocket://"

/** The public V77 Remote scheme: what the daemon prints in the pairing QR and what the OS routes to the app. */
const val V77_SCHEME = "v77remote://"

/** The bare scheme name (no `://`), for OS-level intent filters and scheme checks. */
const val V77_SCHEME_NAME = "v77remote"

/**
 * `v77remote://…` → the internal parser scheme, anything else unchanged. Called once at each door a link
 * enters by (OS deep link, scanner, paste field) so the parsers behind it stay exactly as they were.
 */
fun canonicalLinkScheme(raw: String): String {
    val start = raw.indexOfFirst { !it.isWhitespace() }
    if (start < 0 || !raw.startsWith(V77_SCHEME, startIndex = start, ignoreCase = true)) return raw
    return raw.substring(0, start) + LEGACY_SCHEME + raw.substring(start + V77_SCHEME.length)
}
