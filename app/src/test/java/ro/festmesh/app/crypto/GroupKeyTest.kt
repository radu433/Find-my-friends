package ro.festmesh.app.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupKeyTest {

    private val b64Key0to31 = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8"

    // ---- gid ----

    @Test
    fun gid_vectorFix() {
        // SHA-256(00 01 … 1F)[0..8]
        assertEquals("630dcd2966c43366", GroupKey(KEY_0_31).gid.hexLower())
    }

    @Test
    fun gid_nuDepindeDeNume() {
        assertArrayEquals(GroupKey(KEY_0_31).gid, GroupKey(KEY_0_31, "Prietenii").gid)
    }

    @Test
    fun cheiaDeCriptare_derivataCuHkdf_nuCheiaBruta() {
        val k = GroupKey(KEY_0_31)
        assertEquals("20553c07373a59d6ce28951588e0db6dc26bb6334ac6c1eeb5980e83bc4bcd69", k.blobKey.hexLower())
        assertFalse(k.blobKey.contentEquals(KEY_0_31))
    }

    // ---- QR ----

    @Test
    fun qr_faraNume_formatExact() {
        assertEquals("festmesh:g1:$b64Key0to31", GroupKey(KEY_0_31).toQr())
    }

    @Test
    fun qr_dusIntors_faraNume() {
        val k = GroupKey.generate()
        val p = GroupKey.parseQr(k.toQr())
        assertEquals(k, p)
        assertNull(p!!.name)
    }

    @Test
    fun qr_dusIntors_cuNume() {
        val k = GroupKey.generate("Prietenii")
        assertEquals("Prietenii", GroupKey.parseQr(k.toQr())!!.name)
        assertEquals(k, GroupKey.parseQr(k.toQr()))
    }

    @Test
    fun qr_numeCuDiacriticeSpatiiSiSimboluri() {
        val name = "Gașca de la Untold: ăîșțâ + 100% & co"
        val qr = GroupKey(KEY_0_31, name).toQr()
        assertFalse("spatiul se codifica %20, nu +", qr.contains(' ') || qr.substringAfterLast(':').contains('+'))
        assertEquals(4, qr.split(":").size)  // „:” din nume e codificat
        val p = GroupKey.parseQr(qr)!!
        assertEquals(name, p.name)
        assertArrayEquals(KEY_0_31, p.bytes)
    }

    @Test
    fun qr_numeCodificatDeMana() {
        val p = GroupKey.parseQr("festmesh:g1:$b64Key0to31:Ga%C8%99ca%20mea")!!
        assertEquals("Gașca mea", p.name)
    }

    @Test
    fun qr_spatiiInJurSeIgnora() {
        assertEquals(GroupKey(KEY_0_31), GroupKey.parseQr("  festmesh:g1:$b64Key0to31\n"))
    }

    @Test
    fun qr_prefixGresit_null() {
        assertNull(GroupKey.parseQr("fest:g1:$b64Key0to31"))
        assertNull(GroupKey.parseQr("FESTMESH:g1:$b64Key0to31"))
        assertNull(GroupKey.parseQr("https://example.com/festmesh:g1:$b64Key0to31"))
        assertNull(GroupKey.parseQr(""))
        // invitatia demo a Mirunei (A3) nu e o cheie reala
        assertNull(GroupKey.parseQr("festmesh-demo:v1:3f2a6c1e-8b4d-4c2a-9e1f-0a1b2c3d4e5f"))
    }

    @Test
    fun qr_versiuneNecunoscuta_null() {
        assertNull(GroupKey.parseQr("festmesh:g2:$b64Key0to31"))
        assertNull(GroupKey.parseQr("festmesh:g0:$b64Key0to31"))
        assertNull(GroupKey.parseQr("festmesh::$b64Key0to31"))
    }

    @Test
    fun qr_cheie31sau33B_null() {
        assertNull(GroupKey.parseQr("festmesh:g1:" + Base64Url.encode(ByteArray(31))))
        assertNull(GroupKey.parseQr("festmesh:g1:" + Base64Url.encode(ByteArray(33))))
    }

    @Test
    fun qr_cheieInvalida_null() {
        assertNull(GroupKey.parseQr("festmesh:g1:"))
        assertNull(GroupKey.parseQr("festmesh:g1"))
        assertNull(GroupKey.parseQr("festmesh:g1:$b64Key0to31="))           // cu padding
        assertNull(GroupKey.parseQr("festmesh:g1:" + "A".repeat(42) + "+")) // base64 standard, nu url
        assertNull(GroupKey.parseQr("festmesh:g1:!!!"))
        assertNull(GroupKey.parseQr("festmesh:g1:$b64Key0to31:%E"))        // nume corupt
    }

    @Test
    fun constructor_cheieDeAltaLungime_arunca() {
        assertThrows(IllegalArgumentException::class.java) { GroupKey(ByteArray(31)) }
    }

    @Test
    fun generate_cheiDiferite_siToStringFaraCheie() {
        val a = GroupKey.generate("x")
        val b = GroupKey.generate("x")
        assertNotEquals(a, b)
        assertEquals(32, a.bytes.size)
        assertTrue(a.toString().contains("x"))
        assertFalse(a.toString().contains(a.toQr().substring(12, 20)))
    }
}
