package dev.ccpocket.daemon.server

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.withCharset
import io.ktor.server.application.ApplicationCall
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.uri
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.routing.get
import io.ktor.server.routing.head
import io.ktor.server.routing.options
import io.ktor.server.routing.routing
import java.net.URLDecoder
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/** Default port for the daemon-served browser web UI (`--web-port` / `V77_REMOTE_WEB_PORT`; 0 disables). */
const val DEFAULT_WEB_PORT = 18767

object WebUiAssets {
    /** Locate the bundled static web directory (`lib/web/` next to the daemon distribution, or `V77_REMOTE_WEB_DIR`). */
    fun resolveWebDir(
        envDir: String? = System.getenv("V77_REMOTE_WEB_DIR"),
        codeSourceDir: Path? = defaultCodeSourceDir(),
        selfExe: Path? = dev.ccpocket.daemon.update.UpdateService.selfExe(),
    ): Path? {
        envDir?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
            val p = Paths.get(raw).toAbsolutePath().normalize()
            if (Files.isRegularFile(p.resolve("index.html"))) return p
        }
        val candidates = buildList {
            codeSourceDir?.let { loc ->
                add(loc.resolve("web")) // installDist: <root>/lib/*.jar -> <root>/lib/web
                loc.parent?.let { add(it.resolve("web")) } // jpackage: <root>/lib/app/*.jar -> <root>/lib/web
            }
            selfExe?.parent?.parent?.let { root ->
                add(root.resolve("lib").resolve("web")) // <root>/bin/v77-remote-daemon -> <root>/lib/web
            }
        }
        return candidates.firstOrNull { Files.isRegularFile(it.resolve("index.html")) }
    }

    private fun defaultCodeSourceDir(): Path? = runCatching {
        val uri = WebUiAssets::class.java.protectionDomain?.codeSource?.location?.toURI() ?: return null
        val p = Paths.get(uri)
        if (Files.isRegularFile(p)) p.parent else p
    }.getOrNull()
}

/**
 * Serves the static Compose/Wasm web app directly from the daemon on the tailnet interface.
 *
 * Security invariants:
 *  - Rejects path traversal (raw `..`, encoded `%2e%2e`, backslashes, null bytes, and symlinks escaping root).
 *  - Never serves directory listings.
 *  - Correct MIME types including `application/wasm`.
 *  - SPA fallback to `index.html` only for non-file routes without an asset extension.
 */
