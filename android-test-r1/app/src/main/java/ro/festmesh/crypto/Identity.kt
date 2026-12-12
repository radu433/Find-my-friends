package ro.festmesh.crypto

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Identitatile din protocol. R3 (Radu) adauga aici criptarea blob-ului (AES-GCM) si cheia din QR.
 */
object Identity {
    const val GID_LEN = 8

    /**
     * gid = primii 8 octeti din SHA-256(cheia grupului, UTF-8). Spatiile de la capete se ignora.
     * Atentie: modul text din firmware foloseste fnv64 (problema cunoscuta, F1).
     */
    fun groupId(groupKey: String): ByteArray =
        MessageDigest.getInstance("SHA-256")
            .digest(groupKey.trim().toByteArray(Charsets.UTF_8))
            .copyOf(GID_LEN)

    /** mid = 4 octeti aleatori, nenuli. Se genereaza o singura data si se pastreaza (data/Settings). */
    fun newMemberId(): Int {
        val r = SecureRandom()
        var m = 0
        while (m == 0) m = r.nextInt()
        return m
    }
}
