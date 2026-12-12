package ro.festmesh.app.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class RequestsTest {

    private val gid = hex("01 02 03 04 05 06 07 08")

    @Test
    fun encodeLoc_cuBlobDe18B_are31B_siOctetiiCorecti() {
        val blob = hex("A0 A1 A2 A3 A4 A5 A6 A7 A8 A9 AA AB AC AD AE AF B0 B1")
        val frame = Requests.encodeLoc(gid, 0x11223344, blob)
        assertEquals(31, frame.size)
        assertEquals(
            "01" + "0102030405060708" + "44332211" + "A0A1A2A3A4A5A6A7A8A9AAABACADAEAFB0B1",
            frame.toHex(),
        )
    }

    @Test
    fun encodeLoc_cuBlobReal_puneLocationBlobDupaAntet() {
        val blob = LocationBlob(0x11223344, 44.4268, 26.1025, 1765540800L, 12).encode()
        val frame = Requests.encodeLoc(gid, 0x11223344, blob)
        assertEquals(
            "01" + "0102030405060708" + "44332211" +
                "44332211" + "E0FD7A1A" + "E8EC8E0F" + "C0033C69" + "0C00",
            frame.toHex(),
        )
    }

    @Test
    fun encodeLoc_blobGolSiMaxim() {
        assertEquals(13, Requests.encodeLoc(gid, 1, ByteArray(0)).size)
        assertEquals(13 + 48, Requests.encodeLoc(gid, 1, ByteArray(48)).size)
    }

    @Test
    fun encodeLoc_blobPeste48B_arunca() {
        assertThrows(IllegalArgumentException::class.java) { Requests.encodeLoc(gid, 1, ByteArray(49)) }
    }

    @Test
    fun encodeLoc_gidGresit_arunca() {
        assertThrows(IllegalArgumentException::class.java) { Requests.encodeLoc(ByteArray(7), 1, ByteArray(0)) }
        assertThrows(IllegalArgumentException::class.java) { Requests.encodeLoc(ByteArray(9), 1, ByteArray(0)) }
    }

    @Test
    fun encodeFocus_exact17B_siOctetiiCorecti() {
        val frame = Requests.encodeFocus(hex("10 11 12 13 14 15 16 17"), 0x01020304, 0xA1B2C3D4.toInt())
        assertEquals(17, frame.size)
        assertEquals("02" + "1011121314151617" + "04030201" + "D4C3B2A1", frame.toHex())
    }

    @Test
    fun encodeFocus_gidGresit_arunca() {
        assertThrows(IllegalArgumentException::class.java) { Requests.encodeFocus(ByteArray(0), 1, 2) }
    }
}
