package ro.festmesh.protocol

/** Octetii in hex, pentru log-uri: 0A1BFF… */
fun ByteArray.toHex(): String = joinToString("") { "%02X".format(it) }

/** Un mid (id de membru, 4 B) in forma afisata peste tot: 8 cifre hex. */
fun Int.toMidHex(): String = "%08X".format(this)
