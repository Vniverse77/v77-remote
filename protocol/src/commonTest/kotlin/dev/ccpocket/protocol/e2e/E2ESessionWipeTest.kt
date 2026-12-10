package dev.ccpocket.protocol.e2e

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** Audit L4: a wiped session is dead, and the handshake still interoperates after zeroising its DH temporaries. */
class E2ESessionWipeTest {
    private fun pair(): Pair<E2ESession, E2ESession> {
        val i = E2ECrypto.generateKeyPair(); val r = E2ECrypto.generateKeyPair()
        val init = E2ESession.initiator(i.privateRaw, i.publicRaw, r.publicRaw, ByteArray(0))
        val (resp, eph) = E2ESession.responder(r.privateRaw, r.publicRaw, i.publicRaw, ByteArray(0), init.ephPublic)
        return init.finish(eph) to resp
    }

    @Test fun handshake_and_transport_still_work() {
        val (a, b) = pair()
        val pt = "hello".encodeToByteArray()
        assertContentEquals(pt, b.open(a.seal(pt)))
        assertContentEquals(pt, a.open(b.seal(pt)))
    }

    @Test fun wipe_makes_the_session_unusable() {
        val (a, b) = pair()
        val frame = b.seal("x".encodeToByteArray())
        a.wipe()
        assertNull(a.open(frame))
        assertFailsWith<IllegalStateException> { a.seal(ByteArray(1)) }
    }
}
