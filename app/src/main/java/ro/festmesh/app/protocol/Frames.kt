package ro.festmesh.app.protocol

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** O intrare din 0x81: `mid(4) | varsta_sec(2) | len(1) | blob[len & 0x7F]`. */
class Entry(
    val mid: Int,
    val ageSec: Int,
    /** Bitul 7 din len: locatie raportata prin releu. */
    val relay: Boolean,
    /** Opac pentru gateway (LocationBlob in clar acum, criptat dupa R3). */
    val blob: ByteArray,
) {
    override fun equals(other: Any?) = other is Entry && mid == other.mid && ageSec == other.ageSec &&
        relay == other.relay && blob.contentEquals(other.blob)

    override fun hashCode() = ((mid * 31 + ageSec) * 31 + relay.hashCode()) * 31 + blob.contentHashCode()

    override fun toString() = "Entry(mid=%08X, ageSec=$ageSec, relay=$relay, blob=${blob.size} B)".format(mid)
}

/** Un cadru primit pe caracteristica TX (6e400003-…). */
sealed class Frame {

    /**
     * `0x81 | part(1) | ultim(1) | focusSec(2) | n(1) | n × Entry`.
     * [problem] != null: cadrul e trunchiat sau are octeti in plus; [entries] contine ce s-a putut citi.
     */
    data class MembersPart(
        val part: Int,
        val last: Boolean,
        val focusSec: Int,
        val entries: List<Entry>,
        val problem: String? = null,
    ) : Frame()

    /** `0x82 | cod(1)`. */
    data class Error(val code: Int) : Frame() {
        val known: Boolean get() = code in ERROR_TEXT
        val text: String get() = ERROR_TEXT[code] ?: "cod necunoscut ($code)"

        /** Doar „gateway ocupat” se rezolva schimband gateway-ul; 1/2/3 nu. */
        val tryOtherGateway: Boolean get() = code == ERR_BUSY
    }

    /** Cadru care nu poate fi interpretat deloc. */
    data class Invalid(val reason: String) : Frame()
}

object Frames {

    /** Nu arunca exceptii: orice sir de octeti da un [Frame]. */
    fun decode(b: ByteArray): Frame {
        if (b.isEmpty()) return Frame.Invalid("cadru gol")
        return when (b[0].u) {
            OP_MEMBERS -> decodeMembers(b)
            OP_ERROR ->
                if (b.size < 2) Frame.Invalid("0x82 fara cod (${b.size} B)")
                else Frame.Error(b[1].u)
            else -> Frame.Invalid("opcode necunoscut 0x%02X (%d B)".format(b[0].u, b.size))
        }
    }

    private fun decodeMembers(b: ByteArray): Frame {
        if (b.size < MEMBERS_HEADER_LEN) return Frame.Invalid("0x81 prea scurt (${b.size} B)")
        val bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        bb.get()
        val part = bb.get().u
        val last = bb.get().u == 1
        val focusSec = bb.short.toInt() and 0xFFFF
        val n = bb.get().u
        val entries = ArrayList<Entry>(n)
        var problem: String? = null
        for (i in 0 until n) {
            if (bb.remaining() < ENTRY_HEADER_LEN) {
                problem = "trunchiat: declara $n intrari, citite $i (${b.size} B)"
                break
            }
            val mid = bb.int
            val age = bb.short.toInt() and 0xFFFF
            val rawLen = bb.get().u
            val len = rawLen and LEN_MASK
            if (bb.remaining() < len) {
                problem = "trunchiat: intrarea $i declara $len B, raman ${bb.remaining()} (${b.size} B)"
                break
            }
            val blob = ByteArray(len).also { bb.get(it) }
            entries += Entry(mid, age, relay = rawLen and RELAY_BIT != 0, blob = blob)
        }
        if (problem == null && bb.hasRemaining()) {
            problem = "${bb.remaining()} B in plus dupa $n intrari"
        }
        return Frame.MembersPart(part, last, focusSec, entries, problem)
    }
}

internal val Byte.u: Int get() = toInt() and 0xFF
