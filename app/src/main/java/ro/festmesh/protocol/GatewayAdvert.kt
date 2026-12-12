package ro.festmesh.protocol

/**
 * Datele de producator din reclama BLE a unui gateway:
 *   FF FF | id(u16) | putere_dBm(int8, la 1 m) | incarcare(u8, cereri/minut)
 * Android scoate deja primii 2 octeti (FF FF, id-ul de producator); parse() primeste restul.
 */
class GatewayAdvert(val id: Int, val txPower: Int, val load: Int) {
    companion object {
        const val MANUF_ID = 0xFFFF

        fun parse(md: ByteArray): GatewayAdvert? {
            if (md.size < 4) return null
            val id = (md[0].toInt() and 0xFF) or ((md[1].toInt() and 0xFF) shl 8)
            val txPower = md[2].toInt() // int8 cu semn
            val load = md[3].toInt() and 0xFF
            return GatewayAdvert(id, txPower, load)
        }
    }
}
