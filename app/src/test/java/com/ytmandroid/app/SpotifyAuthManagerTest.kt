package com.ytmandroid.app

import com.ytmandroid.app.data.importer.PendingPkceAuth
import com.ytmandroid.app.data.importer.SpotifyApiException
import com.ytmandroid.app.data.importer.SpotifyAuthManager
import com.ytmandroid.app.data.importer.SpotifyHttpRequest
import com.ytmandroid.app.data.importer.SpotifyHttpResponse
import com.ytmandroid.app.data.importer.SpotifyHttpTransport
import com.ytmandroid.app.data.importer.SpotifyTokenData
import com.ytmandroid.app.data.importer.SpotifyTokenStore
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class InMemoryTokenStore : SpotifyTokenStore {
    var storedToken: SpotifyTokenData? = null
    var storedClientId: String? = null
    var pendingAuth: PendingPkceAuth? = null

    override fun load(): SpotifyTokenData? = storedToken
    override fun save(token: SpotifyTokenData) {
        storedToken = token
    }
    override fun clear() {
        storedToken = null
        pendingAuth = null
    }
    override fun loadClientId(): String? = storedClientId
    override fun saveClientId(clientId: String) {
        storedClientId = clientId.trim().ifEmpty { null }
    }
    override fun loadPendingAuth(): PendingPkceAuth? = pendingAuth
    override fun savePendingAuth(pending: PendingPkceAuth?) {
        pendingAuth = pending
    }
}

private class FakeSpotifyTransport(
    private val handler: suspend (SpotifyHttpRequest) -> SpotifyHttpResponse
) : SpotifyHttpTransport {
    val requests = mutableListOf<SpotifyHttpRequest>()
    override suspend fun execute(request: SpotifyHttpRequest): SpotifyHttpResponse {
        requests.add(request)
        return handler(request)
    }
}

class SpotifyAuthManagerTest {
    @Test
    fun `pkce authorize url uses S256 minimum scopes and no client secret`() {
        val store = InMemoryTokenStore()
        var now = 1_000_000L
        val manager = SpotifyAuthManager(
            tokenStore = store,
            transport = FakeSpotifyTransport { SpotifyHttpResponse(200, "{}") },
            defaultClientId = "public_client_123",
            clockMs = { now }
        )

        val authUrl = manager.beginAuthorization().getOrThrow()
        assertTrue(authUrl.startsWith(SpotifyAuthManager.AUTHORIZE_ENDPOINT))
        assertTrue(authUrl.contains("client_id=public_client_123"))
        assertTrue(authUrl.contains("code_challenge_method=S256"))
        assertTrue(authUrl.contains("playlist-read-private"))
        assertTrue(authUrl.contains("playlist-read-collaborative"))
        assertFalse(authUrl.contains("client_secret"))

        val pending = store.pendingAuth!!
        val expectedChallenge = manager.computeCodeChallenge(pending.codeVerifier)
        assertTrue(authUrl.contains(expectedChallenge))
    }

    @Test
    fun `oauth callback handles success cancellation and state mismatch`() = runTest {
        val store = InMemoryTokenStore()
        val transport = FakeSpotifyTransport { req ->
            assertFalse((req.body ?: "").contains("client_secret"))
            assertTrue((req.body ?: "").contains("code_verifier="))
            SpotifyHttpResponse(
                200,
                """{"access_token":"tok_abc","refresh_token":"ref_xyz","expires_in":3600,"token_type":"Bearer","scope":"playlist-read-private"}"""
            )
        }
        var now = 10_000L
        val manager = SpotifyAuthManager(
            tokenStore = store,
            transport = transport,
            defaultClientId = "cid_1",
            clockMs = { now }
        )

        // User cancellation
        manager.beginAuthorization().getOrThrow()
        val cancelled = manager.handleAuthorizationCallback("ytmmobile://spotify-callback?error=access_denied")
        assertTrue(cancelled.isFailure)
        assertTrue(cancelled.exceptionOrNull()?.message?.contains("cancelled", ignoreCase = true) == true)
        assertNull(store.pendingAuth)
        assertFalse(manager.isConnected.value)

        // State mismatch
        manager.beginAuthorization().getOrThrow()
        val badState = manager.handleAuthorizationCallback("ytmmobile://spotify-callback?code=c1&state=wrong_state")
        assertTrue(badState.isFailure)
        assertNull(store.pendingAuth)

        // Success
        manager.beginAuthorization().getOrThrow()
        val state = store.pendingAuth!!.state
        val ok = manager.handleAuthorizationCallback("ytmmobile://spotify-callback?code=auth_code_99&state=$state")
        assertTrue(ok.isSuccess)
        assertEquals("tok_abc", ok.getOrThrow().accessToken)
        assertEquals("ref_xyz", store.storedToken?.refreshToken)
        assertTrue(manager.isConnected.value)
        assertNull(store.pendingAuth)
    }

    @Test
    fun `expired token refreshes automatically and invalid_grant clears connection`() = runTest {
        val store = InMemoryTokenStore()
        store.save(
            SpotifyTokenData(
                accessToken = "old_tok",
                refreshToken = "ref_1",
                expiresAtEpochMs = 5_000L
            )
        )
        var now = 10_000L // past expiry
        var failRefresh = false
        val transport = FakeSpotifyTransport {
            if (failRefresh) {
                SpotifyHttpResponse(400, """{"error":"invalid_grant","error_description":"Refresh token revoked"}""")
            } else {
                SpotifyHttpResponse(
                    200,
                    """{"access_token":"new_tok","expires_in":3600,"token_type":"Bearer"}"""
                )
            }
        }
        val manager = SpotifyAuthManager(
            tokenStore = store,
            transport = transport,
            defaultClientId = "cid_1",
            clockMs = { now }
        )

        val refreshed = manager.getValidAccessToken()
        assertEquals("new_tok", refreshed)
        // Preserves existing refresh_token when Spotify does not rotate it
        assertEquals("ref_1", store.storedToken?.refreshToken)

        // Revoked refresh token disconnects safely
        failRefresh = true
        now += 4_000_000L
        var threwExpired = false
        try {
            manager.getValidAccessToken()
        } catch (_: SpotifyApiException.TokenExpired) {
            threwExpired = true
        }
        assertTrue(threwExpired)
        assertNull(store.storedToken)
        assertFalse(manager.isConnected.value)

        // Disconnect clears tokens
        store.save(SpotifyTokenData("t2", "r2", now + 100_000L))
        assertNotNull(store.load())
        manager.disconnect()
        assertNull(store.load())
        assertFalse(manager.isConnected.value)
    }
}
