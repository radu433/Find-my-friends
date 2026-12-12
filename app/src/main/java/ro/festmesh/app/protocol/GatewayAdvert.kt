package ro.festmesh.app.protocol

/**
 * Manufacturer data din anuntul unui gateway: `FF FF | id(2) | putere_dBm(int8) | incarcare(uint8)` = exact 6 B.
 * Primii 2 octeti sunt ID-ul de companie (0xFFFF, little endian).
 */
data class GatewayAdvert(
    val id: Int,
    /** Puterea de emisie anuntata, dBm (cu semn). */
    val txPowerDbm: Int,
    /** Cereri/minut, plafonat la 255. */
    val load: Int,
) {
    companion object {
        const val LEN = 6

        /**
         * [manufacturerData] = octetii AD de tip 0xFF, **inclusiv** ID-ul de companie.
         * Lungime diferita de 6 B sau alt ID de companie -> null
         * (ex. viitorul semnal al telefoanelor, `FF FF | 0xFB | gid(8) | mid(4)` = 15 B).
         */
        fun parse(manufacturerData: ByteArray): GatewayAdvert? {
            val m = manufacturerData
            if (m.size != LEN) return null
            if ((m[0].u or (m[1].u shl 8)) != MANUF_ID) return null
            return GatewayAdvert(
                id = m[2].u or (m[3].u shl 8),
                txPowerDbm = m[4].toInt(),
                load = m[5].u,
            )
        }
    }
}
