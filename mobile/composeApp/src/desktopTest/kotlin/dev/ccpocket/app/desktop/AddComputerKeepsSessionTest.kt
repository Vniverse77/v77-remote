package dev.ccpocket.app.desktop

import androidx.compose.runtime.snapshots.Snapshot
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.pairing.PairedDaemon
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 0.4.3 (gap 6): "Add computer" from the desktop sidebar pairs in a modal and never drops the open session. */
class AddComputerKeepsSessionTest {

    @Test
    fun addComputerKeepsTheOpenSessionBeforeAndAfterAFailedPair() {
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val repo = PocketRepository(scope)
        repo.paired.value = PairedDaemon(relay = "wss://test", accountId = "acct-test", daemonPub = "pk", deviceId = "dev", credential = "cred")
        repo.enterDemo()
        val model = RepoDesktopModel(repo, scope, store = FakeDesktopStore())
        val convo = repo.convoId.value
        val paired = repo.paired.value

        model.addComputer()
        Snapshot.sendApplyNotifications()
        assertTrue(model.showAddComputer, "the pairing modal opens over the live shell")
        assertFalse(repo.addingDevice.value, "the full-screen pairing flow (which disconnects) is not used")
        assertEquals(convo, repo.convoId.value, "the open session is untouched")
        assertEquals(paired, repo.paired.value)

        var done: Boolean? = null
        repo.addDeviceByCode("not-a-real-code") { done = it }
        val end = System.currentTimeMillis() + 5_000
        while (done == null && System.currentTimeMillis() < end) Thread.sleep(20)
        assertEquals(false, done, "a failed pairing reports failure")
        assertEquals(convo, repo.convoId.value, "…and still leaves the open session alone")
        assertEquals(paired, repo.paired.value)
        assertFalse(repo.addingDevice.value)
    }
}
