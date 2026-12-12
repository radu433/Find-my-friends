package ro.festmesh.app.service

import kotlin.math.min
import ro.festmesh.app.protocol.ERR_BUSY

// Regulile ciclului, portate din MainActivity (android-test). Kotlin pur.

object CycleRules {
    /** Pana la notificari activate pe TX. */
    const val CONNECT_TIMEOUT_MS = 6_000L
    /** De la scrierea cererii pana la ultima parte 0x81 (sau 0x82). */
    const val RESP_TIMEOUT_MS = 4_000L
    /** Ciclul rapid: cat timp cineva ma urmareste (focusSec > 0) sau am pornit eu un FOCUS. */
    const val FAST_MS = 4_000L
    const val FOCUS_MS = 120_000L
    const val MAX_TRIES = 3
    const val DEFAULT_INTERVAL_MS = 30_000L
    const val MIN_INTERVAL_MS = 30_000L
    const val MAX_INTERVAL_MS = 60_000L
    /** Niciun gateway la scanare, lipsesc permisiunile, Bluetooth oprit, niciun grup. */
    const val RETRY_SOON_MS = 5_000L
    /** Toate incercarile din ciclu au esuat: nu astept un interval intreg. */
    const val MAX_RETRY_AFTER_FAIL_MS = 10_000L
    /** Pauza intre incercari pe gateway-uri diferite in acelasi ciclu. */
    const val NEXT_TRY_MS = 300L
    /** ±10% pe interval, ca telefoanele sa nu se sincronizeze. */
    const val JITTER = 0.1

    fun clampInterval(ms: Long): Long = ms.coerceIn(MIN_INTERVAL_MS, MAX_INTERVAL_MS)

    /** Pauza pana la ciclul urmator, dupa un ciclu terminat normal. [random01] in [0, 1). */
    fun nextDelayMs(focusActive: Boolean, intervalMs: Long, random01: Double): Long {
        val base = if (focusActive) FAST_MS else clampInterval(intervalMs)
        return base + (base * JITTER * (random01 * 2 - 1)).toLong()
    }

    fun delayAfterAllTriesFailedMs(intervalMs: Long): Long = min(clampInterval(intervalMs), MAX_RETRY_AFTER_FAIL_MS)

    /** Mai incerc un gateway in acest ciclu? Max 3 incercari, cel mult cate gateway-uri am auzit. */
    fun canTry(tryIndex: Int, candidates: Int): Boolean = tryIndex < min(candidates, MAX_TRIES)

    /** GATT_ERROR generic de pe Android: apare des la prima conectare si de obicei trece la a doua incercare. */
    const val GATT_STATUS_133 = 133
    const val RETRY_SAME_GATEWAY_MS = 300L

    /**
     * Conectare picata cu status 133: o singura reincercare pe ACELASI gateway dupa ~300 ms, fara penalizare;
     * daca pica si a doua oara, failover ca la orice alt esec.
     */
    fun retrySameGateway(gattStatus: Int?, whileConnecting: Boolean, alreadyRetried: Boolean): Boolean =
        whileConnecting && gattStatus == GATT_STATUS_133 && !alreadyRetried

    enum class OnError { TRY_OTHER_GATEWAY, END_CYCLE }

    /** 4 (gateway ocupat) se rezolva cu alt gateway; 1/2/3 (casa grupului, cadru invalid) nu. */
    fun onGatewayError(code: Int): OnError = if (code == ERR_BUSY) OnError.TRY_OTHER_GATEWAY else OnError.END_CYCLE
}

/** Modul focus: ma urmareste cineva (focusSec din 0x81) sau urmaresc eu pe cineva (2 min). */
class FocusState {
    var focusSec = 0
        private set
    private var focusSecAt = 0L
    private var myFocusUntil = 0L
    private var myFocusMid: Int? = null

    /** FOCUS de trimis la ciclul urmator (0x02 in loc de 0x01). */
    var pendingFocusMid: Int? = null
        private set

