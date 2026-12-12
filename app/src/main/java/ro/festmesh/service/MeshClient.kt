package ro.festmesh.service

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import ro.festmesh.ble.Gateway
import ro.festmesh.ble.GatewayScanner
import ro.festmesh.ble.GatewaySelector
import ro.festmesh.ble.GattLink
import ro.festmesh.crypto.Identity
import ro.festmesh.data.Friend
import ro.festmesh.data.LocationSource
import ro.festmesh.data.Settings
import ro.festmesh.onboarding.Onboarding
import ro.festmesh.onboarding.Step
import ro.festmesh.protocol.Frame
import ro.festmesh.protocol.LocationBlob
import ro.festmesh.protocol.Protocol
import ro.festmesh.protocol.toHex
import ro.festmesh.protocol.toMidHex
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Ciclul aplicatiei, fara UI:
 *   scanare 2 s → scor pe fiecare gateway → alegere (histerezis) → conectare → MTU 247 →
 *   notificari pe TX → cerere LOC/FOCUS pe RX → parti 0x81 pana la ultim=1 (sau 0x82) → deconectare.
 * Urmatorul ciclu dupa interval (±10%), sau la 4 s cat timp cineva ma urmareste ori urmaresc eu.
 *
 * Ecranul citeste starea publica si asculta prin [Listener]. R5 (Radu) o expune ca StateFlow;
 * R4 muta obiectul intr-un serviciu care merge si cu ecranul stins. Totul ruleaza pe firul principal.
 */
class MeshClient(context: Context) {

    companion object {
        const val CONNECT_TIMEOUT_MS = 6000L // pana la notificari activate
        const val RESP_TIMEOUT_MS = 4000L    // de la scriere pana la ultima parte
        const val FAST_MS = 4000L            // ciclul in mod focus
        const val FOCUS_MS = 120_000L
        const val MAX_TRIES = 3
        // 2 s scanare + 8 s pauza = 3 porniri in 30 s: fiecare reincercare porneste o scanare noua
        const val NO_GATEWAY_RETRY_MS = 8000L
        const val LOG_LINES = 500

        /** Tag-ul din logcat: `adb logcat -s FestMesh` arata acelasi log ca ecranul de test. */
        const val TAG = "FestMesh"
    }

    interface Listener {
        fun onLog(line: String) {}
        /** S-a schimbat ceva din starea publica; ecranul se redeseneaza. */
        fun onChanged() {}
    }

    class Stats {
        var cycles = 0
        var ok = 0
        var connFail = 0
        var timeout = 0
        val err = IntArray(5) // dupa codul 0x82 (1..4)
        var sumMs = 0L
        var switches = 0
        val avgMs: Long get() = if (ok > 0) sumMs / ok else 0

        fun reset() {
            cycles = 0; ok = 0; connFail = 0; timeout = 0; err.fill(0); sumMs = 0; switches = 0
        }
    }

    private val ctx = context.applicationContext
    private val ui = Handler(Looper.getMainLooper())
    private val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val now get() = System.currentTimeMillis()

    var listener: Listener? = null

    /** Ultimele linii de log (si pentru un ecran deschis mai tarziu). */
    val logLines = ArrayDeque<String>()

    val settings = Settings(ctx)
    val mid: Int = settings.mid
    var gid: ByteArray = Identity.groupId(settings.group)
        private set
    val location = LocationSource(ctx)
    val stats = Stats()

    private val scanner = GatewayScanner(ctx, ui, ::log)
    private val selector = GatewaySelector(::log)
    private val link = GattLink(ctx, ui, object : GattLink.Events {
        override fun onLinkReady() {
            ui.removeCallbacks(connTimeout)
            writeRequest()
        }

        override fun onLinkFrame(frame: ByteArray) = onFrame(frame)

        override fun onLinkClosed(status: Int) {
            if (waitingResp) fail("gateway-ul a inchis conexiunea inainte de raspuns", true)
            else fail("conectare esuata (status $status)", true)
        }

        override fun onLinkError(why: String) = fail(why, true)
        override fun onLinkLog(message: String) = log(message)
    })

