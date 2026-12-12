package ro.festmesh.ble

import android.bluetooth.BluetoothDevice

/** Un gateway vazut la scanare, cu masuratorile folosite la alegere. */
class Gateway(var device: BluetoothDevice, val addr: String) {
    var id = 0
    var name = ""
    var txPower = 0 // dBm la 1 m, din reclama
    var load = 0    // cereri/minut, din reclama

    /** (timp ms, RSSI) din ultimele 15 s. */
    val samples = ArrayDeque<Pair<Long, Int>>()

    /** RSSI-urile din fereastra ultimei scanari. */
    var win = listOf<Int>()
    var score = Double.NaN
    var fails = 0.0
    var rate = Double.NaN // reclame/s, mediat exponential intre scanari

    fun label(): String = name.ifEmpty { "GW-%04X".format(id) }
}
