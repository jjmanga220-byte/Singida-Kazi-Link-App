package com.kazilink.singida

import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import javax.crypto.AEADBadTagException
import org.junit.Assert.*
import org.junit.Test

class MessengerTest {
    private fun pair() = KeyPairGenerator.getInstance("EC").apply {
        initialize(ECGenParameterSpec("secp256r1"))
    }.generateKeyPair()

    @Test fun photoDimensions() {
        assertEquals(1280 to 960, photoSize(4032, 3024))
        assertEquals(960 to 1280, photoSize(3024, 4032))
        assertEquals(320 to 240, photoSize(320, 240))
        assertEquals(1 to 1280, photoSize(1, 8000))
        assertThrows(IllegalArgumentException::class.java) { photoSize(0, 0) }
    }

    @Test fun stableId() {
        assertEquals("a_b", chatId("b", "a"))
        assertEquals(chatId("1", "Z"), chatId("Z", "1"))
    }

    @Test fun sharedKey() {
        val a = pair()
        val b = pair()
        val key = Crypto.derive(a, Crypto.encode(b.public.encoded), "a_b")
        assertEquals(32, key.encoded.size)
        assertArrayEquals(key.encoded, Crypto.derive(b, Crypto.encode(a.public.encoded), "a_b").encoded)
    }

    @Test fun roundTripAndTamper() {
        val key = Crypto.derive(pair(), Crypto.encode(pair().public.encoded), "a_b")
        val plain = "Meet at 8 🛠".toByteArray()
        val box = Crypto.seal(key, plain, "1")
        assertNotEquals(box["iv"], Crypto.seal(key, plain, "1")["iv"])
        fun open(id: String) = Crypto.unseal(key, box.getValue("cipherText"), box.getValue("iv"), id)
        assertArrayEquals(plain, open("1"))
        assertThrows(AEADBadTagException::class.java) { open("2") }
    }

    @Test fun distinguishLoginAndProfileErrors() {
        assertEquals(loginFailure("ERROR_USER_NOT_FOUND", false), loginFailure("ERROR_WRONG_PASSWORD", false))
        assertTrue(loginFailure("ERROR_INVALID_CREDENTIAL", false).contains("Forgot password"))
        assertTrue(loginFailure("ERROR_OPERATION_NOT_ALLOWED", false).contains("disabled"))
        assertTrue(loginFailure("ERROR_NETWORK_REQUEST_FAILED", false).contains("connection"))
        assertTrue(profileFailure("PERMISSION_DENIED").contains("security rules"))
        assertFalse(profileFailure("UNAVAILABLE").contains("password"))
    }

    @Test fun registrationValidation() {
        assertFalse(AccountModel.validRegistration(" ", "12345678"))
        assertFalse(AccountModel.validRegistration("John", "1234567"))
        assertTrue(AccountModel.validRegistration("John", "12345678"))
    }
}