    // ---- stare publica (doar citire)
    var running = false
        private set
    var phase = "oprit"
        private set
    var nextCycleAt = 0L
        private set

    /** focusSec din ultimul 0x81: > 0 inseamna ca cineva ma urmareste. */
    var focusSec = 0
        private set

    private val _friends = LinkedHashMap<Int, Friend>()
    val friends: Map<Int, Friend> get() = _friends

    /** Creste la fiecare lista noua de prieteni (ecranul refoloseste randurile cat timp nu se schimba). */
    var friendsVersion = 0
        private set

    val gateways: Collection<Gateway> get() = scanner.gateways.values
    val currentAddr: String? get() = selector.currentAddr
    val currentGateway: Gateway? get() = selector.currentAddr?.let { scanner.gateways[it] }

    // ---- stare interna a ciclului
    private var intervalMs = settings.intervalSec * 1000L
    private var ranked = listOf<Gateway>()
    private var tryIdx = 0
    private var att: Gateway? = null
    private var waitingResp = false
    private var request = ByteArray(0)
    private var cycleStart = 0L
    private var connStart = 0L
    private var expectPart = 0
    private val collected = LinkedHashMap<Int, Friend>()
    private var focusSecAt = 0L
    private var myFocusUntil = 0L
    private var pendingFocus: Int? = null

    init {
        location.start() // GPS-ul se incalzeste de la deschidere, ca inainte
    }

    // =====================================================================================
    // Comenzi

    fun start(groupKey: String, intervalSec: Int?) {
        if (running) return
        if (!Onboarding.isReady(ctx)) {
            val step = Step.entries.first { it.required && !Onboarding.isSatisfied(ctx, it) }
            log("lipseste pasul „${step.title}” din ecranul de pornire; fa-l si apasa START")
            changed()
            return
        }
        gid = Identity.groupId(groupKey)
        setIntervalSec(intervalSec)
        settings.group = groupKey.trim()
        settings.intervalSec = (intervalMs / 1000).toInt()
        settings.autostart = true
        running = true
        log("start: gid=${gid.toHex()} mid=${mid.toMidHex()} interval=${intervalMs / 1000}s")
        location.start()
        startCycle()
    }

    /** save = true: STOP apasat de utilizator (nu mai porneste singur la deschidere). */
    fun stop(save: Boolean) {
        running = false
        ui.removeCallbacks(cycleRunnable)
        ui.removeCallbacks(afterScanRunnable)
        ui.removeCallbacks(connTimeout)
        ui.removeCallbacks(respTimeout)
        scanner.stop()
        closeLink()
        att = null
        phase = "oprit"
        if (save) {
            settings.autostart = false
            log("oprit")
        }
        changed()
    }

    /** Ciclu imediat (ACUM). Daca e oprit, porneste cu setarile salvate. */
    fun cycleNow() {
        if (!running) {
            start(settings.group, settings.intervalSec)
            return
        }
        if (link.isOpen || phase == "scanez") {
            log("ciclu deja in curs")
            return
        }
        ui.removeCallbacks(cycleRunnable)
        startCycle()
    }

    /** FOCUS pe un prieten: 2 minute de cicluri la 4 s, iar el afla ca il caut. */
    fun focus(targetMid: Int) {
        pendingFocus = targetMid
        myFocusUntil = now + FOCUS_MS
        log("FOCUS pe ${targetMid.toMidHex()} pentru 2 min")
        cycleNow()
    }

    /** Intervalul dintre cicluri; se poate schimba si in timpul rularii. Minim 2 s, implicit 30 s. */
    fun setIntervalSec(sec: Int?) {
        intervalMs = max(2, sec ?: 30) * 1000L
    }

    fun focusActive(): Boolean =
        (focusSec > 0 && now < focusSecAt + focusSec * 1000L) || now < myFocusUntil

    fun resetStats() {
        stats.reset()
        logLines.clear()
        changed()
    }

    /**
     * Aplicatia a revenit in fata (ecran aprins). O scanare pornita in fundal nu primeste nimic,
     * deci o repornesc; daca asteptam dupa „niciun gateway”, caut acum, fara START.
     */
    fun onForeground() {
        if (!running || link.isOpen || phase == "scanez") return
        if (scanner.scanning && scanner.recentStarts < 4) scanner.stop()
        if (phase == "niciun gateway") {
            log("aplicatia a revenit in fata: caut acum")
            ui.removeCallbacks(cycleRunnable)
            startCycle()
        }
    }

