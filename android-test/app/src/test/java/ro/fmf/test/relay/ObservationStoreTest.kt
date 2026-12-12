package ro.fmf.test.relay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ObservationStoreTest {

    private val g = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
    private val t0 = 1_000_000_000L

    @Test fun oSinguraIntrarePerTelefon() {
        val s = ObservationStore()
        s.record(g, 1, -80, t0)
        s.record(g, 1, -70, t0 + 1_000)
        s.record(g, 1, -90, t0 + 2_000)
        assertEquals(1, s.size())
        val o = s.snapshot(t0 + 2_000).single()
        assertEquals(-70, o.rssi)          // cel mai puternic din fereastra de 5 s
        assertEquals(t0 + 2_000, o.seenAtMs) // momentul cel mai nou
        assertEquals(3, o.hits)
    }

    @Test fun fereastraNouaUitaRssiVechi() {
        val s = ObservationStore()
        s.record(g, 1, -50, t0)
        s.record(g, 1, -85, t0 + 6_000)    // dupa 5 s incepe o fereastra noua
        assertEquals(-85, s.snapshot(t0 + 6_000).single().rssi)
    }

    @Test fun expiraDupaDouaMinute() {
        val s = ObservationStore()
        s.record(g, 1, -60, t0)
        assertEquals(1, s.pick(t0 + 120_000).size)
        assertEquals(0, s.pick(t0 + 120_001).size)
    }

    @Test fun maxTreiCeleMaiNoiApoiCeleMaiPuternice() {
        val s = ObservationStore()
        s.record(g, 1, -95, t0 + 50_000)   // recent, slab
        s.record(g, 2, -60, t0 + 51_000)   // recent, puternic
        s.record(g, 3, -70, t0 + 52_000)   // recent
        s.record(g, 4, -40, t0)            // foarte puternic, dar vechi de 60 s
        s.record(g, 5, -80, t0 + 53_000)   // recent
        val p = s.pick(t0 + 55_000).map { it.mid }
        assertEquals(listOf(2, 3, 5), p)
    }

    @Test fun trimiseIesDinListaDacaNuLeAudDinNou() {
        val s = ObservationStore()
        s.record(g, 1, -60, t0)
        s.record(g, 2, -60, t0)
        val sent = s.pick(t0 + 1_000)
        s.record(g, 2, -65, t0 + 10_000)   // pe 2 l-am auzit din nou dupa ce am ales lista
        s.markSent(sent)
        assertEquals(listOf(2), s.snapshot(t0 + 10_000).map { it.mid })
    }

    @Test fun semnalulMeuEIgnorat() {
        val s = ObservationStore()
        s.ignoreSelf(g, 7)
        s.record(g, 7, -30, t0)
        s.record(g, 8, -30, t0)
        assertEquals(listOf(8), s.snapshot(t0).map { it.mid })
    }

    @Test fun gidDiferitEAltTelefon() {
        val s = ObservationStore()
        s.record(g, 1, -60, t0)
        s.record(byteArrayOf(9, 9, 9, 9, 9, 9, 9, 9), 1, -60, t0)
        assertEquals(2, s.size())
        assertTrue(s.pick(t0).size == 2)
    }
}
