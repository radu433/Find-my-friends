package ro.festmesh.app.service

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.festmesh.app.crypto.BlobCipher
import ro.festmesh.app.crypto.GroupKey
import ro.festmesh.app.data.MyPosition
import ro.festmesh.app.data.Source
import ro.festmesh.app.protocol.Entry
import ro.festmesh.app.protocol.LocationBlob

class MemberMapperTest {

    private val key = GroupKey(ByteArray(32) { it.toByte() })
    private val gid = key.gid
    private val cipher = BlobCipher(key)

    /** Pe JVM nu avem Location.distanceBetween: haversine e destul de aproape pentru zeci de metri. */
    private val haversine: DistanceFn = { lat1, lon1, lat2, lon2 ->
        val r = 6_371_008.8
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val dp = p2 - p1
        val dl = Math.toRadians(lon2 - lon1)
        val a = sin(dp / 2).pow(2) + cos(p1) * cos(p2) * sin(dl / 2).pow(2)
        (2 * r * asin(sqrt(a))).toFloat()
    }

    private fun sealed(mid: Int, lat: Double, lon: Double, acc: Int?, k: GroupKey = key) =
        BlobCipher(k).seal(LocationBlob(mid, lat, lon, 1_765_540_800L, acc).encode(), k.gid, mid)

    @Test
    fun decode_numaraCeNuSeDecripteaza() {
        val a = 0x11111111
        val b = 0x22222222
        val oldFormat = cipher.seal(LocationBlob(b, 44.4270, 26.1030, 1L, null).encode().copyOf(16), gid, b)
        val otherGroup = sealed(0x33333333, 1.0, 2.0, 3, GroupKey.generate())
        val notALocation = cipher.seal(byteArrayOf(0x44, 0x44, 0x44, 0x44, 1, 2), gid, 0x44444444)
        val entries = listOf(
            Entry(a, 5, relay = false, blob = sealed(a, 44.4269, 26.1026, 5)),
            Entry(b, 7, relay = true, blob = oldFormat),
            Entry(0x33333333, 1, relay = false, blob = otherGroup),
            Entry(0x55555555, 1, relay = false, blob = ByteArray(0)),
            Entry(0x44444444, 1, relay = false, blob = notALocation),
        )
        val d = MemberMapper.decode(entries) { blob, m -> cipher.open(blob, gid, m) }
        assertEquals(listOf(a, b), d.fixes.map { it.mid })
        assertEquals(1, d.notDecrypted)
        assertEquals(1, d.withoutLocation)
        assertEquals(1, d.badFormat)
        assertEquals(3, d.dropped)
        assertEquals(5, d.fixes[0].location.accuracyM)
        assertNull(d.fixes[1].location.accuracyM)          // 16 B = format vechi
        assertEquals(true, d.fixes[1].relay)
    }

    @Test
    fun decode_blobMutatPeAltMembru_nuSeDecripteaza() {
        val blobLuiA = sealed(0x11111111, 44.0, 26.0, 5)
        val d = MemberMapper.decode(listOf(Entry(0x22222222, 1, false, blobLuiA))) { blob, m -> cipher.open(blob, gid, m) }
        assertEquals(0, d.fixes.size)
        assertEquals(1, d.notDecrypted)
    }

    private fun fix(acc: Int?, relay: Boolean = false, age: Int = 6) =
        FriendFix(0x11111111, LocationBlob(0x11111111, 44.4278, 26.1025, 1L, acc), age, relay)

    @Test
    fun member_distantaSiIncertitudine_caInFake() {
        val me = MyPosition(44.4268, 26.1025, 8)
        val m = MemberMapper.toMember(fix(5), me, ageSec = 6, focusedMid = null, distance = haversine)
        assertEquals(111.2f, m.distanceM!!, 0.5f)          // 0,001° latitudine
        assertEquals(13, m.uncertaintyM)
        assertEquals(5, m.accuracyM)
        assertEquals(Source.DIRECT, m.source)
    }

    @Test
    fun member_faraLocatiaMea_faraDistanta() {
        val m = MemberMapper.toMember(fix(5), null, 0, null, haversine)
        assertNull(m.distanceM)
        assertNull(m.uncertaintyM)
    }

    @Test
    fun member_preciziaLipsa_incertitudineNull() {
        assertNull(MemberMapper.toMember(fix(null), MyPosition(44.4268, 26.1025, 8), 0, null, haversine).uncertaintyM)
        assertNull(MemberMapper.toMember(fix(5), MyPosition(44.4268, 26.1025, null), 0, null, haversine).uncertaintyM)
    }

    @Test
    fun member_releu_focus_vechime() {
        val m = MemberMapper.toMember(fix(10, relay = true, age = 6), null, ageSec = 15, focusedMid = 0x11111111, distance = haversine)
        assertEquals(Source.RELAY, m.source)
        assertEquals(true, m.inFocus)
        assertEquals(15, m.ageSec)
        assertEquals(0, MemberMapper.toMember(fix(10), null, -3, null, haversine).ageSec)
    }

    @Test
    fun member_cerculCresteCuVechimea() {
        val me = MyPosition(44.4268, 26.1025, 8)
        assertEquals(5, MemberMapper.toMember(fix(5), me, 30, null, haversine).accuracyM)          // proaspat
        val vechi = MemberMapper.toMember(fix(5), me, 60, null, haversine)
        assertEquals(5 + 84, vechi.accuracyM)                                                      // +1,4 m/s × 60 s
        assertEquals(8 + 5 + 84, vechi.uncertaintyM)
        assertNull(MemberMapper.toMember(fix(null), me, 60, null, haversine).accuracyM)            // necunoscuta ramane necunoscuta
    }

