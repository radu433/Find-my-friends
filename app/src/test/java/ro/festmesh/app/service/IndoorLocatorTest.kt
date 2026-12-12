package ro.festmesh.app.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.festmesh.app.protocol.GatewayPosition
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sqrt

class IndoorLocatorTest {

    // Sala din releveu: colt (44,4 N; 26,1 E), x spre est, y spre nord, placi la 2,5 m.
    private val lat0 = 44.4
    private val lon0 = 26.1
    private fun posAt(x: Double, y: Double, h: Double = 2.5) = GatewayPosition(
        lat = lat0 + y / 111_320.0,
        lon = lon0 + x / (111_320.0 * cos(Math.toRadians(lat0))),
        heightM = h,
        mapVersion = 1,
    )
    private val gws = mapOf(
        "GW1" to (5.0 to 2.0), "GW2" to (15.0 to 2.0), "GW3" to (15.0 to 8.0), "GW4" to (5.0 to 8.0),
    )

    /** RSSI-ul pe care l-ar masura telefonul (la 1,2 m) in (x, y), dupa acelasi model, plus [noiseDb]. */
    private fun rssiAt(gx: Double, gy: Double, x: Double, y: Double, noiseDb: Int = 0): Int {
        val p = IndoorLocator.DEFAULT
        val dh = 2.5 - p.phoneHeightM
        val d = sqrt((gx - x) * (gx - x) + (gy - y) * (gy - y) + dh * dh)
        return (p.p1m - 10 * p.n * log10(d)).roundToInt() + noiseDb
    }

    private fun heardAt(x: Double, y: Double, noise: Map<String, Int> = emptyMap()) = gws.map { (name, g) ->
        HeardGateway(name, posAt(g.first, g.second), rssiAt(g.first, g.second, x, y, noise[name] ?: 0), samples = 10)
    }

    @Test
    fun distanta_laUnMetru_esteUnMetru() {
        assertEquals(1.0, IndoorLocator.slantDistanceM(-52), 1e-9)
        // n = 1,8: 18 dB mai slab = de 10 ori mai departe
        assertEquals(10.0, IndoorLocator.slantDistanceM(-70), 1e-9)
    }

    @Test
    fun distantaPePodea_scadeInaltimea_siNuDevineNegativa() {
        // placa la 2,5 m, telefonul la 1,2 m: 1,3 m pe verticala
        assertEquals(sqrt(5.0 * 5.0 - 1.3 * 1.3), IndoorLocator.floorDistanceM(5.0, 2.5), 1e-9)
        assertEquals(0.0, IndoorLocator.floorDistanceM(1.0, 2.5), 1e-9)   // practic sub placa
    }

    @Test
    fun alegeGatewayulCelMaiApropiat_cuPozitiaLui() {
        val f = IndoorLocator.locate(heardAt(13.0, 7.0), nowMs = 1_000)!!
        assertEquals("GW3", f.gateway)
        assertEquals(posAt(15.0, 8.0).lat, f.lat, 1e-12)
        assertEquals(posAt(15.0, 8.0).lon, f.lon, 1e-12)
        assertEquals(4, f.heardGateways)
        assertEquals(1_000, f.atMs)
        // adevarat: 2,24 m pe podea; RSSI rotunjit la 1 dB -> raza in jur de 2–3 m
        assertTrue("raza ${f.accuracyM}", f.accuracyM in 2..3)
    }

    @Test
    fun razaCresteCuDistanta() {
        val aproape = IndoorLocator.locate(heardAt(5.5, 2.5), 0)!!
        val departe = IndoorLocator.locate(heardAt(10.0, 5.0), 0)!!
        assertEquals("GW1", aproape.gateway)
        assertEquals(2, aproape.accuracyM)                    // minimul de 2 m
        // centrul salii: ~5,8 m de fiecare placa
        assertTrue("raza ${departe.accuracyM}", departe.accuracyM in 5..7)
        assertTrue(departe.distanceM > aproape.distanceM)
    }

    @Test
    fun zgomotulPoateSchimbaPlaca_daraRazaAcoperaPozitiaReala() {
        // la mijloc intre GW1 si GW2, GW2 cu 3 dB mai puternic din zgomot
        val f = IndoorLocator.locate(heardAt(10.0, 2.0, mapOf("GW2" to 3)), 0)!!
        assertEquals("GW2", f.gateway)
        // pozitia reala e la 5 m de GW2; raza estimata (mai mica din cauza zgomotului) ramane de ordinul metrilor
        assertTrue("raza ${f.accuracyM}", f.accuracyM in 3..6)
    }

    @Test
    fun preaPutineAnunturi_ignorat() {
        val heard = listOf(
            HeardGateway("GW1", posAt(5.0, 2.0), -50, samples = 2),   // cel mai puternic, dar doar 2 anunturi
            HeardGateway("GW2", posAt(15.0, 2.0), -65, samples = 5),
        )
        assertEquals("GW2", IndoorLocator.locate(heard, 0)!!.gateway)
        assertNull(IndoorLocator.locate(listOf(heard[0]), 0))
    }

    @Test
    fun faraGateway_null() {
        assertNull(IndoorLocator.locate(emptyList(), 0))
    }

    @Test
    fun semnalFoarteSlab_razaPlafonata() {
        val f = IndoorLocator.locate(listOf(HeardGateway("GW1", posAt(5.0, 2.0), -127, 5)), 0)
        assertNotNull(f)
        assertTrue(f!!.accuracyM <= 0xFFFE)
    }

    // ---- legatura cu GatewaySelector ----

    @Test
    fun selectorul_pastreazaPozitia_candUnPachetVineFaraScanResponse() {
        val s = GatewaySelector()
        val p = posAt(5.0, 2.0)
        s.onAdvert("AA", 0xC2F0, 9, 0, -60, 1_000, "FestGW-C2F0", p)
        for (i in 1..4) s.onAdvert("AA", 0xC2F0, 9, 0, -60, 1_000L + i * 100, "FestGW-C2F0", null)
        s.evaluate(1_500)
        val heard = IndoorLocator.heardFrom(s.gateways)
        assertEquals(1, heard.size)
        assertEquals(p, heard[0].position)
        assertEquals("FestGW-C2F0", heard[0].label)
        assertEquals(5, heard[0].samples)
        assertEquals(-60, heard[0].medianRssi)
    }

    @Test
    fun selectorul_gatewayFaraPozitie_nuIntraInCalcul() {
        val s = GatewaySelector()
        for (i in 0..4) s.onAdvert("BB", 0xCA00, 9, 0, -55, 1_000L + i * 100)
        s.evaluate(1_500)
        assertTrue(IndoorLocator.heardFrom(s.gateways).isEmpty())
    }
}
