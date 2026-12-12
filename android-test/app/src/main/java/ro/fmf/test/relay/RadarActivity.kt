// Radar (A6): gasesti un prieten in ultimii 10–20 m dupa semnalul lui direct, fara gateway.
// Sus: lista telefoanelor auzite (apasa pe unul ca sa-l urmaresti).
// Jos: puterea semnalului, tendinta (te apropii / te departezi), bip + vibratie tot mai dese.
// Directie: roteste-te incet 360° cu telefonul in fata; corpul tau blocheaza semnalul din spate,
// deci directia in care semnalul e cel mai puternic e spre prieten.
// Telefonul care cauta emite si el semnalul, ca sa poata fi gasit la randul lui.

package ro.fmf.test.relay

import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import java.security.SecureRandom

@SuppressLint("MissingPermission", "SetTextI18n")
class RadarActivity : Activity() {

    private val ui = Handler(Looper.getMainLooper())
    private lateinit var relay: Relay
    private val tracker = RadarTracker()
    private var scanner: BluetoothLeScanner? = null
    private var running = false
    private var mid = 0
    private var gid = ByteArray(RelayProtocol.GID_LEN)
    @Volatile private var targetKey: String? = null
    private var targetLabel = ""

    private var tone: ToneGenerator? = null
    private var vibrator: Vibrator? = null

    /** Momentele in care am pornit scanarea (limita Android: max 5 porniri in 30 s, a 6-a e ignorata in tacere). */
    private val scanStarts = ArrayDeque<Long>()
    private var btAdapter: BluetoothAdapter? = null

    private lateinit var startBtn: Button
    private lateinit var statusTv: TextView
    private lateinit var soundCb: CheckBox
    private lateinit var listBox: LinearLayout
    private lateinit var targetTv: TextView
    private lateinit var rssiTv: TextView
    private lateinit var trendTv: TextView
    private lateinit var bar: ProgressBar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("fest", Context.MODE_PRIVATE)
        mid = prefs.getInt("mid", 0)
        if (mid == 0) {
            val r = SecureRandom()
            while (mid == 0) mid = r.nextInt()
            prefs.edit().putInt("mid", mid).apply()
        }
        gid = RelayProtocol.gidFromGroupKey(prefs.getString("group", "prieteni-test") ?: "prieteni-test")
        // erorile asincrone ale semnalului (onStartFailure) ajung pe ecran
        relay = Relay(this) { msg -> ui.post { status(msg) } }
        btAdapter = (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
        vibrator = getSystemService(Vibrator::class.java)
        try { tone = ToneGenerator(AudioManager.STREAM_MUSIC, 80) } catch (_: Exception) {}
        buildUi()
        if (!hasPerms()) requestPermissions(Relay.requiredPermissions(), 1)
    }

    // Radarul merge doar cat ecranul e vizibil: la Home / ecran stins se opresc scanarea,
    // semnalul si bipul (altfel bazait in buzunar si baterie consumata fara ecran).
    // Daca rula, porneste din nou cand revii pe ecran.
    private var resumeOnStart = false

    override fun onStart() {
        super.onStart()
        ui.removeCallbacks(refresh)
        ui.post(refresh)
        if (resumeOnStart) { resumeOnStart = false; start() }
    }

    override fun onStop() {
        resumeOnStart = running
        stop()
        ui.removeCallbacks(refresh)
        super.onStop()
    }

