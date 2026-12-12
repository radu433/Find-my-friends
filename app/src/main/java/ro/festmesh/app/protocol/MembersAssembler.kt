package ro.festmesh.app.protocol

/**
 * Aduna partile 0x81 ale unui raspuns pana la `ultim = 1`.
 * Nu exista numar total de parti: raspunsul e complet la partea cu last = true.
 * Timeout-ul (4 s) ramane la serviciu (R4); aici doar se aduna si se semnaleaza problemele.
 * Un obiect per conexiune; [reset] inainte de ciclul urmator.
 */
class MembersAssembler {

    private val byMid = LinkedHashMap<Int, Entry>()
    private val seenParts = sortedSetOf<Int>()
    private val _problems = ArrayList<String>()
    private var expectedPart = 0

    /** A sosit partea cu last = true. */
    var isComplete = false
        private set

    /** focusSec din ultima parte primita (> 0: cineva m-a pus in FOCUS). */
    var focusSec = 0
        private set

    /** Membrii adunati, cate unul per mid (ultima valoare primita), in ordinea primei aparitii. */
    val members: List<Entry> get() = byMid.values.toList()

    /** Parti lipsa, in alta ordine, repetate, trunchiate, mid-uri duplicate. Goala = raspuns curat. */
    val problems: List<String> get() = _problems.toList()

    /** Complet si fara probleme. */
    val isClean: Boolean get() = isComplete && _problems.isEmpty()

    /** Adauga o parte. Intoarce [isComplete]. */
    fun add(p: Frame.MembersPart): Boolean {
        if (isComplete) {
            _problems += "partea ${p.part} a venit dupa ultima parte; ignorata"
            return true
        }
        when {
            p.part in seenParts -> _problems += "partea ${p.part} primita de doua ori"
            p.part != expectedPart -> _problems += "asteptam partea $expectedPart, a venit ${p.part}"
        }
        seenParts += p.part
        expectedPart = maxOf(expectedPart, p.part + 1)
        p.problem?.let { _problems += "partea ${p.part}: $it" }
        for (e in p.entries) {
            if (byMid.containsKey(e.mid)) _problems += "mid %08X repetat; pastrez ultima valoare".format(e.mid)
            byMid[e.mid] = e
        }
        focusSec = p.focusSec
        if (p.last) {
            isComplete = true
            val missing = (0..p.part).filter { it !in seenParts }
            if (missing.isNotEmpty()) _problems += "lipsesc partile ${missing.joinToString()}"
        }
        return isComplete
    }

    fun reset() {
        byMid.clear()
        seenParts.clear()
        _problems.clear()
        expectedPart = 0
        isComplete = false
        focusSec = 0
    }
}
