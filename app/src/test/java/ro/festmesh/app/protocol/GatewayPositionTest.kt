package ro.festmesh.app.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GatewayPositionTest {

    /** Service data 0xFFF0 cum o construieste firmware-ul (setAdvData): lat, lon (int32 LE, ×1e7), h (dm), versiune. */
    private fun sd(latE7: Int, lonE7: Int, hDm: Int, ver: Int): ByteArray =
        java.nio.ByteBuffer.allocate(10).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            .putInt(latE7).putInt(lonE7).put(hDm.toByte()).put(ver.toByte()).array()

    @Test
    fun valid() {
        val p = GatewayPosition.parse(sd(444351234, 261023456, 25, 3))!!
        assertEquals(44.4351234, p.lat, 1e-9)
        assertEquals(26.1023456, p.lon, 1e-9)
        assertEquals(2.5, p.heightM, 1e-9)
        assertEquals(3, p.mapVersion)
    }

    @Test
    fun octetiExactiLittleEndian() {
        // lat 0x1A7C6A02 = 444361218, lon 0x0F8EDCE0 = 261020896, h 255 dm, versiune 255
        val p = GatewayPosition.parse(hex("026A7C1A E0DC8E0F FF FF"))!!
        assertEquals(44.4361218, p.lat, 1e-9)
        assertEquals(26.1020896, p.lon, 1e-9)
        assertEquals(25.5, p.heightM, 1e-9)
        assertEquals(255, p.mapVersion)
    }

    @Test
    fun coordonateNegative() {
        val p = GatewayPosition.parse(sd(-338688000, -1512093000, 0, 0))!!
        assertEquals(-33.8688, p.lat, 1e-9)
        assertEquals(-151.2093, p.lon, 1e-9)
    }

    @Test
    fun lipsaSauPreaScurt_null() {
        assertNull(GatewayPosition.parse(null))
        assertNull(GatewayPosition.parse(ByteArray(0)))
        assertNull(GatewayPosition.parse(sd(444351234, 261023456, 25, 3).copyOf(9)))
    }

    @Test
    fun inAfaraIntervalului_null() {
        assertNull(GatewayPosition.parse(sd(910000000, 0, 0, 0)))       // lat 91
        assertNull(GatewayPosition.parse(sd(0, 1810000000, 0, 0)))      // lon 181
    }

    @Test
    fun zeroZero_nesetata_null() {
        assertNull(GatewayPosition.parse(sd(0, 0, 25, 0)))
    }
}
