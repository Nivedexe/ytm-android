package com.ytmandroid.app

import com.ytmandroid.app.data.auth.AesGcmSessionCipher
import com.ytmandroid.app.data.auth.AuthStore
import com.ytmandroid.app.data.auth.GoogleSession
import com.ytmandroid.app.data.auth.SessionKeyValueStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.KeyGenerator

private class InMemorySessionKvStore(
    initial: Map<String, String> = emptyMap()
) : SessionKeyValueStore {
    val map = LinkedHashMap<String, String>(initial)
    override fun getString(key: String): String? = map[key]
    override fun putString(key: String, value: String) {
        map[key] = value
    }
    override fun remove(key: String) {
        map.remove(key)
    }
}

class AuthStoreEncryptionTest {

    private fun testKey(): javax.crypto.SecretKey {
        val gen = KeyGenerator.getInstance("AES")
        gen.init(256)
        return gen.generateKey()
    }

    @Test
    fun cipher_encryptsWithUniqueIvAndRejectsTamperedPayload() {
        val key = testKey()
        val cipher = AesGcmSessionCipher { key }
        val secretCookie = "SAPISID=super_secret_token; __Secure-1PAPISID=abc123"

        val enc1 = cipher.encrypt(secretCookie)
        val enc2 = cipher.encrypt(secretCookie)
        assertNotEquals(enc1, enc2)
        assertFalse(enc1.contains("super_secret_token"))
        assertEquals(secretCookie, cipher.decrypt(enc1))
        assertEquals(secretCookie, cipher.decrypt(enc2))

        assertNull(cipher.decrypt("not-valid-base64!!!"))
        assertNull(cipher.decrypt(enc1.dropLast(4) + "AAAA"))
    }

    @Test
    fun authStore_storesEncryptedAndMigratesLegacyPlaintextSession() {
        val key = testKey()
        val cipher = AesGcmSessionCipher { key }
        val legacyJson = """{"cookie":"SAPISID=legacy_cookie_val","sessionIndex":1,"accountName":"Listener"}"""
        val kv = InMemorySessionKvStore(mapOf(AuthStore.KEY_SESSION_LEGACY to legacyJson))

        val store = AuthStore(kv, cipher)
        val loaded = store.session.value
        assertNotNull(loaded)
        assertEquals("SAPISID=legacy_cookie_val", loaded?.cookie)
        assertEquals("Listener", loaded?.accountName)

        // Legacy plaintext key should be wiped and replaced with encrypted key
        assertNull(kv.getString(AuthStore.KEY_SESSION_LEGACY))
        val encryptedStored = kv.getString(AuthStore.KEY_SESSION_ENC)
        assertNotNull(encryptedStored)
        assertFalse(encryptedStored!!.contains("legacy_cookie_val"))

        // Updating cookie re-encrypts cleanly
        store.updateCookie("SAPISID=rotated_cookie_val")
        val reloaded = AuthStore(kv, cipher).session.value
        assertEquals("SAPISID=rotated_cookie_val", reloaded?.cookie)

        // Clearing wipes all session entries
        store.clear()
        assertNull(store.session.value)
        assertTrue(kv.map.isEmpty())
    }

    @Test
    fun authStore_discardsUnreadableEncryptedSessionSafely() {
        val key = testKey()
        val cipher = AesGcmSessionCipher { key }
        val kv = InMemorySessionKvStore(mapOf(AuthStore.KEY_SESSION_ENC to "corrupted_payload"))

        val store = AuthStore(kv, cipher)
        assertNull(store.session.value)
        assertNull(kv.getString(AuthStore.KEY_SESSION_ENC))
    }
}
