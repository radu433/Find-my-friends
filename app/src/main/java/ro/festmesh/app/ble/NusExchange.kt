package ro.festmesh.app.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.UUID
import ro.festmesh.app.protocol.Entry
import ro.festmesh.app.protocol.Frame
import ro.festmesh.app.protocol.Frames
import ro.festmesh.app.protocol.MembersAssembler
import ro.festmesh.app.service.CycleRules

/** Cum s-a terminat un schimb cu un gateway. */
sealed class ExchangeResult {
    /** Toate partile 0x81 pana la ultim = 1. */
    class Members(val entries: List<Entry>, val focusSec: Int, val problems: List<String>, val exchangeMs: Long) :
        ExchangeResult()

    /** 0x82. */
    class GatewayError(val error: Frame.Error) : ExchangeResult()

    /**
     * Conectare esuata, timeout, conexiune inchisa inainte de raspuns. Gateway-ul e de vina.
     * [gattStatus] = statusul din onConnectionStateChange, daca asa s-a terminat (133 = GATT_ERROR).
     */
    class Failed(
        val reason: String,
        val whileConnecting: Boolean,
        val gattStatus: Int? = null,
        /** Conectat, dar fara serviciul NUS nici dupa golirea cache-ului GATT: nu e (acum) un gateway FestMesh. */
        val noNus: Boolean = false,
    ) : ExchangeResult()
}

/**
 * O conexiune scurta, ca in aplicatia de test: conectare -> MTU 247 -> servicii -> notificari pe TX ->
 * cererea pe RX -> parti 0x81 adunate cu MembersAssembler (sau 0x82) -> deconectare.
 * Timeout 6 s pana la notificari, 4 s de la scriere pana la raspuns complet. [onDone] se apeleaza o singura data,
 * pe firul principal.
 */
