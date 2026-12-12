package ro.festmesh.app.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GatewaySelectorTest {

    /** [n] anunturi la RSSI [rssi], in ultimele 2 s dinainte de [endMs] (cate unul la 100 ms). */
    private fun GatewaySelector.hear(addr: String, rssi: Int, n: Int, endMs: Long, pwr: Int = 9, load: Int = 0) {
        for (i in n - 1 downTo 0) onAdvert(addr, addr.hashCode() and 0xFFFF, pwr, load, rssi, endMs - i * 100L)
    }

    /** O scanare: aude gateway-urile date, evalueaza la [t]. */
    private fun GatewaySelector.scan(t: Long, vararg heard: Pair<String, Int>): Selection? {
        for ((addr, rssi) in heard) hear(addr, rssi, 10, t)
        return evaluate(t)
    }

    // ---- scorul ----

    @Test
    fun scor_formulaDinMainActivity() {
        // pierdere = 9 − (−60) = 69; 10·log10(2) = 3,01; incarcare 10 × 0,1 = 1
        assertEquals(-66.99, GatewaySelector.score(9, -60, 2.0, 10, 0.0), 0.01)
        // penalizare esecuri: 10 dB per esec
        assertEquals(-76.99, GatewaySelector.score(9, -60, 2.0, 10, 1.0), 0.01)
    }

    @Test
    fun scor_rataMinima05() {
        assertEquals(GatewaySelector.score(0, -60, 0.5, 0, 0.0), GatewaySelector.score(0, -60, 0.01, 0, 0.0), 1e-9)
    }

    @Test
    fun mediana_doarDinFereastraDe2s() {
        val s = GatewaySelector()
        s.hear("A", -40, 5, 1_000)            // vechi, in afara ferestrei
        s.hear("A", -70, 4, 10_000)
        s.evaluate(10_000)
        assertEquals(-70, s.gateways.single().medianRssi)
        assertEquals(4, s.gateways.single().window.size)
    }

    @Test
    fun rata_mediataExponential() {
        val s = GatewaySelector()
        s.hear("A", -60, 10, 10_000)
        s.evaluate(10_000)
        assertEquals(5.0, s.gateways.single().rate, 1e-9)      // 10 anunturi / 2 s
        s.hear("A", -60, 2, 40_000)
        s.evaluate(40_000)
        assertEquals(0.6 * 5.0 + 0.4 * 1.0, s.gateways.single().rate, 1e-9)
    }

    // ---- alegerea si histerezisul ----

    @Test
    fun primaAlegere_celMaiBunScor_restulInOrdine() {
        val s = GatewaySelector()
        val sel = s.scan(10_000, "A" to -70, "B" to -60, "C" to -80)!!
        assertEquals(listOf("B", "A", "C"), sel.ranked.map { it.address })
        assertTrue(sel.log.contains("prima alegere"))
    }

    @Test
    fun nimicAuzit_null() {
        assertNull(GatewaySelector().evaluate(10_000))
    }

    @Test
    fun histerezis_mai_bun_cu_5dB_la_2_scanari_la_rand() {
        val s = GatewaySelector()
        s.scan(10_000, "A" to -70, "B" to -75)
        s.onSuccess("A")
        // B devine mai bun cu 6 dB: prima scanare -> raman pe A
        assertEquals("A", s.scan(40_000, "A" to -70, "B" to -64)!!.target.address)
        // a doua scanare la rand -> trec pe B
        val sel = s.scan(70_000, "A" to -70, "B" to -64)!!
        assertEquals("B", sel.target.address)
        assertTrue(sel.log.contains("trec de pe"))
    }

    @Test
    fun histerezis_sub_5dB_nu_schimba() {
        val s = GatewaySelector()
        s.scan(10_000, "A" to -70)
        s.onSuccess("A")
        for (t in listOf(40_000L, 70_000L, 100_000L)) {
            assertEquals("A", s.scan(t, "A" to -70, "B" to -66)!!.target.address)   // +4 dB
        }
    }

    @Test
    fun histerezis_seriaSeIntrerupe() {
        val s = GatewaySelector()
        s.scan(10_000, "A" to -70)
        s.onSuccess("A")
        assertEquals("A", s.scan(40_000, "A" to -70, "B" to -64)!!.target.address)   // +6 (1/2)
        assertEquals("A", s.scan(70_000, "A" to -70, "B" to -68)!!.target.address)   // +2 -> serie resetata
        assertEquals("A", s.scan(100_000, "A" to -70, "B" to -64)!!.target.address)  // +6 (1/2 din nou)
        assertEquals("B", s.scan(130_000, "A" to -70, "B" to -64)!!.target.address)  // +6 (2/2)
    }

    @Test
    fun histerezis_castigatorulSeSchimbaIntreScanari_totSchimba() {
        val s = GatewaySelector()
        s.scan(10_000, "A" to -70)
        s.onSuccess("A")
        // scanarea 1: B il depaseste pe A cu 6 dB
        assertEquals("A", s.scan(40_000, "A" to -70, "B" to -64, "C" to -73)!!.target.address)
        // scanarea 2: acum C e cel mai bun (+7), B doar +3 -> A a fost depasit 2 scanari la rand -> trec pe C
        val sel = s.scan(70_000, "A" to -70, "B" to -67, "C" to -63)!!
        assertEquals("C", sel.target.address)
        assertTrue(sel.log.contains("trec de pe"))
    }

    @Test
    fun histerezis_cazulDePeHuawei_douaGatewayuriIsiIauRandul() {
        // Alex: telefonul ramanea pe −58 cu doua gateway-uri la −45 care alternau pe primul loc
        val s = GatewaySelector()
        s.scan(10_000, "A" to -58)
        s.onSuccess("A")
        assertEquals("A", s.scan(40_000, "A" to -58, "B" to -45, "C" to -47)!!.target.address)
        assertEquals("C", s.scan(70_000, "A" to -58, "B" to -47, "C" to -45)!!.target.address)
    }

    @Test
    fun histerezis_peste15dB_schimbImediat() {
        val s = GatewaySelector()
        s.scan(10_000, "A" to -70)
        s.onSuccess("A")
        val sel = s.scan(40_000, "A" to -70, "B" to -54)!!       // +16 dB, prima scanare
        assertEquals("B", sel.target.address)
        assertTrue(sel.log.contains("trec imediat"))
    }

    @Test
    fun histerezis_sub15dB_asteaptaADouaScanare() {
        val s = GatewaySelector()
        s.scan(10_000, "A" to -70)
        s.onSuccess("A")
        assertEquals("A", s.scan(40_000, "A" to -70, "B" to -56)!!.target.address)   // +14 dB: 1/2
        assertEquals("B", s.scan(70_000, "A" to -70, "B" to -56)!!.target.address)   // 2/2
    }

    @Test
    fun gatewayCurentDisparut_la2ScanariLaRand_schimbImediat() {
        val s = GatewaySelector()
        s.scan(10_000, "A" to -60, "B" to -80)
        s.onSuccess("A")
        // prima scanare fara A: incerc tot pe A, B ramane in clasament ca rezerva
        val sel1 = s.scan(40_000, "B" to -80)!!
        assertEquals(listOf("A", "B"), sel1.ranked.map { it.address })
        assertTrue(sel1.log.contains("1/2"))
        // a doua la rand: A a disparut -> trec imediat pe B
        val sel2 = s.scan(70_000, "B" to -80)!!
        assertEquals("B", sel2.target.address)
        assertTrue(sel2.log.contains("nu mai apare"))
    }

    @Test
    fun gatewayCurentRatatOScanare_apoiAuzit_seriaSeReseteaza() {
        // cazul de pe Huawei (12.12): placa curenta lipsea fals la cate o scanare
        val s = GatewaySelector()
        s.scan(10_000, "A" to -60, "B" to -62)
        s.onSuccess("A")
        assertEquals("A", s.scan(40_000, "B" to -62)!!.target.address)               // 1/2
        assertEquals("A", s.scan(70_000, "A" to -60, "B" to -62)!!.target.address)   // auzit din nou: 0
        assertEquals("A", s.scan(100_000, "B" to -62)!!.target.address)              // iar 1/2, nu 2/2
    }

    @Test
    fun gatewayCurentLipsa_siNiciunAltul_null() {
        val s = GatewaySelector()
        s.scan(10_000, "A" to -60)
        s.onSuccess("A")
        assertNull(s.evaluate(40_000))                                                 // nimic auzit
    }

    @Test
    fun faraNus_scosDinAlegere2Min_apoiRevine() {
        // cazul 46E8 pe S23: cu 24 dB mai aproape, dar fara NUS -> penalizarea de 10 dB nu ajungea
        val s = GatewaySelector()
        s.scan(10_000, "A" to -60)
        s.onSuccess("A")
        s.exclude("X", 10_000)
        val sel = s.scan(40_000, "A" to -60, "X" to -36)!!
        assertEquals("A", sel.target.address)
        assertFalse(sel.ranked.any { it.address == "X" })
        assertTrue(s.isExcluded("X", 10_000 + 119_999))
        // dupa 2 min revine in alegere (de ex. dupa ce telefonul a uitat asocierea veche)
        assertEquals("X", s.scan(10_000 + 120_001, "A" to -60, "X" to -36)!!.target.address)
    }

    @Test
    fun gatewayCurentScosDinAlegere_schimbImediat() {
        val s = GatewaySelector()
        s.scan(10_000, "A" to -60, "B" to -70)
        s.onSuccess("A")
        s.exclude("A", 20_000)
        val sel = s.scan(40_000, "A" to -60, "B" to -70)!!
        assertEquals("B", sel.target.address)
        assertTrue(sel.log.contains("scos din alegere"))
    }

    @Test
    fun conectareEsuata_penalizare10dB_injumatatitaLaFinalDeCiclu() {
        val s = GatewaySelector()
        s.scan(10_000, "A" to -60, "B" to -62)
        s.onAttemptFailed("A")
        assertEquals(1.0, s.gateways.first { it.address == "A" }.fails, 1e-9)
        // fara gateway curent: A are −10 dB acum, B iese primul
        assertEquals("B", s.scan(10_100, "A" to -60, "B" to -62)!!.target.address)
        s.endCycle()
        assertEquals(0.5, s.gateways.first { it.address == "A" }.fails, 1e-9)
        s.onSuccess("A")
        assertEquals(0.0, s.gateways.first { it.address == "A" }.fails, 1e-9)
    }

    @Test
    fun onSuccess_spuneDacaS_aSchimbatGatewayul() {
        val s = GatewaySelector()
        s.scan(10_000, "A" to -60, "B" to -60)
        assertFalse(s.onSuccess("A"))   // primul
        assertFalse(s.onSuccess("A"))
        assertTrue(s.onSuccess("B"))
        assertEquals("B", s.currentAddress)
    }

    @Test
    fun incarcareaConteaza() {
        val s = GatewaySelector()
        // acelasi semnal; B are 100 cereri/minut -> −10 dB
        s.hear("A", -60, 10, 10_000, load = 0)
        s.hear("B", -60, 10, 10_000, load = 100)
        assertEquals("A", s.evaluate(10_000)!!.target.address)
    }

    @Test
    fun eticheta_numeSauId() {
        val s = GatewaySelector()
        s.onAdvert("X", 0xC2F0, 9, 0, -60, 1_000)
        assertEquals("GW-C2F0", s.gateways.single().label())
        s.onAdvert("X", 0xC2F0, 9, 0, -60, 1_100, "FestGW-C2F0 ")
        assertEquals("FestGW-C2F0", s.gateways.single().label())
    }
}
