package ro.festmesh.app.service

import ro.festmesh.app.protocol.GatewayPosition
import kotlin.math.log10
import kotlin.math.max

// Alegerea gateway-ului: scor + histerezis, portat din MainActivity (android-test), referinta 39/39 cicluri.
// Kotlin pur: primeste anunturile (adresa, id, putere, incarcare, RSSI, momentul) si decide pe cine incerci.

/** Ce stim despre un gateway auzit la scanare. */
class GatewayState internal constructor(val address: String) {
    var id = 0; internal set
    var name = ""; internal set
    var txPowerDbm = 0; internal set
    var load = 0; internal set

    /**
     * Pozitia anuntata in scan response (comanda P din firmware). Pastrata cand un pachet vine fara scan response:
     * doar o valoare noua o inlocuieste. null = gateway-ul n-are pozitie setata (sau n-am primit-o inca).
     */
    var position: GatewayPosition? = null; internal set

    /** (moment, RSSI), pastrate [GatewaySelector.KEEP_SAMPLES_MS]. */
    internal val samples = ArrayDeque<Pair<Long, Int>>()

    /** RSSI-urile din ultima fereastra de scanare (2 s). Goala = nu s-a auzit la ultima scanare. */
    var window: List<Int> = emptyList(); internal set

    /** Anunturi/s, mediat exponential intre scanari. */
    var rate = Double.NaN; internal set
    var score = Double.NaN; internal set

    /** Penalizarea pentru esecuri: +1 la fiecare esec, injumatatita la sfarsitul fiecarui ciclu, 0 la succes. */
    var fails = 0.0; internal set

    val medianRssi: Int? get() = if (window.isEmpty()) null else GatewaySelector.median(window)

    fun label(): String = name.ifEmpty { "GW-%04X".format(id) }
    override fun toString() = label()
}

/** Rezultatul unei scanari: [ranked] in ordinea incercarilor; primul e tinta aleasa (cu histerezis). */
class Selection(val ranked: List<GatewayState>, val log: String) {
    val target: GatewayState get() = ranked.first()
}

class GatewaySelector {

    companion object {
        /** Fereastra pentru mediana RSSI si pentru rata de anunturi. */
        const val SCAN_MS = 2_000L
        /** dB pierduti per cerere/minut de incarcare. */
        const val K_LOAD = 0.1
        const val FAIL_PEN_DB = 10.0
        const val HYST_DB = 5.0
        const val HYST_SCANS = 2
        /** Depasit cu atat de mult: schimb imediat, fara sa astept a doua scanare. */
        const val SWITCH_NOW_DB = 15.0
        const val KEEP_SAMPLES_MS = 15_000L
        /** Rata minima in log10, ca un gateway cu un singur anunt sa nu ia -infinit. */
        const val MIN_RATE = 0.5
        /** rata = 0,6·veche + 0,4·noua (cu putine anunturi pe fereastra, rata bruta sare cu ±5 dB). */
        const val RATE_OLD_WEIGHT = 0.6
        /** Gateway fara serviciul NUS (nici dupa golirea cache-ului GATT): scos din alegere atat. */
        const val EXCLUDE_NO_NUS_MS = 120_000L
        /**
         * Gateway-ul curent e „disparut” abia dupa atatea scanari la rand fara el (decis 12.12): Huawei prinde
         * 1–4 anunturi per placa in 2 s si o placa „disparea” fals la o singura scanare.
         */
        const val MISSING_SCANS = 2

        fun median(v: List<Int>): Int {
            val s = v.sorted()
            return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
        }

        /** scor = −pierdere + 10·log10(rata) − k·incarcare − penalizare esecuri; pierdere = putere anuntata − RSSI median. */
        fun score(txPowerDbm: Int, medianRssi: Int, rate: Double, load: Int, fails: Double): Double =
            -(txPowerDbm - medianRssi) + 10 * log10(max(rate, MIN_RATE)) - K_LOAD * load - FAIL_PEN_DB * fails
    }

    private val gws = LinkedHashMap<String, GatewayState>()

    /** Gateway-ul cu care a reusit ultimul ciclu (se schimba doar la succes). */
    var currentAddress: String? = null
        private set

    /**
     * Cate scanari la rand gateway-ul curent a fost depasit cu >= 5 dB de ORICARE alt gateway.
     * Nu conteaza daca intrecatorul e acelasi la fiecare scanare (bug-ul vazut de Alex pe Huawei:
     * cu doua gateway-uri care isi luau randul pe primul loc, seria se reseta mereu si telefonul ramanea pe −58 dBm).
     */
    private var streak = 0

    /** Cate scanari la rand gateway-ul curent n-a fost auzit deloc. */
    private var currentMissing = 0

    /** adresa -> pana cand e scos din alegere (ex. conectat, dar fara NUS). */
    private val excludedUntil = HashMap<String, Long>()

    val gateways: List<GatewayState> get() = gws.values.toList()

    /** Scoate gateway-ul din alegere pentru [forMs] (penalizarea de 10 dB nu ajunge cand e cu 20+ dB mai aproape). */
    fun exclude(address: String, nowMs: Long, forMs: Long = EXCLUDE_NO_NUS_MS) {
        excludedUntil[address] = nowMs + forMs
    }

