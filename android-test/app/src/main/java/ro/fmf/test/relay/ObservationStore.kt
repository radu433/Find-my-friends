// Observatiile releului: ce semnale de telefon am auzit, tinute ~2 min.
// Kotlin pur (fara Android), testat cu JUnit.

package ro.fmf.test.relay

/** „Am auzit telefonul (gid, mid) la RSSI rssi, ultima data la seenAtMs.” */
class Observation(
    val gid: ByteArray,
    val mid: Int,
    val rssi: Int,
    val seenAtMs: Long,
    /** De cate ori l-am auzit de cand e in lista (doar pentru ecranul de debug). */
    val hits: Int = 1,
    /** Inceputul ferestrei in care pastram RSSI-ul cel mai puternic. */
    internal val windowStartMs: Long = seenAtMs,
) {
    val key: String get() = keyOf(gid, mid)

    fun ageSec(nowMs: Long): Int =
        ((nowMs - seenAtMs).coerceAtLeast(0) / 1000).coerceAtMost(RelayProtocol.MAX_AGE_SEC.toLong()).toInt()

    companion object {
        fun keyOf(gid: ByteArray, mid: Int) = RelayProtocol.hex(gid) + ":" + "%08X".format(mid)
    }
}

/**
 * Reguli:
 * - o singura intrare per (gid, mid): pastram momentul cel mai nou;
 * - RSSI = cel mai puternic din ultimele [mergeWindowMs] (in multime RSSI-ul sare cu ±5–10 dB
 *   de la un pachet la altul, asa ca ultimul pachet singur minte);
 * - observatiile mai vechi de [ttlMs] (2 min) se sterg; asta e si „caratul” observatiei:
 *   daca nu am gateway acum, o trimit cand ajung langa unul, cat timp nu a expirat;
 * - semnalul meu propriu e ignorat.
 *
 * Sigur pentru apeluri din mai multe fire (callback-urile de scanare vin pe alt fir).
 */
class ObservationStore(
    val ttlMs: Long = 120_000,
    val mergeWindowMs: Long = 5_000,
) {
    private val map = LinkedHashMap<String, Observation>()
    private var selfKey: String? = null

    @Synchronized
    fun ignoreSelf(gid: ByteArray, mid: Int) {
        val k = Observation.keyOf(gid, mid)
        selfKey = k
        map.remove(k)
    }

    @Synchronized
    fun record(gid: ByteArray, mid: Int, rssi: Int, nowMs: Long) {
        val k = Observation.keyOf(gid, mid)
        if (k == selfKey) return
        val old = map[k]
        map[k] = when {
            old == null -> Observation(gid.copyOf(), mid, rssi, nowMs)
            nowMs - old.windowStartMs <= mergeWindowMs ->
                Observation(old.gid, mid, maxOf(old.rssi, rssi), maxOf(old.seenAtMs, nowMs),
                    old.hits + 1, old.windowStartMs)
            else -> Observation(old.gid, mid, rssi, maxOf(old.seenAtMs, nowMs), old.hits + 1, nowMs)
        }
    }

    @Synchronized
    fun prune(nowMs: Long) {
        map.values.removeAll { nowMs - it.seenAtMs > ttlMs }
    }

    /**
     * Cel mult [max] observatii pentru urmatorul ciclu: cele mai recente (pe trepte de 10 s),
     * iar intre cele la fel de recente, cele mai puternice.
     */
    @Synchronized
    fun pick(nowMs: Long, max: Int = RelayProtocol.MAX_ENTRIES): List<Observation> {
        prune(nowMs)
        return map.values
            .sortedWith(compareBy<Observation> { (nowMs - it.seenAtMs).coerceAtLeast(0) / 10_000 }
                .thenByDescending { it.rssi })
            .take(max)
    }

    /**
     * Dupa 0x83: scoate observatiile trimise, ca ciclul urmator sa trimita altele.
     * Daca am auzit telefonul din nou intre timp (seenAt mai nou), ramane in lista.
     */
    @Synchronized
    fun markSent(sent: List<Observation>) {
        for (s in sent) {
            val cur = map[s.key] ?: continue
            if (cur.seenAtMs <= s.seenAtMs) map.remove(s.key)
        }
    }

    /** Toate observatiile, cele mai noi primele (pentru ecranul de debug). */
    @Synchronized
    fun snapshot(nowMs: Long): List<Observation> {
        prune(nowMs)
        return map.values.sortedByDescending { it.seenAtMs }
    }

    @Synchronized
    fun size() = map.size

    @Synchronized
    fun clear() = map.clear()
}