class WebUiServer(
    private val host: String,
    private val port: Int,
    private val rootDir: Path,
) {
    private val rootReal: Path = rootDir.toRealPath()

    fun start(): EmbeddedServer<*, *> = server().start(wait = false)

    internal fun server() = embeddedServer(CIO, host = host, port = port) {
        routing {
            get("/") { servePath(call, "/") }
            get("/{...}") { servePath(call, call.request.uri) }
            // HEAD: same status and headers as GET (Ktor drops the body on the wire).
            head("/") { servePath(call, "/") }
            head("/{...}") { servePath(call, call.request.uri) }
            // OPTIONS: no CORS on purpose. The web UI is same-origin; a cross-origin page gets no allow-origin.
            options("/") { optionsReply(call) }
            options("/{...}") { optionsReply(call) }
        }
    }

    private suspend fun optionsReply(call: ApplicationCall) {
        applySecurityHeaders(call)
        call.response.header(HttpHeaders.Allow, "GET, HEAD, OPTIONS")
        call.respond(HttpStatusCode.NoContent)
    }

    private fun applySecurityHeaders(call: ApplicationCall) {
        call.response.header("Content-Security-Policy", CSP)
        call.response.header("X-Frame-Options", "DENY")
        call.response.header("X-Content-Type-Options", "nosniff")
        call.response.header("Referrer-Policy", "no-referrer")
    }

    private suspend fun servePath(call: ApplicationCall, rawUri: String) {
        applySecurityHeaders(call)

        val rawPath = rawUri.substringBefore('?').substringBefore('#')
        if (containsTraversal(rawPath)) {
            call.respond(HttpStatusCode.BadRequest, "invalid path")
            return
        }

        val decoded = runCatching { URLDecoder.decode(rawPath, Charsets.UTF_8) }.getOrNull()
        if (decoded == null || containsTraversal(decoded)) {
            call.respond(HttpStatusCode.BadRequest, "invalid path")
            return
        }

        val trimmed = decoded.trimStart('/')
        if (trimmed.isEmpty()) {
            serveIndex(call)
            return
        }

        val candidate = rootReal.resolve(trimmed).normalize()
        if (!candidate.startsWith(rootReal)) {
            call.respond(HttpStatusCode.Forbidden, "forbidden")
            return
        }

        if (Files.exists(candidate)) {
            val real = runCatching { candidate.toRealPath() }.getOrNull()
            if (real == null || !real.startsWith(rootReal)) {
                call.respond(HttpStatusCode.Forbidden, "forbidden")
                return
            }
            if (Files.isDirectory(real)) {
                // Never serve a directory listing.
                call.respond(HttpStatusCode.NotFound, "not found")
                return
            }
            if (Files.isRegularFile(real)) {
                serveFile(call, real)
                return
            }
        }

        // SPA fallback for extensionless client routes; missing static assets return 404.
        val lastSegment = trimmed.trimEnd('/').substringAfterLast('/')
        if ('.' in lastSegment) {
            call.respond(HttpStatusCode.NotFound, "not found")
        } else {
            serveIndex(call)
        }
    }

    private suspend fun serveIndex(call: ApplicationCall) {
        val index = rootReal.resolve("index.html")
        if (!Files.isRegularFile(index)) {
            call.respond(HttpStatusCode.NotFound, "web ui not installed")
            return
        }
        val real = runCatching { index.toRealPath() }.getOrNull()
        if (real == null || !real.startsWith(rootReal)) {
            call.respond(HttpStatusCode.Forbidden, "forbidden")
            return
        }
        call.response.header(HttpHeaders.CacheControl, "no-cache")
        respondBounded(call, real, contentTypeFor("index.html"))
    }

    private suspend fun serveFile(call: ApplicationCall, file: Path) {
        val name = file.fileName.toString()
        val cache = if (name == "index.html") "no-cache" else "public, max-age=3600"
        call.response.header(HttpHeaders.CacheControl, cache)
        respondBounded(call, file, contentTypeFor(name))
    }

    /** Reads at most [MAX_STATIC_BYTES]: a file that grew or was swapped after the size check is refused, not slurped. */
    private suspend fun respondBounded(call: ApplicationCall, file: Path, type: ContentType) {
        val bytes = runCatching {
            if (Files.size(file) > MAX_STATIC_BYTES) null
            else Files.newInputStream(file).use { it.readNBytes(MAX_STATIC_BYTES.toInt() + 1) }
                .takeIf { it.size <= MAX_STATIC_BYTES }
        }.getOrNull()
        if (bytes == null) call.respond(HttpStatusCode.PayloadTooLarge, "file too large")
        else call.respondBytes(bytes, type)
    }

    companion object {
        /** Largest static file served (the wasm bundle is far below this). */
        internal const val MAX_STATIC_BYTES = 128L * 1024 * 1024

        /**
         * Content-Security-Policy for every response. `connect-src` stays wide (ws/wss/http/https) because the
         * browser app dials the daemon's broker on another port and any tailnet host the user pairs with (audit M4:
         * narrowing it to the daemon's own origins would break pairing a second machine from the same web UI, and CSP
         * cannot express "any tailnet address"; the real fix for exfiltration is that no script can be injected —
         * see `script-src 'self'` — plus HTTPS in front of the page).
         */
        const val CSP = "default-src 'self'; script-src 'self' 'wasm-unsafe-eval'; " +
            "connect-src 'self' ws: wss: http: https:; img-src 'self' data: blob:; " +
            "style-src 'self' 'unsafe-inline'; object-src 'none'; base-uri 'none'; frame-ancestors 'none'"

        /**
         * Loud startup warning for a web UI bound outside the tailnet/loopback (only possible with `--force-web-bind`),
         * else null. That page is plain HTTP and the browser keeps the device key in localStorage, so anyone on the
         * network path can alter the page and read the key (audit M4).
         */
        fun insecureBindWarning(bind: String): String? =
            if (isSafeWebBind(bind)) null
            else "WARNING: the web UI on $bind is plain HTTP outside your tailnet. Anyone on that network can tamper with " +
                "the page and read the browser's device key. Prefer binding the Tailscale address, or put HTTPS in front " +
                "(tailscale serve --bg --https=443 http://127.0.0.1:<web-port>). See docs/WEB-UI-SECURITY.md."

        /**
         * Is [bind] acceptable for the browser UI? Tailnet (100.64/10) or loopback only. 0.0.0.0, ::, LAN and
         * public addresses need `--force-web-bind`.
         */
        fun isSafeWebBind(bind: String): Boolean {
            val b = bind.trim().removePrefix("[").removeSuffix("]")
            if (b == "localhost" || b == "127.0.0.1" || b == "::1") return true
            return dev.ccpocket.protocol.net.TailnetHostValidator.isTailnetHost(b)
        }

        internal fun containsTraversal(path: String): Boolean {
            if ('\u0000' in path || '\\' in path) return true
            val lower = path.lowercase()
            if ("%00" in lower || "%5c" in lower || "%2e%2e" in lower || "..%2f" in lower || "%2f.." in lower) return true
            val segments = path.split('/')
            return segments.any { it == ".." || it.equals("%2e.", ignoreCase = true) || it.equals(".%2e", ignoreCase = true) }
        }

        fun contentTypeFor(fileName: String): ContentType = when (fileName.substringAfterLast('.', "").lowercase()) {
            "wasm" -> ContentType("application", "wasm")
            "js", "mjs" -> ContentType("application", "javascript").withCharset(Charsets.UTF_8)
            "html", "htm" -> ContentType.Text.Html.withCharset(Charsets.UTF_8)
            "css" -> ContentType.Text.CSS.withCharset(Charsets.UTF_8)
            "json", "map" -> ContentType.Application.Json.withCharset(Charsets.UTF_8)
            "svg" -> ContentType.Image.SVG
            "png" -> ContentType.Image.PNG
            "jpg", "jpeg" -> ContentType.Image.JPEG
            "webp" -> ContentType("image", "webp")
            "ico" -> ContentType("image", "x-icon")
            "woff2" -> ContentType("font", "woff2")
            "woff" -> ContentType("font", "woff")
            "ttf" -> ContentType("font", "ttf")
            "otf" -> ContentType("font", "otf")
            "txt" -> ContentType.Text.Plain.withCharset(Charsets.UTF_8)
            "xml" -> ContentType.Application.Xml.withCharset(Charsets.UTF_8)
            else -> ContentType.Application.OctetStream
        }
    }
}
