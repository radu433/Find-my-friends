package ro.festmesh.app.crypto

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import ro.festmesh.app.protocol.MAX_BLOB

/**
 * Criptarea end-to-end a blob-ului de locatie pentru un grup: AES-256-GCM.
 * Rezultat: `nonce(12, aleator) | text criptat | tag(16)`; pentru LocationBlob de 18 B = 46 B.
 * AAD = `gid(8) | mid(4)` little endian: blob-ul nu poate fi mutat pe alt membru sau in alt grup.
 * Gateway-ul vede doar gid-ul si octetii criptati.
 */
class BlobCipher(
    groupKey: GroupKey,
    private val random: SecureRandom = SecureRandom(),
) {
    private val key = SecretKeySpec(groupKey.blobKey, "AES")

    /**
     * Cripteaza [blob] (LocationBlob.encode(), 18 B azi) trimis de membrul [mid] in grupul [gid].
     * @throws IllegalArgumentException daca gid nu are 8 B, blob-ul nu incepe cu [mid]
     *   sau rezultatul ar depasi MAX_BLOB (48 B).
     */
    fun seal(blob: ByteArray, gid: ByteArray, mid: Int): ByteArray {
        require(gid.size == GroupKey.GID_LEN) { "gid de ${gid.size} B, trebuie ${GroupKey.GID_LEN} B" }
        require(blob.size >= MID_LEN && midOf(blob) == mid) { "blob-ul nu incepe cu mid-ul expeditorului" }
        require(blob.size + OVERHEAD <= MAX_BLOB) {
            "blob criptat de ${blob.size + OVERHEAD} B, maxim $MAX_BLOB B"
        }
        val nonce = ByteArray(NONCE_LEN).also { random.nextBytes(it) }
        val c = cipher(Cipher.ENCRYPT_MODE, nonce, gid, mid)
        return nonce + c.doFinal(blob)
    }

    /**
     * Decripteaza un blob primit in 0x81 de la membrul [mid] din grupul [gid].
     * null daca: lungimea e gresita, tag-ul nu se verifica (alt grup, alt membru, octeti modificati)
     * sau mid-ul din blob difera de [mid].
     */
    fun open(sealed: ByteArray, gid: ByteArray, mid: Int): ByteArray? {
        if (gid.size != GroupKey.GID_LEN) return null
        if (sealed.size < OVERHEAD + MID_LEN || sealed.size > MAX_BLOB) return null
        val plain = try {
            cipher(Cipher.DECRYPT_MODE, sealed.copyOf(NONCE_LEN), gid, mid)
                .doFinal(sealed, NONCE_LEN, sealed.size - NONCE_LEN)
        } catch (_: GeneralSecurityException) {
            return null
        }
        return plain.takeIf { midOf(it) == mid }
    }

    private fun cipher(mode: Int, nonce: ByteArray, gid: ByteArray, mid: Int): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, key, GCMParameterSpec(TAG_LEN * 8, nonce))
            updateAAD(aad(gid, mid))
        }

    companion object {
        const val NONCE_LEN = 12
        const val TAG_LEN = 16
        const val OVERHEAD = NONCE_LEN + TAG_LEN
        private const val MID_LEN = 4

        /** gid(8) | mid(4) little endian */
        internal fun aad(gid: ByteArray, mid: Int): ByteArray =
            ByteBuffer.allocate(GroupKey.GID_LEN + MID_LEN).order(ByteOrder.LITTLE_ENDIAN)
                .put(gid).putInt(mid).array()

        private fun midOf(b: ByteArray): Int =
            ByteBuffer.wrap(b, 0, MID_LEN).order(ByteOrder.LITTLE_ENDIAN).int
    }
}
