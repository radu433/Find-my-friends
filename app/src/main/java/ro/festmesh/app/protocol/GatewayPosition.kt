package ro.festmesh.app.protocol

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pozitia unui gateway, din scan response: service data UUID16 0xFFF0 ([GATEWAY_POSITION_UUID]), 10 B, little endian:
 * `lat(int32, grade×1e7) | lon(int32, grade×1e7) | h(uint8, decimetri) | versiune_harta(uint8)`.
 * Se seteaza o data, la montare, cu comanda `P <lat> <lon> [h_m]` (firmware, salvata in NVS); lipseste daca nu e setata.
 */
data class GatewayPosition(
    /** Grade WGS84. */
    val lat: Double,
    val lon: Double,
    /** Inaltimea placii fata de podea, in metri (0..25,5). */
    val heightM: Double,
    /** Versiunea hartii (`M <n>` in firmware): se schimba cand gateway-urile sunt mutate. */
    val mapVersion: Int,
) {
    companion object {
        const val LEN = 10

        /**
         * [serviceData] = ce intoarce ScanRecord.getServiceData(0xFFF0). null daca lipseste, are sub 10 B,
         * coordonatele sunt in afara intervalului sau sunt (0, 0) (pozitie nesetata).
         */
        fun parse(serviceData: ByteArray?): GatewayPosition? {
            if (serviceData == null || serviceData.size < LEN) return null
            val bb = ByteBuffer.wrap(serviceData).order(ByteOrder.LITTLE_ENDIAN)
            val latE7 = bb.int
            val lonE7 = bb.int
            if (latE7 == 0 && lonE7 == 0) return null
            val lat = latE7 / 1e7
            val lon = lonE7 / 1e7
            if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
            return GatewayPosition(lat, lon, heightM = bb.get().u / 10.0, mapVersion = bb.get().u)
        }
    }
}
