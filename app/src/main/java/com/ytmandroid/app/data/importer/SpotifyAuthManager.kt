package com.ytmandroid.app.data.importer

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Serializable
data class PendingPkceAuth(
    val state: String,
    val codeVerifier: String,
    val redirectUri: String,
    val clientId: String
)

interface SpotifyTokenStore {
    fun load(): SpotifyTokenData?
    fun save(token: SpotifyTokenData)
    fun clear()
    fun loadClientId(): String?
    fun saveClientId(clientId: String)
    fun loadPendingAuth(): PendingPkceAuth?
    fun savePendingAuth(pending: PendingPkceAuth?)
}

data class SpotifyHttpRequest(
    val method: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val body: String? = null,
    val contentType: String? = null
)

data class SpotifyHttpResponse(
    val code: Int,
    val body: String,
    val headers: Map<String, List<String>> = emptyMap()
) {
    fun header(name: String): String? =
        headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value?.firstOrNull()
}

interface SpotifyHttpTransport {
    suspend fun execute(request: SpotifyHttpRequest): SpotifyHttpResponse
}

class OkHttpSpotifyTransport(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()
) : SpotifyHttpTransport {
    override suspend fun execute(request: SpotifyHttpRequest): SpotifyHttpResponse = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url(request.url)
        for ((k, v) in request.headers) {
            builder.header(k, v)
        }
        val reqBody = request.body?.let { text ->
            text.toRequestBody((request.contentType ?: "application/x-www-form-urlencoded").toMediaType())
        }
        when (request.method.uppercase()) {
            "POST" -> builder.post(reqBody ?: "".toRequestBody(null))
            "GET" -> builder.get()
            else -> builder.method(request.method.uppercase(), reqBody)
        }
        client.newCall(builder.build()).execute().use { resp ->
            val map = LinkedHashMap<String, List<String>>()
            for (name in resp.headers.names()) {
                map[name] = resp.headers.values(name)
            }
            SpotifyHttpResponse(
                code = resp.code,
                body = resp.body?.string().orEmpty(),
                headers = map
            )
        }
    }
}

/**
 * Encrypts sensitive Spotify OAuth tokens and transient PKCE verifier state with an Android Keystore
 * AES-256-GCM key before persisting into private SharedPreferences.
 */
