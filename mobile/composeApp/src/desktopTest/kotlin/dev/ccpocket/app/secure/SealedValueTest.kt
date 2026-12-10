package dev.ccpocket.app.secure

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SealedValueTest {
    private val xor: (ByteArray) -> ByteArray = { b -> ByteArray(b.size) { (b[it].toInt() xor 0x5a).toByte() } }

    @Test fun roundTripHidesThePlaintext() {
        val sealed = SealedValue.seal("private-key-material", xor)
        assertTrue(SealedValue.isSealed(sealed))
        assertFalse("private-key-material" in sealed)
        assertEquals("private-key-material", SealedValue.open(sealed, xor))
    }

    @Test fun aLegacyPlaintextValueStillReads() {
        assertFalse(SealedValue.isSealed("abc123"))
        assertEquals("abc123", SealedValue.open("abc123") { error("must not be called") })
    }

    @Test fun anUnopenableValueIsNullNotACrash() {
        val sealed = SealedValue.seal("x", xor)
        assertNull(SealedValue.open(sealed) { error("key gone") })
    }
}
