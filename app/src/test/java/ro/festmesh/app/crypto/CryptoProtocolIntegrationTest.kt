package ro.festmesh.app.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.festmesh.app.protocol.Frame
import ro.festmesh.app.protocol.Frames
import ro.festmesh.app.protocol.LocationBlob
import ro.festmesh.app.protocol.MAX_BLOB
import ro.festmesh.app.protocol.MembersAssembler
import ro.festmesh.app.protocol.OP_LOC
import ro.festmesh.app.protocol.OP_MEMBERS
import ro.festmesh.app.protocol.Requests

/** R2 + R3: ce trimite telefonul si ce primeste inapoi. */
class CryptoProtocolIntegrationTest {

    private val key = GroupKey.generate("Prietenii")
    private val gid = key.gid
    private val me = 0x0A0B0C0D
    private val friend = 0x11223344.toInt()

    @Test
    fun trimitere_locationBlob_encode_seal_encodeLoc_59B() {
        val blob = LocationBlob(me, 44.4268, 26.1025, 1765540800L, 12).encode()
        val sealed = BlobCipher(key).seal(blob, gid, me)
        assertTrue(sealed.size <= MAX_BLOB)
        val req = Requests.encodeLoc(gid, me, sealed)
        assertEquals(13 + 46, req.size)
        assertEquals(OP_LOC, req[0].toInt())
        assertTrue(req.copyOfRange(1, 9).contentEquals(gid))
        assertTrue(req.copyOfRange(13, 59).contentEquals(sealed))
    }

    @Test
    fun primire_intrare0x81Cu46B_open_decode() {
        // telefonul prietenului cripteaza; gateway-ul doar pune octetii in 0x81
        val friendLoc = LocationBlob(friend, 44.4270, 26.1030, 1765540830L, 5)
        val sealed = BlobCipher(GroupKey.parseQr(key.toQr())!!).seal(friendLoc.encode(), gid, friend)
        val frame = byteArrayOf(OP_MEMBERS.toByte(), 0, 1, 0, 0, 1) +
            le32(friend) + byteArrayOf(7, 0) + byteArrayOf(sealed.size.toByte()) + sealed

        val part = Frames.decode(frame) as Frame.MembersPart
        val asm = MembersAssembler()
        assertTrue(asm.add(part))
        assertTrue(asm.isClean)
        val e = asm.members.single()
        assertEquals(46, e.blob.size)

        val plain = BlobCipher(key).open(e.blob, gid, e.mid)
        assertNotNull(plain)
        val loc = LocationBlob.decode(plain!!)
        assertEquals(friendLoc, loc)
        assertEquals(7, e.ageSec)
    }

    @Test
    fun primire_dinAltGrup_nuSeDecripteaza() {
        val other = GroupKey.generate()
        val sealed = BlobCipher(other).seal(LocationBlob(friend, 1.0, 2.0, 3L, 4).encode(), other.gid, friend)
        assertNull(BlobCipher(key).open(sealed, gid, friend))
    }

    private fun le32(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte())
}
