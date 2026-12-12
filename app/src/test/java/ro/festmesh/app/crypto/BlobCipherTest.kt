package ro.festmesh.app.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import ro.festmesh.app.protocol.LocationBlob

class BlobCipherTest {

    private val key = GroupKey(KEY_0_31)
    private val gid = key.gid
    private val mid = 0x11223344
    private val blob = LocationBlob(mid, 44.4268, 26.1025, 1765540800L, 12).encode()
    private val cipher = BlobCipher(key)

    @Test
    fun seal_46B_open_aceiasi18B() {
        val sealed = cipher.seal(blob, gid, mid)
        assertEquals(46, sealed.size)
        assertArrayEquals(blob, cipher.open(sealed, gid, mid))
    }

    @Test
    fun altTelefonDinAcelasiGrup_poateDeschide() {
        val other = BlobCipher(GroupKey.parseQr(key.toQr())!!)
        assertArrayEquals(blob, other.open(cipher.seal(blob, gid, mid), gid, mid))
    }

    @Test
    fun douaSealPeAcelasiBlob_suntDiferite() {
        val a = cipher.seal(blob, gid, mid)
        val b = cipher.seal(blob, gid, mid)
        assertFalse(a.contentEquals(b))
        assertFalse(a.copyOf(12).contentEquals(b.copyOf(12)))  // nonce diferit
    }

    @Test
    fun open_altGid_null() {
        val sealed = cipher.seal(blob, gid, mid)
        val otherGid = gid.copyOf().also { it[0] = (it[0] + 1).toByte() }
        assertNull(cipher.open(sealed, otherGid, mid))
    }

    @Test
    fun open_altMid_null() {
        // blob-ul lui 0x11223344 prezentat ca venind de la alt membru
        assertNull(cipher.open(cipher.seal(blob, gid, mid), gid, 0x55667788))
    }

    @Test
    fun open_altaCheieDeGrup_null() {
        val sealed = cipher.seal(blob, gid, mid)
        assertNull(BlobCipher(GroupKey.generate()).open(sealed, gid, mid))
    }

    @Test
    fun open_oriceOctetSchimbat_null() {
        val sealed = cipher.seal(blob, gid, mid)
        for (i in sealed.indices) {
            val bad = sealed.copyOf().also { it[i] = (it[i].toInt() xor 0x01).toByte() }
            assertNull("octetul $i schimbat", cipher.open(bad, gid, mid))
        }
    }

    @Test
    fun open_trunchiatSauPreaLung_null() {
        val sealed = cipher.seal(blob, gid, mid)
        assertNull(cipher.open(sealed.copyOf(45), gid, mid))
        assertNull(cipher.open(sealed.copyOf(12), gid, mid))
        assertNull(cipher.open(ByteArray(0), gid, mid))
        assertNull(cipher.open(sealed + ByteArray(3), gid, mid))
        assertNull(cipher.open(ByteArray(49), gid, mid))
    }

    @Test
    fun open_blobNecriptatDe18B_null() {
        assertNull(cipher.open(blob, gid, mid))
    }

    @Test
    fun seal_blobCuAltMid_arunca() {
        assertThrows(IllegalArgumentException::class.java) { cipher.seal(blob, gid, 0x55667788) }
    }

    @Test
    fun seal_preaMarePentru48B_arunca() {
        // 20 B + 28 = 48 B e limita; 21 B nu mai incape
        val b20 = blob + ByteArray(2)
        assertEquals(48, cipher.seal(b20, gid, mid).size)
        assertNotNull(cipher.open(cipher.seal(b20, gid, mid), gid, mid))
        assertThrows(IllegalArgumentException::class.java) { cipher.seal(blob + ByteArray(3), gid, mid) }
    }

    @Test
    fun seal_gidGresit_arunca() {
        assertThrows(IllegalArgumentException::class.java) { cipher.seal(blob, ByteArray(7), mid) }
    }

    @Test
    fun aad_esteGidSiMidLittleEndian() {
        assertEquals("630dcd2966c43366" + "44332211", BlobCipher.aad(gid, mid).hexLower())
    }
}
