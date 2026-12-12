package ro.festmesh.app.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class IdentityTest {

    private class MemStore(var mid: Int? = null) : IdentityStore {
        var saves = 0
        override fun loadMid() = mid
        override fun saveMid(mid: Int) { this.mid = mid; saves++ }
    }

    @Test
    fun primaRulare_genereazaSiSalveaza() {
        val s = MemStore()
        val m = getOrCreateMid(s)
        assertNotEquals(0, m)
        assertEquals(m, s.mid)
        assertEquals(1, s.saves)
    }

    @Test
    fun rularileUrmatoare_folosescAcelasiMid() {
        val s = MemStore()
        val m = getOrCreateMid(s)
        assertEquals(m, getOrCreateMid(s))
        assertEquals(m, getOrCreateMid(s))
        assertEquals(1, s.saves)
    }

    @Test
    fun midSalvat_nuSeSchimba() {
        val s = MemStore(0x11223344)
        assertEquals(0x11223344, getOrCreateMid(s))
        assertEquals(0, s.saves)
    }

    @Test
    fun zeroSalvat_seRegenereaza() {
        val s = MemStore(0)
        assertNotEquals(0, getOrCreateMid(s))
        assertEquals(1, s.saves)
    }
}
