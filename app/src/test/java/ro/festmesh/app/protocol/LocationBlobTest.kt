package ro.festmesh.app.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class LocationBlobTest {

    private val delta = 1e-9

    @Test
    fun encode_18B_vectorScrisDeMana() {
        // FAKE_LAT/FAKE_LON din aplicatia de test: 444268000 = 0x1A7AFDE0, 261025000 = 0x0F8EECE8
        val b = LocationBlob(0x11223344, 44.4268, 26.1025, 1765540800L, 12).encode()
        assertEquals(18, b.size)
        assertEquals("44332211" + "E0FD7A1A" + "E8EC8E0F" + "C0033C69" + "0C00", b.toHex())
    }

    @Test
    fun decode_18B_dusIntors() {
        val orig = LocationBlob(0x11223344, 44.4268, 26.1025, 1765540800L, 12)
        val d = LocationBlob.decode(orig.encode())!!
        assertEquals(orig.mid, d.mid)
        assertEquals(orig.lat, d.lat, delta)
        assertEquals(orig.lon, d.lon, delta)
        assertEquals(orig.timestampSec, d.timestampSec)
        assertEquals(12, d.accuracyM)
    }

    @Test
    fun decode_16B_formatVechi_precizieNecunoscuta() {
        val d = LocationBlob.decode(hex("44332211 E0FD7A1A E8EC8E0F C0033C69"))
        assertNotNull(d)
        assertEquals(0x11223344, d!!.mid)
        assertEquals(44.4268, d.lat, delta)
        assertEquals(26.1025, d.lon, delta)
        assertEquals(1765540800L, d.timestampSec)
        assertNull(d.accuracyM)
    }

    @Test
    fun decode_altaLungime_null() {
        for (n in listOf(0, 15, 17, 19, 44, 48)) assertNull("lungime $n", LocationBlob.decode(ByteArray(n)))
    }

    @Test
    fun precizieNecunoscuta_null_devine0xFFFF_siInapoi() {
        val b = LocationBlob(1, 0.0, 0.0, 0L, null).encode()
        assertEquals("FFFF", b.copyOfRange(16, 18).toHex())
        assertNull(LocationBlob.decode(b)!!.accuracyM)
    }

    @Test
    fun precizie_plafonataLa0xFFFE() {
        val b = LocationBlob(1, 0.0, 0.0, 0L, 100_000).encode()
        assertEquals("FEFF", b.copyOfRange(16, 18).toHex())
        assertEquals(0xFFFE, LocationBlob.decode(b)!!.accuracyM)
        // exact 0xFFFF ca valoare reala nu trebuie sa devina „necunoscuta”
        assertEquals(0xFFFE, LocationBlob.decode(LocationBlob(1, 0.0, 0.0, 0L, 0xFFFF).encode())!!.accuracyM)
        // negativ -> 0
        assertEquals(0, LocationBlob.decode(LocationBlob(1, 0.0, 0.0, 0L, -3).encode())!!.accuracyM)
    }

    @Test
    fun latLonNegative() {
        // Santiago: -33.8688, -70.6693 -> -338688000 = 0xEBD00800, -706693000 = 0xD5E0B878
        val b = LocationBlob(5, -33.8688, -70.6693, 1L, 3).encode()
        assertEquals("05000000" + "0008D0EB" + "78B8E0D5" + "01000000" + "0300", b.toHex())
        val d = LocationBlob.decode(b)!!
        assertEquals(-33.8688, d.lat, delta)
        assertEquals(-70.6693, d.lon, delta)
    }

    @Test
    fun latLon_rotunjireLa1e7_caInMainActivity() {
        val d = LocationBlob.decode(LocationBlob(1, 44.42680006, -26.10250006, 0L, 1).encode())!!
        assertEquals(44.4268001, d.lat, delta)
        assertEquals(-26.1025001, d.lon, delta)
    }

    @Test
    fun latLon_limite() {
        val d = LocationBlob.decode(LocationBlob(1, -90.0, 180.0, 0L, 1).encode())!!
        assertEquals(-90.0, d.lat, delta)
        assertEquals(180.0, d.lon, delta)
    }

    @Test
    fun timestampPeste2la31_esteUint32() {
        val ts = 0x8000_0001L  // 2^31 + 1 (dupa 2038)
        val b = LocationBlob(1, 0.0, 0.0, ts, 1).encode()
        assertEquals("01000080", b.copyOfRange(12, 16).toHex())
        assertEquals(ts, LocationBlob.decode(b)!!.timestampSec)
        val max = 0xFFFF_FFFFL
        assertEquals(max, LocationBlob.decode(LocationBlob(1, 0.0, 0.0, max, 1).encode())!!.timestampSec)
    }

    @Test
    fun valoriInAfaraIntervalului_arunca() {
        assertThrows(IllegalArgumentException::class.java) { LocationBlob(1, 91.0, 0.0, 0L, 1) }
        assertThrows(IllegalArgumentException::class.java) { LocationBlob(1, 0.0, -181.0, 0L, 1) }
        assertThrows(IllegalArgumentException::class.java) { LocationBlob(1, 0.0, 0.0, -1L, 1) }
        assertThrows(IllegalArgumentException::class.java) { LocationBlob(1, 0.0, 0.0, 0x1_0000_0000L, 1) }
    }

    @Test
    fun decode_latCorupta_null() {
        // lat = 0x7FFFFFFF / 1e7 = 214.7 grade -> imposibil
        assertNull(LocationBlob.decode(hex("01000000 FFFFFF7F 00000000 00000000 0100")))
    }
}
