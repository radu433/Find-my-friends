package ro.festmesh.app.crypto

import java.util.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Base64UrlTest {

    @Test
    fun cheia00la1F_vectorCunoscut() {
        val expected = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8"
        assertEquals(expected, Base64Url.encode(KEY_0_31))
        assertEquals(43, expected.length)
        assertArrayEquals(KEY_0_31, Base64Url.decode(expected))
    }

    @Test
    fun vectoriiRfc4648_faraPadding() {
        val v = listOf("" to "", "f" to "Zg", "fo" to "Zm8", "foo" to "Zm9v",
            "foob" to "Zm9vYg", "fooba" to "Zm9vYmE", "foobar" to "Zm9vYmFy")
        for ((plain, enc) in v) {
            assertEquals(enc, Base64Url.encode(plain.toByteArray()))
            assertEquals(plain, String(Base64Url.decode(enc)!!))
        }
    }

    @Test
    fun alfabetulUrl_minusSiUnderscore() {
        // FB FF BF -> „+/+/” in base64 standard, „-_-_” in base64url
        assertEquals("-_-_", Base64Url.encode(unhex("FBFFBF")))
        assertArrayEquals(unhex("FBFFBF"), Base64Url.decode("-_-_"))
    }

    @Test
    fun laFelCaJavaUtilBase64_peLungimiAleatoare() {
        // java.util.Base64 merge in testele JVM; pe telefon (API 24–25) nu exista
        val jEnc = java.util.Base64.getUrlEncoder().withoutPadding()
        val rnd = Random(42)
        for (len in 0..100) repeat(5) {
            val b = ByteArray(len).also { rnd.nextBytes(it) }
            val s = Base64Url.encode(b)
            assertEquals("len $len", jEnc.encodeToString(b), s)
            assertArrayEquals("len $len", b, Base64Url.decode(s))
        }
    }

    @Test
    fun decode_intrariInvalide_null() {
        assertNull(Base64Url.decode("Zg=="))   // padding
        assertNull(Base64Url.decode("Zm9v+A")) // base64 standard
        assertNull(Base64Url.decode("Zm9v/A"))
        assertNull(Base64Url.decode("Zm 9vA"))
        assertNull(Base64Url.decode("Zm9vșA")) // non-ASCII
        assertNull(Base64Url.decode("Z"))      // lungime % 4 == 1
        assertNull(Base64Url.decode("Zh"))     // forma necanonica pentru „f”
    }
}
