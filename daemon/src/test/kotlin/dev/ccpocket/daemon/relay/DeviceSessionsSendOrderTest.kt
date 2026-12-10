package dev.ccpocket.daemon.relay

import dev.ccpocket.daemon.DaemonCore
import dev.ccpocket.daemon.bridge.BridgeRegistry
import dev.ccpocket.daemon.identity.Identity
import dev.ccpocket.daemon.pins.MemoryProjectPinStore
import dev.ccpocket.daemon.pins.PinStoreState
import dev.ccpocket.protocol.AgentKind
import dev.ccpocket.protocol.e2e.E2ECrypto
import dev.ccpocket.protocol.e2e.E2ESession
import dev.ccpocket.protocol.e2e.Wire
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Audit L5: frames sealed under the counter lock must also reach the wire in counter order. */
class DeviceSessionsSendOrderTest {
    @Test fun concurrent_frames_to_one_device_arrive_in_seal_order() = runBlocking {
        val dir = createTempDirectory("ccp-ds-order").toFile()
        val b64 = Base64.getUrlEncoder().withoutPadding()
        val identity = Identity.loadOrCreate(File(dir, "identity.json"))
        val wire = CopyOnWriteArrayList<ByteArray>()
        val calls = AtomicInteger()
        val sessions = DeviceSessions(
            core = DaemonCore(emptyMap<AgentKind, dev.ccpocket.daemon.agent.AgentBackendFactory>(),
                projectPinStore = MemoryProjectPinStore(PinStoreState(incarnation = "inc-0123456789abcdef")),
                managedSessionRoot = File(dir, "managed")),
            identity = identity, store = File(dir, "devices.json"), bridges = BridgeRegistry(File(dir, "bridges.json")),
        ) { _, payload ->
            // the very first frame handed to the socket is slow (a stalled write); later ones are instant
            if (calls.getAndIncrement() == 1) delay(250)
            wire += payload
        }
        sessions.onMintedTicket("t-1")
        val keys = E2ECrypto.generateKeyPair()
        sessions.onDevicePaired("devA", b64.encodeToString(keys.publicRaw))
        val init = E2ESession.initiator(keys.privateRaw, keys.publicRaw, identity.e2ePubRaw, psk = "t-1".encodeToByteArray())
        sessions.onFrame("devA", Wire.payload(Wire.HANDSHAKE, init.ephPublic))
        val session = init.finish(Wire.payloadBody(wire[0]))
        wire.clear(); calls.set(0)

        List(6) { async(kotlinx.coroutines.Dispatchers.Default) { sessions.reannounceDaemonInfo() } }.awaitAll()
        val frames = wire.filter { Wire.payloadType(it) == Wire.TRANSPORT }
        assertTrue(frames.size >= 6, "frames=${frames.size}")
        val opened = frames.map { session.open(Wire.payloadBody(it)) }
        assertEquals(frames.size, opened.count { it != null }, "a frame that overtook another is dropped by the receiver")
    }
}
