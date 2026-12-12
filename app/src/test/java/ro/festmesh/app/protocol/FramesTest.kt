package ro.festmesh.app.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FramesTest {

    private fun members(b: ByteArray): Frame.MembersPart {
        val f = Frames.decode(b)
        assertTrue("asteptam MembersPart, a venit $f", f is Frame.MembersPart)
        return f as Frame.MembersPart
    }

    // ---- 0x81 ----

    @Test
    fun membri_zeroIntrari_parteGoalaCuUltim1() {
        val p = members(hex("81 00 01 0000 00"))
        assertEquals(0, p.part)
        assertTrue(p.last)
        assertEquals(0, p.focusSec)
        assertTrue(p.entries.isEmpty())
        assertNull(p.problem)
    }

    @Test
    fun membri_oIntrare_scrisaDeMana() {
        // part 2, nu e ultima, focusSec 120, mid 0x11223344, varsta 5 s, blob AA BB CC
        val p = members(hex("81 02 00 7800 01 | 44332211 0500 03 AABBCC"))
        assertEquals(2, p.part)
        assertFalse(p.last)
        assertEquals(120, p.focusSec)
        assertEquals(1, p.entries.size)
        val e = p.entries[0]
        assertEquals(0x11223344, e.mid)
        assertEquals(5, e.ageSec)
        assertFalse(e.relay)
        assertArrayEquals(hex("AABBCC"), e.blob)
        assertNull(p.problem)
    }

    @Test
    fun membri_campuriUint16_mari() {
        val p = members(hex("81 00 01 FFFF 01 | FFFFFFFF FFFF 00"))
        assertEquals(65535, p.focusSec)
        assertEquals(-1, p.entries[0].mid)
        assertEquals(65535, p.entries[0].ageSec)
    }

    @Test
    fun membri_nouaIntrariCuBlobDe18B_incapInMtu247() {
        val entries = (1..9).map { entryBytes(0x1000 + it, it, ByteArray(18) { b -> b.toByte() }) }
        val frame = membersFrame(0, true, 0, entries)
        assertEquals(6 + 9 * 25, frame.size)
        assertTrue("cadrul trebuie sa incapa in MTU 247 - 3", frame.size <= 244)
        val p = members(frame)
        assertEquals(9, p.entries.size)
        assertEquals((1..9).map { 0x1000 + it }, p.entries.map { it.mid })
        assertTrue(p.entries.all { it.blob.size == 18 })
        assertNull(p.problem)
    }

    @Test
    fun membri_bitulRelay_lungimeaRealaE7Biti() {
        val p = members(hex("81 00 01 0000 02 | 01000000 0A00 82 1122 | 02000000 0B00 02 3344"))
        assertTrue(p.entries[0].relay)
        assertArrayEquals(hex("1122"), p.entries[0].blob)
        assertFalse(p.entries[1].relay)
        assertArrayEquals(hex("3344"), p.entries[1].blob)
        assertNull(p.problem)
    }

    @Test
    fun membri_relayCuBlobDe48B() {
        val p = members(membersFrame(0, true, 0, listOf(entryBytes(7, 1, ByteArray(48), relay = true))))
        assertTrue(p.entries[0].relay)
        assertEquals(48, p.entries[0].blob.size)
    }

    @Test
    fun membri_antetTrunchiat_esteInvalid() {
        assertTrue(Frames.decode(hex("81 00 01 00")) is Frame.Invalid)
        assertTrue(Frames.decode(hex("81")) is Frame.Invalid)
    }

    @Test
    fun membri_trunchiatInAntetulIntrarii_pastreazaIntrarileCitibile() {
        // declara 2 intrari; a doua are doar 3 octeti din antet
        val p = members(hex("81 00 01 0000 02 | 01000000 0100 01 AA | 020000"))
        assertEquals(1, p.entries.size)
        assertEquals(1, p.entries[0].mid)
        assertNotNull(p.problem)
    }

    @Test
    fun membri_trunchiatInBlob_pastreazaIntrarileCitibile() {
        // a doua intrare declara 4 B de blob, au venit 2
        val p = members(hex("81 00 01 0000 02 | 01000000 0100 01 AA | 02000000 0200 04 BBCC"))
        assertEquals(1, p.entries.size)
        assertNotNull(p.problem)
    }

    @Test
    fun membri_octetiInPlus_suntSemnalati() {
        val p = members(hex("81 00 01 0000 01 | 01000000 0100 01 AA | FFFF"))
        assertEquals(1, p.entries.size)
        assertNotNull(p.problem)
    }

    // ---- 0x82 ----

    @Test
    fun erorile1la4_auTextSiActiune() {
        for (code in 1..4) {
            val f = Frames.decode(byteArrayOf(0x82.toByte(), code.toByte()))
            assertTrue(f is Frame.Error)
            f as Frame.Error
            assertEquals(code, f.code)
            assertTrue(f.known)
            assertEquals(ERROR_TEXT.getValue(code), f.text)
            assertEquals(code == 4, f.tryOtherGateway)
        }
        assertEquals("gateway ocupat", (Frames.decode(hex("82 04")) as Frame.Error).text)
    }

    @Test
    fun eroare_codNecunoscut() {
        val f = Frames.decode(hex("82 09")) as Frame.Error
        assertEquals(9, f.code)
        assertFalse(f.known)
        assertFalse(f.tryOtherGateway)
        assertTrue(f.text.contains("necunoscut"))
    }

    @Test
    fun eroare_faraCod_esteInvalid() {
        assertTrue(Frames.decode(hex("82")) is Frame.Invalid)
    }

    // ---- altele ----

    @Test
    fun cadruGolSauOpcodeNecunoscut_esteInvalid() {
        assertTrue(Frames.decode(ByteArray(0)) is Frame.Invalid)
        assertTrue(Frames.decode(hex("55 00 01")) is Frame.Invalid)
        // cererile telefonului nu sunt raspunsuri valide
        assertTrue(Frames.decode(hex("01 0102030405060708 44332211")) is Frame.Invalid)
    }
}
