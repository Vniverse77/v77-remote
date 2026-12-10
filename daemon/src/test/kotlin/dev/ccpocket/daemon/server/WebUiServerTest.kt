package dev.ccpocket.daemon.server

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.net.Socket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WebUiServerTest {

    @Test
    fun mime_types_include_wasm_js_html_and_assets() {
        assertEquals("application/wasm", WebUiServer.contentTypeFor("app.wasm").toString())
        assertTrue(WebUiServer.contentTypeFor("bundle.js").toString().startsWith("application/javascript"))
        assertTrue(WebUiServer.contentTypeFor("index.html").toString().startsWith("text/html"))
        assertEquals("image/svg+xml", WebUiServer.contentTypeFor("favicon.svg").toString())
        assertEquals("image/png", WebUiServer.contentTypeFor("icon.png").toString())
        assertEquals("font/woff2", WebUiServer.contentTypeFor("inter.woff2").toString())
        assertEquals("application/octet-stream", WebUiServer.contentTypeFor("data.bin").toString())
    }

    @Test
    fun serves_files_spa_fallback_no_dir_listing_and_rejects_traversal(@TempDir tmp: Path) {
        val webRoot = tmp.resolve("web").also { Files.createDirectories(it) }
        val outside = tmp.resolve("secret.txt").also { Files.writeString(it, "TOP_SECRET") }
        Files.writeString(webRoot.resolve("index.html"), "<!doctype html><title>V77</title>")
        Files.write(webRoot.resolve("app.wasm"), byteArrayOf(0x00, 0x61, 0x73, 0x6d))
        Files.writeString(webRoot.resolve("app.js"), "console.log('ok');")
        val sub = webRoot.resolve("assets").also { Files.createDirectories(it) }
        Files.writeString(sub.resolve("icon.svg"), "<svg/>")
        runCatching { Files.createSymbolicLink(webRoot.resolve("escape.txt"), outside) }

        val server = WebUiServer("127.0.0.1", 0, webRoot).server()
        server.start(wait = false)
        try {
            val port = kotlinx.coroutines.runBlocking { server.engine.resolvedConnectors().single().port }
            val client = HttpClient.newHttpClient()

            // Root serves index.html with text/html
            val rootResp = client.send(HttpRequest.newBuilder(URI("http://127.0.0.1:$port/")).GET().build(), HttpResponse.BodyHandlers.ofString())
            assertEquals(200, rootResp.statusCode())
            assertTrue(rootResp.headers().firstValue("content-type").orElse("").startsWith("text/html"))
            assertTrue(rootResp.body().contains("<title>V77</title>"))

            // WASM file serves application/wasm
            val wasmResp = client.send(HttpRequest.newBuilder(URI("http://127.0.0.1:$port/app.wasm")).GET().build(), HttpResponse.BodyHandlers.ofByteArray())
            assertEquals(200, wasmResp.statusCode())
            assertEquals("application/wasm", wasmResp.headers().firstValue("content-type").orElse(""))

            // Nested file works
            val svgResp = client.send(HttpRequest.newBuilder(URI("http://127.0.0.1:$port/assets/icon.svg")).GET().build(), HttpResponse.BodyHandlers.ofString())
            assertEquals(200, svgResp.statusCode())
            assertEquals("image/svg+xml", svgResp.headers().firstValue("content-type").orElse(""))

            // SPA fallback for extensionless routes
            val spaResp = client.send(HttpRequest.newBuilder(URI("http://127.0.0.1:$port/sessions/abc")).GET().build(), HttpResponse.BodyHandlers.ofString())
            assertEquals(200, spaResp.statusCode())
            assertTrue(spaResp.body().contains("<title>V77</title>"))

            // Missing static asset with extension returns 404 (not index.html)
            val missingResp = client.send(HttpRequest.newBuilder(URI("http://127.0.0.1:$port/missing.wasm")).GET().build(), HttpResponse.BodyHandlers.ofString())
            assertEquals(404, missingResp.statusCode())

            // Directory request never returns a directory listing
            val dirResp = client.send(HttpRequest.newBuilder(URI("http://127.0.0.1:$port/assets")).GET().build(), HttpResponse.BodyHandlers.ofString())
            assertEquals(404, dirResp.statusCode())
            assertFalse(dirResp.body().contains("icon.svg"))

            // Symlink escaping web root is rejected
            if (Files.isSymbolicLink(webRoot.resolve("escape.txt"))) {
                val symResp = client.send(HttpRequest.newBuilder(URI("http://127.0.0.1:$port/escape.txt")).GET().build(), HttpResponse.BodyHandlers.ofString())
                assertEquals(403, symResp.statusCode())
                assertFalse(symResp.body().contains("TOP_SECRET"))
            }

            // Raw path traversal attempts (using raw TCP so HttpClient does not normalize `..`)
            for (badPath in listOf("/../secret.txt", "/%2e%2e/secret.txt", "/assets/../../secret.txt", "/..%5csecret.txt")) {
                val rawResp = rawGet("127.0.0.1", port, badPath)
                assertTrue(
                    rawResp.startsWith("HTTP/1.1 400") || rawResp.startsWith("HTTP/1.1 403"),
                    "Expected 400/403 for $badPath, got: ${rawResp.lineSequence().firstOrNull()}",
                )
                assertFalse(rawResp.contains("TOP_SECRET"), "Leaked file for $badPath")
            }
        } finally {
            server.stop(100, 500)
        }
    }

    @Test
    fun resolve_web_dir_finds_lib_web_beside_install_and_jpackage_jars(@TempDir tmp: Path) {
        val libDir = tmp.resolve("lib").also { Files.createDirectories(it) }
        val appDir = libDir.resolve("app").also { Files.createDirectories(it) }
        val webDir = libDir.resolve("web").also { Files.createDirectories(it) }
        Files.writeString(webDir.resolve("index.html"), "<html></html>")

        assertEquals(webDir, WebUiAssets.resolveWebDir(envDir = null, codeSourceDir = libDir, selfExe = null))
        assertEquals(webDir, WebUiAssets.resolveWebDir(envDir = null, codeSourceDir = appDir, selfExe = null))
        assertEquals(webDir, WebUiAssets.resolveWebDir(envDir = webDir.toString(), codeSourceDir = null, selfExe = null))
    }

    @Test
    fun security_headers_head_options_and_bounded_reads(@TempDir tmp: Path) {
        val webRoot = tmp.resolve("web").also { Files.createDirectories(it) }
        Files.writeString(webRoot.resolve("index.html"), "<!doctype html><title>V77</title>")
        Files.writeString(webRoot.resolve("app.js"), "x")
        val server = WebUiServer("127.0.0.1", 0, webRoot).server()
        server.start(wait = false)
        try {
            val port = kotlinx.coroutines.runBlocking { server.engine.resolvedConnectors().single().port }
            val client = HttpClient.newHttpClient()
            fun send(method: String, path: String, origin: String? = null) = client.send(
                HttpRequest.newBuilder(URI("http://127.0.0.1:$port$path")).method(method, HttpRequest.BodyPublishers.noBody())
                    .also { if (origin != null) it.header("Origin", origin) }.build(),
                HttpResponse.BodyHandlers.ofString())
            // every kind of response carries the headers: index, asset, SPA route, 404, 400
            for (path in listOf("/", "/app.js", "/sessions/x", "/missing.js", "/%2e%2e/x")) {
                val r = send("GET", path)
                val h = r.headers()
                assertEquals(WebUiServer.CSP, h.firstValue("content-security-policy").orElse(""), path)
                assertEquals("DENY", h.firstValue("x-frame-options").orElse(""), path)
                assertEquals("nosniff", h.firstValue("x-content-type-options").orElse(""), path)
                assertEquals("no-referrer", h.firstValue("referrer-policy").orElse(""), path)
            }
            assertTrue(WebUiServer.CSP.contains("frame-ancestors 'none'") && WebUiServer.CSP.contains("object-src 'none'"))
            val head = send("HEAD", "/app.js")
            assertEquals(200, head.statusCode())
            assertEquals("", head.body())
            assertEquals(WebUiServer.CSP, head.headers().firstValue("content-security-policy").orElse(""))
            val opt = send("OPTIONS", "/", origin = "http://100.70.70.70:1")
            assertEquals(204, opt.statusCode())
            assertTrue(opt.headers().firstValue("allow").orElse("").contains("GET"))
            assertTrue(opt.headers().firstValue("access-control-allow-origin").isEmpty) // same-origin only
            assertEquals(404, send("POST", "/app.js").statusCode().let { if (it == 405) 404 else it })
        } finally {
            server.stop(100, 500)
        }
    }

    @Test
    fun web_bind_policy_allows_only_tailnet_and_loopback() {
        for (ok in listOf("100.64.0.1", "100.101.102.103", "127.0.0.1", "localhost", "::1", "box.tail1234.ts.net")) assertTrue(WebUiServer.isSafeWebBind(ok), ok)
        for (bad in listOf("0.0.0.0", "::", "", "192.168.1.5", "10.0.0.1", "8.8.8.8", "example.com", "100.100.100.100")) assertFalse(WebUiServer.isSafeWebBind(bad), bad)
    }

    private fun rawGet(host: String, port: Int, path: String): String {
        Socket(host, port).use { s ->
            s.soTimeout = 3000
            val out = s.getOutputStream()
            out.write("GET $path HTTP/1.1\r\nHost: $host:$port\r\nConnection: close\r\n\r\n".toByteArray())
            out.flush()
            return s.getInputStream().readAllBytes().toString(Charsets.UTF_8)
        }
    }
}

class WebUiInsecureWarningTest {
    @kotlin.test.Test fun warns_only_for_binds_outside_the_tailnet_and_loopback() {
        kotlin.test.assertNull(WebUiServer.insecureBindWarning("100.70.70.70"))
        kotlin.test.assertNull(WebUiServer.insecureBindWarning("127.0.0.1"))
        kotlin.test.assertTrue("WARNING" in WebUiServer.insecureBindWarning("0.0.0.0")!!)
        kotlin.test.assertTrue("plain HTTP" in WebUiServer.insecureBindWarning("192.168.1.5")!!)
    }
}
