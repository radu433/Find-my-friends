package ro.festmesh.app.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GatewayAdvertTest {

    @Test
    fun valid() {
        // id 0xC2F0, +9 dBm, 42 cereri/minut
        assertEquals(GatewayAdvert(0xC2F0, 9, 42), GatewayAdvert.parse(hex("FFFF F0C2 09 2A")))
    }

    @Test
    fun putereNegativa_siIncarcareMaxima() {
        assertEquals(GatewayAdvert(0x0001, -10, 255), GatewayAdvert.parse(hex("FFFF 0100 F6 FF")))
    }

    @Test
    fun preaScurtSauPreaLung_null() {
        assertNull(GatewayAdvert.parse(ByteArray(0)))
        assertNull(GatewayAdvert.parse(hex("FFFF F0C2 09")))
        assertNull(GatewayAdvert.parse(hex("FFFF F0C2 09 2A 00")))
        // fara ID-ul de companie (asa cum il da ScanRecord.getManufacturerSpecificData)
        assertNull(GatewayAdvert.parse(hex("F0C2 09 2A")))
    }

    @Test
    fun altIdDeCompanie_null() {
        assertNull(GatewayAdvert.parse(hex("4C00 F0C2 09 2A")))  // Apple
        assertNull(GatewayAdvert.parse(hex("FF00 F0C2 09 2A")))
    }

    @Test
    fun semnalulTelefonului0xFB_de15B_null() {
        // FF FF | 0xFB | gid(8) | mid(4) – viitorul semnal pasiv al telefoanelor (releele)
        val phone = hex("FFFF FB 0102030405060708 44332211")
        assertEquals(15, phone.size)
        assertNull(GatewayAdvert.parse(phone))
    }
}
