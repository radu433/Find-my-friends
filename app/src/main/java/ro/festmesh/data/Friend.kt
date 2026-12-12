package ro.festmesh.data

import ro.festmesh.protocol.LocationBlob

/**
 * Un prieten din ultimul raspuns 0x81.
 * ageSec = de cate secunde avea gateway-ul datele lui; receivedAt = cand le-am primit noi (ms).
 */
class Friend(val mid: Int, val ageSec: Int, val blob: ByteArray, val receivedAt: Long) {

    /** Vechimea datelor acum, in secunde. */
    fun ageNow(now: Long = System.currentTimeMillis()): Long = ageSec + (now - receivedAt) / 1000

    /** Locatia din blob, sau null daca blob-ul nu e in formatul de locatie. */
    val location: LocationBlob? get() = LocationBlob.decode(blob)
}
