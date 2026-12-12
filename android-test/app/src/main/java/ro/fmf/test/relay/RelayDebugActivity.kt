// Ecran de test pentru relee, telefon-la-telefon (fara gateway).
// Pe 2 telefoane: aceeasi cheie de grup (sau diferite), START pe amandoua ->
// fiecare il vede pe celalalt in lista „Am auzit”, cu RSSI si varsta.
// Butonul SIGHT arata octetii cererii 0x03 care ar pleca la gateway (nu trimite nimic).

package ro.fmf.test.relay

import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@SuppressLint("MissingPermission", "SetTextI18n")
class RelayDebugActivity : Activity() {

    private val ui = Handler(Looper.getMainLooper())
    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
    private lateinit var relay: Relay
    private var scanner: BluetoothLeScanner? = null
    private var running = false
    private var mid = 0
    private var gid = ByteArray(RelayProtocol.GID_LEN)
    private var heard = 0L

    private lateinit var groupEt: EditText
    private lateinit var startBtn: Button
    private lateinit var idTv: TextView
    private lateinit var statusTv: TextView
    private lateinit var obsTv: TextView
    private lateinit var logTv: TextView
    private lateinit var logSv: ScrollView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // aceeasi identitate ca aplicatia de test (MainActivity): prefs „fest”, cheile „mid” si „group”
        val prefs = getSharedPreferences("fest", Context.MODE_PRIVATE)
        mid = prefs.getInt("mid", 0)
        if (mid == 0) {
            val r = SecureRandom()
            while (mid == 0) mid = r.nextInt()
            prefs.edit().putInt("mid", mid).apply()
        }
        relay = Relay(this) { s -> ui.post { log(s) } }
        buildUi(prefs.getString("group", "prieteni-test") ?: "prieteni-test")
        if (!hasPerms()) requestPermissions(Relay.requiredPermissions(), 1)
        ui.post(tick)
    }

    override fun onDestroy() {
        stop()
        ui.removeCallbacks(tick)
        super.onDestroy()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun buildUi(group: String) {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(36), dp(12), dp(12))
        }
        groupEt = EditText(this).apply { hint = "cheie grup"; isSingleLine = true; setText(group) }
        startBtn = Button(this).apply { text = "START"; setOnClickListener { if (running) stop() else start() } }
        val sightBtn = Button(this).apply { text = "SIGHT"; setOnClickListener { previewSight() } }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(groupEt, LinearLayout.LayoutParams(0, WRAP_CONTENT, 2f))
            addView(startBtn, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(sightBtn, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }
        idTv = TextView(this).apply { textSize = 12f; typeface = Typeface.MONOSPACE }
        statusTv = TextView(this).apply { textSize = 14f; setTypeface(null, Typeface.BOLD) }
        obsTv = TextView(this).apply { textSize = 12f; typeface = Typeface.MONOSPACE }
        logTv = TextView(this).apply { textSize = 11f; typeface = Typeface.MONOSPACE }
        logSv = ScrollView(this).apply { addView(logTv) }
        root.addView(row)
        root.addView(idTv)
        root.addView(statusTv)
        root.addView(TextView(this).apply { text = "Am auzit (ultimele 2 min):"; setTypeface(null, Typeface.BOLD) })
        root.addView(obsTv)
        root.addView(logSv, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        setContentView(root)
        updateId()
    }

    private fun updateId() {
        gid = RelayProtocol.gidFromGroupKey(groupEt.text.toString())
        idTv.text = "eu: mid %08X  gid %s\nsemnal: FF FF %s".format(mid, RelayProtocol.hex(gid),
            RelayProtocol.hex(PhoneSignal.encode(gid, mid)))
    }

    private fun log(s: String) {
        logTv.append("${fmt.format(Date())} $s\n")
        if (logTv.length() > 20000) logTv.text = logTv.text.subSequence(10000, logTv.length())
        logSv.post { logSv.fullScroll(View.FOCUS_DOWN) }
    }

    private fun hasPerms() = Relay.requiredPermissions().all {
        checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    private val scanCb = object : ScanCallback() {
        override fun onScanResult(type: Int, r: ScanResult) {
            if (relay.onScanResult(r)) heard++
        }
        override fun onBatchScanResults(rs: MutableList<ScanResult>) {
            rs.forEach { if (relay.onScanResult(it)) heard++ }
        }
        override fun onScanFailed(code: Int) { ui.post { log("scanare esuata: cod $code") } }
    }

    private fun start() {
        if (!hasPerms()) { requestPermissions(Relay.requiredPermissions(), 1); log("da permisiunile si apasa START"); return }
        val adapter = (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
        if (adapter == null || !adapter.isEnabled) { log("porneste Bluetooth-ul"); return }
        updateId()
        getSharedPreferences("fest", Context.MODE_PRIVATE).edit()
            .putString("group", groupEt.text.toString().trim()).apply()
        relay.startSignal(gid, mid)
        scanner = adapter.bluetoothLeScanner
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .setReportDelay(0).build()
        scanner?.startScan(listOf(relay.scanFilter()), settings, scanCb)
        running = true
        startBtn.text = "STOP"
        log("pornit: emit semnalul si ascult alte telefoane")
    }

    private fun stop() {
        if (!running) return
        try { scanner?.stopScan(scanCb) } catch (_: Exception) {}
        relay.stopSignal()
        running = false
        startBtn.text = "START"
        log("oprit")
    }

    private fun previewSight() {
        // blob de proba: doar mid-ul meu (locatia reala o pune serviciul, ca in 0x01)
        val blob = java.nio.ByteBuffer.allocate(4).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(mid).array()
        val req = relay.buildSightRequest(blob)
        if (req == null) { log("SIGHT: nimic de raportat"); return }
        log("SIGHT ${req.size} B: ${RelayProtocol.hex(req)}")
    }

    private val tick = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            statusTv.text = (if (running) "pornit" else "oprit") +
                "   semnal: " + (if (relay.isAdvertising) "DA" else "nu") +
                "   pachete auzite: $heard"
            val list = relay.store.snapshot(now)
            val next = relay.nextObservations(now).map { it.key }.toSet()
            obsTv.text = if (list.isEmpty()) "(nimic inca)" else list.joinToString("\n") { o ->
                val same = if (o.gid.contentEquals(gid)) " (grupul meu)" else ""
                val star = if (o.key in next) "*" else " "
                "$star%08X  gid %s  rssi %4d  acum %3ds  x%d%s".format(o.mid,
                    RelayProtocol.hex(o.gid).take(8), o.rssi, o.ageSec(now), o.hits, same)
            } + "\n* = pleaca la urmatorul ciclu (max 3)"
            ui.postDelayed(this, 1000)
        }
    }
}