    /** La inchiderea ecranului (sau a serviciului, in R4). */
    fun shutdown() {
        stop(save = false)
        location.stop()
        listener = null
    }

    // =====================================================================================
    // Ciclul

    private val cycleRunnable = Runnable { startCycle() }
    private val afterScanRunnable = Runnable { afterScan() }
    private val connTimeout = Runnable { fail("timeout la conectare ($CONNECT_TIMEOUT_MS ms)", true) }
    private val respTimeout = Runnable {
        stats.timeout++
        fail("niciun raspuns complet in $RESP_TIMEOUT_MS ms", true)
    }

    private fun startCycle() {
        if (!running || link.isOpen) return
        cycleStart = now
        stats.cycles++
        phase = "scanez"
        // Android blocheaza peste 5 porniri de scanare in 30 s: in mod focus scanarea ramane pornita
        scanner.start()
        val wait = max(0L, scanner.scanSince + GatewaySelector.SCAN_MS - now)
        ui.postDelayed(afterScanRunnable, wait)
        changed()
    }

    private fun afterScan() {
        if (!running) return
        // Android ignora in tacere a 6-a pornire de scanare in 30 s: daca suntem aproape, nu oprim
        if (!focusActive() && scanner.recentStarts < 4) scanner.stop()
        val sorted = selector.rank(scanner.gateways.values, now)
        if (sorted.isEmpty()) {
            // O scanare pornita cat aplicatia e in fundal nu primeste nimic, nici dupa ce revine
            // ecranul (Android 10+, locatie „doar cat folosesc aplicatia”): nu o las pornita.
            if (scanner.recentStarts < 4) scanner.stop()
            log("niciun gateway la scanare, reincerc in ${NO_GATEWAY_RETRY_MS / 1000} s")
            phase = "niciun gateway"
            scheduleNext(NO_GATEWAY_RETRY_MS)
            return
        }
        log("scan: " + sorted.joinToString("  ") {
            "${it.label()} %.1f (med ${GatewaySelector.median(it.win)}, n=${it.win.size})".format(it.score)
        })
        val target = selector.choose(sorted, scanner.gateways)
        ranked = listOf(target) + sorted.filter { it !== target }
        tryIdx = 0
        val f = pendingFocus
        request = if (f != null) Protocol.focus(gid, mid, f) else Protocol.loc(gid, mid, myBlob())
        attempt()
    }

    /** Cei 18 B cu locatia mea (reala sau simulata) si precizia ei. */
    private fun myBlob(): ByteArray {
        val (lat, lon) = location.positionFor(mid)
        return LocationBlob(mid, lat, lon, now / 1000, location.accuracyM()).encode()
    }

    private fun attempt() {
        if (!running) return
        if (tryIdx >= min(ranked.size, MAX_TRIES)) {
            log("!!! toate incercarile din acest ciclu au esuat")
            phase = "esuat"
            finishCycle(min(intervalMs, 10_000L))
            return
        }
        val g = ranked[tryIdx]
        att = g
        waitingResp = false
        expectPart = 0
        collected.clear()
        connStart = now
        phase = "conectare ${g.label()}"
        link.open(g.device)
        ui.postDelayed(connTimeout, CONNECT_TIMEOUT_MS)
        changed()
    }

    private fun writeRequest() {
        waitingResp = true
        ui.postDelayed(respTimeout, RESP_TIMEOUT_MS)
        if (!link.write(request)) {
            fail("scrierea cererii a esuat", true)
            return
        }
        val kind = if (Protocol.opcode(request) == Protocol.OP_FOCUS) "FOCUS" else "LOC"
        phase = "astept raspuns ${att?.label()}"
        log("> $kind ${request.size} B pe ${att?.label()}")
        changed()
    }

