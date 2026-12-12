package ro.festmesh.app.crypto

/**
 * base64url fara padding (RFC 4648 §5), scris de mana:
 * java.util.Base64 exista abia de la API 26, iar aplicatia are minSdk 24.
 */
internal object Base64Url {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
    private val INDEX = IntArray(128) { -1 }.also { t -> ALPHABET.forEachIndexed { i, c -> t[c.code] = i } }

    fun encode(b: ByteArray): String {
        val sb = StringBuilder((b.size * 4 + 2) / 3)
        var i = 0
        while (i < b.size) {
            val n = minOf(3, b.size - i)  // octeti in grupul curent
            var v = 0
            for (k in 0 until 3) v = (v shl 8) or (if (k < n) b[i + k].toInt() and 0xFF else 0)
            for (k in 0..n) sb.append(ALPHABET[(v shr (18 - 6 * k)) and 63])  // n octeti -> n+1 caractere
            i += 3
        }
        return sb.toString()
    }

    /** null pentru caractere din afara alfabetului (inclusiv `=`, `+`, `/`), lungime imposibila sau forma necanonica. */
    fun decode(s: String): ByteArray? {
        if (s.length % 4 == 1) return null
        val out = ByteArray(s.length * 3 / 4)
        var buf = 0
        var bits = 0
        var o = 0
        for (c in s) {
            val v = if (c.code < 128) INDEX[c.code] else -1
            if (v < 0) return null
            buf = (buf shl 6) or v
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out[o++] = (buf shr bits).toByte()
                buf = buf and ((1 shl bits) - 1)
            }
        }
        // bitii ramasi dupa ultimul octet trebuie sa fie 0 (altfel acelasi octet ar avea doua scrieri)
        return if (buf == 0) out else null
    }
}
