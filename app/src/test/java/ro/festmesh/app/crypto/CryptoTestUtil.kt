package ro.festmesh.app.crypto

fun unhex(s: String): ByteArray {
    val c = s.replace(" ", "").replace("|", "")
    return ByteArray(c.length / 2) { c.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}

fun ByteArray.hexLower(): String = joinToString("") { "%02x".format(it) }

/** Cheia 00 01 02 … 1F, folosita pentru vectorii fixi. */
val KEY_0_31: ByteArray = ByteArray(32) { it.toByte() }
