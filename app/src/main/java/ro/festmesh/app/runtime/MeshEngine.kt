package ro.festmesh.app.runtime

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import ro.festmesh.app.ble.ExchangeResult
import ro.festmesh.app.ble.GatewayScanner
import ro.festmesh.app.ble.NusExchange
import ro.festmesh.app.crypto.BlobCipher
import ro.festmesh.app.crypto.GroupKey
import ro.festmesh.app.crypto.IdentityStore
import ro.festmesh.app.crypto.getOrCreateMid
import ro.festmesh.app.data.FriendsRepository
import ro.festmesh.app.data.GroupStore
import ro.festmesh.app.data.LinkStatus
import ro.festmesh.app.data.Member
import ro.festmesh.app.data.MyPosition
import ro.festmesh.app.protocol.GatewayAdvert
import ro.festmesh.app.protocol.GatewayPosition
import ro.festmesh.app.protocol.LocationBlob
import ro.festmesh.app.protocol.Requests
import ro.festmesh.app.service.CycleRules
import ro.festmesh.app.service.DistanceFn
import ro.festmesh.app.service.FocusState
import ro.festmesh.app.service.FriendBook
import ro.festmesh.app.service.GatewaySelector
import ro.festmesh.app.service.GatewayState
import ro.festmesh.app.service.IndoorFix
import ro.festmesh.app.service.IndoorLocator
import ro.festmesh.app.service.MemberMapper
import ro.festmesh.app.service.StalePosition
import ro.festmesh.app.service.accuracyMeters

/**
 * Ciclul real (R4), portat din MainActivity (android-test): o singura instanta pe proces (MeshRuntime),
 * pornita/oprita de RealFriendsRepository si (etapa B) de FestMeshService.
 *
 * Ciclu: scanare 2 s -> scor + histerezis (GatewaySelector) -> conectare NUS (NusExchange) ->
 * 0x01 LOC cu LocationBlob 18 B criptat (46 B) sau 0x02 FOCUS -> parti 0x81 -> BlobCipher.open -> Member.
 * Urmatorul ciclu dupa 30 s (±10%), sau dupa 4 s in mod focus. Totul pe firul principal.
 * Log: `adb logcat -s FestMesh`.
 */
