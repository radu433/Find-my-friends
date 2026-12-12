package ro.festmesh.app.crypto

import org.junit.Assert.assertEquals
import org.junit.Test

/** Vectorii oficiali din RFC 5869, anexa A. */
class HkdfTest {

    @Test
    fun rfc5869_testCase1() {
        val okm = Hkdf.sha256(
            ikm = ByteArray(22) { 0x0b },
            salt = unhex("000102030405060708090a0b0c"),
            info = unhex("f0f1f2f3f4f5f6f7f8f9"),
            length = 42,
        )
        assertEquals(
            "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865",
            okm.hexLower(),
        )
    }

    @Test
    fun rfc5869_testCase3_saltSiInfoGoale() {
        val okm = Hkdf.sha256(ByteArray(22) { 0x0b }, ByteArray(0), ByteArray(0), 42)
        assertEquals(
            "8da4e775a563c18f715f802a063c5a31b8a11f5c5ee1879ec3454e5f3c738d2d9d201395faa4b61a96c8",
            okm.hexLower(),
        )
    }
}
