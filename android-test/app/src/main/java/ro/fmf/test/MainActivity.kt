// APLICATIE DE TEST pentru gateway-urile FestGW (protocolul NUS binar din CLAUDE.md).
// Nu e aplicatia finala: verifica pe telefon real scanarea, alegerea gateway-ului cu scor +
// histerezis, conexiunile scurte si cadrele 0x01 / 0x02 / 0x81 / 0x82.
//
// Ciclu: scanare 1,5 s -> scor pe fiecare gateway -> alegere (histerezis 5 dB la 2 scanari la rand)
// -> conectare -> MTU 247 -> notificari pe TX -> cerere pe RX -> parti 0x81 pana la ultim=1
// (sau 0x82) -> deconectare. Urmatorul ciclu dupa intervalul setat, sau la 4 s cat timp
// focusSec > 0 ori am pornit eu un FOCUS.

package ro.fmf.test

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.text.InputType
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min

@SuppressLint("MissingPermission", "SetTextI18n")
class MainActivity : Activity() {

    companion object {
        val NUS: UUID = UUID.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9e")
        val RX: UUID = UUID.fromString("6e400002-b5a3-f393-e0a9-e50e24dcca9e")  // telefon -> gw
        val TX: UUID = UUID.fromString("6e400003-b5a3-f393-e0a9-e50e24dcca9e")  // gw -> telefon
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        const val MANUF_ID = 0xFFFF

        const val SCAN_MS = 2000L            // fereastra pentru mediana RSSI
        const val CONNECT_TIMEOUT_MS = 6000L // pana la notificari activate
        const val RESP_TIMEOUT_MS = 4000L    // de la scriere pana la ultima parte
        const val FAST_MS = 4000L            // ciclu in mod focus
        const val FOCUS_MS = 120_000L
        const val HYST_DB = 5.0
        const val HYST_SCANS = 2
        const val K_LOAD = 0.1               // dB pierduti per cerere/minut
        const val FAIL_PEN_DB = 10.0
        const val MAX_TRIES = 3

        const val OP_LOC = 0x01
        const val OP_FOCUS = 0x02
        const val OP_MEMBERS = 0x81
        const val OP_ERR = 0x82
        val ERR_TEXT = mapOf(1 to "casa grupului e inaccesibila", 2 to "casa n-a raspuns in 3 s",
            3 to "cadru invalid", 4 to "gateway ocupat")

        // blob: mid(4) | lat(4) | lon(4) | ts(4) | precizie(2, metri); 16 B = format vechi, fara precizie
        const val BLOB_LEN = 18
        const val BLOB_LEN_OLD = 16
        const val ACC_UNKNOWN = 0xFFFF       // fara locatie, pozitie simulata sau fara hasAccuracy()
        const val ACC_MAX = 0xFFFE

        // loc simulat cand nu exista GPS (centrul Bucurestiului)
        const val FAKE_LAT = 44.4268
        const val FAKE_LON = 26.1025
    }

    class Gw(var dev: BluetoothDevice, val addr: String) {
        var id = 0; var name = ""; var pwr = 0; var load = 0
        val samples = ArrayDeque<Pair<Long, Int>>()   // (timp, rssi)
        var win = listOf<Int>()
        var score = Double.NaN
        var fails = 0.0
        var rate = Double.NaN   // anunturi/s, mediat exponential intre scanari
        fun label() = name.ifEmpty { "GW-%04X".format(id) }
    }

    class Friend(val mid: Int, val ageSec: Int, val data: ByteArray, val at: Long)

    private val ui = Handler(Looper.getMainLooper())
    private val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val now get() = System.currentTimeMillis()
    private val Byte.u get() = toInt() and 0xFF

    private lateinit var prefs: SharedPreferences
    private lateinit var adapter: BluetoothAdapter
    private var scanner: BluetoothLeScanner? = null
    private var scanning = false
    private var scanSince = 0L
    private val scanStarts = ArrayDeque<Long>()
    private val gws = HashMap<String, Gw>()

    // identitate
    private var mid = 0
    private var gid = ByteArray(8)