@SuppressLint("MissingPermission")
class MeshEngine(
    context: Context,
    private val groupStore: GroupStore,
    identityStore: IdentityStore,
    private val intervalMs: Long = CycleRules.DEFAULT_INTERVAL_MS,
) : FriendsRepository {

    companion object {
        const val TAG = "FestMesh"

        /** Dupa STATE_ON stiva Bluetooth mai are nevoie de o clipa pana cand scanerul BLE e disponibil. */
        private const val BLUETOOTH_ON_DELAY_MS = 1_000L

        /**
         * Permisiunile de cerut la rulare (ecranul de permisiuni A2). Pe Android 12+ FINE se cere impreuna cu COARSE;
         * fara neverForLocation pe BLUETOOTH_SCAN, scanarea BLE cere si locatia precisa.
         */
        fun requiredPermissions(): Array<String> =
            if (Build.VERSION.SDK_INT >= 31) arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            ) else arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            )

        private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

        /** GPS-ul e folosit doar daca e proaspat si mai precis de atat (CLAUDE.md, „Localizare in interior”). */
        private const val GPS_GOOD_M = 10
        /** Pozitia din gateway-uri mai veche de atat (niciun gateway auzit de mult) nu se mai foloseste. */
        private const val INDOOR_MAX_AGE_MS = 120_000L
    }

    /** Pozitia de trimis si de afisat; [source] doar pentru log. */
    private class Fix(val lat: Double, val lon: Double, val timeSec: Long, val pos: MyPosition, val source: String)

    private val app = context.applicationContext
    private val ui = Handler(Looper.getMainLooper())
    private val btAdapter: BluetoothAdapter? =
        (app.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    private val locationManager = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val mid: Int = getOrCreateMid(identityStore)

    private val selector = GatewaySelector()
    private val focusState = FocusState()
    private val devices = HashMap<String, BluetoothDevice>()
    private val scanner = GatewayScanner(app, ::onAdvert, ::log)

    private val _members = MutableStateFlow<List<Member>>(emptyList())
    private val _status = MutableStateFlow(
        LinkStatus(running = false, gateway = null, lastOkAgoSec = null, lastError = null, focusActive = false))
    private val _myPosition = MutableStateFlow<MyPosition?>(null)

    override val members: StateFlow<List<Member>> = _members.asStateFlow()
    override val status: StateFlow<LinkStatus> = _status.asStateFlow()
    override val myPosition: StateFlow<MyPosition?> = _myPosition.asStateFlow()

    // ciclul
    private var running = false
    private var scanning = false
    private var exchange: NusExchange? = null
    private var ranked: List<GatewayState> = emptyList()
    private var tryIndex = 0
    /** Am folosit deja reincercarea dupa status 133 pe gateway-ul ranked[tryIndex]. */
    private var retriedSameGateway = false
    private var request = ByteArray(0)
    private var requestIsFocus = false
    private var cycleStart = 0L

    // grupul si datele
    private var group: GroupKey? = null
    private var cipher: BlobCipher? = null
    /** Ultima pozitie a fiecarui prieten, pastrata 3 min chiar daca lipseste dintr-un raspuns. */
    private val book = FriendBook()
    private var lastOkAt: Long? = null
    private var lastError: String? = null
    private var myLoc: Location? = null
    private var locationOn = false
    /** Pozitia estimata din gateway-uri la ultima scanare (null = niciun gateway cu pozitie auzit). */
    private var indoorFix: IndoorFix? = null

    // statistici pentru log
    private var stCycles = 0
    private var stOk = 0

    private val now: Long get() = System.currentTimeMillis()
    private val distanceFn: DistanceFn = { lat1, lon1, lat2, lon2 ->
        FloatArray(1).also { Location.distanceBetween(lat1, lon1, lat2, lon2, it) }[0]
    }

    private val cycleRunnable = Runnable { startCycle() }
    private val afterScanRunnable = Runnable { afterScan() }
    private val nextTryRunnable = Runnable { attempt() }
    private val tick = object : Runnable {
        override fun run() {
            publishPosition()                          // cercul meu creste cat timp GPS-ul nu da pozitii noi
            if (!book.isEmpty()) publishMembers()      // vechimea si cercul prietenilor cresc in fiecare secunda
            publishStatus()
            ui.postDelayed(this, 1_000)
        }
    }

    init {
        ui.post(tick)
    }

    val isRunning: Boolean get() = running

    // -----------------------------------------------------------------------
    // FriendsRepository

    override fun start() {
        if (running) return
        running = true
        log("start: mid=%08X".format(mid))
        registerBluetoothReceiver()
        startLocation()
        publishStatus()
        startCycle()
    }

    override fun stop() {
        if (!running) return
        running = false
        ui.removeCallbacks(cycleRunnable)
        ui.removeCallbacks(afterScanRunnable)
        ui.removeCallbacks(nextTryRunnable)
        exchange?.cancel()
        exchange = null
        scanner.stop()
        scanning = false
        stopLocation()
        unregisterBluetoothReceiver()
        log("stop")
        publishStatus()
    }

    // -----------------------------------------------------------------------
    // Bluetooth oprit / pornit din setari: fara asta, o scanare pornita inainte ramane „moarta”
    // (Android nu da niciun callback) si aplicatia isi revenea abia dupa ~35 s (testul pe placi, 12.12).

    private var bluetoothReceiverOn = false

    private val bluetoothReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)) {
                BluetoothAdapter.STATE_TURNING_OFF, BluetoothAdapter.STATE_OFF -> onBluetoothOff()
                BluetoothAdapter.STATE_ON -> onBluetoothOn()
            }
        }
    }

    private fun registerBluetoothReceiver() {
        if (bluetoothReceiverOn) return
        val filter = IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED)
        // broadcast de sistem: ajunge si la un receiver ne-exportat
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(bluetoothReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else app.registerReceiver(bluetoothReceiver, filter)
        bluetoothReceiverOn = true
    }

    private fun unregisterBluetoothReceiver() {
        if (!bluetoothReceiverOn) return
        try { app.unregisterReceiver(bluetoothReceiver) } catch (_: Exception) {}
        bluetoothReceiverOn = false
    }

    private fun onBluetoothOff() {
        if (!running) return
        ui.removeCallbacks(afterScanRunnable)
        ui.removeCallbacks(nextTryRunnable)
        exchange?.cancel()
        exchange = null
        scanning = false
        scanner.stop()   // scanarea veche e oricum moarta; urmatoarea porneste curat
        setError("Bluetooth-ul e oprit")
        schedule(CycleRules.RETRY_SOON_MS)
    }

    private fun onBluetoothOn() {
        if (!running) return
        log("Bluetooth pornit: ciclu nou in ${BLUETOOTH_ON_DELAY_MS / 1000} s")
        scanner.stop()
        if (exchange == null && !scanning) schedule(BLUETOOTH_ON_DELAY_MS)
    }

    override fun focus(mid: Int) {
        focusState.requestFocus(mid, now)
        log("FOCUS pe %08X pentru 2 min".format(mid))
        publishMembers()
        publishStatus()
        // ca butonul FOCUS din aplicatia de test: ciclu imediat daca nu e unul in curs
        if (running && exchange == null && !scanning) {
            ui.removeCallbacks(cycleRunnable)
            startCycle()
        }
    }

    // -----------------------------------------------------------------------
    // Ciclul

    private fun startCycle() {
        if (!running || exchange != null || scanning) return
        val problem = checkPrerequisites()
        if (problem != null) {
            setError(problem)
            schedule(CycleRules.RETRY_SOON_MS)
            return
        }
        cycleStart = now
        stCycles++
        if (!scanner.start(cycleStart)) {
            val wait = scanner.limiter.msUntilSlot(cycleStart)
            if (wait > 0) {
                log("limita Android: max 5 porniri de scanare in 30 s, astept ${wait / 1000 + 1} s")
                schedule(wait)
            } else {
                setError("scanarea BLE nu a pornit")
                schedule(CycleRules.RETRY_SOON_MS)
            }
            return
        }
        scanning = true
        // in focus scanarea poate rula deja de mai mult de 2 s: atunci nu mai asteptam
        ui.postDelayed(afterScanRunnable, maxOf(0L, scanner.startedAtMs + GatewaySelector.SCAN_MS - now))
        publishStatus()
    }

    /** null = totul e gata pentru un ciclu; altfel textul pentru LinkStatus.lastError. */
    private fun checkPrerequisites(): String? {
        val mustHave = requiredPermissions().filter { it != Manifest.permission.ACCESS_COARSE_LOCATION }
        val missing = mustHave.filter { app.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) return "lipsesc permisiunile: " + missing.joinToString { it.substringAfterLast('.') }
        if (btAdapter?.isEnabled != true) {
            // Bluetooth oprit in timpul scanarii nu da niciun callback: fara stop(), scanerul ar crede ca inca scaneaza
            scanner.stop()
            return "Bluetooth-ul e oprit"
        }
        val key = groupStore.load() ?: return "niciun grup: creeaza unul sau scaneaza un cod QR"
        if (group?.gid?.contentEquals(key.gid) != true) {
            group = key
            cipher = BlobCipher(key)
            book.clear()   // alt grup: prietenii vechi nu mai sunt ai lui
            publishMembers()
            log("grup: ${key.name ?: "fara nume"}, gid ${hex(key.gid)}")
        }
        if (!locationOn) startLocation()   // permisiunea sau GPS-ul au venit intre timp
        return null
    }

    private fun afterScan() {
        scanning = false
        if (!running) return
        val t = now
        // Android ignora a 6-a pornire de scanare in 30 s: in focus si aproape de limita scanarea ramane pornita
        if (scanner.limiter.shouldStopAfterScan(t, focusState.isActive(t))) scanner.stop()
        val sel = selector.evaluate(t)
        updateIndoorFix(t)
        if (sel == null) {
            log("niciun gateway la scanare, reincerc in ${CycleRules.RETRY_SOON_MS / 1000} s")
            setError("niciun gateway in raza")
            schedule(CycleRules.RETRY_SOON_MS)
            return
        }
        log(sel.log)
        ranked = sel.ranked
        tryIndex = 0
        retriedSameGateway = false
        if (!buildRequest()) { schedule(CycleRules.RETRY_SOON_MS); return }
        attempt()
    }

    private fun buildRequest(): Boolean {
        val key = group ?: return false
        val c = cipher ?: return false
        val t = now
        val focused = focusState.focusedMid(t)
        val focusedAge = focused?.let { book.ageSec(it, t) }
        if (focusState.shouldResend(t, focusedAge)) {
            focusState.resend()
            log("FOCUS activ, dar %08X are ${focusedAge?.let { "$it s" } ?: "vechime necunoscuta"}: retrimit 0x02".format(focused))
        }
        val friend = focusState.pendingFocusMid
        if (friend != null) {
            request = Requests.encodeFocus(key.gid, mid, friend)
            requestIsFocus = true
            return true
        }
        requestIsFocus = false
        val fix = chooseFix()
        // Fara locatie trimitem blob gol (0x01 accepta 0–48 B): primim prietenii fara sa publicam o pozitie falsa.
        val blob = if (fix == null) ByteArray(0) else {
            // timestamp = ora pozitiei, nu ora trimiterii; precizia = cea din myPosition (aceeasi functie, acelasi moment)
            _myPosition.value = fix.pos
            log("pozitie din ${fix.source}: precizie ${fix.pos.accuracyM?.let { "±$it m" } ?: "necunoscuta"}")
            c.seal(LocationBlob(mid, fix.lat, fix.lon, fix.timeSec, fix.pos.accuracyM).encode(), key.gid, mid)
        }
        request = Requests.encodeLoc(key.gid, mid, blob)
        return true
    }

    private fun attempt() {
        if (!running) return
        if (!CycleRules.canTry(tryIndex, ranked.size)) {
            log("!!! toate incercarile din acest ciclu au esuat")
            setError("niciun gateway n-a raspuns")
            finishCycle(CycleRules.delayAfterAllTriesFailedMs(intervalMs))
            return
        }
        val g = ranked[tryIndex]
        val dev = devices[g.address]
        if (dev == null) { tryIndex++; attempt(); return }
        log("> ${if (requestIsFocus) "FOCUS" else "LOC"} ${request.size} B pe ${g.label()}")
        val ex = NusExchange(app, dev, request, ::log) { r -> onExchangeDone(g, r) }
        exchange = ex   // inainte de begin(): begin poate termina sincron (ex. lipsa permisiunii)
        ex.begin()
        publishStatus()
    }

    private fun onExchangeDone(g: GatewayState, r: ExchangeResult) {
        exchange = null
        if (!running) return
        when (r) {
            is ExchangeResult.Members -> onSuccess(g, r)
            is ExchangeResult.GatewayError -> {
                val e = r.error
                log("!!! ${g.label()}: eroare 0x82 cod ${e.code}: ${e.text}")
                when (CycleRules.onGatewayError(e.code)) {
                    // 4 = gateway ocupat: alt gateway, fara histerezis
                    CycleRules.OnError.TRY_OTHER_GATEWAY -> { selector.onAttemptFailed(g.address); nextTry() }
                    // 1/2/3: nu se rezolva schimband gateway-ul
                    CycleRules.OnError.END_CYCLE -> { setError(e.text); finishCycle() }
                }
            }
            is ExchangeResult.Failed -> {
                log("!!! ${g.label()}: ${r.reason}")
                if (CycleRules.retrySameGateway(r.gattStatus, r.whileConnecting, retriedSameGateway)) {
                    // 133 = GATT_ERROR generic: o reincercare pe acelasi gateway, fara penalizare
                    retriedSameGateway = true
                    log("status 133: reincerc o data pe ${g.label()} in ${CycleRules.RETRY_SAME_GATEWAY_MS} ms")
                    ui.postDelayed(nextTryRunnable, CycleRules.RETRY_SAME_GATEWAY_MS)
                    return
                }
                if (r.noNus) {
                    selector.exclude(g.address, now)
                    log("${g.label()} scos din alegere ${GatewaySelector.EXCLUDE_NO_NUS_MS / 60_000} min (fara NUS)")
                }
                selector.onAttemptFailed(g.address)
                nextTry()
            }
        }
    }

    private fun nextTry() {
        retriedSameGateway = false
        tryIndex++
        if (CycleRules.canTry(tryIndex, ranked.size)) log("incerc imediat urmatorul: ${ranked[tryIndex].label()}")
        ui.postDelayed(nextTryRunnable, CycleRules.NEXT_TRY_MS)
    }

    private fun onSuccess(g: GatewayState, r: ExchangeResult.Members) {
        val t = now
        if (selector.onSuccess(g.address)) log("gateway curent: ${g.label()}")
        if (requestIsFocus) focusState.onFocusDelivered(t)
        val wasWatched = focusState.isWatched(t)
        focusState.onResponse(r.focusSec, t)
        if (r.focusSec > 0 && !wasWatched) log("cineva ma urmareste: focus ${r.focusSec} s, trec pe 4 s")

        val key = group
        val c = cipher
        if (key != null && c != null) {
            val d = MemberMapper.decode(r.entries) { blob, m -> c.open(blob, key.gid, m) }
            if (d.dropped > 0) log("ignorate: ${d.notDecrypted} nedecriptate, ${d.withoutLocation} fara locatie, " +
                "${d.badFormat} cu format gresit (din ${r.entries.size})")
            book.onResponse(d.fixes, t)
        }
        lastOkAt = t
        lastError = null
        stOk++
        log("OK ${g.label()}: ${r.entries.size} prieteni in raspuns" +
            (if (book.size > r.entries.size) ", ${book.size} pe ecran (pastrati din urma)" else "") +
            ", focusSec=${r.focusSec}, ${t - cycleStart} ms total " +
            "(${r.exchangeMs} ms conectare+schimb); cicluri $stOk/$stCycles")
        publishMembers()
        finishCycle()
    }

    private fun finishCycle(delay: Long? = null) {
        if (!running) return
        selector.endCycle()
        val t = now
        val d = delay ?: CycleRules.nextDelayMs(focusState.isActive(t), intervalMs, Math.random())
        if (scanner.limiter.shouldStopWhileWaiting(t, d)) scanner.stop()
        schedule(d)
    }

    private fun schedule(delayMs: Long) {
        ui.removeCallbacks(cycleRunnable)
        if (!running) return
        ui.postDelayed(cycleRunnable, delayMs)
        publishStatus()
    }

    private fun onAdvert(device: BluetoothDevice, advert: GatewayAdvert, rssi: Int, name: String?, position: GatewayPosition?) {
        devices[device.address] = device
        selector.onAdvert(device.address, advert.id, advert.txPowerDbm, advert.load, rssi, now, name, position)
    }

    // -----------------------------------------------------------------------
    // Pozitia in interior: din gateway-urile cu pozitie cunoscuta (etapa 1: cel mai apropiat gateway)

    /** Dupa evaluate(): ferestrele RSSI sunt proaspete. */
    private fun updateIndoorFix(nowMs: Long) {
        val heard = IndoorLocator.heardFrom(selector.gateways)
        val f = IndoorLocator.locate(heard, nowMs) ?: return   // pastram ultima pozitie; expira dupa INDOOR_MAX_AGE_MS
        if (f.gateway != indoorFix?.gateway) log("cel mai apropiat gateway: ${f.gateway}, ~%.1f m (din ${f.heardGateways} cu pozitie)".format(f.distanceM))
        indoorFix = f
        publishPosition()
        publishMembers()
    }

    /**
     * Ce trimit si ce afisez: GPS-ul daca e proaspat si mai precis de 10 m; altfel pozitia din gateway-uri
     * (daca am una din ultimele 2 min); altfel GPS-ul, oricat de vechi (ca inainte). null = nicio pozitie.
     */
    private fun chooseFix(): Fix? {
        val l = myLoc
        val gps = l?.let { Fix(it.latitude, it.longitude, it.time / 1000, positionNow(it), "GPS") }
        if (l != null && gps != null && locationAgeMs(l) <= StalePosition.FRESH_MS &&
            (gps.pos.accuracyM ?: Int.MAX_VALUE) < GPS_GOOD_M) return gps
        val f = indoorFix
        if (f != null) {
            val ageMs = now - f.atMs
            if (ageMs in 0..INDOOR_MAX_AGE_MS) {
                // aceeasi crestere a cercului cu vechimea ca la GPS (1,4 m/s dupa 30 s)
                return Fix(f.lat, f.lon, f.atMs / 1000, StalePosition.myPosition(f.lat, f.lon, f.accuracyM, ageMs),
                    "gateway ${f.gateway}")
            }
        }
        return gps
    }

    // -----------------------------------------------------------------------
    // Locatia (ca in aplicatia de test: GPS + retea la 2 s, GPS are prioritate)

    // implementat complet: pe Android < 11 metodele astea nu au implementare implicita
    private val locListener = object : LocationListener {
        override fun onLocationChanged(l: Location) {
            val old = myLoc
            if (old == null || l.provider == LocationManager.GPS_PROVIDER ||
                old.provider != LocationManager.GPS_PROVIDER || now - old.time > 10_000) setLocation(l)
        }
        @Deprecated("API < 29") override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
        override fun onProviderEnabled(p: String) {}
        override fun onProviderDisabled(p: String) {}
    }

    private fun startLocation() {
        if (locationOn) return
        if (app.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            try {
                if (!locationManager.isProviderEnabled(p)) continue
                locationManager.requestLocationUpdates(p, 2_000L, 0f, locListener, Looper.getMainLooper())
                locationOn = true
                if (myLoc == null) locationManager.getLastKnownLocation(p)?.let { setLocation(it) }
            } catch (_: Exception) {}
        }
    }

    private fun stopLocation() {
        try { locationManager.removeUpdates(locListener) } catch (_: Exception) {}
        locationOn = false
    }

    private fun setLocation(l: Location) {
        myLoc = l
        publishPosition()
        publishMembers()
    }

    /** Vechimea pozitiei din ceasul monoton (nu din ceasul telefonului sau ora GPS). */
    private fun locationAgeMs(l: Location): Long =
        (SystemClock.elapsedRealtimeNanos() - l.elapsedRealtimeNanos) / 1_000_000

    /** Pozitia mea cu precizia marita cu vechimea: aceeasi valoare ca in blob-ul trimis. */
    private fun positionNow(l: Location): MyPosition =
        StalePosition.myPosition(l.latitude, l.longitude, accuracyMeters(l.hasAccuracy(), l.accuracy), locationAgeMs(l))

    /** StateFlow emite doar la schimbare: cat timp pozitia e proaspata, nu se recompune nimic. */
    private fun publishPosition() {
        _myPosition.value = chooseFix()?.pos ?: return
    }

    // -----------------------------------------------------------------------
    // Starea pentru UI

    private fun publishMembers() {
        val t = now
        val focused = focusState.focusedMid(t)
        val me = _myPosition.value
        _members.value = book.current(t).map { (fix, ageSec) -> MemberMapper.toMember(fix, me, ageSec, focused, distanceFn) }
    }

    private fun publishStatus() {
        val t = now
        _status.value = LinkStatus(
            running = running,
            gateway = if (running) selector.current?.label() else null,
            lastOkAgoSec = lastOkAt?.let { ((t - it) / 1000).toInt() },
            lastError = lastError,
            focusActive = focusState.isActive(t),
        )
    }

    private fun setError(msg: String) {
        if (msg != lastError) log("!!! $msg")
        lastError = msg
        publishStatus()
    }

    private fun log(msg: String) {
        Log.i(TAG, msg)
    }
}
