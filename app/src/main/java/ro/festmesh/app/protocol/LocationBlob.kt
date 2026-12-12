package ro.festmesh.app.protocol

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Locatia in clar (inainte de criptare, R3):
 * `mid(4) | lat(int32, grade×1e7) | lon(int32, grade×1e7) | timestamp(uint32, s Unix) | precizie(uint16, m)` = 18 B.
 * Formatul vechi are 16 B (fara precizie).
 */
data class LocationBlob(
    val mid: Int,
    val lat: Double,
    val lon: Double,
    /** Secunde Unix, 0..0xFFFFFFFF (uint32: merge si dupa 2038). */
    val timestampSec: Long,
    /** Metri; null = necunoscuta (fara locatie reala, pozitie simulata, fara hasAccuracy()). */
    val accuracyM: Int?,
) {
    init {
        require(lat in -90.0..90.0) { "lat $lat in afara [-90, 90]" }
        require(lon in -180.0..180.0) { "lon $lon in afara [-180, 180]" }
        require(timestampSec in 0..0xFFFF_FFFFL) { "timestamp $timestampSec nu incape in uint32" }
    }

    /** 18 B. Precizia: null -> 0xFFFF, altfel plafonata la [0, 0xFFFE]. lat/lon rotunjite ca in MainActivity. */
    fun encode(): ByteArray =
        ByteBuffer.allocate(LEN).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(mid)
            .putInt(Math.round(lat * 1e7).toInt())
            .putInt(Math.round(lon * 1e7).toInt())
            .putInt(timestampSec.toInt())
            .putShort((accuracyM?.coerceIn(0, ACC_MAX) ?: ACC_UNKNOWN).toShort())
            .array()

    companion object {
        const val LEN = 18
        const val LEN_OLD = 16
        const val ACC_UNKNOWN = 0xFFFF
        const val ACC_MAX = 0xFFFE

        /** 16 B (accuracyM = null) sau 18 B; orice alta lungime -> null. */
        fun decode(b: ByteArray): LocationBlob? {
            if (b.size != LEN && b.size != LEN_OLD) return null
            val bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
            val mid = bb.int
            val lat = bb.int / 1e7
            val lon = bb.int / 1e7
            val ts = bb.int.toLong() and 0xFFFF_FFFFL
            val acc = if (b.size == LEN) (bb.short.toInt() and 0xFFFF).takeIf { it != ACC_UNKNOWN } else null
            // lat/lon din octeti pot iesi din interval doar daca blob-ul e corupt
            if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
            return LocationBlob(mid, lat, lon, ts, acc)
        }
    }
}