    // ciclu
    private var running = false
    private var phase = "oprit"
    private var curAddr: String? = null
    private var streakAddr: String? = null
    private var streak = 0
    private var ranked = listOf<Gw>()
    private var tryIdx = 0
    private var att: Gw? = null
    private var gatt: BluetoothGatt? = null
    private var rxChar: BluetoothGattCharacteristic? = null
    private var waitingResp = false
    private var request = ByteArray(0)
    private var cycleStart = 0L
    private var connStart = 0L
    private var expectPart = 0
    private val collected = LinkedHashMap<Int, Friend>()
    private var nextCycleAt = 0L

    // focus
    private var focusSec = 0
    private var focusSecAt = 0L
    private var myFocusUntil = 0L
    private var pendingFocus: Int? = null

    private val friends = LinkedHashMap<Int, Friend>()
    private var myLoc: Location? = null

    // statistici
    private var stCycles = 0; private var stOk = 0; private var stConnFail = 0
    private var stTimeout = 0; private val stErr = IntArray(5); private var stSumMs = 0L
    private var stSwitch = 0

    // UI
    private lateinit var groupEt: EditText
    private lateinit var intervalEt: EditText
    private lateinit var startBtn: Button
    private lateinit var idTv: TextView
    private lateinit var statusTv: TextView
    private lateinit var statTv: TextView
    private lateinit var gwTv: TextView
    private lateinit var friendsBox: LinearLayout
    private lateinit var logTv: TextView
    private lateinit var logSv: ScrollView

    // -----------------------------------------------------------------------
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("fest", Context.MODE_PRIVATE)
        mid = prefs.getInt("mid", 0)
        if (mid == 0) {
            val r = SecureRandom()
            while (mid == 0) mid = r.nextInt()
            prefs.edit().putInt("mid", mid).apply()
        }
        buildUi()
        adapter = (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
        updateGid()
        if (!hasPerms()) askPermissions()
        else {
            startLocation()
            if (prefs.getBoolean("autostart", false)) start()
        }
        ui.post(tick)
    }

    override fun onRequestPermissionsResult(rc: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(rc, p, r)
        if (hasPerms()) {
            startLocation()
            if (prefs.getBoolean("autostart", false) && !running) start()
        }
    }

