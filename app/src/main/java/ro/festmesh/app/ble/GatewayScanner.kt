package ro.festmesh.app.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import ro.festmesh.app.protocol.GATEWAY_POSITION_UUID
import ro.festmesh.app.protocol.GatewayAdvert
import ro.festmesh.app.protocol.GatewayPosition
import ro.festmesh.app.protocol.MANUF_ID
import ro.festmesh.app.service.ScanStartLimiter

/**
 * Scanarea dupa gateway-uri (UUID NUS), ca in aplicatia de test.
 * Doar anunturile cu exact 4 B dupa FF FF sunt gateway-uri (GatewayAdvert); semnalele telefoanelor (0xFB) se ignora.
 * Callback-urile ajung pe firul principal.
 */
@SuppressLint("MissingPermission")
class GatewayScanner(
    context: Context,
    private val onAdvert: (device: BluetoothDevice, advert: GatewayAdvert, rssi: Int, name: String?, position: GatewayPosition?) -> Unit,
    private val log: (String) -> Unit,
) {
    private val adapter: BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    private val ui = Handler(Looper.getMainLooper())
    private var scanner: BluetoothLeScanner? = null

    private companion object {
        val POSITION_UUID: ParcelUuid = ParcelUuid.fromString(GATEWAY_POSITION_UUID)
    }

    val limiter = ScanStartLimiter()
    var isScanning = false
        private set
    var startedAtMs = 0L
        private set

    private val callback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            ui.post { handle(result) }
        }

        override fun onBatchScanResults(results: MutableList<ScanResult>) {
            ui.post { results.forEach { handle(it) } }
        }

        override fun onScanFailed(errorCode: Int) {
            ui.post { isScanning = false; log("scanare esuata: cod $errorCode") }
        }
    }

    private fun handle(r: ScanResult) {
        if (!isScanning) return
        // Android intoarce datele fara ID-ul de companie; GatewayAdvert.parse il vrea in fata
        val md = r.scanRecord?.getManufacturerSpecificData(MANUF_ID) ?: return
        val advert = GatewayAdvert.parse(byteArrayOf(0xFF.toByte(), 0xFF.toByte()) + md) ?: return
        // pozitia vine in scan response (scanare activa); un pachet fara ea nu sterge pozitia deja stiuta
        val position = GatewayPosition.parse(r.scanRecord?.getServiceData(POSITION_UUID))
        onAdvert(r.device, advert, r.rssi, r.scanRecord?.deviceName, position)
    }

    /**
     * Porneste scanarea daca nu ruleaza deja. false = nu s-a putut (Bluetooth oprit, limita de 5 porniri in 30 s
     * atinsa, lipsa permisiunii); vezi [ScanStartLimiter.msUntilSlot].
     */
    fun start(nowMs: Long): Boolean {
        if (isScanning) return true
        if (!limiter.canStart(nowMs)) return false
        val s = adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner ?: return false
        val filters = listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(NusExchange.NUS)).build())
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .setReportDelay(0)
            .build()
        try {
            s.startScan(filters, settings, callback)
        } catch (e: Exception) {
            log("scanarea nu a pornit: ${e.message}")
            return false
        }
        limiter.recordStart(nowMs)
        scanner = s
        isScanning = true
        startedAtMs = nowMs
        return true
    }

    fun stop() {
        if (!isScanning) return
        try { scanner?.stopScan(callback) } catch (_: Exception) {}
        isScanning = false
    }
}
