package ro.festmesh.app.data

import android.location.Location
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Date false pentru ecrane, pana e gata repository-ul real (R4).
 * Ruleaza pe [scope] (in aplicatie: viewModelScope) si se opreste odata cu el.
 *
 * Simuleaza 4 prieteni care se misca incet, cu actualizare la 1 s:
 *  - aproape si precis (±5 m) – trece cand sub, cand peste pragul „aproape”;
 *  - la ~120 m, ±25 m;
 *  - prin RELAY, ±10 m, la ~60 m;
 *  - precizie necunoscuta (null), vechime ~150 s, nu se misca.
 * Vechimea creste cu 1 s si revine la 0 la fiecare „update” (30 s; 4 s pentru prietenul in FOCUS).
 * Dupa stop() pozitiile raman pe loc si vechimile continua sa creasca, ca in aplicatia reala.
 */
class FakeFriendsRepository(
    scope: CoroutineScope,
    autoStart: Boolean = true,
) : FriendsRepository {

    companion object {
        // aceleasi coordonate ca pozitia simulata din aplicatia de test (MainActivity.FAKE_LAT/LON)
        const val FAKE_LAT = 44.4268
        const val FAKE_LON = 26.1025
        const val MY_ACCURACY_M = 8
        const val GATEWAY = "FestGW-C2F0"

        const val TICK_MS = 1000L
        const val CYCLE_SEC = 30   // interval normal de update
        const val FAST_SEC = 4     // in mod focus (FAST_MS din aplicatia de test)
        const val FOCUS_SEC = 120  // FOCUS_MS din aplicatia de test

        private const val M_PER_DEG_LAT = 111_320.0
    }

    /** Un prieten simulat: se misca pe un cerc de raza wobbleM in jurul unui centru (metri fata de mine). */
    private class Sim(
        val mid: Int,
        val northM: Double,
        val eastM: Double,
        val wobbleM: Double,
        val periodSec: Int,
        val accuracyM: Int?,
        val source: Source,
        var ageSec: Int,
        /** Locatie veche care nu se mai actualizeaza: vechimea oscileaza intre staleBaseSec si +30 s. */
        val staleBaseSec: Int? = null,
    ) {
        var lat = 0.0
        var lon = 0.0
    }

    private val myPos = MyPosition(FAKE_LAT, FAKE_LON, MY_ACCURACY_M)

    private val sims = listOf(
        Sim(0x1A2B3C4D, northM = 6.0, eastM = 5.0, wobbleM = 7.0, periodSec = 180,
            accuracyM = 5, source = Source.DIRECT, ageSec = 0),
        Sim(0x5E6F7081, northM = 95.0, eastM = 75.0, wobbleM = 15.0, periodSec = 300,
            accuracyM = 25, source = Source.DIRECT, ageSec = 10),
        Sim(0x92A3B4C5.toInt(), northM = -40.0, eastM = 45.0, wobbleM = 8.0, periodSec = 240,
            accuracyM = 10, source = Source.RELAY, ageSec = 20),
        Sim(0xD6E7F809.toInt(), northM = -180.0, eastM = -170.0, wobbleM = 0.0, periodSec = 1,
            accuracyM = null, source = Source.DIRECT, ageSec = 150, staleBaseSec = 150),
    )

    private val _members = MutableStateFlow<List<Member>>(emptyList())
    private val _status = MutableStateFlow(
        LinkStatus(running = false, gateway = null, lastOkAgoSec = null, lastError = null, focusActive = false))
    private val _myPosition = MutableStateFlow<MyPosition?>(myPos)

    override val members: StateFlow<List<Member>> = _members.asStateFlow()
    override val status: StateFlow<LinkStatus> = _status.asStateFlow()
    override val myPosition: StateFlow<MyPosition?> = _myPosition.asStateFlow()

    private var t = 0                 // secunde de la creare
    private var running = false
    private var everOk = false        // inainte de primul start nu exista date
    private var sinceOkSec = 0        // secunde de la ultimul ciclu reusit
    private var focusMid: Int? = null
    private var focusLeftSec = 0

    init {
        sims.forEach { move(it) }
        if (autoStart) start()
        scope.launch {
            while (isActive) {
                delay(TICK_MS)
                tick()
            }
        }
    }

    override fun start() {
        if (running) return
        running = true
        everOk = true
        sinceOkSec = 0  // ca in aplicatia reala: primul ciclu porneste imediat
        publish()
    }

    override fun stop() {
        if (!running) return
        running = false
        publish()
    }

    override fun focus(mid: Int) {
        focusMid = mid
        focusLeftSec = FOCUS_SEC
        publish()
    }

    private fun tick() {
        t++
        if (focusLeftSec > 0 && --focusLeftSec == 0) focusMid = null
        val cycle = if (focusMid != null) FAST_SEC else CYCLE_SEC
        if (everOk) sinceOkSec++
        if (running && sinceOkSec >= cycle) sinceOkSec = 0
        for (s in sims) {
            s.ageSec++
            if (!running) continue
            val base = s.staleBaseSec
            if (base != null) {
                if (s.ageSec >= base + CYCLE_SEC) s.ageSec = base
            } else {
                move(s)
                if (s.ageSec >= if (s.mid == focusMid) FAST_SEC else CYCLE_SEC) s.ageSec = 0
            }
        }
        publish()
    }

    private fun move(s: Sim) {
        val a = 2 * PI * t / s.periodSec
        val north = s.northM + s.wobbleM * sin(a)
        val east = s.eastM + s.wobbleM * cos(a)
        s.lat = FAKE_LAT + north / M_PER_DEG_LAT
        s.lon = FAKE_LON + east / (M_PER_DEG_LAT * cos(FAKE_LAT * PI / 180))
    }

    private fun publish() {
        val me = _myPosition.value
        _members.value = if (!everOk) emptyList() else sims.map { s ->
            Member(
                mid = s.mid,
                lat = s.lat,
                lon = s.lon,
                accuracyM = s.accuracyM,
                ageSec = s.ageSec,
                source = s.source,
                distanceM = me?.let { distance(it, s.lat, s.lon) },
                uncertaintyM = me?.let { uncertainty(it.accuracyM, s.accuracyM) },
                inFocus = s.mid == focusMid,
            )
        }
        _status.value = LinkStatus(
            running = running,
            gateway = if (running) GATEWAY else null,
            lastOkAgoSec = if (everOk) sinceOkSec else null,
            lastError = null,
            focusActive = focusMid != null,
        )
    }

    // La fel ca describe() din aplicatia de test: Location.distanceBetween,
    // incertitudine = precizia mea + a lui, null daca lipseste una.
    private fun distance(me: MyPosition, lat: Double, lon: Double): Float {
        val r = FloatArray(1)
        Location.distanceBetween(me.lat, me.lon, lat, lon, r)
        return r[0]
    }

    private fun uncertainty(mine: Int?, his: Int?): Int? =
        if (mine == null || his == null) null else mine + his
}
