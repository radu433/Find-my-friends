package ro.festmesh.protocol

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Blob-ul cu locatia, opac pentru gateway (formatul C2, toate little endian):
 *   mid(4) | lat(int32, grade×1e7) | lon(int32, grade×1e7) | ts(uint32, secunde Unix) | precizie(uint16, m)
 *   = 18 B
 *
 * Formatul vechi avea doar primii 16 B; decode() il accepta in continuare, cu precizia necunoscuta.
 * Campurile noi se adauga doar la coada: decode() citeste ce cunoaste si ignora restul.
 */
class LocationBlob(
    val mid: Int,
    val lat: Double,
    val lon: Double,
    val ts: Long,
    /** Precizia in metri (0..[ACC_MAX]); null = necunoscuta (fara GPS, pozitie simulata, format vechi). */
    val accuracyM: Int? = null,
) {

    fun encode(): ByteArray = ByteBuffer.allocate(SIZE).order(ByteOrder.LITTLE_ENDIAN)
        .putInt(mid)
        .putInt(Math.round(lat * 1e7).toInt())
        .putInt(Math.round(lon * 1e7).toInt())
        .putInt(ts.toInt())
        .putShort((accuracyM?.coerceIn(0, ACC_MAX) ?: ACC_UNKNOWN).toShort())
        .array()

    companion object {
        /** Formatul de acum (C2). */
        const val SIZE = 18

        /** Formatul vechi, fara precizie. */
        const val SIZE_OLD = 16

        /** Valoarea de pe fir pentru „precizie necunoscuta”. */
        const val ACC_UNKNOWN = 0xFFFF

        /** Precizia maxima transmisa; una mai mare se plafoneaza aici, nu se da peste cap. */
        const val ACC_MAX = 0xFFFE

        fun decode(b: ByteArray): LocationBlob? {
            if (b.size < SIZE_OLD) return null
            val bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
            val mid = bb.int
            val lat = bb.int / 1e7
            val lon = bb.int / 1e7
            val ts = bb.int.toLong() and 0xFFFFFFFFL
            val acc = if (b.size >= SIZE) bb.short.toInt() and 0xFFFF else ACC_UNKNOWN
            return LocationBlob(mid, lat, lon, ts, if (acc == ACC_UNKNOWN) null else acc)
        }

        /**
         * Precizia de trimis, din Location.getAccuracy(): rotunjita in sus la metri si plafonata la
         * [ACC_MAX]; null (necunoscuta) daca lipseste sau nu e un numar.
         */
        fun accuracyOf(meters: Float?): Int? {
            if (meters == null || meters.isNaN()) return null
            return Math.ceil(meters.toDouble()).toInt().coerceIn(0, ACC_MAX)
        }
    }
}
