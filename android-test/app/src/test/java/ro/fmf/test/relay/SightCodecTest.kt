package ro.fmf.test.relay

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class SightCodecTest {

    private val now = 1_000_000_000L
    private val g1 = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
    private val g2 = ByteArray(8) { 0xAA.toByte() }

    private fun unhex(s: String) = ByteArray(s.length / 2) { s.substring(2 * it, 2 * it + 2).toInt(16).toByte() }

    @Test fun oObservatieFaraBlob() {
        val o = Observation(g1, 0x11223344, -70, now - 5_000)
        val req = SightCodec.encodeRequest(listOf(o), now)
        // 03 | n=1 | gid | mid LE | rssi -70 = BA | varsta 5 = 05 00
        assertArrayEquals(unhex("0301" + "0102030405060708" + "44332211" + "BA" + "0500"), req)
        assertEquals(2 + 15, req.size)
    }

    @Test fun douaObservatiiCuBlob() {
        val a = Observation(g1, 0x11223344, -70, now - 5_000)
        val b = Observation(g2, 0xDEADBEEF.toInt(), -90, now - 120_400) // 120,4 s -> 120
        val req = SightCodec.encodeRequest(listOf(a, b), now, byteArrayOf(0x10, 0x20))
        assertArrayEquals(unhex(
            "0302" +
            "0102030405060708" + "44332211" + "BA" + "0500" +
            "AAAAAAAAAAAAAAAA" + "EFBEADDE" + "A6" + "7800" +
            "1020"), req)
    }

    @Test fun treiObservatiiSiBlobMaxim() {
        val obs = List(3) { Observation(g1, it, -60, now) }
        val req = SightCodec.encodeRequest(obs, now, ByteArray(48))
        assertEquals(2 + 3 * 15 + 48, req.size)
        assertEquals(3, req[1].toInt())
    }

    @Test fun rssiSiVarstaPlafonate() {
        val o = Observation(g1, 1, -200, now - 100_000_000L)       // ~27 ore
        val req = SightCodec.encodeRequest(listOf(o), now)
        assertEquals(0x80.toByte(), req[14])                       // -128
        assertEquals(0xFF.toByte(), req[15]); assertEquals(0xFF.toByte(), req[16])
        val viitor = Observation(g1, 1, 20, now + 3_000)           // ceas decalat -> varsta 0
        val req2 = SightCodec.encodeRequest(listOf(viitor), now)
        assertEquals(0, req2[15].toInt()); assertEquals(0, req2[16].toInt())
    }

    @Test(expected = IllegalArgumentException::class) fun faraObservatii() {
        SightCodec.encodeRequest(emptyList(), now)
    }

    @Test(expected = IllegalArgumentException::class) fun preaMulteObservatii() {
        SightCodec.encodeRequest(List(4) { Observation(g1, it, -60, now) }, now)
    }

    @Test(expected = IllegalArgumentException::class) fun blobPreaMare() {
        SightCodec.encodeRequest(listOf(Observation(g1, 1, -60, now)), now, ByteArray(49))
    }

    @Test fun raspuns83() {
        assertEquals(2, SightCodec.decodeResponse(byteArrayOf(0x83.toByte(), 2)))
        assertEquals(255, SightCodec.decodeResponse(byteArrayOf(0x83.toByte(), 0xFF.toByte())))
        assertNull(SightCodec.decodeResponse(byteArrayOf(0x83.toByte())))
        assertNull(SightCodec.decodeResponse(byteArrayOf(0x82.toByte(), 1)))
        assertNull(SightCodec.decodeResponse(ByteArray(0)))
    }

    @Test fun semnalTelefon() {
        val s = PhoneSignal.encode(g1, 0x11223344)
        assertArrayEquals(unhex("FB" + "0102030405060708" + "44332211"), s)
        val p = PhoneSignal.parse(s)!!
        assertArrayEquals(g1, p.gid)
        assertEquals(0x11223344, p.mid)
        // anuntul unui gateway: id(2) | putere | incarcare = 4 B -> nu e telefon
        assertNull(PhoneSignal.parse(byteArrayOf(0x01, 0x00, 0xF8.toByte(), 3)))
        assertNull(PhoneSignal.parse(ByteArray(13)))   // lungime buna, fara marcaj 0xFB
        assertNull(PhoneSignal.parse(null))
    }

    @Test fun gidDinCheie() {
        // SHA-256("abc") incepe cu BA7816BF8F01CFEA
        assertArrayEquals(unhex("BA7816BF8F01CFEA"), RelayProtocol.gidFromGroupKey("abc"))
    }

    @Test fun gidDinQrEsteHashPeOctetiiCheii() {
        // ca GroupKey.gid din aplicatia finala: SHA-256 pe cei 32 B decodati, nu pe textul QR
        val key = ByteArray(32) { it.toByte() }
        val b64 = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(key)
        val expected = java.security.MessageDigest.getInstance("SHA-256").digest(key).copyOf(8)
        assertArrayEquals(expected, RelayProtocol.gidFromGroupKey("festmesh:g1:$b64"))
        assertArrayEquals(expected, RelayProtocol.gidFromGroupKey("  festmesh:g1:$b64:Prietenii%20mei \n"))
        val textHash = java.security.MessageDigest.getInstance("SHA-256")
            .digest("festmesh:g1:$b64".toByteArray()).copyOf(8)
        assertFalse(expected.contentEquals(textHash))
    }

    @Test fun qrInvalidCadePeHashulTextului() {
        assertNull(RelayProtocol.qrKeyBytes("festmesh:g1:prea-scurt"))
        assertNull(RelayProtocol.qrKeyBytes("festmesh:g1:!!!"))
        assertNull(RelayProtocol.qrKeyBytes("prieteni-test"))
        assertArrayEquals(unhex("BA7816BF8F01CFEA"), RelayProtocol.gidFromGroupKey(" abc "))
    }
}
