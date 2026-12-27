package com.ytmandroid.app.data.auth

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.MessageDigest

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

class AuthStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("ytm_auth", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    private val _session = MutableStateFlow(load())
    val session: StateFlow<GoogleSession?> = _session.asStateFlow()

    private fun load(): GoogleSession? {
        val raw = prefs.getString("google_session", null) ?: return null
        return runCatching { json.decodeFromString<GoogleSession>(raw) }.getOrNull()
    }

    fun save(session: GoogleSession) {
        _session.value = session
        prefs.edit().putString("google_session", json.encodeToString(session)).apply()
    }

    fun updateCookie(newCookie: String) {
        val current = _session.value ?: return
        if (current.cookie == newCookie) return
        save(current.copy(cookie = newCookie))
    }

    fun clear() {
        _session.value = null
        prefs.edit().remove("google_session").apply()
    }
}