    /**
     * gwFault = gateway-ul e de vina: penalizare si incerc imediat urmatorul din clasament,
     * fara histerezis. Altfel (erorile 1–3) schimbarea gateway-ului nu ajuta: termin ciclul.
     */
    private fun fail(why: String, gwFault: Boolean) {
        val g = att ?: return
        ui.removeCallbacks(connTimeout)
        ui.removeCallbacks(respTimeout)
        val wasConnecting = !waitingResp
        closeLink()
        att = null
        log("!!! ${g.label()}: $why")
        if (!gwFault) {
            finishCycle()
            return
        }
        if (wasConnecting) stats.connFail++
        g.fails += 1
        tryIdx++
        if (tryIdx < min(ranked.size, MAX_TRIES)) log("incerc imediat urmatorul: ${ranked[tryIdx].label()}")
        ui.postDelayed({ attempt() }, 300)
    }

    private fun success() {
        val g = att ?: return
        ui.removeCallbacks(respTimeout)
        closeLink()
        att = null
        val total = now - cycleStart
        val conn = now - connStart
        g.fails = 0.0
        if (selector.currentAddr != null && selector.currentAddr != g.addr) stats.switches++
        selector.currentAddr = g.addr
        if (Protocol.opcode(request) == Protocol.OP_FOCUS) pendingFocus = null
        _friends.clear()
        _friends.putAll(collected)
        friendsVersion++
        stats.ok++
        stats.sumMs += total
        log("OK ${g.label()}: ${collected.size} prieteni, focusSec=$focusSec, $total ms total ($conn ms conectare+schimb)")
        finishCycle()
    }

    private fun finishCycle(delay: Long? = null) {
        if (!running) return
        scanner.gateways.values.forEach { it.fails *= 0.5 }
        val base = if (focusActive()) FAST_MS else intervalMs
        val d = delay ?: (base + (base * 0.1 * (Math.random() * 2 - 1)).toLong())
        if (d > 10_000 && scanner.recentStarts < 4) scanner.stop()
        phase = "astept"
        scheduleNext(d)
    }

    private fun scheduleNext(d: Long) {
        ui.removeCallbacks(cycleRunnable)
        if (!running) return
        nextCycleAt = now + d
        ui.postDelayed(cycleRunnable, d)
        changed()
    }

    private fun closeLink() {
        link.close()
        waitingResp = false
    }

    // =====================================================================================
    // Cadre de la gateway

    private fun onFrame(b: ByteArray) {
        if (att == null || b.isEmpty()) return
        when (val f = Protocol.parse(b)) {
            is Frame.TooShort -> log("0x81 prea scurt (${b.size} B): ${b.toHex()}")
            is Frame.Members -> {
                if (f.part != expectPart) log("!!! asteptam partea $expectPart, a venit ${f.part}")
                expectPart = f.part + 1
                for (m in f.members) collected[m.mid] = Friend(m.mid, m.ageSec, m.blob, now)
                if (f.members.size < f.declared) {
                    log("!!! partea ${f.part} declara ${f.declared} prieteni, am putut citi ${f.members.size} (${b.size} B)")
                }
                if (f.focusSec > 0 && focusSec == 0) log("cineva ma urmareste: focus ${f.focusSec} s, trec pe 4 s")
                focusSec = f.focusSec
                focusSecAt = now
                log("< 0x81 parte ${f.part}${if (f.last) " (ultima)" else ""}: ${f.declared} prieteni, ${b.size} B")
                if (f.last) success()
            }
            is Frame.Error -> {
                if (f.code in 1..4) stats.err[f.code]++
                // 4 = gateway ocupat → alt gateway; 1/2/3 nu se rezolva schimband gateway-ul
                fail("eroare 0x82 cod ${f.code}: ${f.text}", gwFault = f.code == Protocol.ERR_BUSY)
            }
            is Frame.Unknown -> log("cadru necunoscut: ${b.toHex()}")
        }
    }

    // =====================================================================================

    private fun log(s: String) {
        Log.i(TAG, s)
        val line = "${fmt.format(Date())} $s"
        logLines.addLast(line)
        while (logLines.size > LOG_LINES) logLines.removeFirst()
        listener?.onLog(line)
    }

    private fun changed() {
        listener?.onChanged()
    }
}