@SuppressLint("MissingPermission")
class NusExchange(
    private val context: Context,
    private val device: BluetoothDevice,
    private val request: ByteArray,
    private val log: (String) -> Unit,
    private val onDone: (ExchangeResult) -> Unit,
) {
    companion object {
        val NUS: UUID = UUID.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9e")
        val RX: UUID = UUID.fromString("6e400002-b5a3-f393-e0a9-e50e24dcca9e")   // telefon -> gateway
        val TX: UUID = UUID.fromString("6e400003-b5a3-f393-e0a9-e50e24dcca9e")   // gateway -> telefon
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        const val MTU = 247
        /** close() la ~600 ms dupa disconnect(), ca in aplicatia de test (unele telefoane se blocheaza altfel). */
        private const val CLOSE_DELAY_MS = 600L
        /** Pauza intre golirea cache-ului GATT si noua cautare de servicii. */
        private const val CACHE_REFRESH_DELAY_MS = 300L

        /**
         * BluetoothGatt.refresh() e ascunsa (nu e in SDK), dar e folosita de bibliotecile BLE consacrate (Nordic)
         * exact pentru cache-ul de servicii ramas de la alt firmware. false daca sistemul n-o permite.
         */
        private fun refreshGattCache(g: BluetoothGatt): Boolean = try {
            g.javaClass.getMethod("refresh").invoke(g) as? Boolean ?: false
        } catch (_: Exception) {
            false
        }
    }

    private val ui = Handler(Looper.getMainLooper())
    private var gatt: BluetoothGatt? = null
    private var rx: BluetoothGattCharacteristic? = null
    private var waitingResponse = false
    private var finished = false
    /** Am golit deja o data cache-ul GATT in acest schimb. */
    private var cacheRefreshed = false
    private var startedAt = 0L
    private val assembler = MembersAssembler()

    private val connectTimeout = Runnable {
        finish(ExchangeResult.Failed("timeout la conectare (${CycleRules.CONNECT_TIMEOUT_MS} ms)", true))
    }
    private val responseTimeout = Runnable {
        finish(ExchangeResult.Failed("niciun raspuns complet in ${CycleRules.RESP_TIMEOUT_MS} ms", false))
    }

    fun begin() {
        startedAt = System.currentTimeMillis()
        val g = try {
            device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
        } catch (e: SecurityException) {
            finish(ExchangeResult.Failed("lipseste permisiunea BLUETOOTH_CONNECT", true)); return
        }
        if (g == null) { finish(ExchangeResult.Failed("connectGatt a intors null", true)); return }
        gatt = g
        ui.postDelayed(connectTimeout, CycleRules.CONNECT_TIMEOUT_MS)
    }

    /** Opreste schimbul fara sa mai apeleze onDone (STOP). */
    fun cancel() {
        finished = true
        cleanup()
    }

    private fun finish(r: ExchangeResult) {
        if (finished) return
        finished = true
        cleanup()
        onDone(r)
    }

    private fun cleanup() {
        ui.removeCallbacks(connectTimeout)
        ui.removeCallbacks(responseTimeout)
        val g = gatt ?: return
        gatt = null
        rx = null
        try { g.disconnect() } catch (_: Exception) {}
        ui.postDelayed({ try { g.close() } catch (_: Exception) {} }, CLOSE_DELAY_MS)
    }

    private fun active(g: BluetoothGatt) = !finished && g == gatt

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            ui.post {
                if (!active(g)) return@post
                if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                    g.requestMtu(MTU)
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    finish(
                        if (waitingResponse) ExchangeResult.Failed("gateway-ul a inchis conexiunea inainte de raspuns", false, status)
                        else ExchangeResult.Failed("conectare esuata (status $status)", true, status)
                    )
                }
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            ui.post {
                if (!active(g)) return@post
                if (mtu < 64) log("atentie: MTU $mtu, raspunsurile lungi vor fi taiate")
                g.discoverServices()
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            ui.post {
                if (!active(g)) return@post
                val svc = g.getService(NUS)
                val tx = svc?.getCharacteristic(TX)
                rx = svc?.getCharacteristic(RX)
                if (tx == null || rx == null) {
                    val found = g.services.joinToString { it.uuid.toString().substring(0, 8) }.ifEmpty { "niciunul" }
                    if (!cacheRefreshed) {
                        // Telefonul poate tine minte serviciile vechi ale unei placi (ex. S23 asociat pe 9.12 cu
                        // firmware-ul vechi „FMF-GW2” al lui 46E8): golim o data cache-ul si cautam din nou.
                        cacheRefreshed = true
                        val ok = refreshGattCache(g)
                        log("NUS lipseste (servicii: $found): golesc cache-ul GATT (${if (ok) "ok" else "nu se poate"}) si caut din nou")
                        if (ok) {
                            ui.postDelayed({ if (active(g)) g.discoverServices() }, CACHE_REFRESH_DELAY_MS)
                            return@post
                        }
                    }
                    finish(ExchangeResult.Failed("serviciul NUS lipseste (servicii: $found)", true, noNus = true))
                    return@post
                }
                g.setCharacteristicNotification(tx, true)
                val d = tx.getDescriptor(CCCD)
                if (d == null) { finish(ExchangeResult.Failed("TX fara CCCD", true)); return@post }
                val ok = if (Build.VERSION.SDK_INT >= 33) {
                    g.writeDescriptor(d, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == BluetoothStatusCodes.SUCCESS
                } else {
                    @Suppress("DEPRECATION")
                    d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    @Suppress("DEPRECATION")
                    g.writeDescriptor(d)
                }
                if (!ok) finish(ExchangeResult.Failed("nu pot activa notificarile", true))
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            ui.post {
                if (!active(g)) return@post
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    finish(ExchangeResult.Failed("activare notificari esuata ($status)", true)); return@post
                }
                ui.removeCallbacks(connectTimeout)
                writeRequest(g)
            }
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            val v = value.copyOf()
            ui.post { if (active(g)) onFrame(v) }
        }

        @Deprecated("Android < 13")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            val v = c.value?.copyOf() ?: return
            ui.post { if (active(g)) onFrame(v) }
        }
    }

    private fun writeRequest(g: BluetoothGatt) {
        val c = rx ?: return
        val type = if (c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0)
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        else BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        waitingResponse = true
        ui.postDelayed(responseTimeout, CycleRules.RESP_TIMEOUT_MS)
        val ok = if (Build.VERSION.SDK_INT >= 33) {
            g.writeCharacteristic(c, request, type) == BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            c.value = request
            c.writeType = type
            @Suppress("DEPRECATION")
            g.writeCharacteristic(c)
        }
        if (!ok) finish(ExchangeResult.Failed("scrierea cererii a esuat", false))
    }

    private fun onFrame(b: ByteArray) {
        when (val f = Frames.decode(b)) {
            is Frame.MembersPart -> {
                f.problem?.let { log("partea ${f.part}: $it") }
                if (assembler.add(f)) {
                    if (assembler.problems.isNotEmpty()) log("raspuns cu probleme: ${assembler.problems.joinToString("; ")}")
                    finish(ExchangeResult.Members(assembler.members, assembler.focusSec, assembler.problems,
                        System.currentTimeMillis() - startedAt))
                }
            }
            is Frame.Error -> finish(ExchangeResult.GatewayError(f))
            is Frame.Invalid -> log("cadru ignorat: ${f.reason}")
        }
    }
}
