package ro.festmesh.app.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CycleRulesTest {

    @Test
    fun interval_30s_cu_jitter_10la_suta() {
        assertEquals(30_000, CycleRules.nextDelayMs(false, 30_000, 0.5))
        assertEquals(27_000, CycleRules.nextDelayMs(false, 30_000, 0.0))
        assertEquals(33_000, CycleRules.nextDelayMs(false, 30_000, 1.0))
    }

    @Test
    fun interval_plafonatLa30_60s() {
        assertEquals(30_000, CycleRules.nextDelayMs(false, 5_000, 0.5))
        assertEquals(60_000, CycleRules.nextDelayMs(false, 120_000, 0.5))
        assertEquals(45_000, CycleRules.nextDelayMs(false, 45_000, 0.5))
    }

    @Test
    fun focus_4s() {
        assertEquals(4_000, CycleRules.nextDelayMs(true, 30_000, 0.5))
        assertTrue(CycleRules.nextDelayMs(true, 60_000, 0.0) in 3_600..4_400)
    }

    @Test
    fun toateIncercarileEsuate_reincercLa10s() {
        assertEquals(10_000, CycleRules.delayAfterAllTriesFailedMs(30_000))
        assertEquals(10_000, CycleRules.delayAfterAllTriesFailedMs(60_000))
    }

    @Test
    fun maxim3Incercari_catGatewayuriAm() {
        assertTrue(CycleRules.canTry(0, 5))
        assertTrue(CycleRules.canTry(2, 5))
        assertFalse(CycleRules.canTry(3, 5))
        assertTrue(CycleRules.canTry(1, 2))
        assertFalse(CycleRules.canTry(2, 2))
        assertFalse(CycleRules.canTry(0, 0))
    }

    @Test
    fun eroarea4_altGateway_1_2_3_nu() {
        assertEquals(CycleRules.OnError.TRY_OTHER_GATEWAY, CycleRules.onGatewayError(4))
        for (c in listOf(1, 2, 3, 0, 9)) assertEquals("cod $c", CycleRules.OnError.END_CYCLE, CycleRules.onGatewayError(c))
    }

    @Test
    fun status133_oSinguraReincercarePeAcelasiGateway() {
        assertTrue(CycleRules.retrySameGateway(133, whileConnecting = true, alreadyRetried = false))
        assertFalse(CycleRules.retrySameGateway(133, whileConnecting = true, alreadyRetried = true))  // a doua oara: failover
        assertFalse(CycleRules.retrySameGateway(8, whileConnecting = true, alreadyRetried = false))   // alt status (timeout legatura)
        assertFalse(CycleRules.retrySameGateway(null, whileConnecting = true, alreadyRetried = false)) // timeout-ul nostru
        assertFalse(CycleRules.retrySameGateway(133, whileConnecting = false, alreadyRetried = false)) // dupa scriere
        assertEquals(300, CycleRules.RETRY_SAME_GATEWAY_MS)
    }

    @Test
    fun timeouturile_caInAplicatiaDeTest() {
        assertEquals(4_000, CycleRules.RESP_TIMEOUT_MS)
        assertEquals(6_000, CycleRules.CONNECT_TIMEOUT_MS)
        assertEquals(120_000, CycleRules.FOCUS_MS)
        assertEquals(3, CycleRules.MAX_TRIES)
    }

    // ---- focus ----

    @Test
    fun focus_cinevaMaUrmareste_catTimpSpuneFocusSec() {
        val f = FocusState()
        f.onResponse(120, 1_000)
        assertTrue(f.isWatched(1_000 + 119_999))
        assertFalse(f.isWatched(1_000 + 120_000))
        f.onResponse(0, 5_000)
        assertFalse(f.isActive(5_001))
    }

    @Test
    fun focus_alMeu_2min_siCerereaSeTrimiteOData() {
        val f = FocusState()
        f.requestFocus(0x11223344, 10_000)
        assertEquals(0x11223344, f.pendingFocusMid)
        assertTrue(f.isActive(10_000 + 119_000))
        assertEquals(0x11223344, f.focusedMid(10_000 + 60_000))
        f.onFocusDelivered(14_000)
        assertNull(f.pendingFocusMid)
        assertEquals(0x11223344, f.focusedMid(10_000 + 60_000))   // tot marcat ca urmarit
        assertNull(f.focusedMid(10_000 + 120_000))
        assertFalse(f.isActive(10_000 + 120_000))
    }

    @Test
    fun focus_retrimis_doarDacaPrietenulRamaneVechi_siMaxOData_la30s() {
        val f = FocusState()
        f.requestFocus(7, 0)
        assertFalse("inca netrimis: nu retrimit", f.shouldResend(1_000, 40))
        f.onFocusDelivered(2_000)
        assertFalse("prietenul proaspat", f.shouldResend(40_000, 6))
        assertFalse("vechi, dar < 30 s de la ultimul 0x02", f.shouldResend(20_000, 25))
        assertTrue("vechi > 15 s si >= 30 s de la ultimul 0x02", f.shouldResend(32_000, 25))
        assertTrue("prietenul lipseste de pe ecran", f.shouldResend(32_000, null))
        assertFalse("exact 15 s inca nu e vechi", f.shouldResend(32_000, 15))
        f.resend()
        assertEquals(7, f.pendingFocusMid)
        assertFalse("deja in asteptare: nu dublez", f.shouldResend(33_000, 25))
        f.onFocusDelivered(34_000)
        assertFalse(f.shouldResend(50_000, 25))                   // < 30 s de la retrimitere
        assertTrue(f.shouldResend(64_000, 25))
        assertFalse("focusul meu a expirat (2 min)", f.shouldResend(120_000, 25))
    }

    @Test
    fun focus_faraFocusulMeu_nuSeRetrimite() {
        val f = FocusState()
        f.onResponse(120, 0)                                       // doar cineva ma urmareste pe mine
        assertFalse(f.shouldResend(60_000, 50))
    }

    // ---- limita de scanari ----

    @Test
    fun limita_5porniriIn30s() {
        val l = ScanStartLimiter()
        repeat(5) { assertTrue(l.canStart(1_000L + it)); l.recordStart(1_000L + it) }
        assertFalse(l.canStart(2_000))
        val wait = l.msUntilSlot(2_000)
        assertTrue(wait in 28_000..30_001)
        assertTrue(l.canStart(2_000 + wait))
    }

    @Test
    fun limita_oprireaScanarii_caInMainActivity() {
        val l = ScanStartLimiter()
        l.recordStart(0)
        assertFalse(l.shouldStopAfterScan(1_000, focusActive = true))    // in focus ramane pornita
        assertTrue(l.shouldStopAfterScan(1_000, focusActive = false))
        repeat(3) { l.recordStart(100L + it) }                             // 4 porniri recente
        assertFalse(l.shouldStopAfterScan(1_000, focusActive = false))   // aproape de limita: nu oprim
        assertFalse(l.shouldStopWhileWaiting(1_000, 30_000))
        val l2 = ScanStartLimiter()
        l2.recordStart(0)
        assertTrue(l2.shouldStopWhileWaiting(1_000, 30_000))
        assertFalse(l2.shouldStopWhileWaiting(1_000, 4_000))              // pauza scurta: lasam pornita
    }
}
