// Formatul releelor (CLAUDE.md, „Relee: detectie colaborativa”), varianta DOAR ANDROID.
// Fisierul asta e Kotlin pur (fara Android) ca sa poata fi testat cu JUnit pe PC.
// Toate valorile little endian, ca restul protocolului.

package ro.fmf.test.relay

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.Base64

object RelayProtocol {
    /** ID companie de test; Android il scrie singur in fata datelor (FF FF). */
    const val COMPANY_ID = 0xFFFF

    /** Marcajul „telefon” din semnal. Gateway-urile au doar 4 B dupa FF FF, deci nu se confunda. */
    val PHONE_MARK: Byte = 0xFB.toByte()

    const val GID_LEN = 8
    const val MID_LEN = 4

    /** Datele de dupa FF FF: 0xFB | gid(8) | mid(4) = 13 B (15 B cu FF FF). */
    const val SIGNAL_LEN = 1 + GID_LEN + MID_LEN

    const val OP_SIGHT = 0x03
    const val OP_SIGHT_ACK = 0x83

    /** O intrare din 0x03: gid(8) | mid(4) | rssi(int8) | varsta_sec(uint16) = 15 B. */
    const val ENTRY_LEN = GID_LEN + MID_LEN + 1 + 2

    /** Cate observatii trimite un releu intr-un ciclu (decizie din CLAUDE.md). */
    const val MAX_ENTRIES = 3

    const val MAX_BLOB = 48
    const val MAX_AGE_SEC = 0xFFFF

    const val QR_PREFIX = "festmesh:g1:"
    const val KEY_LEN = 32

    /**
     * gid = primii 8 B din SHA-256 al cheii de grup, la fel ca GroupKey.gid din aplicatia finala:
     * - textul QR `festmesh:g1:<cheie base64url>[:nume]` -> SHA-256 pe cei 32 B DECODATI (ca GroupKey.gid);
     * - orice alt text (cheile de test, ex. "prieteni-test") -> SHA-256 pe text, ca in MainActivity.
     * Inainte se facea mereu SHA-256 pe text: pentru o cheie din QR ieseau alt gid si alta casa a grupului
     * decat in aplicatia finala, iar observatiile prin releu nu ajungeau la prieteni.
     * In aplicatia finala (R4) functia asta NU se foloseste: gid-ul se ia direct din GroupKey.gid.
     */
    fun gidFromGroupKey(key: String): ByteArray {
        val t = key.trim()
        val raw = qrKeyBytes(t) ?: t.toByteArray(Charsets.UTF_8)
        return MessageDigest.getInstance("SHA-256").digest(raw).copyOf(GID_LEN)
    }

    /** Cei 32 B ai cheii dintr-un text QR `festmesh:g1:...`; null daca textul nu e un QR valid. */
    fun qrKeyBytes(text: String): ByteArray? {
        if (!text.startsWith(QR_PREFIX)) return null
        val k = text.substring(QR_PREFIX.length).substringBefore(':')
        val b = try { Base64.getUrlDecoder().decode(k) } catch (_: IllegalArgumentException) { return null }
        return b.takeIf { it.size == KEY_LEN }
    }

    fun hex(b: ByteArray) = b.joinToString("") { "%02X".format(it) }
}

/** Identitatea dintr-un semnal de telefon. */
class PhoneId(val gid: ByteArray, val mid: Int) {
    val key: String get() = RelayProtocol.hex(gid) + ":" + "%08X".format(mid)
    override fun toString() = key
}

/** Semnalul BLE al telefonului (manufacturer data). */
object PhoneSignal {
    /** Octetii pusi in addManufacturerData(0xFFFF, ...): 0xFB | gid(8) | mid(4 LE). */
    fun encode(gid: ByteArray, mid: Int): ByteArray {
        require(gid.size == RelayProtocol.GID_LEN) { "gid trebuie sa aiba 8 B, are ${gid.size}" }
        return ByteBuffer.allocate(RelayProtocol.SIGNAL_LEN).order(ByteOrder.LITTLE_ENDIAN)
            .put(RelayProtocol.PHONE_MARK).put(gid).putInt(mid).array()
    }

    /** Primeste ce intoarce getManufacturerSpecificData(0xFFFF); null daca nu e semnal de telefon. */
    fun parse(md: ByteArray?): PhoneId? {
        if (md == null || md.size != RelayProtocol.SIGNAL_LEN || md[0] != RelayProtocol.PHONE_MARK) return null
        val bb = ByteBuffer.wrap(md).order(ByteOrder.LITTLE_ENDIAN)
        bb.get()
        val gid = ByteArray(RelayProtocol.GID_LEN).also { bb.get(it) }
        return PhoneId(gid, bb.int)
    }
}

/** Cererea 0x03 SIGHT si raspunsul 0x83. */
object SightCodec {
    /**
     * `0x03 | n(1) | n × { gid(8) | mid(4) | rssi(int8) | varsta_sec(uint16 LE) } | blob_releu(0–48)`
     *
     * blob_releu = locatia releului, in acelasi format ca blob-ul din 0x01 LOC.
     * RSSI e plafonat la -128..127, varsta la 0..65535 s.
     */
    fun encodeRequest(obs: List<Observation>, nowMs: Long, relayBlob: ByteArray = ByteArray(0)): ByteArray {
        require(obs.size in 1..RelayProtocol.MAX_ENTRIES) {
            "intre 1 si ${RelayProtocol.MAX_ENTRIES} observatii, nu ${obs.size}" }
        require(relayBlob.size <= RelayProtocol.MAX_BLOB) {
            "blob_releu are maxim ${RelayProtocol.MAX_BLOB} B, nu ${relayBlob.size}" }
        val bb = ByteBuffer.allocate(2 + RelayProtocol.ENTRY_LEN * obs.size + relayBlob.size)
            .order(ByteOrder.LITTLE_ENDIAN)
        bb.put(RelayProtocol.OP_SIGHT.toByte()).put(obs.size.toByte())
        for (o in obs) {
            require(o.gid.size == RelayProtocol.GID_LEN)
            bb.put(o.gid).putInt(o.mid)
                .put(o.rssi.coerceIn(-128, 127).toByte())
                .putShort(o.ageSec(nowMs).toShort())
        }
        bb.put(relayBlob)
        return bb.array()
    }

    /** `0x83 | acceptate(1)` -> numarul acceptat; null daca nu e un 0x83 valid. */
    fun decodeResponse(frame: ByteArray): Int? {
        if (frame.size < 2 || (frame[0].toInt() and 0xFF) != RelayProtocol.OP_SIGHT_ACK) return null
        return frame[1].toInt() and 0xFF
    }
}
