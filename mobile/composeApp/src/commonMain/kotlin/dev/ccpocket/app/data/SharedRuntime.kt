package dev.ccpocket.app.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * The primary link and fleet, owned by the process instead of the Activity composition (Android). With
 * background notifications on, a foreground service keeps the process alive; for the E2E link to survive the
 * user swiping the app away, the repository must not die with the Activity. The daemon keeps ONE session per
 * device, so this is the single owner — a second headless connection would deafen the first.
 * [App] reuses these when present, and builds its own (old behaviour) otherwise.
 */
object SharedRuntime {
    var scope: CoroutineScope? = null; private set
    var repo: PocketRepository? = null; private set
    var fleet: FleetCoordinator? = null; private set

    fun ensure(): FleetCoordinator {
        fleet?.let { return it }
        val s = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val r = PocketRepository(s)
        val f = FleetCoordinator(s, r).also { FleetRuntime.coordinator = it; it.start() }
        scope = s; repo = r; fleet = f
        return f
    }

    /** Drop the shared links (Activity finished and background mode off): back to the Activity-owned model. */
    fun shutdown() {
        fleet?.let { f -> f.repos().forEach { runCatching { it.disconnect() } } }
        if (FleetRuntime.coordinator === fleet) FleetRuntime.coordinator = null
        scope?.cancel()
        scope = null; repo = null; fleet = null
    }
}
