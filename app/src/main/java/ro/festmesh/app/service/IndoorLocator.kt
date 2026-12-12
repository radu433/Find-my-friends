package ro.festmesh.app.service

import ro.festmesh.app.protocol.GatewayPosition
import ro.festmesh.app.protocol.LocationBlob
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

// Pozitia telefonului in interior, din gateway-urile cu pozitie cunoscuta (CLAUDE.md, „Localizare in interior”).
// Etapa 1 (demo): pozitia = gateway-ul cu RSSI-ul median cel mai puternic, precizia = distanta pe podea din RSSI.
// Etapa 2 (daca e timp): trilaterare; se schimba doar interiorul lui locate().
// Kotlin pur, testabil pe PC.

/** Un gateway auzit la ultima scanare, cu pozitie cunoscuta. */
data class HeardGateway(
    val label: String,
    val position: GatewayPosition,
    /** RSSI median din fereastra de scanare (2 s), dBm. */
    val medianRssi: Int,
    /** Cate anunturi au intrat in mediana. */
    val samples: Int,
)

/** Pozitia estimata din gateway-uri. */
data class IndoorFix(
    val lat: Double,
    val lon: Double,
    /** Raza la ~68% incredere, in metri (aceeasi semnificatie ca precizia GPS din blob). */
    val accuracyM: Int,
    /** Gateway-ul folosit (cel mai apropiat). */
    val gateway: String,
    /** Distanta pe podea estimata pana la el, in metri. */
    val distanceM: Double,
    /** Cate gateway-uri cu pozitie au fost auzite. */
    val heardGateways: Int,
    /** Momentul calculului (ceasul telefonului, ms). */
    val atMs: Long,
)

object IndoorLocator {

    /**
     * Modelul de propagare. Valorile de pornire sunt masurate afara (CLAUDE.md); in sala se recalibreaza:
     * RSSI median la 1 m si la 10 m de o placa -> p1m = RSSI_1m, n = (RSSI_1m − RSSI_10m) / 10.
     */
    data class Params(
        /** RSSI la 1 m de placa, dBm. */
        val p1m: Double = -52.0,
        /** Exponentul de pierdere pe distanta. */
        val n: Double = 1.8,
        /** Inaltimea la care e tinut telefonul, m. */
        val phoneHeightM: Double = 1.2,
        /** Sub atatea anunturi in fereastra, mediana e prea zgomotoasa: gateway-ul nu se foloseste. */
        val minSamples: Int = 3,
        /** Raza minima a cercului, m. */
        val minAccuracyM: Int = 2,
    )

    val DEFAULT = Params()

    /** Distanta oblica (placa sus, telefonul in mana) din RSSI: d = 10^((p1m − rssi) / (10·n)). */
    fun slantDistanceM(rssi: Int, p: Params = DEFAULT): Double = 10.0.pow((p.p1m - rssi) / (10 * p.n))

    /** Distanta pe podea: r = √(d² − (h_placa − h_telefon)²); 0 cand telefonul e practic sub placa. */
    fun floorDistanceM(slantM: Double, gatewayHeightM: Double, p: Params = DEFAULT): Double {
        val dh = gatewayHeightM - p.phoneHeightM
        return sqrt(max(0.0, slantM * slantM - dh * dh))
    }

    /** null = niciun gateway cu pozitie auzit destul de des la ultima scanare. */
    fun locate(heard: List<HeardGateway>, nowMs: Long, p: Params = DEFAULT): IndoorFix? {
        val usable = heard.filter { it.samples >= p.minSamples }
        val best = usable.maxByOrNull { it.medianRssi } ?: return null
        val r = floorDistanceM(slantDistanceM(best.medianRssi, p), best.position.heightM, p)
        val acc = ceil(max(p.minAccuracyM.toDouble(), r)).coerceAtMost(LocationBlob.ACC_MAX.toDouble()).toInt()
        return IndoorFix(best.position.lat, best.position.lon, acc, best.label, r, usable.size, nowMs)
    }

    /** Gateway-urile din selector care au pozitie si au fost auzite la ultima scanare (dupa evaluate()). */
    fun heardFrom(gateways: List<GatewayState>): List<HeardGateway> = gateways.mapNotNull { g ->
        val pos = g.position ?: return@mapNotNull null
        val rssi = g.medianRssi ?: return@mapNotNull null
        HeardGateway(g.label(), pos, rssi, g.window.size)
    }
}
