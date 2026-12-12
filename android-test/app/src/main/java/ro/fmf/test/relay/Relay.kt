// Interfata releelor pentru serviciul lui Radu (si pentru ecranul de debug).
// Vezi README.md din acest folder pentru cum se leaga in ciclul normal.

package ro.fmf.test.relay

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.content.Context
import android.os.Build

@SuppressLint("MissingPermission")
class Relay(context: Context, private val log: (String) -> Unit = {}) {

    /** Ce am auzit in ultimele ~2 min. */
    val store = ObservationStore()

    private val adapter: BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter

    @Volatile var isAdvertising = false
        private set

    /** Observatiile puse in ultima cerere 0x03, asteptand 0x83. */
    @Volatile private var pending: List<Observation> = emptyList()

    // -------------------------------------------------------------------
    // (1) Emitatorul: semnalul meu, ca alte telefoane sa ma raporteze

    private val advCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(s: AdvertiseSettings) {
            isAdvertising = true
            log("semnal pornit")
        }
        override fun onStartFailure(code: Int) {
            isAdvertising = false
            log("semnalul NU a pornit: " + when (code) {
                AdvertiseCallback.ADVERTISE_FAILED_DATA_TOO_LARGE -> "date prea mari"
                AdvertiseCallback.ADVERTISE_FAILED_TOO_MANY_ADVERTISERS -> "prea multe semnale active pe telefon"
                AdvertiseCallback.ADVERTISE_FAILED_ALREADY_STARTED -> "deja pornit"
                AdvertiseCallback.ADVERTISE_FAILED_INTERNAL_ERROR -> "eroare interna Bluetooth"
                AdvertiseCallback.ADVERTISE_FAILED_FEATURE_UNSUPPORTED -> "telefonul nu suporta advertising BLE"
                else -> "cod $code"
            })
        }
    }

    /**
     * Porneste semnalul `FF FF | 0xFB | gid(8) | mid(4)`: neconectabil, fara nume, fara putere TX,
     * ADVERTISE_MODE_BALANCED (~250 ms), TX_POWER_HIGH. Merge pana la [stopSignal].
     * Trebuie BLUETOOTH_ADVERTISE pe Android 12+. Intoarce false daca nu s-a putut cere pornirea.
     */
    fun startSignal(gid: ByteArray, mid: Int): Boolean {
        store.ignoreSelf(gid, mid)
        val adv = adapter?.takeIf { it.isEnabled }?.bluetoothLeAdvertiser
            ?: run { log("advertising indisponibil (Bluetooth oprit sau nesuportat)"); return false }
        stopSignal()
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_BALANCED)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
            .setConnectable(false)
            .setTimeout(0)
            .build()
        val data = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .setIncludeTxPowerLevel(false)
            .addManufacturerData(RelayProtocol.COMPANY_ID, PhoneSignal.encode(gid, mid))
            .build()
        return try {
            adv.startAdvertising(settings, data, advCallback)
            true
        } catch (e: SecurityException) {
            log("lipseste permisiunea BLUETOOTH_ADVERTISE"); false
        }
    }

    fun stopSignal() {
        try { adapter?.bluetoothLeAdvertiser?.stopAdvertising(advCallback) } catch (_: Exception) {}
        isAdvertising = false
    }

    // -------------------------------------------------------------------
    // (2) Ascultatorul: recunoaste semnalele 0xFB din scanare

    /**
     * Filtru de adaugat LANGA filtrul NUS din scanarea existenta (filtrele se combina cu SAU).
     * Asa nu e nevoie de o a doua scanare (Android: max 5 porniri de scanare in 30 s).
     */
    fun scanFilter(): ScanFilter = ScanFilter.Builder()
        .setManufacturerData(RelayProtocol.COMPANY_ID,
            byteArrayOf(RelayProtocol.PHONE_MARK), byteArrayOf(0xFF.toByte()))
        .build()

    /**
     * De apelat pentru FIECARE rezultat de scanare. Intoarce true daca era semnal de telefon
     * (atunci nu e gateway si poate fi ignorat mai departe).
     */
    fun onScanResult(r: ScanResult, nowMs: Long = System.currentTimeMillis()): Boolean {
        val md = r.scanRecord?.getManufacturerSpecificData(RelayProtocol.COMPANY_ID) ?: return false
        val id = PhoneSignal.parse(md) ?: return false
        store.record(id.gid, id.mid, r.rssi, nowMs)
        return true
    }

    // -------------------------------------------------------------------
    // (3) + (4) Ce trimit la ciclul urmator, codat ca 0x03 SIGHT

    /** Cel mult 3 observatii pentru ciclul urmator (fara sa le scoata din lista). */
    fun nextObservations(nowMs: Long = System.currentTimeMillis()): List<Observation> = store.pick(nowMs)

    /**
     * Cererea 0x03 de scris pe RX in aceeasi conexiune, DUPA raspunsul la 0x01 LOC.
     * relayBlob = locatia mea (acelasi blob ca in 0x01). null = n-am nimic de raportat.
     */
    fun buildSightRequest(relayBlob: ByteArray, nowMs: Long = System.currentTimeMillis()): ByteArray? {
        val picked = store.pick(nowMs)
        if (picked.isEmpty()) { pending = emptyList(); return null }
        pending = picked
        return SightCodec.encodeRequest(picked, nowMs, relayBlob)
    }

    /**
     * De apelat cu cadrul primit dupa 0x03. Daca e 0x83, observatiile trimise ies din lista
     * si intoarce cate a acceptat gateway-ul; altfel null (raman pentru ciclul urmator).
     */
    fun onSightResponse(frame: ByteArray): Int? {
        val accepted = SightCodec.decodeResponse(frame) ?: return null
        store.markSent(pending)
        pending = emptyList()
        return accepted
    }

    companion object {
        /** Permisiunile de cerut la rulare pentru relee. */
        fun requiredPermissions(): Array<String> =
            if (Build.VERSION.SDK_INT >= 31) arrayOf(
                Manifest.permission.BLUETOOTH_ADVERTISE,
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT)
            else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }
}