    fun isExcluded(address: String, nowMs: Long): Boolean = (excludedUntil[address] ?: 0L) > nowMs
    val current: GatewayState? get() = currentAddress?.let { gws[it] }

    fun onAdvert(
        address: String, id: Int, txPowerDbm: Int, load: Int, rssi: Int, nowMs: Long, name: String? = null,
        position: GatewayPosition? = null,
    ) {
        val g = gws.getOrPut(address) { GatewayState(address) }
        if (position != null) g.position = position
        g.id = id
        g.txPowerDbm = txPowerDbm
        g.load = load
        if (!name.isNullOrBlank()) g.name = name.trim()
        g.samples.addLast(nowMs to rssi)
        while (g.samples.isNotEmpty() && nowMs - g.samples.first().first > KEEP_SAMPLES_MS) g.samples.removeFirst()
    }

    /** Dupa scanare: recalculeaza scorurile si alege tinta. null = niciun gateway auzit in ultimele 2 s. */
    fun evaluate(nowMs: Long): Selection? {
        for (g in gws.values) {
            g.window = g.samples.filter { it.first >= nowMs - SCAN_MS }.map { it.second }
            if (g.window.isNotEmpty()) {
                val r = g.window.size / (SCAN_MS / 1000.0)
                g.rate = if (g.rate.isNaN()) r else RATE_OLD_WEIGHT * g.rate + (1 - RATE_OLD_WEIGHT) * r
            }
            g.score = if (g.window.isEmpty()) Double.NaN else score(g.txPowerDbm, median(g.window), g.rate, g.load, g.fails)
        }
        val cur = current
        if (cur != null) currentMissing = if (cur.window.isEmpty()) currentMissing + 1 else 0
        val sorted = gws.values.filter { it.window.isNotEmpty() && !isExcluded(it.address, nowMs) }
            .sortedByDescending { it.score }
        if (sorted.isEmpty()) return null

        val best = sorted[0]
        val why: String
        val target = when {
            cur == null -> {
                streak = 0; why = "prima alegere: ${best.label()} (scor %.1f)".format(best.score); best
            }
            isExcluded(cur.address, nowMs) -> {
                streak = 0; why = "${cur.label()} e scos din alegere -> trec imediat pe ${best.label()}"; best
            }
            cur.window.isEmpty() && currentMissing >= MISSING_SCANS -> {
                // gateway-ul curent nu mai apare de 2 scanari la rand: schimb imediat, fara histerezis
                streak = 0
                why = "${cur.label()} nu mai apare ($currentMissing scanari la rand) -> trec imediat pe ${best.label()}"
                best
            }
            cur.window.isEmpty() -> {
                // o singura scanare fara el: incerc tot pe el; daca a disparut de fapt, conectarea esueaza
                // si se aplica excepția „conectare esuata” (trec pe urmatorul din clasament)
                why = "${cur.label()} nu apare la aceasta scanare ($currentMissing/$MISSING_SCANS), incerc tot pe el"
                cur
            }
            best === cur -> {
                streak = 0; why = "raman pe ${cur.label()}"; cur
            }
            best.score >= cur.score + SWITCH_NOW_DB -> {
                why = "trec imediat de pe ${cur.label()} pe ${best.label()} (+%.1f dB >= %.0f dB)"
                    .format(best.score - cur.score, SWITCH_NOW_DB)
                streak = 0
                best
            }
            best.score >= cur.score + HYST_DB -> {
                // seria nu cere acelasi castigator: tinta e cel mai bun din scanarea curenta
                streak++
                val d = best.score - cur.score
                if (streak >= HYST_SCANS) {
                    why = "trec de pe ${cur.label()} pe ${best.label()} (+%.1f dB, %d scanari la rand)".format(d, streak)
                    streak = 0
                    best
                } else {
                    why = "${best.label()} mai bun cu %.1f dB (%d/%d), raman pe ${cur.label()}".format(d, streak, HYST_SCANS)
                    cur
                }
            }
            else -> {
                streak = 0; why = "raman pe ${cur.label()}"; cur
            }
        }
        val scan = sorted.joinToString("  ") {
            "${it.label()} %.1f (med ${median(it.window)}, n=${it.window.size})".format(it.score)
        }
        return Selection(listOf(target) + sorted.filter { it !== target }, "scan: $scan | $why")
    }

    /** Conectare esuata, timeout sau eroarea 4: gateway-ul e de vina. */
    fun onAttemptFailed(address: String) {
        gws[address]?.let { it.fails += 1 }
    }

    /** Ciclu reusit pe [address]. Intoarce true daca s-a schimbat gateway-ul curent. */
    fun onSuccess(address: String): Boolean {
        val switched = currentAddress != null && currentAddress != address
        gws[address]?.fails = 0.0
        if (currentAddress != address) currentMissing = 0
        currentAddress = address
        return switched
    }

    /** La sfarsitul fiecarui ciclu (reusit sau nu): penalizarile se injumatatesc. */
    fun endCycle() {
        gws.values.forEach { it.fails *= 0.5 }
    }
}
