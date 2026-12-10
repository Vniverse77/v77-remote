package dev.ccpocket.app.data

import androidx.compose.runtime.snapshots.ObserverHandle
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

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
    private var snapshotHandle: ObserverHandle? = null

    fun ensure(
        dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
        snapshotDispatcher: CoroutineDispatcher = Dispatchers.Main,
    ): FleetCoordinator {
        fleet?.let { return it }
        val s = CoroutineScope(SupervisorJob() + dispatcher)
        // Headless boot (Android BackgroundService after a START_STICKY low-memory kill, with no Activity):
        // Compose's GlobalSnapshotManager only starts when an Activity runs setContent, so without a global
        // write observer here every snapshotFlow in BackgroundNotifyController and FleetCoordinator freezes
        // after its initial read and never wakes up for incoming approvals, agent questions, or link changes.
        val dirty = Channel<Unit>(Channel.CONFLATED)
        s.launch(snapshotDispatcher) {
            for (@Suppress("UNUSED_VARIABLE") tick in dirty) {
                Snapshot.sendApplyNotifications()
            }
        }
        snapshotHandle = Snapshot.registerGlobalWriteObserver { dirty.trySend(Unit) }
        val r = PocketRepository(s)
        val f = FleetCoordinator(s, r).also { FleetRuntime.coordinator = it; it.start() }
        scope = s; repo = r; fleet = f
        return f
    }

    /**
     * Headless boot for a background service (e.g. Android `START_STICKY` restart in a fresh process with no
     * Activity): brings up the shared runtime and starts the paired relay link when consent + pairing exist.
     * Idempotent when an Activity already started and connected the runtime.
     */
    fun ensureConnected(
        dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
        snapshotDispatcher: CoroutineDispatcher = Dispatchers.Main,
    ): FleetCoordinator {
        val f = ensure(dispatcher, snapshotDispatcher)
        if (f.primary.privacyConsented.value && f.primary.paired.value != null) {
            f.primary.startRelay()
        }
        return f
    }

    /** Drop the shared links (Activity finished and background mode off): back to the Activity-owned model. */
    fun shutdown() {
        snapshotHandle?.dispose()
        snapshotHandle = null
        fleet?.let { f -> f.repos().forEach { runCatching { it.disconnect() } } }
        if (FleetRuntime.coordinator === fleet) FleetRuntime.coordinator = null
        scope?.cancel()
        scope = null; repo = null; fleet = null
    }
}