    // ---- prietenii pastrati 3 min ----

    private fun fixOf(mid: Int, age: Int) = FriendFix(mid, LocationBlob(mid, 44.0, 26.0, 1L, 5), age, false)

    @Test
    fun friendBook_prietenulLipsaDinRaspuns_ramane() {
        val b = FriendBook()
        b.onResponse(listOf(fixOf(1, 5), fixOf(2, 10)), 0)
        // casa mutata: raspuns gol -> amandoi raman, cu vechimea crescand
        b.onResponse(emptyList(), 20_000)
        assertEquals(listOf(1 to 25, 2 to 30), b.current(20_000).map { it.first.mid to it.second })
        // doar 1 vine din nou: 1 actualizat, 2 ramane cu datele vechi
        b.onResponse(listOf(fixOf(1, 2)), 40_000)
        assertEquals(2, b.ageSec(1, 40_000))
        assertEquals(50, b.ageSec(2, 40_000))
    }

    @Test
    fun friendBook_dupa3MinFaraUpdate_dispare() {
        val b = FriendBook()
        b.onResponse(listOf(fixOf(1, 170)), 0)       // deja 170 s la primire
        assertEquals(1, b.current(10_000).size)       // 180 s: inca pe ecran
        assertEquals(0, b.current(11_000).size)       // 181 s: dispare
        assertNull(b.ageSec(1, 11_000))
    }

    @Test
    fun friendBook_grupNou_seGoleste() {
        val b = FriendBook()
        b.onResponse(listOf(fixOf(1, 5)), 0)
        b.clear()
        assertTrue(b.isEmpty())
    }

    // ---- pozitie veche ----

    @Test
    fun pozitieVeche_panaLa30s_precizieNeschimbata() {
        assertEquals(10, StalePosition.blobAccuracy(10, 0))
        assertEquals(10, StalePosition.blobAccuracy(10, 30_000))
        assertEquals(10, StalePosition.blobAccuracy(10, -5_000))          // ceas ciudat: tratat ca 0
    }

    @Test
    fun pozitieVeche_intre30sSi5min_creste1_4mPeSecunda() {
        assertEquals(10 + 44, StalePosition.blobAccuracy(10, 31_000))     // ceil(1,4 × 31) = ceil(43,4) = 44
        assertEquals(10 + 84, StalePosition.blobAccuracy(10, 60_000))     // 1,4 × 60 = 84
        assertEquals(10 + 98, StalePosition.blobAccuracy(10, 70_000))     // 1,4 × 70 = 98 (in double: 98,000…01)
        assertEquals(10 + 43, StalePosition.blobAccuracy(10, 30_001))     // ceil(42,0014) = 43
        assertEquals(5 + 420, StalePosition.blobAccuracy(5, 300_000))     // exact 5 min: inca se calculeaza
        assertEquals(0xFFFE, StalePosition.blobAccuracy(0xFFF0, 60_000))  // plafonat
        assertNull(StalePosition.blobAccuracy(null, 60_000))              // precizia GPS necunoscuta ramane necunoscuta
    }

    @Test
    fun pozitieVeche_peste5min_necunoscuta() {
        assertNull(StalePosition.blobAccuracy(10, 300_001))
        assertNull(StalePosition.blobAccuracy(3, 3_600_000))
        // pe fir: 0xFFFF
        val wire = LocationBlob(1, 44.0, 26.0, 1L, StalePosition.blobAccuracy(10, 400_000)).encode()
        assertEquals(0xFF, wire[16].toInt() and 0xFF)
        assertEquals(0xFF, wire[17].toInt() and 0xFF)
    }

    @Test
    fun pozitiaMea_areAceeasiPrecizieCaBlobul() {
        for (age in listOf(0L, 30_000L, 31_000L, 70_000L, 300_000L, 300_001L)) {
            for (gps in listOf(5, null)) {
                val me = StalePosition.myPosition(44.4268, 26.1025, gps, age)
                assertEquals("varsta $age, gps $gps", StalePosition.blobAccuracy(gps, age), me.accuracyM)
                // si pe fir: ce citesc prietenii din blob = cercul meu
                val wire = LocationBlob(1, me.lat, me.lon, 1L, me.accuracyM).encode()
                assertEquals(me.accuracyM, LocationBlob.decode(wire)!!.accuracyM)
            }
        }
        // incertitudinea fata de un prieten creste odata cu cercul meu
        val fresh = MemberMapper.toMember(fix(5), StalePosition.myPosition(44.4268, 26.1025, 8, 0), 0, null, haversine)
        val stale = MemberMapper.toMember(fix(5), StalePosition.myPosition(44.4268, 26.1025, 8, 60_000), 0, null, haversine)
        assertEquals(13, fresh.uncertaintyM)
        assertEquals(13 + 84, stale.uncertaintyM)
    }

    @Test
    fun precizia_caInAplicatiaDeTest() {
        assertEquals(5, accuracyMeters(true, 4.2f))
        assertEquals(5, accuracyMeters(true, 5.0f))
        assertEquals(0, accuracyMeters(true, 0f))
        assertEquals(0xFFFE, accuracyMeters(true, 1e9f))
        assertNull(accuracyMeters(false, 3f))
        assertNull(accuracyMeters(true, -1f))
        assertNull(accuracyMeters(true, Float.NaN))
    }
}
