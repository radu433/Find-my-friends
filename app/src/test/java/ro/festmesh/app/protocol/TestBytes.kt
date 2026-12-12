package ro.festmesh.app.protocol

/** "01 0A ff" -> octeti; spatiile si | se ignora. */
fun hex(s: String): ByteArray {
    val c = s.replace(" ", "").replace("|", "")
    require(c.length % 2 == 0) { "hex impar: $s" }
    return ByteArray(c.length / 2) { c.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}

fun ByteArray.toHex(): String = joinToString("") { "%02X".format(it) }

/** Construieste o intrare 0x81 (little endian). */
fun entryBytes(mid: Int, ageSec: Int, blob: ByteArray, relay: Boolean = false): ByteArray {
    val len = blob.size or (if (relay) RELAY_BIT else 0)
    return byteArrayOf(
        mid.toByte(), (mid shr 8).toByte(), (mid shr 16).toByte(), (mid shr 24).toByte(),
        ageSec.toByte(), (ageSec shr 8).toByte(),
        len.toByte(),
    ) + blob
}

/** Construieste un cadru 0x81 complet din intrari deja codificate. */
fun membersFrame(part: Int, last: Boolean, focusSec: Int, entries: List<ByteArray>): ByteArray =
    byteArrayOf(
        OP_MEMBERS.toByte(), part.toByte(), (if (last) 1 else 0).toByte(),
        focusSec.toByte(), (focusSec shr 8).toByte(), entries.size.toByte(),
    ) + entries.fold(ByteArray(0)) { acc, e -> acc + e }
