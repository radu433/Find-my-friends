package ro.festmesh.app.protocol

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Cadrele scrise de telefon pe caracteristica RX (6e400002-…). */
object Requests {

    /**
     * `0x01 | gid(8) | mid(4) | blob(0–48)` = 13 + blob.size octeti.
     * @throws IllegalArgumentException daca gid nu are 8 B sau blob are peste 48 B.
     */
    fun encodeLoc(gid: ByteArray, mid: Int, blob: ByteArray): ByteArray {
        requireGid(gid)
        require(blob.size <= MAX_BLOB) { "blob de ${blob.size} B, maxim $MAX_BLOB B" }
        return ByteBuffer.allocate(LOC_HEADER_LEN + blob.size).order(ByteOrder.LITTLE_ENDIAN)
            .put(OP_LOC.toByte()).put(gid).putInt(mid).put(blob).array()
    }

    /**
     * `0x02 | gid(8) | mid(4) | mid_prieten(4)` = exact 17 B. Locatia proprie nu se trimite.
     * @throws IllegalArgumentException daca gid nu are 8 B.
     */
    fun encodeFocus(gid: ByteArray, mid: Int, friendMid: Int): ByteArray {
        requireGid(gid)
        return ByteBuffer.allocate(FOCUS_LEN).order(ByteOrder.LITTLE_ENDIAN)
            .put(OP_FOCUS.toByte()).put(gid).putInt(mid).putInt(friendMid).array()
    }

    private fun requireGid(gid: ByteArray) =
        require(gid.size == GID_LEN) { "gid de ${gid.size} B, trebuie exact $GID_LEN B" }
}
