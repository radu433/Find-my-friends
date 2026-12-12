package ro.festmesh.app.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MembersAssemblerTest {

    private fun part(part: Int, last: Boolean, vararg mids: Int, focusSec: Int = 0, age: Int = 1) =
        Frames.decode(membersFrame(part, last, focusSec, mids.map { entryBytes(it, age, hex("AA")) }))
            as Frame.MembersPart

    @Test
    fun treiParti_inOrdine_complet() {
        val a = MembersAssembler()
        assertFalse(a.add(part(0, false, 1, 2, 3)))
        assertFalse(a.add(part(1, false, 4, 5)))
        assertTrue(a.add(part(2, true, 6, focusSec = 30)))
        assertTrue(a.isComplete)
        assertTrue(a.isClean)
        assertEquals(listOf(1, 2, 3, 4, 5, 6), a.members.map { it.mid })
        assertEquals(30, a.focusSec)
    }

    @Test
    fun oSinguraParteGoala_complet() {
        val a = MembersAssembler()
        assertTrue(a.add(part(0, true)))
        assertTrue(a.isClean)
        assertTrue(a.members.isEmpty())
    }

    @Test
    fun parteLipsa_esteSemnalata() {
        val a = MembersAssembler()
        a.add(part(0, false, 1))
        a.add(part(2, true, 3))
        assertTrue(a.isComplete)
        assertFalse(a.isClean)
        assertTrue(a.problems.any { it.contains("lipsesc partile 1") })
        assertEquals(listOf(1, 3), a.members.map { it.mid })
    }

    @Test
    fun parteInAltaOrdine_esteSemnalata_darDateleSePastreaza() {
        val a = MembersAssembler()
        a.add(part(1, false, 2))
        a.add(part(0, false, 1))
        a.add(part(2, true, 3))
        assertTrue(a.isComplete)
        assertFalse(a.isClean)
        assertTrue(a.problems.any { it.contains("asteptam partea 0, a venit 1") })
        assertTrue(a.problems.none { it.contains("lipsesc") })
        assertEquals(setOf(1, 2, 3), a.members.map { it.mid }.toSet())
    }

    @Test
    fun parteRepetata_esteSemnalata() {
        val a = MembersAssembler()
        a.add(part(0, false, 1))
        a.add(part(0, false, 1))
        a.add(part(1, true))
        assertTrue(a.problems.any { it.contains("de doua ori") })
    }

    @Test
    fun midDuplicat_sePastreazaOData_cuUltimaValoare() {
        val a = MembersAssembler()
        a.add(part(0, false, 7, 8, age = 50))
        a.add(part(1, true, 7, age = 3))
        assertEquals(listOf(7, 8), a.members.map { it.mid })
        assertEquals(3, a.members.first { it.mid == 7 }.ageSec)
        assertTrue(a.problems.any { it.contains("00000007 repetat") })
    }

    @Test
    fun parteTrunchiata_esteSemnalata() {
        val a = MembersAssembler()
        val trunc = Frames.decode(hex("81 00 01 0000 02 | 01000000 0100 01 AA | 0200")) as Frame.MembersPart
        a.add(trunc)
        assertTrue(a.isComplete)
        assertFalse(a.isClean)
        assertEquals(listOf(1), a.members.map { it.mid })
    }

    @Test
    fun parteDupaUltima_esteIgnorata() {
        val a = MembersAssembler()
        a.add(part(0, true, 1))
        a.add(part(1, false, 2))
        assertEquals(listOf(1), a.members.map { it.mid })
        assertFalse(a.isClean)
    }

    @Test
    fun reset_pregatesteCiclulUrmator() {
        val a = MembersAssembler()
        a.add(part(1, true, 1, focusSec = 90))
        assertFalse(a.isClean)
        a.reset()
        assertFalse(a.isComplete)
        assertTrue(a.members.isEmpty())
        assertTrue(a.problems.isEmpty())
        assertEquals(0, a.focusSec)
        assertTrue(a.add(part(0, true, 2)))
        assertTrue(a.isClean)
        assertEquals(listOf(2), a.members.map { it.mid })
    }
}
