package ro.festmesh.app.service

import kotlin.math.ceil
import ro.festmesh.app.data.Member
import ro.festmesh.app.data.MyPosition
import ro.festmesh.app.data.Source
import ro.festmesh.app.protocol.Entry
import ro.festmesh.app.protocol.LocationBlob

// Raspuns 0x81 -> Member pentru UI. Kotlin pur; distanta vine ca functie (pe telefon Location.distanceBetween).

typealias DistanceFn = (lat1: Double, lon1: Double, lat2: Double, lon2: Double) -> Float

/** Locatia unui prieten, decriptata, asa cum a venit in raspuns. */
class FriendFix(val mid: Int, val location: LocationBlob, val ageSecAtReceipt: Int, val relay: Boolean)

class DecodeResult(
    val fixes: List<FriendFix>,
    /** Nu s-au decriptat: alt grup, alta cheie, octeti modificati. */
    val notDecrypted: Int,
    /** Blob gol: prietenul nu avea locatie cand a trimis. */
    val withoutLocation: Int,
    /** S-au decriptat, dar nu sunt un LocationBlob de 16/18 B. */
    val badFormat: Int,
) {
    val dropped: Int get() = notDecrypted + withoutLocation + badFormat
}

object MemberMapper {

    /** [open] = BlobCipher.open(blob, gid, mid). Intrarile care nu se decripteaza se ignora si se numara. */
    fun decode(entries: List<Entry>, open: (blob: ByteArray, mid: Int) -> ByteArray?): DecodeResult {
        val fixes = ArrayList<FriendFix>(entries.size)
        var notDecrypted = 0
        var withoutLocation = 0
        var badFormat = 0
        for (e in entries) {
            if (e.blob.isEmpty()) { withoutLocation++; continue }
            val plain = open(e.blob, e.mid)
            if (plain == null) { notDecrypted++; continue }
            val loc = LocationBlob.decode(plain)
            if (loc == null) { badFormat++; continue }
            fixes += FriendFix(e.mid, loc, e.ageSec, e.relay)
        }
        return DecodeResult(fixes, notDecrypted, withoutLocation, badFormat)
    }

    /**
     * La fel ca FakeFriendsRepository / describe() din aplicatia de test:
     * distanta doar cu locatia mea; incertitudine = precizia mea + a lui, null daca lipseste una.
     * [elapsedSec] = secunde de la primirea raspunsului (vechimea creste intre cicluri).
     */
    fun toMember(fix: FriendFix, me: MyPosition?, elapsedSec: Int, focusedMid: Int?, distance: DistanceFn): Member {
        val loc = fix.location
        val his = loc.accuracyM
        val mine = me?.accuracyM
        return Member(
            mid = fix.mid,
            lat = loc.lat,
            lon = loc.lon,
            accuracyM = his,
            ageSec = fix.ageSecAtReceipt + elapsedSec.coerceAtLeast(0),
            source = if (fix.relay) Source.RELAY else Source.DIRECT,
            distanceM = me?.let { distance(it.lat, it.lon, loc.lat, loc.lon) },
            uncertaintyM = if (mine != null && his != null) mine + his else null,
            inFocus = fix.mid == focusedMid,
        )
    }
}

/**
 * Pozitia mea poate fi veche (GPS pierdut in interior, ecran stins): in blob merge ora pozitiei, iar precizia
 * creste cu distanta pe care o poate parcurge un om la pas (1,4 m/s) de atunci.
 */
object StalePosition {
    /** Pana la 30 s pozitia e considerata proaspata: precizia GPS ramane cum e. */
    const val FRESH_MS = 30_000L
    /** Peste 5 min precizia devine necunoscuta (0xFFFF). */
    const val MAX_AGE_MS = 5 * 60_000L
    /** 1,4 m/s, in decimetri pe secunda: calculul e in numere intregi (1,4 nu e exact in virgula mobila). */
    const val WALK_DM_PER_S = 14L

    /**
     * Precizia de pus in blob pentru o pozitie veche de [ageMs]:
     * ≤ 30 s → precizia GPS; 30 s – 5 min → precizie + ceil(1,4 × vechime_s), plafonata la 0xFFFE;
     * > 5 min sau precizie GPS necunoscuta → null (0xFFFF pe fir).
     */
    fun blobAccuracy(gpsAccuracyM: Int?, ageMs: Long): Int? {
        val age = ageMs.coerceAtLeast(0)
        if (gpsAccuracyM == null || age > MAX_AGE_MS) return null
        if (age <= FRESH_MS) return gpsAccuracyM
        // ceil(1,4 m/s × vechime_s) = ceil(14 dm/s × vechime_ms / 10 000)
        val grown = gpsAccuracyM.toLong() + (WALK_DM_PER_S * age + 9_999) / 10_000
        return grown.coerceAtMost(LocationBlob.ACC_MAX.toLong()).toInt()
    }

    /**
     * Pozitia mea pentru UI, cu ACEEASI precizie ca in blob-ul trimis: cercul meu de pe harta
     * e la fel cu ce vad prietenii despre mine.
     */
    fun myPosition(lat: Double, lon: Double, gpsAccuracyM: Int?, ageMs: Long): MyPosition =
        MyPosition(lat, lon, blobAccuracy(gpsAccuracyM, ageMs))
}

/**
 * Precizia din Location (raza la ~68% incredere) -> metri, ca in aplicatia de test:
 * rotunjita in sus, plafonata la 0xFFFE; null daca locatia nu are precizie.
 */
fun accuracyMeters(hasAccuracy: Boolean, accuracy: Float): Int? =
    if (!hasAccuracy || accuracy.isNaN() || accuracy < 0f) null
    else ceil(accuracy.toDouble()).toInt().coerceIn(0, LocationBlob.ACC_MAX)
