package ro.festmesh.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import ro.festmesh.protocol.toHex

class IdentityTest {

    @Test
    fun groupIdIsFirst8BytesOfSha256() {
        // printf '%s' 'prieteni-test' | shasum -a 256  →  e0ca5361c107f5f4…
        assertEquals("E0CA5361C107F5F4", Identity.groupId("prieteni-test").toHex())
    }

    @Test
    fun groupIdIgnoresSurroundingSpaces() {
        assertArrayEquals(Identity.groupId("x"), Identity.groupId("  x \n"))
        assertEquals("2D711642B726B044", Identity.groupId("x").toHex())
    }

    @Test
    fun memberIdIsNeverZero() {
        repeat(1000) { assertNotEquals(0, Identity.newMemberId()) }
    }
}
