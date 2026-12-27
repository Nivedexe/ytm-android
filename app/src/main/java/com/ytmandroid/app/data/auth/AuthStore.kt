package com.ytmandroid.app.data.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Serializable
data class GoogleSession(
    val cookie: String,
    val sessionIndex: Int = 0,
    val pageId: String? = null,
    val visitorData: String? = null,
    val accountName: String? = null,
    val accountPhotoUrl: String? = null
)

object AuthHelpers {
    /**
     * Normalizes a raw Cookie header pasted from desktop browser DevTools:
     * strips matching outer quotes and optional `Cookie:` prefix, and joins multiline
     * pastes cleanly (`; ` before a new `name=...` pair, directly inside split values).
     */
    fun normalizeCookieHeader(raw: String): String {
        fun unquote(s: String): String =
            if (s.length >= 2 && s.startsWith('"') && s.endsWith('"')) {
                s.substring(1, s.length - 1).trim()
            } else {
                s
            }

        var header = unquote(raw.trim())
        val colon = header.indexOf(':')
        if (colon > 0 && header.substring(0, colon).trim().equals("cookie", ignoreCase = true)) {
            header = unquote(header.substring(colon + 1).trim())
        }

        val out = StringBuilder()
        for (part in header.split(Regex("\\s+"))) {
            if (part.isEmpty()) continue
            val eq = part.indexOf('=')
            val isNewCookie = eq > 0 && part.substring(0, eq).all { ch ->
                ch.isLetterOrDigit() || ch == '_' || ch == '-' || ch == '.'
            }
            if (isNewCookie && out.isNotEmpty() && !out.endsWith(";")) {
                out.append(';')
            }
            if (out.endsWith(";")) {
                out.append(' ')
            }
            out.append(part)
        }
        return out.toString()
    }

    /** Whether the cookie header carries a non-empty first-party SAPISID cookie needed by YouTube Music. */
    fun hasAuthCookie(cookie: String): Boolean {
        val map = parseCookieMap(cookie)
        return listOf("SAPISID", "__Secure-1PAPISID").any { !map[it].isNullOrBlank() }
    }

    fun computeSapisidAuth(
        cookie: String,
        origin: String,
        timestampSec: Long = System.currentTimeMillis() / 1000L
    ): String? {
        val map = parseCookieMap(cookie)
        val schemes = listOf(
            "SAPISIDHASH" to "SAPISID",
            "SAPISID1PHASH" to "__Secure-1PAPISID",
            "SAPISID3PHASH" to "__Secure-3PAPISID"
        )
        val parts = schemes.mapNotNull { (scheme, name) ->
            val sid = map[name]?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val digest = sha1Hex("$timestampSec $sid $origin")
            "$scheme ${timestampSec}_$digest"
        }
        return if (parts.isEmpty()) null else parts.joinToString(" ")
    }

    fun mergeSetCookies(existingCookie: String, setCookieHeaders: List<String>): String? {
        if (setCookieHeaders.isEmpty()) return null
        val jar = parseCookieMap(existingCookie).toMutableMap()
        var changed = false

        for (header in setCookieHeaders) {
            val segments = header.split(';')
            val pair = segments.firstOrNull()?.trim() ?: continue
            val eq = pair.indexOf('=')
            if (eq <= 0) continue
            val name = pair.substring(0, eq).trim()
            val value = pair.substring(eq + 1).trim()

            var isYoutubeDomain = false
            var expiredOrDeleted = value.isEmpty()
            for (attrRaw in segments.drop(1)) {
                val attr = attrRaw.trim()
                val aeq = attr.indexOf('=')
                if (aeq <= 0) continue
                val key = attr.substring(0, aeq).trim().lowercase()
                val aval = attr.substring(aeq + 1).trim()
                when (key) {
                    "domain" -> {
                        val clean = aval.trimStart('.').lowercase()
                        if (clean == "youtube.com" || clean == "music.youtube.com") {
                            isYoutubeDomain = true
                        }
                    }
                    "max-age" -> {
                        val maxAge = aval.toLongOrNull()
                        if (maxAge != null && maxAge <= 0L) expiredOrDeleted = true
                    }
                }
            }

            if (!isYoutubeDomain || expiredOrDeleted) continue
            if (jar[name] != value) {
                jar[name] = value
                changed = true
            }
        }

        if (!changed) return null
        return jar.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    private fun parseCookieMap(cookie: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (entry in cookie.split(';')) {
            val trimmed = entry.trim()
            val eq = trimmed.indexOf('=')
            if (eq > 0) {
                out[trimmed.substring(0, eq).trim()] = trimmed.substring(eq + 1).trim()
            }
        }
        return out
    }

    private fun sha1Hex(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-1").digest(input.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            sb.append(Character.forDigit(v ushr 4, 16))
            sb.append(Character.forDigit(v and 0x0F, 16))
        }
        return sb.toString()
    }
}

