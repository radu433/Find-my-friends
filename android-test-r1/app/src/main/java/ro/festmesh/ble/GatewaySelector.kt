package ro.festmesh.ble

import kotlin.math.log10
import kotlin.math.max

/**
 * Alegerea gateway-ului: scor pe fiecare + histerezis, ca telefonul sa nu sara intre doua
 * gateway-uri cu semnal apropiat.
 *
 *   scor = −(putere − mediana RSSI) + 10·log10(rata reclamelor) − 0,1·incarcare − 10·esecuri
 *
 * Trecem pe alt gateway daca cel curent e depasit cu cel putin 5 dB la 2 scanari la rand (de
 * oricare altul, nu neaparat acelasi: in miscare castigatorul se schimba de la o scanare la alta),
 * imediat daca e depasit cu cel putin 15 dB, sau imediat daca cel curent nu mai apare.
 */
class GatewaySelector(private val log: (String) -> Unit) {

    companion object {
        const val SCAN_MS = 2000L  // fereastra pentru mediana RSSI
        const val HYST_DB = 5.0
        const val HYST_SCANS = 2
        const val HYST_NOW_DB = 15.0 // diferenta la care trecem imediat, fara a doua scanare
        const val K_LOAD = 0.1     // dB pierduti per cerere/minut
        const val FAIL_PEN_DB = 10.0

        fun median(v: List<Int>): Int {
            val s = v.sorted()
            return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
        }
    }

    /** Gateway-ul cu care a mers ultimul ciclu. */
    var currentAddr: String? = null

    /** Cate scanari la rand a fost depasit gateway-ul curent cu cel putin HYST_DB. */
    private var streak = 0

    /**
     * Calculeaza fereastra, rata si scorul fiecarui gateway pentru scanarea care tocmai s-a
     * terminat. Intoarce gateway-urile vazute in fereastra, cel mai bun primul.
     */
    fun rank(gateways: Collection<Gateway>, now: Long): List<Gateway> {
        for (g in gateways) {
            g.win = g.samples.filter { it.first >= now - SCAN_MS }.map { it.second }
            if (g.win.isNotEmpty()) {
                // cu putine reclame pe fereastra, rata bruta sare cu ±5 dB intre scanari
                val r = g.win.size / (SCAN_MS / 1000.0)
                g.rate = if (g.rate.isNaN()) r else 0.6 * g.rate + 0.4 * r
            }
            g.score = if (g.win.isEmpty()) Double.NaN else score(g)
        }
        return gateways.filter { it.win.isNotEmpty() }.sortedByDescending { it.score }
    }

    fun score(g: Gateway): Double {
        val loss = g.txPower - median(g.win)
        return -loss + 10 * log10(max(g.rate, 0.5)) - K_LOAD * g.load - FAIL_PEN_DB * g.fails
    }

    /** Alege tinta ciclului din lista sortata (nevida), aplicand histerezisul. */
    fun choose(sorted: List<Gateway>, byAddr: Map<String, Gateway>): Gateway {
        val best = sorted[0]
        val cur = currentAddr?.let { byAddr[it] }
        return when {
            cur == null -> {
                log("prima alegere: ${best.label()} (scor %.1f)".format(best.score))
                streak = 0
                best
            }
            cur.win.isEmpty() -> {
                log("${cur.label()} nu mai apare -> trec imediat pe ${best.label()}")
                streak = 0
                best
            }
            best === cur -> {
                streak = 0
                cur
            }
            best.score >= cur.score + HYST_DB -> {
                streak++
                val d = best.score - cur.score
                if (d >= HYST_NOW_DB) {
                    log("trec imediat de pe ${cur.label()} pe ${best.label()} (+%.1f dB)".format(d))
                    streak = 0
                    best
                } else if (streak >= HYST_SCANS) {
                    log("trec de pe ${cur.label()} pe ${best.label()} (+%.1f dB, %d scanari la rand)".format(d, streak))
                    streak = 0
                    best
                } else {
                    log("${best.label()} mai bun cu %.1f dB (%d/%d), raman pe ${cur.label()}".format(d, streak, HYST_SCANS))
                    cur
                }
            }
            else -> {
                streak = 0
                cur
            }
        }
    }
}
