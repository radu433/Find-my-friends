package ro.fmf.test.relay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RadarTrackerTest {

    private val t0 = 1_000_000L

    /** Un pachet la 250 ms (ADVERTISE_MODE_BALANCED), cu RSSI dat de functie. */
    private fun feed(r: RadarTracker, fromMs: Long, toMs: Long, rssi: (Long) -> Int) {
        var t = fromMs
        while (t <= toMs) { r.add(rssi(t), t); t += 250 }
    }

    @Test fun nivelEsteMediana() {
        val r = RadarTracker()
        r.add(-70, t0); r.add(-40, t0 + 250); r.add(-72, t0 + 500)   // un varf izolat nu conteaza
        assertEquals(-70, r.level(t0 + 500))
    }

    @Test fun teApropii() {
        val r = RadarTracker()
        feed(r, t0, t0 + 3_000) { -85 }
        feed(r, t0 + 3_250, t0 + 6_000) { -70 }
        assertEquals(RadarTracker.Trend.APROAPE, r.trend(t0 + 6_000))
    }

    @Test fun teDepartezi() {
        val r = RadarTracker()
        feed(r, t0, t0 + 3_000) { -60 }
        feed(r, t0 + 3_250, t0 + 6_000) { -75 }
        assertEquals(RadarTracker.Trend.DEPARTE, r.trend(t0 + 6_000))
    }

    @Test fun zgomotulNuSchimbaTendinta() {
        val r = RadarTracker()
        feed(r, t0, t0 + 6_000) { t -> if ((t / 250) % 2 == 0L) -70 else -72 }
        assertEquals(RadarTracker.Trend.STABIL, r.trend(t0 + 6_000))
    }

    @Test fun preaPutineDate() {
        val r = RadarTracker()
        feed(r, t0, t0 + 1_000) { -70 }
        assertEquals(RadarTracker.Trend.NECUNOSCUT, r.trend(t0 + 1_000))
    }

    @Test fun semnalPierdut() {
        val r = RadarTracker()
        r.add(-60, t0)
        assertTrue(r.isLost(t0 + 5_001))
        assertNull(r.level(t0 + 5_001))
        assertEquals(RadarTracker.Trend.NECUNOSCUT, r.trend(t0 + 5_001))
    }

    @Test fun bipMaiDesCandEAproape() {
        assertEquals(2_000L, RadarTracker.beepIntervalMs(-110))
        assertEquals(150L, RadarTracker.beepIntervalMs(-40))
        assertTrue(RadarTracker.beepIntervalMs(-60) < RadarTracker.beepIntervalMs(-80))
        assertEquals(0, RadarTracker.percent(-120))
        assertEquals(100, RadarTracker.percent(-30))
    }
}