class KeystoreSpotifyTokenStore(context: Context) : SpotifyTokenStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    override fun load(): SpotifyTokenData? {
        val encrypted = prefs.getString(KEY_TOKEN_ENC, null) ?: return null
        val decrypted = decrypt(encrypted) ?: run {
            prefs.edit().remove(KEY_TOKEN_ENC).apply()
            return null
        }
        return runCatching { json.decodeFromString<SpotifyTokenData>(decrypted) }.getOrNull()
    }

    override fun save(token: SpotifyTokenData) {
        val encoded = json.encodeToString(token)
        val encrypted = encrypt(encoded)
        prefs.edit().putString(KEY_TOKEN_ENC, encrypted).apply()
    }

    override fun clear() {
        prefs.edit()
            .remove(KEY_TOKEN_ENC)
            .remove(KEY_PENDING_ENC)
            .apply()
    }

    override fun loadClientId(): String? =
        prefs.getString(KEY_CLIENT_ID, null)?.trim()?.takeIf { it.isNotEmpty() }

    override fun saveClientId(clientId: String) {
        val trimmed = clientId.trim()
        if (trimmed.isEmpty()) {
            prefs.edit().remove(KEY_CLIENT_ID).apply()
        } else {
            prefs.edit().putString(KEY_CLIENT_ID, trimmed).apply()
        }
    }

    override fun loadPendingAuth(): PendingPkceAuth? {
        val encrypted = prefs.getString(KEY_PENDING_ENC, null) ?: return null
        val decrypted = decrypt(encrypted) ?: run {
            prefs.edit().remove(KEY_PENDING_ENC).apply()
            return null
        }
        return runCatching { json.decodeFromString<PendingPkceAuth>(decrypted) }.getOrNull()
    }

    override fun savePendingAuth(pending: PendingPkceAuth?) {
        if (pending == null) {
            prefs.edit().remove(KEY_PENDING_ENC).apply()
        } else {
            val encrypted = encrypt(json.encodeToString(pending))
            prefs.edit().putString(KEY_PENDING_ENC, encrypted).apply()
        }
    }

    private fun getOrCreateKey(): SecretKey {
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

    private fun encrypt(plaintext: String): String {
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(1 + iv.size + ciphertext.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(ciphertext, 0, combined, 1 + iv.size, ciphertext.size)
        return Base64.getEncoder().encodeToString(combined)
    }

    private fun decrypt(payload: String): String? {
        return try {
            val bytes = Base64.getDecoder().decode(payload)
            if (bytes.size < 2) return null
            val ivLen = bytes[0].toInt() and 0xFF
            if (ivLen <= 0 || bytes.size <= 1 + ivLen) return null
            val iv = bytes.copyOfRange(1, 1 + ivLen)
            val ciphertext = bytes.copyOfRange(1 + ivLen, bytes.size)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (_: GeneralSecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private companion object {
        const val PREFS_NAME = "ytm_spotify_auth"
        const val KEY_TOKEN_ENC = "spotify_token_enc"
        const val KEY_PENDING_ENC = "spotify_pending_enc"
        const val KEY_CLIENT_ID = "spotify_client_id"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "ytm_spotify_token_aes_key"
        const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

object SpotifyOAuthCallbackBus {
    private val _callbacks = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val callbacks: SharedFlow<String> = _callbacks.asSharedFlow()

    fun emit(uriString: String) {
        _callbacks.tryEmit(uriString)
    }
}

/**
 * Official Spotify OAuth 2.0 Authorization Code Flow with PKCE (public client — zero client secret).
 * Never logs tokens, refresh tokens, auth codes, or PKCE verifiers.
 */
class SpotifyAuthManager(
    private val tokenStore: SpotifyTokenStore,
    private val transport: SpotifyHttpTransport = OkHttpSpotifyTransport(),
    private val defaultClientId: String = "",
    private val redirectUri: String = DEFAULT_REDIRECT_URI,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val random: SecureRandom = SecureRandom()
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val refreshMutex = Mutex()

    private val _isConnected = MutableStateFlow(tokenStore.load() != null)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _configuredClientId = MutableStateFlow(resolveClientId())
    val configuredClientId: StateFlow<String> = _configuredClientId.asStateFlow()

    fun resolveClientId(): String =
        tokenStore.loadClientId()?.takeIf { it.isNotBlank() } ?: defaultClientId.trim()

    fun updateClientId(clientId: String) {
        tokenStore.saveClientId(clientId)
        _configuredClientId.value = resolveClientId()
    }

    fun getRedirectUri(): String = redirectUri

    fun beginAuthorization(): Result<String> {
        val clientId = resolveClientId()
        if (clientId.isBlank()) {
            return Result.failure(
                IllegalStateException(
                    "Add your Spotify Client ID first (from Spotify Developer Dashboard) or use URL/CSV import."
                )
            )
        }
        val verifier = generateCodeVerifier()
        val challenge = computeCodeChallenge(verifier)
        val state = generateState()
        tokenStore.savePendingAuth(
            PendingPkceAuth(
                state = state,
                codeVerifier = verifier,
                redirectUri = redirectUri,
                clientId = clientId
            )
        )
        val query = listOf(
            "response_type" to "code",
            "client_id" to clientId,
            "redirect_uri" to redirectUri,
            "scope" to REQUIRED_SCOPES.joinToString(" "),
            "state" to state,
            "code_challenge" to challenge,
            "code_challenge_method" to "S256",
            "show_dialog" to "true"
        ).joinToString("&") { (k, v) -> "${urlEncode(k)}=${urlEncode(v)}" }

        return Result.success("$AUTHORIZE_ENDPOINT?$query")
    }

    suspend fun handleAuthorizationCallback(uriString: String): Result<SpotifyTokenData> {
        val params = parseQueryParams(uriString)
        val pending = tokenStore.loadPendingAuth()

        val oauthError = params["error"]?.trim()
        if (!oauthError.isNullOrEmpty()) {
            tokenStore.savePendingAuth(null)
            val msg = if (oauthError.equals("access_denied", ignoreCase = true)) {
                "Spotify sign-in was cancelled."
            } else {
                "Spotify sign-in failed ($oauthError)."
            }
            return Result.failure(SpotifyApiException.InvalidRequest(msg))
        }

        val code = params["code"]?.trim()
        val state = params["state"]?.trim()
        if (pending == null) {
            return Result.failure(SpotifyApiException.InvalidRequest("No pending Spotify sign-in request was found."))
        }
        if (state.isNullOrEmpty() || state != pending.state) {
            tokenStore.savePendingAuth(null)
            return Result.failure(SpotifyApiException.InvalidRequest("Spotify sign-in state verification failed."))
        }
        if (code.isNullOrEmpty()) {
            tokenStore.savePendingAuth(null)
            return Result.failure(SpotifyApiException.InvalidRequest("Spotify did not return an authorization code."))
        }

        val form = mapOf(
            "grant_type" to "authorization_code",
            "code" to code,
            "redirect_uri" to pending.redirectUri,
            "client_id" to pending.clientId,
            "code_verifier" to pending.codeVerifier
        )

        return try {
            val token = exchangeToken(form, existingRefreshToken = null)
            tokenStore.save(token)
            tokenStore.savePendingAuth(null)
            _isConnected.value = true
            Result.success(token)
        } catch (t: Throwable) {
            tokenStore.savePendingAuth(null)
            Result.failure(t)
        }
    }

    suspend fun getValidAccessToken(forceRefresh: Boolean = false): String = refreshMutex.withLock {
        val current = tokenStore.load() ?: throw SpotifyApiException.NotAuthenticated()
        if (!forceRefresh && !current.isExpired(clockMs())) {
            return@withLock current.accessToken
        }
        val refreshToken = current.refreshToken?.takeIf { it.isNotBlank() } ?: run {
            disconnectLocked()
            throw SpotifyApiException.TokenExpired()
        }
        val clientId = resolveClientId()
        if (clientId.isBlank()) {
            disconnectLocked()
            throw SpotifyApiException.TokenExpired("Spotify Client ID is missing.")
        }
        val refreshed = try {
            exchangeToken(
                form = mapOf(
                    "grant_type" to "refresh_token",
                    "refresh_token" to refreshToken,
                    "client_id" to clientId
                ),
                existingRefreshToken = refreshToken
            )
        } catch (e: SpotifyApiException.TokenExpired) {
            disconnectLocked()
            throw e
        }
        tokenStore.save(refreshed)
        _isConnected.value = true
        refreshed.accessToken
    }

    fun disconnect() {
        tokenStore.clear()
        _isConnected.value = false
    }

    private fun disconnectLocked() {
        tokenStore.clear()
        _isConnected.value = false
    }

    private suspend fun exchangeToken(
        form: Map<String, String>,
        existingRefreshToken: String?
    ): SpotifyTokenData {
        val encoded = form.entries.joinToString("&") { (k, v) -> "${urlEncode(k)}=${urlEncode(v)}" }
        val resp = try {
            transport.execute(
                SpotifyHttpRequest(
                    method = "POST",
                    url = TOKEN_ENDPOINT,
                    headers = mapOf("Accept" to "application/json"),
                    body = encoded,
                    contentType = "application/x-www-form-urlencoded"
                )
            )
        } catch (e: IOException) {
            throw SpotifyApiException.NetworkFailure("Network error while contacting Spotify authentication.", e)
        }

        val root = runCatching { json.parseToJsonElement(resp.body).jsonObject }.getOrNull()
        if (resp.code !in 200..299) {
            val errCode = root?.str("error").orEmpty()
            val errDesc = root?.str("error_description") ?: "HTTP ${resp.code}"
            if (resp.code == 400 || resp.code == 401 || errCode.equals("invalid_grant", ignoreCase = true)) {
                throw SpotifyApiException.TokenExpired("Spotify authentication expired or revoked ($errDesc).")
            }
            if (resp.code == 429) {
                val retrySec = resp.header("Retry-After")?.trim()?.toLongOrNull()
                throw SpotifyApiException.RateLimited(retrySec)
            }
            throw SpotifyApiException.NetworkFailure("Spotify authentication request failed: $errDesc")
        }

        val obj = root ?: throw SpotifyApiException.NetworkFailure("Empty token response from Spotify.")
        val accessToken = obj.str("access_token")?.takeIf { it.isNotBlank() }
            ?: throw SpotifyApiException.NetworkFailure("Spotify token response missing access token.")
        val expiresIn = obj.long("expires_in") ?: 3600L
        val nextRefresh = obj.str("refresh_token")?.takeIf { it.isNotBlank() } ?: existingRefreshToken
        val scope = obj.str("scope").orEmpty()
        val tokenType = obj.str("token_type") ?: "Bearer"

        return SpotifyTokenData(
            accessToken = accessToken,
            refreshToken = nextRefresh,
            expiresAtEpochMs = clockMs() + expiresIn * 1000L,
            scope = scope,
            tokenType = tokenType
        )
    }

    private fun generateCodeVerifier(): String {
        val bytes = ByteArray(64)
        random.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    internal fun computeCodeChallenge(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }

    private fun generateState(): String {
        val bytes = ByteArray(24)
        random.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    internal fun parseQueryParams(uriString: String): Map<String, String> {
        val parsed = runCatching { URI(uriString) }.getOrNull()
        val rawQuery = parsed?.rawQuery ?: uriString.substringAfter('?', "").substringBefore('#')
        if (rawQuery.isBlank()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        for (pair in rawQuery.split('&')) {
            if (pair.isBlank()) continue
            val eq = pair.indexOf('=')
            val key = URLDecoder.decode(if (eq >= 0) pair.substring(0, eq) else pair, "UTF-8")
            val valStr = if (eq >= 0) URLDecoder.decode(pair.substring(eq + 1), "UTF-8") else ""
            map[key] = valStr
        }
        return map
    }

    private fun urlEncode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.long(key: String): Long? =
        (this[key] as? JsonPrimitive)?.content?.toLongOrNull()

    companion object {
        const val DEFAULT_REDIRECT_URI = "ytmmobile://spotify-callback"
        const val AUTHORIZE_ENDPOINT = "https://accounts.spotify.com/authorize"
        const val TOKEN_ENDPOINT = "https://accounts.spotify.com/api/token"
        val REQUIRED_SCOPES = listOf("playlist-read-private", "playlist-read-collaborative")
    }
}