    override fun onDestroy() {
        stop()
        ui.removeCallbacks(refresh); ui.removeCallbacks(beep)
        tone?.release()
        super.onDestroy()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(36), dp(12), dp(12))
        }
        startBtn = Button(this).apply { text = "START"; setOnClickListener { if (running) stop() else start() } }
        soundCb = CheckBox(this).apply { text = "bip + vibratie"; isChecked = true }
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(startBtn, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(soundCb, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        })
        statusTv = TextView(this).apply { textSize = 12f; setTextColor(Color.rgb(180, 0, 0)) }
        root.addView(statusTv)
        root.addView(TextView(this).apply {
            text = "eu: mid %08X (grupul din aplicatia de test)\nApasa pe un telefon ca sa-l urmaresti:".format(mid)
            textSize = 12f })
        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(listBox)
        targetTv = TextView(this).apply { textSize = 16f; setTypeface(null, Typeface.BOLD); setPadding(0, dp(16), 0, 0) }
        rssiTv = TextView(this).apply { textSize = 56f; gravity = Gravity.CENTER; typeface = Typeface.MONOSPACE }
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        trendTv = TextView(this).apply { textSize = 26f; gravity = Gravity.CENTER; setTypeface(null, Typeface.BOLD) }
        root.addView(targetTv)
        root.addView(rssiTv, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        root.addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, dp(24)))
        root.addView(trendTv, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        root.addView(TextView(this).apply {
            text = "Directie: roteste-te incet cu telefonul in fata. Unde semnalul e cel mai puternic, acolo e prietenul."
            textSize = 12f; setTextColor(Color.DKGRAY); setPadding(0, dp(12), 0, 0) })
        setContentView(root)
    }

    private fun hasPerms() = Relay.requiredPermissions().all {
        checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    private val scanCb = object : ScanCallback() {
        override fun onScanResult(type: Int, r: ScanResult) = handle(r)
        override fun onBatchScanResults(rs: MutableList<ScanResult>) { rs.forEach { handle(it) } }
        override fun onScanFailed(code: Int) {
            ui.post { stop(); status("scanare esuata (cod $code); radarul s-a oprit, apasa START") }
        }
    }

    /** Mesaj de stare sub butoane (targetTv e rescris de refresh la 300 ms, deci nu e bun pentru erori). */
    private fun status(msg: String) { statusTv.text = msg }

    private fun handle(r: ScanResult) {
        val md = r.scanRecord?.getManufacturerSpecificData(RelayProtocol.COMPANY_ID) ?: return
        val id = PhoneSignal.parse(md) ?: return
        val now = System.currentTimeMillis()
        relay.store.record(id.gid, id.mid, r.rssi, now)
        if (id.key == targetKey) tracker.add(r.rssi, now)
    }

    private fun start() {
        if (running) return
        if (!hasPerms()) {
            requestPermissions(Relay.requiredPermissions(), 1); status("da permisiunile si apasa START"); return
        }
        val adapter = btAdapter
        if (adapter == null || !adapter.isEnabled) { status("porneste Bluetooth-ul si apasa START"); return }
        val sc = adapter.bluetoothLeScanner ?: run { status("scanerul BLE nu e disponibil"); return }

        // Android ignora in tacere a 6-a pornire de scanare in 30 s (numaram doar pornirile din radar)
        val now = System.currentTimeMillis()
        while (scanStarts.isNotEmpty() && now - scanStarts.first() > SCAN_WINDOW_MS) scanStarts.removeFirst()
        if (scanStarts.size >= MAX_SCAN_STARTS) {
            val waitSec = (SCAN_WINDOW_MS - (now - scanStarts.first())) / 1000 + 1
            status("Android permite max $MAX_SCAN_STARTS porniri de scanare in 30 s: mai asteapta $waitSec s")
            return
        }
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .setReportDelay(0).build()
        try {
            sc.startScan(listOf(relay.scanFilter()), settings, scanCb)
        } catch (e: Exception) {
            status("scanarea nu a pornit: ${e.message}"); return
        }
        scanStarts.addLast(now)
        scanner = sc
        status(if (relay.startSignal(gid, mid)) "" else "radarul cauta, dar semnalul meu nu a pornit (ceilalti nu ma vad)")
        running = true
        startBtn.text = "STOP"
        ui.removeCallbacks(beep)
        ui.post(beep)
    }

    private fun stop() {
        if (!running) return
        try { scanner?.stopScan(scanCb) } catch (_: Exception) {}
        scanner = null
        relay.stopSignal()
        running = false
        ui.removeCallbacks(beep)
        if (::startBtn.isInitialized) startBtn.text = "START"
    }

    private fun select(o: Observation) {
        targetKey = o.key
        targetLabel = "%08X".format(o.mid) + if (o.gid.contentEquals(gid)) " (grupul meu)" else ""
        tracker.clear()
    }

    // bip + vibratie, cu atat mai dese cu cat semnalul e mai puternic
    private val beep = object : Runnable {
        override fun run() {
            if (!running) return
            val lvl = tracker.level(System.currentTimeMillis())
            if (lvl == null || targetKey == null) { ui.postDelayed(this, 500); return }
            if (soundCb.isChecked) {
                tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 60)
                try { vibrator?.vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE)) }
                catch (_: Exception) {}
            }
            ui.postDelayed(this, RadarTracker.beepIntervalMs(lvl))
        }
    }

    private var lastListAt = 0L

    private val refresh = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            // Bluetooth oprit din setari in timpul rularii: scanarea s-a oprit fara niciun callback
            if (running && btAdapter?.isEnabled != true) {
                stop(); status("Bluetooth-ul s-a oprit; radarul s-a oprit")
            }
            if (now - lastListAt >= 2_000) { lastListAt = now; renderList(now) }
            if (targetKey == null) {
                targetTv.text = if (running) "alege un telefon din lista" else "apasa START"
                rssiTv.text = "—"; trendTv.text = ""; bar.progress = 0
            } else {
                targetTv.text = "urmaresc: $targetLabel"
                val lvl = tracker.level(now)
                if (lvl == null) {
                    rssiTv.text = "—"; bar.progress = 0
                    trendTv.text = "semnal pierdut"; trendTv.setTextColor(Color.GRAY)
                } else {
                    rssiTv.text = "$lvl dBm"
                    bar.progress = RadarTracker.percent(lvl)
                    val (txt, col) = when (tracker.trend(now)) {
                        RadarTracker.Trend.APROAPE -> "TE APROPII" to Color.rgb(0, 150, 0)
                        RadarTracker.Trend.DEPARTE -> "TE DEPARTEZI" to Color.rgb(200, 0, 0)
                        RadarTracker.Trend.STABIL -> "la fel" to Color.DKGRAY
                        RadarTracker.Trend.NECUNOSCUT -> "..." to Color.GRAY
                    }
                    trendTv.text = txt; trendTv.setTextColor(col)
                }
            }
            ui.postDelayed(this, 300)
        }
    }

    private fun renderList(now: Long) {
        listBox.removeAllViews()
        val list = relay.store.snapshot(now).filter { now - it.seenAtMs < 10_000 }.sortedByDescending { it.rssi }
        if (list.isEmpty()) {
            listBox.addView(TextView(this).apply { text = "(niciun telefon auzit)"; textSize = 12f })
            return
        }
        for (o in list.take(6)) {
            val same = if (o.gid.contentEquals(gid)) "  grupul meu" else ""
            val mark = if (o.key == targetKey) "▶ " else ""
            listBox.addView(Button(this).apply {
                text = "$mark%08X   %d dBm$same".format(o.mid, o.rssi)
                textSize = 12f; isAllCaps = false
                setOnClickListener { select(o) }
            })
        }
    }

    companion object {
        const val MAX_SCAN_STARTS = 5
        const val SCAN_WINDOW_MS = 30_000L
    }
}
