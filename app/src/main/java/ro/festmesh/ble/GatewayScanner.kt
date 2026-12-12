package ro.festmesh.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.ParcelUuid
import ro.festmesh.protocol.GatewayAdvert

/**
 * Scaneaza reclamele gateway-urilor (serviciul NUS + datele de producator) si tine
 * masuratorile fiecaruia. Totul ruleaza pe firul principal (`ui`).
 */
@SuppressLint("MissingPermission")
class GatewayScanner(context: Context, private val ui: Handler, private val log: (String) -> Unit) {

    private val adapter = context.applicationContext.getSystemService(BluetoothManager::class.java)?.adapter
    private var scanner: BluetoothLeScanner? = null
    private val starts = ArrayDeque<Long>()

    /** Toate gateway-urile vazute vreodata, dupa adresa. */
    val gateways = HashMap<String, Gateway>()

    var scanning = false
        private set

    /** Cand a pornit scanarea curenta (ms). */
    var scanSince = 0L
        private set

    /**
     * Porniri de scanare in ultimele 30 s. Android ignora in tacere a 6-a pornire in 30 s, asa ca
     * ciclul nu mai opreste scanarea cand se apropie de limita. Se numara la citire: numarate doar
     * la pornire, o scanare lasata o data pornita ramanea pornita pentru totdeauna.
     */
    val recentStarts: Int
        get() {
            val now = System.currentTimeMillis()
            while (starts.isNotEmpty() && now - starts.first() > 30_000) starts.removeFirst()
            return starts.size
        }

    private val callback = object : ScanCallback() {
        override fun onScanResult(type: Int, r: ScanResult) {
            ui.post { onResult(r) }
        }

        override fun onBatchScanResults(rs: MutableList<ScanResult>) {
            ui.post { rs.forEach { onResult(it) } }
        }

        override fun onScanFailed(code: Int) {
            ui.post { log("scanare esuata: cod $code") }
        }
    }

    fun start() {
        if (scanning) return
        scanner = adapter?.bluetoothLeScanner ?: run { log("scanner indisponibil"); return }
        val filters = listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(Nus.SERVICE)).build())
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .setReportDelay(0)
            .build()
        scanner?.startScan(filters, settings, callback)
        val now = System.currentTimeMillis()
        starts.addLast(now)
        while (starts.isNotEmpty() && now - starts.first() > 30_000) starts.removeFirst()
        scanning = true
        scanSince = now
    }

    fun stop() {
        if (!scanning) return
        try {
            scanner?.stopScan(callback)
        } catch (_: Exception) {
        }
        scanning = false
    }

    private fun onResult(r: ScanResult) {
        val rec = r.scanRecord ?: return
        val adv = rec.getManufacturerSpecificData(GatewayAdvert.MANUF_ID)?.let { GatewayAdvert.parse(it) } ?: return
        val now = System.currentTimeMillis()
        val g = gateways.getOrPut(r.device.address) { Gateway(r.device, r.device.address) }
        g.device = r.device
        g.id = adv.id
        g.txPower = adv.txPower
        g.load = adv.load
        rec.deviceName?.let { if (it.isNotBlank()) g.name = it.trim() }
        g.samples.addLast(now to r.rssi)
        while (g.samples.isNotEmpty() && now - g.samples.first().first > 15_000) g.samples.removeFirst()
    }
}