    override fun onDestroy() {
        stop(save = false)
        (getSystemService(LOCATION_SERVICE) as LocationManager).removeUpdates(locListener)
        super.onDestroy()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(36), dp(12), dp(12))
        }
        fun row(vararg v: View, w: FloatArray? = null) = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            v.forEachIndexed { i, x ->
                addView(x, LinearLayout.LayoutParams(0, WRAP_CONTENT, w?.get(i) ?: 1f)) }
        }
        groupEt = EditText(this).apply { hint = "cheie grup (din QR)"; isSingleLine = true
            setText(prefs.getString("group", "prieteni-test")) }
        startBtn = Button(this).apply { text = "START"; setOnClickListener {
            if (running) stop(save = true) else start() } }
        intervalEt = EditText(this).apply { hint = "interval s"; isSingleLine = true
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(prefs.getInt("interval", 30).toString()) }
        val nowBtn = Button(this).apply { text = "ACUM"; setOnClickListener { cycleNow() } }
        val clearBtn = Button(this).apply { text = "STERGE"; setOnClickListener {
            logTv.text = ""; stCycles = 0; stOk = 0; stConnFail = 0; stTimeout = 0
            stErr.fill(0); stSumMs = 0; stSwitch = 0; updateStatus() } }
        idTv = TextView(this).apply { textSize = 12f; typeface = Typeface.MONOSPACE }
        statusTv = TextView(this).apply { textSize = 15f; setTypeface(null, Typeface.BOLD) }
        statTv = TextView(this).apply { textSize = 12f; setTextColor(Color.DKGRAY) }
        gwTv = TextView(this).apply { textSize = 11f; typeface = Typeface.MONOSPACE
            setTextColor(Color.DKGRAY) }
        friendsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        logTv = TextView(this).apply { textSize = 11f; typeface = Typeface.MONOSPACE }
        logSv = ScrollView(this).apply { addView(logTv) }

        root.addView(row(groupEt, startBtn, w = floatArrayOf(2.2f, 1f)))
        root.addView(row(intervalEt, nowBtn, clearBtn))
        root.addView(idTv)
        root.addView(statusTv)
        root.addView(statTv)
        root.addView(gwTv)
        root.addView(TextView(this).apply { text = "Prieteni:"; setTypeface(null, Typeface.BOLD) })
        root.addView(friendsBox)
        root.addView(logSv, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        setContentView(root)
        updateStatus()
    }

    private fun log(s: String) {
        logTv.append("${fmt.format(Date())} $s\n")
        if (logTv.length() > 30000) logTv.text = logTv.text.subSequence(15000, logTv.length())
        logSv.post { logSv.fullScroll(View.FOCUS_DOWN) }
    }

    private fun hex(b: ByteArray) = b.joinToString("") { "%02X".format(it) }
    private fun midHex(m: Int) = "%08X".format(m)

    private fun updateGid() {
        val key = groupEt.text.toString().trim()
        // acelasi calcul ca releele si ca GroupKey.gid (text QR -> hash pe cei 32 B decodati)
        gid = ro.fmf.test.relay.RelayProtocol.gidFromGroupKey(key)
        idTv.text = "eu (mid): ${midHex(mid)}   gid: ${hex(gid)}"
    }

    private fun intervalMs(): Long =
        max(2, intervalEt.text.toString().toIntOrNull() ?: 30) * 1000L

    private fun focusActive() =
        (focusSec > 0 && now < focusSecAt + focusSec * 1000L) || now < myFocusUntil

    private fun updateStatus() {
        val left = max(0L, (nextCycleAt - now) / 1000)
        val cur = curAddr?.let { gws[it]?.label() } ?: "-"
        val fast = if (focusActive()) "  FOCUS (4 s)" else ""
        statusTv.text = if (!running) "oprit" else
            "$phase   gw curent: $cur" + (if (phase == "astept") "   urmator in ${left}s" else "") + fast
        val avg = if (stOk > 0) stSumMs / stOk else 0
        statTv.text = "cicluri $stCycles  ok $stOk  conexiuni esuate $stConnFail  timeout $stTimeout  " +
            "err1 ${stErr[1]} err2 ${stErr[2]} err3 ${stErr[3]} err4 ${stErr[4]}  " +
            "schimbari gw $stSwitch  medie ${avg} ms" +
            "\nGPS: " + (myLoc?.let { "%.6f, %.6f (±%.0f m)".format(it.latitude, it.longitude, it.accuracy) }
                ?: "lipsa -> trimit pozitie simulata")
        val t = now
        gwTv.text = gws.values.filter { it.samples.isNotEmpty() && t - it.samples.last().first < 60_000 }
            .sortedByDescending { if (it.score.isNaN()) -999.0 else it.score }
            .joinToString("\n") { g ->
                val med = if (g.win.isEmpty()) "  -" else "%4d".format(median(g.win))
                val sc = if (g.score.isNaN()) "    -" else "%5.1f".format(g.score)
                "${if (g.addr == curAddr) "*" else " "}${g.label().padEnd(12)} rssi$med n=${g.win.size}" +
                    " rata %.1f/s pwr ${g.pwr} inc ${g.load} scor $sc".format(if (g.rate.isNaN()) 0.0 else g.rate) + (if (g.fails >= 0.5) " esec %.1f".format(g.fails) else "")
            }.ifEmpty { "(niciun gateway vazut)" }
    }

    // -----------------------------------------------------------------------
    // Permisiuni + locatie
    private fun neededPerms(): Array<String> =
        if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.ACCESS_FINE_LOCATION)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

    private fun hasPerms() = neededPerms().all {
        checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    private fun askPermissions() = requestPermissions(neededPerms(), 1)

    // implementat complet: pe Android < 11 metodele astea nu au implementare implicita
    private val locListener = object : LocationListener {
        override fun onLocationChanged(l: Location) {
            val old = myLoc
            if (old == null || l.provider == LocationManager.GPS_PROVIDER ||
                old.provider != LocationManager.GPS_PROVIDER || now - old.time > 10_000) myLoc = l
        }
        @Deprecated("API < 29") override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
        override fun onProviderEnabled(p: String) {}
        override fun onProviderDisabled(p: String) {}
    }

    private fun startLocation() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) !=
            PackageManager.PERMISSION_GRANTED) return
        val lm = getSystemService(LOCATION_SERVICE) as LocationManager
        for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            try {
                if (!lm.isProviderEnabled(p)) continue
                lm.requestLocationUpdates(p, 2000L, 0f, locListener, Looper.getMainLooper())
                if (myLoc == null) lm.getLastKnownLocation(p)?.let { myLoc = it }
            } catch (_: Exception) {}
        }
    }

    // precizia mea in metri: ceil(accuracy), plafonata la ACC_MAX; ACC_UNKNOWN daca nu exista
    // locatie reala (=> pozitie simulata) sau daca locatia nu are precizie
    private fun myAccM(): Int {
        val l = myLoc ?: return ACC_UNKNOWN
        if (!l.hasAccuracy()) return ACC_UNKNOWN
        return Math.ceil(l.accuracy.toDouble()).toInt().coerceIn(0, ACC_MAX)
    }

    // Cei 18 B: mid | lat*1e7 | lon*1e7 | timestamp Unix | precizie m (uint16) (toate LE)
    private fun myData(): ByteArray {
        val l = myLoc
        val (lat, lon) = if (l != null) l.latitude to l.longitude else {
            // pozitie simulata, diferita pe fiecare telefon (dupa mid), in raza de ~100 m
            val r = Random(mid.toLong())
            (FAKE_LAT + (r.nextDouble() - 0.5) * 0.0018) to (FAKE_LON + (r.nextDouble() - 0.5) * 0.0025)
        }
        return ByteBuffer.allocate(BLOB_LEN).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(mid).putInt(Math.round(lat * 1e7).toInt()).putInt(Math.round(lon * 1e7).toInt())
            .putInt((now / 1000).toInt()).putShort(myAccM().toShort()).array()
    }

    // -----------------------------------------------------------------------
    // Start / stop
    private fun start() {
        if (!hasPerms()) { askPermissions(); log("da permisiunile si apasa START"); return }
        if (!adapter.isEnabled) { log("porneste Bluetooth-ul si apasa START"); return }
        updateGid()
        prefs.edit().putString("group", groupEt.text.toString().trim())
            .putInt("interval", (intervalMs() / 1000).toInt()).putBoolean("autostart", true).apply()
        running = true
        startBtn.text = "STOP"
        log("start: gid=${hex(gid)} mid=${midHex(mid)} interval=${intervalMs() / 1000}s")
        startLocation()
        startCycle()
    }

    private fun stop(save: Boolean) {
        running = false
        ui.removeCallbacks(cycleRunnable); ui.removeCallbacks(afterScanRunnable)
        ui.removeCallbacks(connTimeout); ui.removeCallbacks(respTimeout)
        stopScan()
        closeGatt()
        att = null
        phase = "oprit"
        if (save) { prefs.edit().putBoolean("autostart", false).apply(); log("oprit") }
        if (::startBtn.isInitialized) startBtn.text = "START"
    }

    private fun cycleNow() {
        if (!running) { start(); return }
        if (gatt != null || phase == "scanez") { log("ciclu deja in curs"); return }
        ui.removeCallbacks(cycleRunnable)
        startCycle()
    }

    // -----------------------------------------------------------------------
    // Scanare
    private val scanCb = object : ScanCallback() {
        override fun onScanResult(type: Int, r: ScanResult) = ui.post { onResult(r) }.let { }
        override fun onBatchScanResults(rs: MutableList<ScanResult>) =
            ui.post { rs.forEach { onResult(it) } }.let { }
        override fun onScanFailed(code: Int) = ui.post { log("scanare esuata: cod $code") }.let { }
    }

    private fun onResult(r: ScanResult) {
        val rec = r.scanRecord ?: return
        val md = rec.getManufacturerSpecificData(MANUF_ID) ?: return
        // gateway = exact id(2) | putere(1) | incarcare(1) dupa FF FF (CLAUDE.md); semnalul telefoanelor
        // (0xFB | gid | mid, 13 B, releele R7) are acelasi ID de companie si nu trebuie luat drept gateway
        if (md.size != 4) return
        val g = gws.getOrPut(r.device.address) { Gw(r.device, r.device.address) }
        g.dev = r.device
        g.id = md[0].u or (md[1].u shl 8)
        g.pwr = md[2].toInt()          // int8 cu semn
        g.load = md[3].u
        rec.deviceName?.let { if (it.isNotBlank()) g.name = it.trim() }
        g.samples.addLast(now to r.rssi)
        while (g.samples.isNotEmpty() && now - g.samples.first().first > 15_000) g.samples.removeFirst()
    }

    private fun startScan() {
        if (scanning) return
        scanner = adapter.bluetoothLeScanner ?: run { log("scanner indisponibil"); return }
        val filters = listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(NUS)).build())
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .setReportDelay(0).build()
        scanner?.startScan(filters, settings, scanCb)
        scanStarts.addLast(now)
        while (scanStarts.isNotEmpty() && now - scanStarts.first() > 30_000) scanStarts.removeFirst()
        scanning = true
        scanSince = now
    }

    private fun stopScan() {
        if (!scanning) return
        try { scanner?.stopScan(scanCb) } catch (_: Exception) {}
        scanning = false
    }

    private fun median(v: List<Int>): Int {
        val s = v.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
    }

    // scor = -pierdere + 10*log10(rata anunturi) - k*incarcare - penalizare esecuri
    private fun score(g: Gw): Double {
        val loss = g.pwr - median(g.win)
        return -loss + 10 * log10(max(g.rate, 0.5)) - K_LOAD * g.load - FAIL_PEN_DB * g.fails
    }

    // -----------------------------------------------------------------------
    // Ciclul
    private val cycleRunnable = Runnable { startCycle() }
    private val afterScanRunnable = Runnable { afterScan() }

    private fun startCycle() {
        if (!running || gatt != null) return
        cycleStart = now
        stCycles++
        phase = "scanez"
        // Android blocheaza peste 5 porniri de scanare in 30 s: in mod focus scanarea ramane pornita
        startScan()
        val wait = max(0L, scanSince + SCAN_MS - now)
        ui.postDelayed(afterScanRunnable, wait)
        updateStatus()
    }

    private fun afterScan() {
        if (!running) return
        // Android ignora in tacere a 6-a pornire de scanare in 30 s: daca suntem aproape, nu oprim
        if (!focusActive() && scanStarts.size < 4) stopScan()
        val t = now
        for (g in gws.values) {
            g.win = g.samples.filter { it.first >= t - SCAN_MS }.map { it.second }
            if (g.win.isNotEmpty()) {
                // cu putine anunturi pe fereastra, rata bruta sare cu +-5 dB intre scanari
                val r = g.win.size / (SCAN_MS / 1000.0)
                g.rate = if (g.rate.isNaN()) r else 0.6 * g.rate + 0.4 * r
            }
            g.score = if (g.win.isEmpty()) Double.NaN else score(g)
        }
        val sorted = gws.values.filter { g -> g.win.isNotEmpty() }.sortedByDescending { it.score }
        if (sorted.isEmpty()) {
            log("niciun gateway la scanare, reincerc in 5 s")
            phase = "niciun gateway"
            scheduleNext(5000)
            return
        }
        log("scan: " + sorted.joinToString("  ") {
            "${it.label()} %.1f (med ${median(it.win)}, n=${it.win.size})".format(it.score) })
        val best = sorted[0]
        val cur = curAddr?.let { gws[it] }
        val target = when {
            cur == null -> {
                log("prima alegere: ${best.label()} (scor %.1f)".format(best.score)); streak = 0; best
            }
            cur.win.isEmpty() -> {
                log("${cur.label()} nu mai apare -> trec imediat pe ${best.label()}"); streak = 0; best
            }
            best === cur -> { streak = 0; cur }
            best.score >= cur.score + HYST_DB -> {
                if (best.addr == streakAddr) streak++ else { streakAddr = best.addr; streak = 1 }
                val d = best.score - cur.score
                if (streak >= HYST_SCANS) {
                    log("trec de pe ${cur.label()} pe ${best.label()} (+%.1f dB, %d scanari la rand)"
                        .format(d, streak))
                    streak = 0; best
                } else {
                    log("${best.label()} mai bun cu %.1f dB (%d/%d), raman pe ${cur.label()}"
                        .format(d, streak, HYST_SCANS))
                    cur
                }
            }
            else -> { streak = 0; cur }
        }
        ranked = listOf(target) + sorted.filter { it !== target }
        tryIdx = 0
        val f = pendingFocus
        request = if (f != null)
            ByteBuffer.allocate(17).order(ByteOrder.LITTLE_ENDIAN)
                .put(OP_FOCUS.toByte()).put(gid).putInt(mid).putInt(f).array()
        else {
            val blob = myData()
            ByteBuffer.allocate(13 + blob.size).order(ByteOrder.LITTLE_ENDIAN)
                .put(OP_LOC.toByte()).put(gid).putInt(mid).put(blob).array()
        }
        attempt()
    }

    private fun attempt() {
        if (!running) return
        if (tryIdx >= min(ranked.size, MAX_TRIES)) {
            log("!!! toate incercarile din acest ciclu au esuat")
            phase = "esuat"
            finishCycle(min(intervalMs(), 10_000L))
            return
        }
        val g = ranked[tryIdx]
        att = g
        waitingResp = false
        expectPart = 0
        collected.clear()
        connStart = now
        phase = "conectare ${g.label()}"
        gatt = g.dev.connectGatt(this, false, gattCb, BluetoothDevice.TRANSPORT_LE)
        ui.postDelayed(connTimeout, CONNECT_TIMEOUT_MS)
        updateStatus()
    }

    private val connTimeout = Runnable { fail("timeout la conectare (${CONNECT_TIMEOUT_MS} ms)", true) }
    private val respTimeout = Runnable {
        stTimeout++
        fail("niciun raspuns complet in ${RESP_TIMEOUT_MS} ms", true)
    }

    // gwFault: gateway-ul e de vina -> penalizare + incerc urmatorul din clasament, fara histerezis
    private fun fail(why: String, gwFault: Boolean) {
        val g = att ?: return
        ui.removeCallbacks(connTimeout); ui.removeCallbacks(respTimeout)
        val wasConnecting = !waitingResp
        closeGatt()
        att = null
        log("!!! ${g.label()}: $why")
        if (!gwFault) { finishCycle(); return }
        if (wasConnecting) stConnFail++
        g.fails += 1
        tryIdx++
        if (tryIdx < min(ranked.size, MAX_TRIES)) log("incerc imediat urmatorul: ${ranked[tryIdx].label()}")
        ui.postDelayed({ attempt() }, 300)
    }

    private fun success() {
        val g = att ?: return
        ui.removeCallbacks(respTimeout)
        closeGatt()
        att = null
        val total = now - cycleStart
        val conn = now - connStart
        g.fails = 0.0
        if (curAddr != null && curAddr != g.addr) stSwitch++
        curAddr = g.addr
        if (request[0].u == OP_FOCUS) pendingFocus = null
        friends.clear(); friends.putAll(collected)
        stOk++; stSumMs += total
        log("OK ${g.label()}: ${collected.size} prieteni, focusSec=$focusSec, " +
            "$total ms total ($conn ms conectare+schimb)")
        renderFriends()
        finishCycle()
    }

    private fun finishCycle(delay: Long? = null) {
        if (!running) return
        gws.values.forEach { it.fails *= 0.5 }
        val base = if (focusActive()) FAST_MS else intervalMs()
        val d = delay ?: (base + (base * 0.1 * (Math.random() * 2 - 1)).toLong())
        if (d > 10_000 && scanStarts.size < 4) stopScan()
        phase = "astept"
        scheduleNext(d)
    }

    private fun scheduleNext(d: Long) {
        ui.removeCallbacks(cycleRunnable)
        if (!running) return
        nextCycleAt = now + d
        ui.postDelayed(cycleRunnable, d)
        updateStatus()
    }

    // -----------------------------------------------------------------------
    // GATT
    private fun closeGatt() {
        val g = gatt ?: return
        gatt = null; rxChar = null; waitingResp = false
        try { g.disconnect() } catch (_: Exception) {}
        ui.postDelayed({ try { g.close() } catch (_: Exception) {} }, 600)
    }

    private val gattCb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, state: Int) = ui.post {
            if (g != gatt) return@post
            if (state == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                g.requestMtu(247)
            } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                if (waitingResp) fail("gateway-ul a inchis conexiunea inainte de raspuns", true)
                else fail("conectare esuata (status $status)", true)
            }
        }.let { }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) = ui.post {
            if (g != gatt) return@post
            if (mtu < 64) log("atentie: MTU $mtu, raspunsurile lungi vor fi taiate")
            g.discoverServices()
        }.let { }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) = ui.post {
            if (g != gatt) return@post
            val svc = g.getService(NUS)
            val tx = svc?.getCharacteristic(TX)
            rxChar = svc?.getCharacteristic(RX)
            if (tx == null || rxChar == null) { fail("serviciul NUS lipseste", true); return@post }
            g.setCharacteristicNotification(tx, true)
            val d = tx.getDescriptor(CCCD) ?: run { fail("TX fara CCCD", true); return@post }
            val ok = if (Build.VERSION.SDK_INT >= 33)
                g.writeDescriptor(d, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) ==
                    BluetoothStatusCodes.SUCCESS
            else {
                @Suppress("DEPRECATION")
                d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                @Suppress("DEPRECATION")
                g.writeDescriptor(d)
            }
            if (!ok) fail("nu pot activa notificarile", true)
        }.let { }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) =
            ui.post {
                if (g != gatt) return@post
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    fail("activare notificari esuata ($status)", true); return@post
                }
                ui.removeCallbacks(connTimeout)
                writeRequest(g)
            }.let { }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic,
                                             value: ByteArray) {
            val v = value.copyOf()
            ui.post { if (g == gatt) onFrame(v) }
        }

        @Deprecated("Android < 13")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            val v = c.value?.copyOf() ?: return
            ui.post { if (g == gatt) onFrame(v) }
        }
    }

    private fun writeRequest(g: BluetoothGatt) {
        val c = rxChar ?: return
        val type = if (c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0)
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        else BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        waitingResp = true
        ui.postDelayed(respTimeout, RESP_TIMEOUT_MS)
        val ok = if (Build.VERSION.SDK_INT >= 33)
            g.writeCharacteristic(c, request, type) == BluetoothStatusCodes.SUCCESS
        else {
            @Suppress("DEPRECATION")
            c.value = request
            c.writeType = type
            @Suppress("DEPRECATION")
            g.writeCharacteristic(c)
        }
        if (!ok) { fail("scrierea cererii a esuat", true); return }
        val kind = if (request[0].u == OP_FOCUS) "FOCUS" else "LOC"
        phase = "astept raspuns ${att?.label()}"
        log("> $kind ${request.size} B pe ${att?.label()}")
        updateStatus()
    }

    // -----------------------------------------------------------------------
    // Cadre de la gateway
    private fun onFrame(b: ByteArray) {
        if (att == null || b.isEmpty()) return
        when (b[0].u) {
            OP_MEMBERS -> {
                if (b.size < 6) { log("0x81 prea scurt (${b.size} B): ${hex(b)}"); return }
                val bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
                bb.get()
                val part = bb.get().u
                val last = bb.get().u
                val fs = bb.short.toInt() and 0xFFFF
                val n = bb.get().u
                if (part != expectPart) log("!!! asteptam partea $expectPart, a venit $part")
                expectPart = part + 1
                var got = 0
                for (i in 0 until n) {
                    if (bb.remaining() < 7) break
                    val m = bb.int
                    val age = bb.short.toInt() and 0xFFFF
                    val len = bb.get().u
                    if (bb.remaining() < len) break
                    val d = ByteArray(len); bb.get(d)
                    collected[m] = Friend(m, age, d, now)
                    got++
                }
                if (got < n) log("!!! partea $part declara $n prieteni, am putut citi $got (${b.size} B)")
                if (fs > 0 && focusSec == 0) log("cineva ma urmareste: focus $fs s, trec pe 4 s")
                focusSec = fs; focusSecAt = now
                log("< 0x81 parte $part${if (last == 1) " (ultima)" else ""}: $n prieteni, ${b.size} B")
                if (last == 1) success()
            }
            OP_ERR -> {
                val code = if (b.size > 1) b[1].u else 0
                if (code in 1..4) stErr[code]++
                val txt = ERR_TEXT[code] ?: "cod necunoscut"
                // 4 = gateway-ul e problema -> alt gateway; 1/2/3 nu se rezolva schimband gateway-ul
                fail("eroare 0x82 cod $code: $txt", gwFault = code == 4)
            }
            else -> log("cadru necunoscut: ${hex(b)}")
        }
    }

    // -----------------------------------------------------------------------
    // Prieteni
    private fun renderFriends() {
        friendsBox.removeAllViews()
        if (friends.isEmpty()) {
            friendsBox.addView(TextView(this).apply { text = "(niciun prieten activ in grup)"; textSize = 12f })
            return
        }
        for (f in friends.values) {
            val tv = TextView(this).apply { textSize = 12f; typeface = Typeface.MONOSPACE
                text = describe(f) }
            val btn = Button(this).apply { text = "FOCUS"; textSize = 11f; setOnClickListener {
                pendingFocus = f.mid
                myFocusUntil = now + FOCUS_MS
                log("FOCUS pe ${midHex(f.mid)} pentru 2 min")
                cycleNow()
            } }
            friendsBox.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(tv, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                addView(btn, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
            })
        }
    }

    private fun describe(f: Friend): String {
        val age = f.ageSec + (now - f.at) / 1000
        if (f.data.size != BLOB_LEN && f.data.size != BLOB_LEN_OLD)
            return "${midHex(f.mid)}  ${f.data.size} B: ${hex(f.data)}  (acum ${age}s)"
        val bb = ByteBuffer.wrap(f.data).order(ByteOrder.LITTLE_ENDIAN)
        val m = bb.int
        val lat = bb.int / 1e7
        val lon = bb.int / 1e7
        val ts = bb.int.toLong() and 0xFFFFFFFFL
        // format vechi (16 B) -> precizie necunoscuta
        val acc = if (f.data.size == BLOB_LEN) bb.short.toInt() and 0xFFFF else ACC_UNKNOWN
        val accTxt = if (acc == ACC_UNKNOWN) "±?" else "±$acc m"
        val dist = myLoc?.let { me ->
            val r = FloatArray(1)
            Location.distanceBetween(me.latitude, me.longitude, lat, lon, r)
            val myAcc = myAccM()
            when {
                acc == ACC_UNKNOWN || myAcc == ACC_UNKNOWN -> "  %.0f m (±?)".format(r[0])
                r[0] <= myAcc + acc -> "  aproape (sub ~${myAcc + acc} m)"
                else -> "  %.0f m (±%d)".format(r[0], myAcc + acc)
            }
        } ?: ""
        val bad = if (m != f.mid) "  (mid din date ${midHex(m)}!)" else ""
        return "${midHex(f.mid)}  %.6f, %.6f $accTxt  acum ${age}s$dist  ts ${fmt.format(Date(ts * 1000))}$bad"
            .format(lat, lon)
    }

    // -----------------------------------------------------------------------
    private val tick = object : Runnable {
        override fun run() {
            updateStatus()
            if (friends.isNotEmpty() && phase == "astept") {
                // reimprospateaza varsta afisata
                for (i in 0 until friendsBox.childCount) {
                    val row = friendsBox.getChildAt(i) as? LinearLayout ?: continue
                    val tv = row.getChildAt(0) as TextView
                    friends.values.elementAtOrNull(i)?.let { tv.text = describe(it) }
                }
            }
            ui.postDelayed(this, 1000)
        }
    }
}
