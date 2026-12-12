// Radar (A6): logica, fara Android, testata cu JUnit.
// Primeste RSSI-ul semnalului unui singur prieten si spune: cat de tare e (mediana pe 2 s),
// daca te apropii sau te departezi (mediana ultimelor 3 s fata de cele 3 s dinainte)
// si cat de des sa bipaie.

package ro.fmf.test.relay

class RadarTracker(
    val levelWindowMs: Long = 2_000,
    val trendWindowMs: Long = 3_000,
    /** Diferenta minima intre ferestre ca sa spunem „te apropii / te departezi” (RSSI sare ±5 dB). */
    val trendDb: Int = 3,
    /** Fara niciun pachet in atata timp -> „semnal pierdut”. */
    val lostMs: Long = 5_000,
) {
    enum class Trend { APROAPE, DEPARTE, STABIL, NECUNOSCUT }

    private val samples = ArrayDeque<Pair<Long, Int>>()   // (timp, rssi)

    @Synchronized
    fun add(rssi: Int, nowMs: Long) {
        samples.addLast(nowMs to rssi)
        while (samples.isNotEmpty() && nowMs - samples.first().first > 2 * trendWindowMs + 1_000)
            samples.removeFirst()
    }

    @Synchronized
    fun clear() = samples.clear()

    @Synchronized
    fun isLost(nowMs: Long) = samples.isEmpty() || nowMs - samples.last().first > lostMs

    /** Puterea curenta (mediana pe ultimele 2 s), null daca nu am nimic recent. */
    @Synchronized
    fun level(nowMs: Long): Int? {
        if (isLost(nowMs)) return null
        return median(samples.filter { nowMs - it.first <= levelWindowMs }.map { it.second })
            ?: samples.last().second
    }

    @Synchronized
    fun trend(nowMs: Long): Trend {
        if (isLost(nowMs)) return Trend.NECUNOSCUT
        val recent = samples.filter { nowMs - it.first <= trendWindowMs }.map { it.second }
        val before = samples.filter { nowMs - it.first in (trendWindowMs + 1)..(2 * trendWindowMs) }
            .map { it.second }
        if (recent.size < 2 || before.size < 2) return Trend.NECUNOSCUT
        val d = median(recent)!! - median(before)!!
        return when {
            d >= trendDb -> Trend.APROAPE
            d <= -trendDb -> Trend.DEPARTE
            else -> Trend.STABIL
        }
    }

    companion object {
        /** -100 dBm (departe) -> bip la 2 s; -45 dBm sau mai tare (langa tine) -> bip la 0,15 s. */
        fun beepIntervalMs(rssi: Int): Long {
            val x = ((rssi.coerceIn(-100, -45) + 100) / 55.0)   // 0 = departe, 1 = aproape
            return (2_000 - x * 1_850).toLong()
        }

        /** 0..100 pentru bara de pe ecran. */
        fun percent(rssi: Int): Int = ((rssi.coerceIn(-100, -40) + 100) * 100 / 60)

        fun median(v: List<Int>): Int? {
            if (v.isEmpty()) return null
            val s = v.sorted()
            return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
        }
    }
}