    fun onResponse(focusSec: Int, nowMs: Long) {
        this.focusSec = focusSec
        focusSecAt = nowMs
    }

    fun requestFocus(mid: Int, nowMs: Long) {
        pendingFocusMid = mid
        myFocusMid = mid
        myFocusUntil = nowMs + CycleRules.FOCUS_MS
    }

    /** Gateway-ul a raspuns la 0x02. */
    fun onFocusDelivered(nowMs: Long) {
        pendingFocusMid = null
        lastFocusSentAt = nowMs
    }

    private var lastFocusSentAt = 0L

    /**
     * Starea FOCUS sta pe casa grupului: daca se muta casa (placa scoasa/repusa), prietenul nu mai stie ca il urmaresc
     * si revine la 30 s (testul pe placi, 12.12). Retrimit 0x02 doar daca vechimea lui ramane > 15 s si cel mult
     * o data la 30 s: 0x02 nu-mi salveaza locatia, deci nu-l trimit la fiecare ciclu.
     * [friendAgeSec] null = nu-l am deloc pe ecran (tot motiv de retrimitere).
     */
    fun shouldResend(nowMs: Long, friendAgeSec: Int?): Boolean =
        isMyFocusActive(nowMs) && myFocusMid != null && pendingFocusMid == null &&
            (friendAgeSec == null || friendAgeSec > FOCUS_STALE_SEC) &&
            nowMs - lastFocusSentAt >= FOCUS_RESEND_MIN_MS

    fun resend() {
        pendingFocusMid = myFocusMid
    }

    companion object {
        const val FOCUS_STALE_SEC = 15
        const val FOCUS_RESEND_MIN_MS = 30_000L
    }

    fun isWatched(nowMs: Long): Boolean = focusSec > 0 && nowMs < focusSecAt + focusSec * 1000L
    fun isMyFocusActive(nowMs: Long): Boolean = nowMs < myFocusUntil
    fun isActive(nowMs: Long): Boolean = isWatched(nowMs) || isMyFocusActive(nowMs)

    /** Prietenul pe care l-am pus in FOCUS, cat timp focusul meu e activ. */
    fun focusedMid(nowMs: Long): Int? = myFocusMid.takeIf { isMyFocusActive(nowMs) }
}

/**
 * Android ignora in tacere a 6-a pornire de scanare in 30 s (limita e pe aplicatie).
 * Ca in aplicatia de test: in focus scanarea ramane pornita intre cicluri, iar cand suntem aproape de limita nu o oprim.
 */
class ScanStartLimiter(val maxStarts: Int = 5, val windowMs: Long = 30_000L) {
    private val starts = ArrayDeque<Long>()

    private fun prune(nowMs: Long) {
        while (starts.isNotEmpty() && nowMs - starts.first() > windowMs) starts.removeFirst()
    }

    fun recentStarts(nowMs: Long): Int { prune(nowMs); return starts.size }
    fun canStart(nowMs: Long): Boolean = recentStarts(nowMs) < maxStarts
    fun recordStart(nowMs: Long) { prune(nowMs); starts.addLast(nowMs) }

    /** Cat mai trebuie asteptat pana la o pornire permisa (0 = acum). */
    fun msUntilSlot(nowMs: Long): Long =
        if (canStart(nowMs)) 0 else windowMs - (nowMs - starts.first()) + 1

    /** Dupa fereastra de scanare: oprim doar daca nu suntem in focus si mai avem loc de porniri. */
    fun shouldStopAfterScan(nowMs: Long, focusActive: Boolean): Boolean =
        !focusActive && recentStarts(nowMs) < maxStarts - 1

    /** Inaintea unei pauze lungi (> 10 s) nu are rost sa tinem scanarea pornita. */
    fun shouldStopWhileWaiting(nowMs: Long, delayMs: Long): Boolean =
        delayMs > 10_000 && recentStarts(nowMs) < maxStarts - 1
}
