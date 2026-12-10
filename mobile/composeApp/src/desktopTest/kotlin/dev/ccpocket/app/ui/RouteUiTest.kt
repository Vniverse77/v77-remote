package dev.ccpocket.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.ccpocket.app.advanceFrameAndWait
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.pairing.PairedDaemon
import dev.ccpocket.app.theme.PocketTheme
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.protocol.HostRoute
import dev.ccpocket.protocol.ROUTE_LAN
import dev.ccpocket.protocol.ROUTE_PREF_AUTO
import dev.ccpocket.protocol.ROUTE_PREF_LAN
import dev.ccpocket.protocol.ROUTE_TAILSCALE
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Phase 3C UI: the route override (hidden for an old daemon) and the active-route chip. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class RouteUiTest {
    private val routes = listOf(HostRoute(ROUTE_LAN, "ws://192.168.1.20:8765/v1/ws"), HostRoute(ROUTE_TAILSCALE, "ws://100.64.1.2:8765/v1/ws"))

    private fun repo(): PocketRepository {
        Locale.setDefault(Locale.ENGLISH)
        val r = PocketRepository(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
        r.paired.value = PairedDaemon("wss://relay.example", "acct-demo", "pub", "dev1", "cred", routes = routes)
        return r
    }

    @Test
    fun overrideRowsAreHiddenForAnOldDaemon() = runComposeUiTest {
        val r = repo()
        setContent { PocketTheme(dark = true) { Column { RouteSection(r) } } }
        advanceFrameAndWait()
        onNodeWithText("LAN only").assertDoesNotExistCompat()
        onNodeWithText("This computer runs an older daemon. Update it to choose a route.").assertExists()
    }

    @Test
    fun pickingLanStoresTheOverrideAndAutoIsTheDefault() = runComposeUiTest {
        val r = repo()
        r.routeSelectSupported.value = true
        assertEquals(ROUTE_PREF_AUTO, r.paired.value?.routePref)
        setContent { PocketTheme(dark = true) { Column { RouteSection(r) } } }
        advanceFrameAndWait()
        onNodeWithText("LAN only").performClick()
        advanceFrameAndWait()
        assertEquals(ROUTE_PREF_LAN, r.paired.value?.routePref)
    }

    @Test
    fun renderPhase3cScreenshots() {
        val outDir = File(System.getenv("V77_04_3C_SCREENSHOT_OUT") ?: return).apply { mkdirs() }
        val r = repo()
        r.routeSelectSupported.value = true
        r.activeRoute.value = ROUTE_LAN
        fun capture(name: String, w: Int, h: Int, content: @androidx.compose.runtime.Composable () -> Unit) {
            val scene = ImageComposeScene(width = w, height = h, density = Density(1f)) {
                PocketTheme(dark = true) { Column(Modifier.fillMaxSize().background(Tok.base).padding(16.dp)) { content() } }
            }
            try {
                repeat(4) { Snapshot.sendApplyNotifications(); scene.render(it * 16_000_000L) }
                File(outDir, name).writeBytes((scene.render(100_000_000L).encodeToData(EncodedImageFormat.PNG) ?: error(name)).bytes)
            } finally { scene.close() }
        }
        capture("3c-route-settings-phone-390.png", 390, 560) { RouteSection(r) }
        capture("3c-route-settings-desktop-1440.png", 1440, 560) { RouteSection(r) }
        r.activeRoute.value = ROUTE_TAILSCALE
        r.setRoutePreference("tailscale")
        capture("3c-route-tailscale-override-phone-390.png", 390, 560) { RouteSection(r) }
        r.routeSelectSupported.value = false
        r.activeRoute.value = PocketRepository.ROUTE_VIA_RELAY
        capture("3c-route-old-daemon-phone-390.png", 390, 300) { RouteSection(r) }
        assertTrue(outDir.list()?.isNotEmpty() == true)
    }
}

private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertDoesNotExistCompat() = assertDoesNotExist()
