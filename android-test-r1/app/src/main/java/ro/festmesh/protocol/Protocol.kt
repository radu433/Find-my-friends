package ro.festmesh.protocol

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Protocolul binar telefon ↔ gateway, peste Nordic UART Service (festmesh/CLAUDE.md).
 * Totul little endian. Fara cod Android, deci se poate testa pe JVM (R2).
 *
 *   0x01 LOC     telefon → gw : 0x01 | gid(8) | mid(4) | blob(0–48)
 *   0x02 FOCUS   telefon → gw : 0x02 | gid(8) | mid(4) | tinta(4)                 (exact 17 B)
 *   0x81 MEMBRI  gw → telefon : 0x81 | parte | ultim | focusSec(u16) | n | n × { mid(4) | varsta_s(u16) | len | blob }
 *   0x82 EROARE  gw → telefon : 0x82 | cod
 */
object Protocol {
    const val OP_LOC = 0x01
    const val OP_FOCUS = 0x02
    const val OP_MEMBERS = 0x81
    const val OP_ERR = 0x82

    const val GID_LEN = 8
    const val MAX_BLOB = 48
    const val FOCUS_LEN = 17
    private const val MEMBERS_HEADER = 6 // op, parte, ultim, focusSec(2), n
    private const val MEMBER_HEADER = 7  // mid(4), varsta(2), len

    const val ERR_HOME_UNREACHABLE = 1
    const val ERR_HOME_TIMEOUT = 2
    const val ERR_BAD_FRAME = 3
    const val ERR_BUSY = 4

    private val ERR_TEXT = mapOf(
        ERR_HOME_UNREACHABLE to "casa grupului e inaccesibila",
        ERR_HOME_TIMEOUT to "casa n-a raspuns in 3 s",
        ERR_BAD_FRAME to "cadru invalid",
        ERR_BUSY to "gateway ocupat",
    )

    fun errorText(code: Int): String = ERR_TEXT[code] ?: "cod necunoscut"

    /** Cererea 0x01: „asta e locatia mea, da-mi membrii grupului”. */
    fun loc(gid: ByteArray, mid: Int, blob: ByteArray): ByteArray {
        require(gid.size == GID_LEN) { "gid trebuie sa aiba $GID_LEN B" }
        require(blob.size <= MAX_BLOB) { "blob de ${blob.size} B, maximul e $MAX_BLOB" }
        return le(1 + GID_LEN + 4 + blob.size)
            .put(OP_LOC.toByte()).put(gid).putInt(mid).put(blob).array()
    }

    /** Cererea 0x02: „urmaresc membrul `target` 2 minute”. */
    fun focus(gid: ByteArray, mid: Int, target: Int): ByteArray {
        require(gid.size == GID_LEN) { "gid trebuie sa aiba $GID_LEN B" }
        return le(FOCUS_LEN).put(OP_FOCUS.toByte()).put(gid).putInt(mid).putInt(target).array()
    }

    fun opcode(frame: ByteArray): Int = if (frame.isEmpty()) -1 else frame[0].u

    /** Citeste un cadru primit de la gateway (o notificare pe TX). */
    fun parse(frame: ByteArray): Frame {
        val op = opcode(frame)
        return when (op) {
            OP_MEMBERS -> {
                if (frame.size < MEMBERS_HEADER) return Frame.TooShort(op)
                val bb = ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN)
                bb.get()
                val part = bb.get().u
                val last = bb.get().u == 1
                val focusSec = bb.short.toInt() and 0xFFFF
                val n = bb.get().u
                val members = ArrayList<Member>(n)
                for (i in 0 until n) {
                    if (bb.remaining() < MEMBER_HEADER) break
                    val mid = bb.int
                    val age = bb.short.toInt() and 0xFFFF
                    val len = bb.get().u
                    if (bb.remaining() < len) break
                    val blob = ByteArray(len).also { bb.get(it) }
                    members += Member(mid, age, blob)
                }
                Frame.Members(part, last, focusSec, n, members)
            }
            OP_ERR -> Frame.Error(if (frame.size > 1) frame[1].u else 0)
            else -> Frame.Unknown(op)
        }
    }

    private fun le(size: Int) = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
    private val Byte.u get() = toInt() and 0xFF
}

/** Un cadru primit de la gateway. */
sealed interface Frame {
    /** O parte din lista membrilor. `declared` = cati anunta cadrul; `members` = cati s-au putut citi. */
    class Members(
        val part: Int,
        val last: Boolean,
        val focusSec: Int,
        val declared: Int,
        val members: List<Member>,
    ) : Frame

    class Error(val code: Int) : Frame {
        val text: String get() = Protocol.errorText(code)
    }

    /** Cadru 0x81 mai scurt decat antetul. */
    class TooShort(val opcode: Int) : Frame

    class Unknown(val opcode: Int) : Frame
}

/** Un membru din 0x81: `ageSec` = de cate secunde are gateway-ul datele lui. */
class Member(val mid: Int, val ageSec: Int, val blob: ByteArray)
