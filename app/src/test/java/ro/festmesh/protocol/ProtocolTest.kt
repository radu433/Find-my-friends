package ro.festmesh.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Cadrele trebuie sa fie identice octet cu octet cu cele din android-test (testate pe
 * firmware-ul lui Rares). Valorile asteptate sunt scrise de mana, nu recalculate cu acelasi cod.
 */
class ProtocolTest {

    private val gid = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
    private val mid = 0x11223344
    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test
    fun locHasOpcodeGidMidThenBlob() {
        val blob = bytes(0xAA, 0xBB)
        val f = Protocol.loc(gid, mid, blob)
        assertArrayEquals(bytes(0x01, 1, 2, 3, 4, 5, 6, 7, 8, 0x44, 0x33, 0x22, 0x11, 0xAA, 0xBB), f)
    }

    @Test
    fun locWithLocationBlobIs31Bytes() {
        val blob = LocationBlob(mid, 44.4268, 26.1025, 1_765_500_000L, 12).encode()
        assertEquals(31, Protocol.loc(gid, mid, blob).size) // 1 + 8 + 4 + 18
    }

    @Test
    fun focusIsExactly17Bytes() {
        val f = Protocol.focus(gid, mid, 0x0A0B0C0D)
        assertArrayEquals(
            bytes(0x02, 1, 2, 3, 4, 5, 6, 7, 8, 0x44, 0x33, 0x22, 0x11, 0x0D, 0x0C, 0x0B, 0x0A),
            f,
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun blobOver48BytesIsRejected() {
        Protocol.loc(gid, mid, ByteArray(49))
    }

    @Test
    fun parsesMembersFrame() {
        val f = Protocol.parse(
            bytes(
                0x81, 0, 1, 0x78, 0x00, 2,                                // parte 0, ultima, focus 120 s, n=2
                0x44, 0x33, 0x22, 0x11, 0x05, 0x00, 3, 0xAA, 0xBB, 0xCC,  // mid, varsta 5 s, 3 B
                0x01, 0x00, 0x00, 0x00, 0x00, 0x01, 0,                    // mid 1, varsta 256 s, 0 B
            )
        ) as Frame.Members
        assertEquals(0, f.part)
        assertTrue(f.last)
        assertEquals(120, f.focusSec)
        assertEquals(2, f.declared)
        assertEquals(2, f.members.size)
        assertEquals(0x11223344, f.members[0].mid)
        assertEquals(5, f.members[0].ageSec)
        assertArrayEquals(bytes(0xAA, 0xBB, 0xCC), f.members[0].blob)
        assertEquals(1, f.members[1].mid)
        assertEquals(256, f.members[1].ageSec)
        assertEquals(0, f.members[1].blob.size)
    }

    @Test
    fun truncatedMembersFrameKeepsWhatItCanRead() {
        val f = Protocol.parse(
            bytes(0x81, 2, 0, 0, 0, 3, 0x44, 0x33, 0x22, 0x11, 0x05, 0x00, 1, 0xAA, 0x01, 0x02)
        ) as Frame.Members
        assertEquals(2, f.part)
        assertEquals(false, f.last)
        assertEquals(3, f.declared)
        assertEquals(1, f.members.size)
    }

    @Test
    fun shortMembersFrameIsTooShort() {
        assertTrue(Protocol.parse(bytes(0x81, 0, 1)) is Frame.TooShort)
    }

    @Test
    fun parsesErrors() {
        val busy = Protocol.parse(bytes(0x82, 4)) as Frame.Error
        assertEquals(Protocol.ERR_BUSY, busy.code)
        assertEquals("gateway ocupat", busy.text)
        assertEquals(0, (Protocol.parse(bytes(0x82)) as Frame.Error).code)
    }

    @Test
    fun unknownOpcode() {
        assertEquals(0x55, (Protocol.parse(bytes(0x55, 1)) as Frame.Unknown).opcode)
    }

    @Test
    fun locationBlobLayoutAndRoundTrip() {
        val b = LocationBlob(mid, 44.4268, 26.1025, 1_765_500_000L, 12).encode()
        // mid | lat 444268000 | lon 261025000 | ts 1765500000 | precizie 12 m — toate little endian
        // (aceiasi octeti ca myData() din android-test cu C2, ramura alex+radu)
        assertArrayEquals(
            bytes(
                0x44, 0x33, 0x22, 0x11, 0xE0, 0xFD, 0x7A, 0x1A, 0xE8, 0xEC, 0x8E, 0x0F,
                0x60, 0x64, 0x3B, 0x69, 0x0C, 0x00,
            ),
            b,
        )
        val d = LocationBlob.decode(b)!!
        assertEquals(mid, d.mid)
        assertEquals(44.4268, d.lat, 1e-7)
        assertEquals(26.1025, d.lon, 1e-7)
        assertEquals(1_765_500_000L, d.ts)
        assertEquals(12, d.accuracyM)
    }

    @Test
    fun oldBlobOf16BytesStillDecodesWithUnknownAccuracy() {
        val old = LocationBlob(mid, 44.4268, 26.1025, 1_765_500_000L, 12).encode().copyOf(16)
        val d = LocationBlob.decode(old)!!
        assertEquals(mid, d.mid)
        assertEquals(44.4268, d.lat, 1e-7)
        assertEquals(1_765_500_000L, d.ts)
        assertNull(d.accuracyM)
        assertNull(LocationBlob.decode(ByteArray(15)))
    }

    @Test
    fun unknownAccuracyIsFFFFOnTheWire() {
        val b = LocationBlob(mid, 44.4268, 26.1025, 1_765_500_000L, null).encode()
        assertArrayEquals(bytes(0xFF, 0xFF), b.copyOfRange(16, 18))
        assertNull(LocationBlob.decode(b)!!.accuracyM)
    }

    @Test
    fun longerBlobReadsKnownFieldsAndIgnoresTheRest() {
        val b = LocationBlob(mid, 44.4268, 26.1025, 1_765_500_000L, 7).encode() + bytes(1, 2, 3)
        val d = LocationBlob.decode(b)!!
        assertEquals(mid, d.mid)
        assertEquals(7, d.accuracyM)
    }

    @Test
    fun accuracyIsRoundedUpAndCappedNotWrapped() {
        assertEquals(5, LocationBlob.accuracyOf(4.2f))
        assertEquals(5, LocationBlob.accuracyOf(5f))
        assertEquals(0, LocationBlob.accuracyOf(-1f))
        assertEquals(0xFFFE, LocationBlob.accuracyOf(70_000f)) // pe 16 biti ar fi devenit 4464
        assertNull(LocationBlob.accuracyOf(null))
        assertNull(LocationBlob.accuracyOf(Float.NaN))
        // si direct in encode(): 70000 m nu se da peste cap
        assertEquals(0xFFFE, LocationBlob.decode(LocationBlob(mid, 0.0, 0.0, 0L, 70_000).encode())!!.accuracyM)
    }

    @Test
    fun timestampAbove2038IsReadUnsigned() {
        val b = LocationBlob(mid, 0.0, 0.0, 0xF0000000L).encode()
        assertEquals(0xF0000000L, LocationBlob.decode(b)!!.ts)
    }

    @Test
    fun gatewayAdvert() {
        val a = GatewayAdvert.parse(bytes(0x34, 0x12, 0xF8, 12))!!
        assertEquals(0x1234, a.id)
        assertEquals(-8, a.txPower)
        assertEquals(12, a.load)
        assertNull(GatewayAdvert.parse(bytes(1, 2, 3)))
    }

    @Test
    fun hexHelpers() {
        assertEquals("00FF7F", bytes(0, 0xFF, 0x7F).toHex())
        assertEquals("0000ABCD", 0xABCD.toMidHex())
        assertEquals("FFFFFFFF", (-1).toMidHex())
    }
}
