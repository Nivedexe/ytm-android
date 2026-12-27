package com.ytmandroid.app.data.importer

import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.io.IOException
import kotlin.math.min

/**
 * Official Spotify Web API v1 client (`https://api.spotify.com/v1`).
 *
 * Uses OAuth 2.0 PKCE user tokens from [SpotifyAuthManager], handles full pagination,
 * honors HTTP 429 `Retry-After` rate limits, retries transient 5xx/network errors with
 * exponential backoff, and explains access restrictions clearly (offering CSV fallback).
 */
class SpotifyPlaylistService(
    private val authManager: SpotifyAuthManager,
    private val transport: SpotifyHttpTransport = OkHttpSpotifyTransport(),
    private val delayProvider: suspend (Long) -> Unit = { ms -> delay(ms) }
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun fetchCurrentUser(): SpotifyUserProfile {
        val obj = authorizedGet("$API_BASE/me")
        val id = obj.str("id").orEmpty()
        val name = obj.str("display_name")?.takeIf { it.isNotBlank() } ?: id.ifBlank { "Spotify User" }
        val img = obj.arr("images")?.firstOrNull()?.let { (it as? JsonObject)?.str("url") }
        return SpotifyUserProfile(id = id, displayName = name, imageUrl = img)
    }

    suspend fun fetchUserPlaylists(): List<SpotifyPlaylistSummary> {
        val playlists = mutableListOf<SpotifyPlaylistSummary>()
        var nextUrl: String? = "$API_BASE/me/playlists?limit=50"
        var pageCount = 0
        while (nextUrl != null && pageCount < MAX_PAGES) {
            pageCount++
            val root = authorizedGet(nextUrl)
            val items = root.arr("items").orEmpty()
            for (el in items) {
                val obj = el as? JsonObject ?: continue
                parsePlaylistSummary(obj)?.let { playlists.add(it) }
            }
            nextUrl = root.str("next")?.takeIf { it.isNotBlank() }
        }
        return playlists
    }

    /**
     * Fetches a Spotify playlist from a URL/URI: uses the official OAuth Web API when the user
     * is connected (supporting private playlists, ISRC, and >100 tracks), and falls back to
     * Spotify's public embed metadata endpoint when not logged in or when restricted.
     */
    suspend fun fetchPlaylistByUrl(playlistId: String): Pair<SpotifyPlaylistSummary, List<SpotifyTrackItem>> {
        if (authManager.isConnected.value) {
            try {
                return fetchPlaylistDetails(playlistId)
            } catch (_: SpotifyApiException.NotAuthenticated) {
                // Fall back to public embed metadata below
            } catch (_: SpotifyApiException.TokenExpired) {
                // Fall back to public embed metadata below
            } catch (_: SpotifyApiException.AccessDenied) {
                // Some public/editorial playlists return 403/404 in Development Mode API; try embed
            }
        }
        return fetchPublicPlaylistViaEmbed(playlistId)
    }

    suspend fun fetchPublicPlaylistViaEmbed(playlistId: String): Pair<SpotifyPlaylistSummary, List<SpotifyTrackItem>> {
        val resp = publicGetWithRetry(
            url = "$EMBED_BASE/$playlistId",
            playlistIdForError = playlistId
        )
        val jsonPayload = extractNextDataJson(resp.body)
            ?: throw SpotifyApiException.AccessDenied(
                playlistId = playlistId,
                statusCode = 404,
                message = "Could not read this Spotify playlist (it may be private or unavailable). Connect your Spotify account or use CSV import."
            )
        val root = runCatching { json.parseToJsonElement(jsonPayload).jsonObject }.getOrNull()
            ?: throw SpotifyApiException.NetworkFailure("Spotify returned unreadable playlist metadata.")

        val entity = root.obj("props")
            ?.obj("pageProps")
            ?.obj("state")
            ?.obj("data")
            ?.obj("entity")
            ?: throw SpotifyApiException.AccessDenied(
                playlistId = playlistId,
                statusCode = 404,
                message = "This playlist is private or unavailable via public link. Connect your Spotify account or use CSV import."
            )

        val entityType = entity.str("type").orEmpty().lowercase()
        if (entityType.isNotEmpty() && entityType != "playlist") {
            throw SpotifyApiException.InvalidRequest("That link is not a Spotify playlist.")
        }

        val trackArray = entity.arr("trackList")
            ?: throw SpotifyApiException.AccessDenied(
                playlistId = playlistId,
                statusCode = 404,
                message = "This playlist has no readable public track list. Connect your Spotify account or use CSV import."
            )

        val name = (entity.str("name") ?: entity.str("title"))?.trim()?.ifBlank { "Spotify Playlist" }
            ?: "Spotify Playlist"
        val ownerName = entity.str("subtitle")?.replace('\u00A0', ' ')?.trim()?.ifBlank { "Spotify" } ?: "Spotify"
        val imageUrl = entity.obj("coverArt")?.arr("sources")?.firstOrNull()?.let { (it as? JsonObject)?.str("url") }

        val items = trackArray.mapIndexedNotNull { idx, elem ->
            val tObj = elem as? JsonObject ?: return@mapIndexedNotNull null
            mapEmbedTrackItem(tObj, idx)
        }

        val summary = SpotifyPlaylistSummary(
            id = entity.str("id")?.takeIf { it.isNotBlank() } ?: playlistId,
            name = name,
            ownerName = ownerName,
            trackCount = items.size,
            imageUrl = imageUrl,
            isPublic = true
        )
        return summary to items
    }

    private fun mapEmbedTrackItem(tObj: JsonObject, playlistPosition: Int): SpotifyTrackItem {
        val uri = tObj.str("uri").orEmpty()
        val entityType = tObj.str("entityType").orEmpty().lowercase()
        val rawTitle = tObj.str("title")?.replace('\u00A0', ' ')?.trim().orEmpty()
        val rawSubtitle = tObj.str("subtitle")?.replace('\u00A0', ' ')?.trim().orEmpty()
        val durationMs = tObj.long("duration")?.takeIf { it > 0L }
        val explicit = tObj.bool("isExplicit") == true
        val playable = tObj.bool("isPlayable") != false

        val artists = rawSubtitle
            .split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val primaryArtist = artists.firstOrNull().orEmpty()
        val additionalArtists = if (artists.size > 1) artists.drop(1) else emptyList()

        val spotifyId = uri.takeIf { it.startsWith("spotify:track:", ignoreCase = true) }
            ?.substringAfter("spotify:track:")
            ?.takeIf { it.isNotBlank() }

        val availability = when {
            uri.startsWith("spotify:local:", ignoreCase = true) -> SpotifyItemAvailability.LOCAL_FILE
            entityType == "episode" || uri.startsWith("spotify:episode:", ignoreCase = true) ->
                SpotifyItemAvailability.EPISODE
            rawTitle.isBlank() || !playable -> SpotifyItemAvailability.UNAVAILABLE
            else -> SpotifyItemAvailability.AVAILABLE
        }
        val unavailableReason = when (availability) {
            SpotifyItemAvailability.LOCAL_FILE -> "Spotify local files are stored only on your originating device"
            SpotifyItemAvailability.EPISODE -> "Podcast episodes cannot be matched as music tracks automatically"
            SpotifyItemAvailability.UNAVAILABLE -> "Track marked unavailable in Spotify"
            else -> null
        }

        return SpotifyTrackItem(
            playlistPosition = playlistPosition,
            spotifyId = spotifyId,
            title = rawTitle.ifBlank { "Unavailable track #${playlistPosition + 1}" },
            primaryArtist = primaryArtist,
            additionalArtists = additionalArtists,
            albumName = null,
            durationMs = durationMs,
            isrc = null,
            explicit = explicit,
            availability = availability,
            unavailableReason = unavailableReason
        )
    }

    private fun extractNextDataJson(html: String): String? {
        val markerIdx = html.indexOf("id=\"__NEXT_DATA__\"")
        if (markerIdx < 0) return null
        val tagEnd = html.indexOf('>', markerIdx)
        if (tagEnd < 0) return null
        val closeIdx = html.indexOf("</script>", tagEnd + 1)
        if (closeIdx <= tagEnd) return null
        return html.substring(tagEnd + 1, closeIdx).trim()
    }

    private suspend fun publicGetWithRetry(
        url: String,
        playlistIdForError: String? = null
    ): SpotifyHttpResponse {
        var rateLimitAttempts = 0
        var transientAttempts = 0
        while (true) {
            val resp = try {
                transport.execute(
                    SpotifyHttpRequest(
                        method = "GET",
                        url = url,
                        headers = mapOf(
                            "Accept" to "text/html,application/xhtml+xml",
                            "Accept-Language" to "en-US,en;q=0.9"
                        )
                    )
                )
            } catch (e: IOException) {
                transientAttempts++
                if (transientAttempts <= MAX_TRANSIENT_RETRIES) {
                    delayProvider(backoffMs(transientAttempts))
                    continue
                }
                throw SpotifyApiException.NetworkFailure(
                    "Unable to reach Spotify after $MAX_TRANSIENT_RETRIES attempts.",
                    e
                )
            }

            when (resp.code) {
                in 200..299 -> return resp
                403, 404 -> throw SpotifyApiException.AccessDenied(
                    playlistId = playlistIdForError,
                    statusCode = resp.code,
                    message = "This playlist appears to be private or unavailable via public link. Connect your Spotify account or use CSV import."
                )
                429 -> {
                    rateLimitAttempts++
                    val retryAfterSec = resp.header("Retry-After")?.trim()?.toLongOrNull()
                    if (rateLimitAttempts <= MAX_RATE_LIMIT_RETRIES) {
                        val waitMs = if (retryAfterSec != null && retryAfterSec > 0L) {
                            min(retryAfterSec * 1000L, MAX_RETRY_WAIT_MS)
                        } else {
                            backoffMs(rateLimitAttempts)
                        }
                        delayProvider(waitMs)
                        continue
                    }
                    throw SpotifyApiException.RateLimited(
                        retryAfterSec = retryAfterSec,
                        message = "Spotify rate limit reached. Wait ${retryAfterSec ?: 30}s and retry."
                    )
                }
                in 500..599 -> {
                    transientAttempts++
                    if (transientAttempts <= MAX_TRANSIENT_RETRIES) {
                        delayProvider(backoffMs(transientAttempts))
                        continue
                    }
                    throw SpotifyApiException.NetworkFailure("Spotify returned HTTP ${resp.code}.")
                }
                else -> throw SpotifyApiException.InvalidRequest("Spotify returned HTTP ${resp.code}.")
            }
        }
    }

    suspend fun fetchPlaylistDetails(playlistId: String): Pair<SpotifyPlaylistSummary, List<SpotifyTrackItem>> {
        val root = authorizedGet(
            url = "$API_BASE/playlists/$playlistId?additional_types=track,episode",
            playlistIdForError = playlistId
        )
        val summary = parsePlaylistSummary(root)
            ?: throw SpotifyApiException.InvalidRequest("Spotify returned invalid playlist metadata.")

        val tracksObj = root.obj("tracks")
        val allTracks = mutableListOf<SpotifyTrackItem>()
        var position = 0

        if (tracksObj != null) {
            for (el in tracksObj.arr("items").orEmpty()) {
                val entry = el as? JsonObject ?: continue
                allTracks.add(SpotifyTrackMapper.mapPlaylistEntry(entry, position++))
            }
            var nextUrl = tracksObj.str("next")?.takeIf { it.isNotBlank() }
            var pageCount = 1
            while (nextUrl != null && pageCount < MAX_PAGES) {
                pageCount++
                val pageRoot = authorizedGet(nextUrl, playlistIdForError = playlistId)
                for (el in pageRoot.arr("items").orEmpty()) {
                    val entry = el as? JsonObject ?: continue
                    allTracks.add(SpotifyTrackMapper.mapPlaylistEntry(entry, position++))
                }
                nextUrl = pageRoot.str("next")?.takeIf { it.isNotBlank() }
            }
        }
        return summary to allTracks
    }

    private suspend fun authorizedGet(
        url: String,
        playlistIdForError: String? = null
    ): JsonObject {
        var forceRefresh = false
        var rateLimitAttempts = 0
        var transientAttempts = 0

        while (true) {
            val token = authManager.getValidAccessToken(forceRefresh = forceRefresh)
            forceRefresh = false

            val resp = try {
                transport.execute(
                    SpotifyHttpRequest(
                        method = "GET",
                        url = url,
                        headers = mapOf(
                            "Authorization" to "Bearer $token",
                            "Accept" to "application/json"
                        )
                    )
                )
            } catch (e: IOException) {
                transientAttempts++
                if (transientAttempts <= MAX_TRANSIENT_RETRIES) {
                    delayProvider(backoffMs(transientAttempts))
                    continue
                }
                throw SpotifyApiException.NetworkFailure(
                    "Unable to reach Spotify Web API after $MAX_TRANSIENT_RETRIES attempts.",
                    e
                )
            }

            when (resp.code) {
                in 200..299 -> {
                    return runCatching { json.parseToJsonElement(resp.body).jsonObject }.getOrElse { ex ->
                        throw SpotifyApiException.NetworkFailure("Malformed JSON response from Spotify Web API.", ex)
                    }
                }
                401 -> {
                    // Attempt token refresh once; second 401 surfaces expired session
                    if (transientAttempts == 0) {
                        transientAttempts++
                        forceRefresh = true
                        continue
                    }
                    throw SpotifyApiException.TokenExpired()
                }
                403, 404 -> {
                    val apiMessage = extractSpotifyErrorMessage(resp.body)
                    val reason = buildString {
                        if (resp.code == 404) {
                            append("Spotify could not access this playlist (private, deleted, or restricted editorial playlist).")
                        } else {
                            append("Spotify denied access to this playlist (HTTP 403). ")
                            append("Private playlists require the owning/collaborating Spotify account, ")
                            append("and Spotify Development Mode / API policy restricts some third-party/editorial playlists.")
                        }
                        if (!apiMessage.isNullOrBlank()) {
                            append(" Detail: ").append(apiMessage)
                        }
                        append(" You can export this playlist as a CSV file and use CSV import as a fallback.")
                    }
                    throw SpotifyApiException.AccessDenied(
                        playlistId = playlistIdForError,
                        statusCode = resp.code,
                        message = reason
                    )
                }
                429 -> {
                    rateLimitAttempts++
                    val retryAfterSec = resp.header("Retry-After")?.trim()?.toLongOrNull()
                    if (rateLimitAttempts <= MAX_RATE_LIMIT_RETRIES) {
                        val waitMs = if (retryAfterSec != null && retryAfterSec > 0L) {
                            min(retryAfterSec * 1000L, MAX_RETRY_WAIT_MS)
                        } else {
                            backoffMs(rateLimitAttempts)
                        }
                        delayProvider(waitMs)
                        continue
                    }
                    throw SpotifyApiException.RateLimited(
                        retryAfterSec = retryAfterSec,
                        message = "Spotify API rate limit exceeded. Wait ${retryAfterSec ?: 30}s and retry."
                    )
                }
                in 500..599 -> {
                    transientAttempts++
                    if (transientAttempts <= MAX_TRANSIENT_RETRIES) {
                        delayProvider(backoffMs(transientAttempts))
                        continue
                    }
                    throw SpotifyApiException.NetworkFailure("Spotify Web API returned HTTP ${resp.code}.")
                }
                else -> {
                    val msg = extractSpotifyErrorMessage(resp.body) ?: "HTTP ${resp.code}"
                    throw SpotifyApiException.InvalidRequest("Spotify API error: $msg")
                }
            }
        }
    }

    private fun parsePlaylistSummary(obj: JsonObject): SpotifyPlaylistSummary? {
        val id = obj.str("id")?.takeIf { it.isNotBlank() } ?: return null
        val name = obj.str("name")?.trim()?.ifBlank { "Untitled Playlist" } ?: "Untitled Playlist"
        val ownerObj = obj.obj("owner")
        val ownerName = ownerObj?.str("display_name")?.takeIf { it.isNotBlank() }
            ?: ownerObj?.str("id")?.takeIf { it.isNotBlank() }
            ?: "Spotify"
        val trackCount = obj.obj("tracks")?.int("total") ?: 0
        val description = obj.str("description").orEmpty()
        val imageUrl = obj.arr("images")?.firstOrNull()?.let { (it as? JsonObject)?.str("url") }
        val isPublic = obj.bool("public")
        val collaborative = obj.bool("collaborative") == true
        val snapshotId = obj.str("snapshot_id")?.takeIf { it.isNotBlank() }

        return SpotifyPlaylistSummary(
            id = id,
            name = name,
            ownerName = ownerName,
            trackCount = trackCount,
            description = description,
            imageUrl = imageUrl,
            isPublic = isPublic,
            collaborative = collaborative,
            snapshotId = snapshotId
        )
    }

    private fun extractSpotifyErrorMessage(body: String): String? = runCatching {
        json.parseToJsonElement(body).jsonObject.obj("error")?.str("message")
    }.getOrNull()

    private fun backoffMs(attempt: Int): Long =
        min(500L * (1L shl (attempt - 1)), MAX_RETRY_WAIT_MS)

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

    private fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.int(key: String): Int? =
        (this[key] as? JsonPrimitive)?.content?.toIntOrNull()

    private fun JsonObject.long(key: String): Long? =
        (this[key] as? JsonPrimitive)?.content?.toLongOrNull()

    private fun JsonObject.bool(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.content?.toBooleanStrictOrNull()

    companion object {
        const val API_BASE = "https://api.spotify.com/v1"
        const val EMBED_BASE = "https://open.spotify.com/embed/playlist"
        private const val MAX_PAGES = 100
        private const val MAX_RATE_LIMIT_RETRIES = 3
        private const val MAX_TRANSIENT_RETRIES = 3
        private const val MAX_RETRY_WAIT_MS = 15_000L
    }
}