internal interface SessionKeyValueStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
    fun remove(key: String)
}

internal interface SessionCipher {
    fun encrypt(plaintext: String): String
    fun decrypt(payload: String): String?
}

internal class AesGcmSessionCipher(
    private val keyProvider: () -> SecretKey
) : SessionCipher {
    override fun encrypt(plaintext: String): String {
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, keyProvider())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(1 + iv.size + ciphertext.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(ciphertext, 0, combined, 1 + iv.size, ciphertext.size)
        return Base64.getEncoder().encodeToString(combined)
    }

    override fun decrypt(payload: String): String? {
        return try {
            val bytes = Base64.getDecoder().decode(payload)
            if (bytes.size < 2) return null
            val ivLen = bytes[0].toInt() and 0xFF
            if (ivLen <= 0 || bytes.size <= 1 + ivLen) return null
            val iv = bytes.copyOfRange(1, 1 + ivLen)
            val ciphertext = bytes.copyOfRange(1 + ivLen, bytes.size)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, keyProvider(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (_: GeneralSecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private companion object {
        const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

private class SharedPrefsSessionStore(context: Context) : SessionKeyValueStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun getString(key: String): String? = prefs.getString(key, null)

    override fun putString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    override fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }

    private companion object {
        const val PREFS_NAME = "ytm_auth"
    }
}

private object AndroidKeystoreSessionKeyProvider {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "ytm_google_session_aes_key"

    fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(spec)
        return generator.generateKey()
    }
}

class AuthStore internal constructor(
    private val kvStore: SessionKeyValueStore,
    private val cipher: SessionCipher
) {
    constructor(context: Context) : this(
        kvStore = SharedPrefsSessionStore(context),
        cipher = AesGcmSessionCipher { AndroidKeystoreSessionKeyProvider.getOrCreateKey() }
    )

    private val json = Json { ignoreUnknownKeys = true }

    private val _session = MutableStateFlow(load())
    val session: StateFlow<GoogleSession?> = _session.asStateFlow()

    private fun load(): GoogleSession? {
        val encrypted = kvStore.getString(KEY_SESSION_ENC)
        if (!encrypted.isNullOrBlank()) {
            val decrypted = cipher.decrypt(encrypted)
            if (decrypted != null) {
                val parsed = runCatching { json.decodeFromString<GoogleSession>(decrypted) }.getOrNull()
                if (parsed != null) return parsed
            }
            kvStore.remove(KEY_SESSION_ENC)
            return null
        }

        // Seamless one-time migration from legacy plaintext preference entry
        val legacyRaw = kvStore.getString(KEY_SESSION_LEGACY) ?: return null
        val legacySession = runCatching { json.decodeFromString<GoogleSession>(legacyRaw) }.getOrNull()
        if (legacySession == null) {
            kvStore.remove(KEY_SESSION_LEGACY)
            return null
        }
        val migratedEnc = cipher.encrypt(json.encodeToString(legacySession))
        kvStore.putString(KEY_SESSION_ENC, migratedEnc)
        kvStore.remove(KEY_SESSION_LEGACY)
        return legacySession
    }

    fun save(session: GoogleSession) {
        _session.value = session
        val encrypted = cipher.encrypt(json.encodeToString(session))
        kvStore.putString(KEY_SESSION_ENC, encrypted)
        kvStore.remove(KEY_SESSION_LEGACY)
    }

    fun updateCookie(newCookie: String) {
        val current = _session.value ?: return
        if (current.cookie == newCookie) return
        save(current.copy(cookie = newCookie))
    }

    fun clear() {
        _session.value = null
        kvStore.remove(KEY_SESSION_ENC)
        kvStore.remove(KEY_SESSION_LEGACY)
    }

    internal companion object {
        const val KEY_SESSION_ENC = "google_session_enc"
        const val KEY_SESSION_LEGACY = "google_session"
    }
}
