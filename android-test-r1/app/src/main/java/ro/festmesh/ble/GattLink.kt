package ro.festmesh.ble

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

/**
 * O conexiune scurta cu un gateway:
 *   conectare → MTU 247 → descoperire servicii → notificari pe TX → (gata) → scriere pe RX → cadre.
 * Nu stie nimic despre cicluri sau timeout-uri; le decide cine o foloseste (service/MeshClient).
 * Toate evenimentele vin pe firul principal (`ui`).
 */
@SuppressLint("MissingPermission")
class GattLink(context: Context, private val ui: Handler, private val events: Events) {

    interface Events {
        /** Notificarile sunt active: se poate scrie cererea. */
        fun onLinkReady()
        fun onLinkFrame(frame: ByteArray)
        /** Gateway-ul a inchis conexiunea, sau conectarea a esuat. */
        fun onLinkClosed(status: Int)
        fun onLinkError(why: String)
        fun onLinkLog(message: String)
    }

    private val ctx = context.applicationContext
    private var gatt: BluetoothGatt? = null
    private var rx: BluetoothGattCharacteristic? = null

    /** Exista o conexiune deschisa sau in curs de deschidere. */
    val isOpen: Boolean get() = gatt != null

    fun open(device: BluetoothDevice) {
        // Marcat invechit in API 37, dar e apelul testat (39/39 cicluri pe S23 si Huawei);
        // functioneaza pe toate versiunile, deci nu il schimbam inainte de demo.
        @Suppress("DEPRECATION")
        gatt = device.connectGatt(ctx, false, callback, BluetoothDevice.TRANSPORT_LE)
    }

    /** Scrie cererea pe RX. False daca scrierea n-a putut porni. */
    fun write(data: ByteArray): Boolean {
        val g = gatt ?: return false
        val c = rx ?: return false
        val type = if (c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0)
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        else BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        return if (Build.VERSION.SDK_INT >= 33) {
            g.writeCharacteristic(c, data, type) == BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            c.value = data
            c.writeType = type
            @Suppress("DEPRECATION")
            g.writeCharacteristic(c)
        }
    }

    /** Inchide conexiunea. close() vine dupa 600 ms, ca deconectarea sa apuce sa plece. */
    fun close() {
        val g = gatt ?: return
        gatt = null
        rx = null
        try {
            g.disconnect()
        } catch (_: Exception) {
        }
        ui.postDelayed({
            try {
                g.close()
            } catch (_: Exception) {
            }
        }, 600)
    }

    // Fiecare eveniment verifica `g == gatt`: raspunsurile intarziate ale unei conexiuni vechi se ignora.
    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, state: Int) {
            ui.post {
                if (g != gatt) return@post
                if (state == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                    g.requestMtu(Nus.MTU)
                } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                    events.onLinkClosed(status)
                }
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            ui.post {
                if (g != gatt) return@post
                if (mtu < 64) events.onLinkLog("atentie: MTU $mtu, raspunsurile lungi vor fi taiate")
                g.discoverServices()
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            ui.post {
                if (g != gatt) return@post
                val svc = g.getService(Nus.SERVICE)
                val tx = svc?.getCharacteristic(Nus.TX)
                val rxc = svc?.getCharacteristic(Nus.RX)
                rx = rxc
                if (tx == null || rxc == null) {
                    events.onLinkError("serviciul NUS lipseste")
                    return@post
                }
                g.setCharacteristicNotification(tx, true)
                val d = tx.getDescriptor(Nus.CCCD) ?: run {
                    events.onLinkError("TX fara CCCD")
                    return@post
                }
                val ok = if (Build.VERSION.SDK_INT >= 33) {
                    g.writeDescriptor(d, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) ==
                        BluetoothStatusCodes.SUCCESS
                } else {
                    @Suppress("DEPRECATION")
                    d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    @Suppress("DEPRECATION")
                    g.writeDescriptor(d)
                }
                if (!ok) events.onLinkError("nu pot activa notificarile")
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            ui.post {
                if (g != gatt) return@post
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    events.onLinkError("activare notificari esuata ($status)")
                    return@post
                }
                events.onLinkReady()
            }
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            val v = value.copyOf()
            ui.post { if (g == gatt) events.onLinkFrame(v) }
        }

        @Deprecated("Android < 13")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            val v = c.value?.copyOf() ?: return
            ui.post { if (g == gatt) events.onLinkFrame(v) }
        }
    }
}
