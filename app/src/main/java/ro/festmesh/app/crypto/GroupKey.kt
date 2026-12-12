package ro.festmesh.app.crypto

import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Cheia unui grup de prieteni: 32 B aleatori, schimbata prin cod QR.
 * [name] e doar pentru afisare; nu intra nici in gid, nici in criptare.
 */
class GroupKey(key: ByteArray, val name: String? = null) {

    private val key: ByteArray = key.copyOf()

    init {
        require(key.size == KEY_LEN) { "cheia de grup are ${key.size} B, trebuie $KEY_LEN B" }
    }

    /** Copie a cheii brute (pentru salvare). */
    val bytes: ByteArray get() = key.copyOf()

    /** ID-ul anonim al grupului, vazut de gateway: SHA-256(cheie)[0..8]. */
    val gid: ByteArray get() = MessageDigest.getInstance("SHA-256").digest(key).copyOf(GID_LEN)

    /** Cheia AES-256 pentru blob-uri: HKDF-SHA256(cheie, salt gol, "festmesh blob v1"), nu cheia bruta. */
    internal val blobKey: ByteArray by lazy { Hkdf.sha256(key, ByteArray(0), BLOB_INFO, KEY_LEN) }

    /** `festmesh:g1:<cheie base64url fara padding>[:<nume URL-encoded>]` */
    fun toQr(): String {
        val k = Base64Url.encode(key)
        val n = name?.takeIf { it.isNotEmpty() }?.let { ":" + encodeName(it) } ?: ""
        return "$QR_PREFIX$k$n"
    }

    override fun equals(other: Any?) = other is GroupKey && key.contentEquals(other.key) && name == other.name
    override fun hashCode() = key.contentHashCode() * 31 + (name?.hashCode() ?: 0)

    /** Nu afiseaza cheia. */
    override fun toString() = "GroupKey(name=$name)"

    companion object {
        const val KEY_LEN = 32
        const val GID_LEN = 8
        const val QR_PREFIX = "festmesh:g1:"
        private val BLOB_INFO = "festmesh blob v1".toByteArray(Charsets.UTF_8)

        fun generate(name: String? = null, random: SecureRandom = SecureRandom()): GroupKey =
            GroupKey(ByteArray(KEY_LEN).also { random.nextBytes(it) }, name)

        /** null pentru prefix gresit, alta versiune decat g1, cheie invalida sau diferita de 32 B, nume corupt. */
        fun parseQr(text: String): GroupKey? {
            val t = text.trim()
            if (!t.startsWith("festmesh:")) return null
            val parts = t.split(":", limit = 4)
            if (parts.size < 3 || parts[1] != "g1") return null
            val key = Base64Url.decode(parts[2]) ?: return null  // base64url fara padding
            if (key.size != KEY_LEN) return null
            val name = if (parts.size == 4) decodeName(parts[3]) ?: return null else null
            return GroupKey(key, name?.takeIf { it.isNotEmpty() })
        }

        // URL-encoding cu %20 pentru spatiu (nu „+”), UTF-8
        private fun encodeName(n: String) = URLEncoder.encode(n, "UTF-8").replace("+", "%20")

        private fun decodeName(s: String): String? = try {
            URLDecoder.decode(s.replace("+", "%2B"), "UTF-8")
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
