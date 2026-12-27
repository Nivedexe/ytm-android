package com.ytmandroid.app.data.api

import com.ytmandroid.app.data.auth.AuthHelpers
import com.ytmandroid.app.data.auth.GoogleSession
import com.ytmandroid.app.data.model.ArtistPage
import com.ytmandroid.app.data.model.CardItem
import com.ytmandroid.app.data.model.CollectionPage
import com.ytmandroid.app.data.model.HomePage
import com.ytmandroid.app.data.model.RadioResult
import com.ytmandroid.app.data.model.ResolvedStream
import com.ytmandroid.app.data.model.SearchFilter
import com.ytmandroid.app.data.model.SearchResult
import com.ytmandroid.app.data.model.SongComment
import com.ytmandroid.app.data.model.SongRating
import com.ytmandroid.app.data.model.Track
import com.ytmandroid.app.data.model.TrackWatchInfo
import com.ytmandroid.app.data.settings.AudioQuality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URI
import java.util.TimeZone
import java.util.concurrent.TimeUnit

internal enum class ShortPageKind {
    REGION_UNAVAILABLE,
    BOT_CHECK,
    OTHER
}

/**
 * Matches Google's `/sorry` bot-check URLs on google.com or country Google domains
 * (e.g. google.de, google.co.jp, google.com.hk) while rejecting spoofed domains.
 */
internal fun isGoogleBotCheckUrl(url: String): Boolean {
    val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return false
    val host = uri.host?.lowercase()?.trimEnd('.') ?: return false
    val path = uri.path ?: ""
    if (path != "/sorry" && !path.startsWith("/sorry/")) return false

    val labels = host.split('.').filter { it.isNotEmpty() }
    val isCountry = { s: String -> s.length == 2 && s.all { it in 'a'..'z' } }
    val googleAtSuffix: (Int) -> Boolean = { suffixLen ->
        labels.size > suffixLen && labels[labels.size - 1 - suffixLen] == "google"
    }
    return when {
        labels.lastOrNull() == "com" -> googleAtSuffix(1)
        labels.size >= 3 && (labels[labels.size - 2] == "com" || labels[labels.size - 2] == "co") && isCountry(labels.last()) ->
            googleAtSuffix(2)
        labels.isNotEmpty() && isCountry(labels.last()) -> googleAtSuffix(1)
        else -> false
    }
}

/**
 * Distinguishes an explicit YouTube Music region block from a Google bot-check or a short/transient stub page
 * so proxy/transient short answers do not falsely block all playback as a region error.
 */
internal fun classifyShortPage(html: String): ShortPageKind {
    val lower = html.lowercase()
    return when {
        lower.contains("not available in your country") ||
            lower.contains("isn't available in your country") ||
            lower.contains("not available in this country") -> ShortPageKind.REGION_UNAVAILABLE
        lower.contains("/sorry/index") ||
            lower.contains("unusual traffic") ||
            lower.contains("g-recaptcha") -> ShortPageKind.BOT_CHECK
        else -> ShortPageKind.OTHER
    }
}

object InnerTubeClient {
    private const val YTM_ORIGIN = "https://music.youtube.com"
    private const val YT_ORIGIN = "https://www.youtube.com"
    private const val FALLBACK_VERSION = "1.20261006.10.00"
    private const val CONSENT_COOKIE = "SOCS=CAISAiAD"
    const val WEB_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36"

    const val VISIONOS_UA = "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15"
    private const val IOS_PRODUCER_UA = "com.google.ios.youtubeproducer/0.147.945 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"

    private val json = Json { ignoreUnknownKeys = true }
    private val mediaTypeJson = "application/json; charset=utf-8".toMediaType()

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private data class WebConfig(
        val version: String,
        val visitorData: String,
        val fetchedAtMs: Long,
        val ttlMs: Long = TimeUnit.HOURS.toMillis(12)
    )

    private val configMutex = Mutex()
    @Volatile
    private var cachedConfig: WebConfig? = null

    @Volatile
    var onCookieRotated: ((String) -> Unit)? = null

    @Volatile
    var restrictedModeEnabled: Boolean = false

    private suspend fun ensureConfig(): WebConfig {
        val existing = cachedConfig
        val now = System.currentTimeMillis()
        if (existing != null && now - existing.fetchedAtMs < existing.ttlMs) {
            return existing
        }
        return configMutex.withLock {
            val recheck = cachedConfig
            val nowLocked = System.currentTimeMillis()
            if (recheck != null && nowLocked - recheck.fetchedAtMs < recheck.ttlMs) {
                return@withLock recheck
            }
            val scraped = runCatching { scrapeWebConfig(existing) }.getOrNull()
            val resolved = scraped ?: existing?.copy(
                fetchedAtMs = nowLocked,
                ttlMs = TimeUnit.MINUTES.toMillis(10)
            ) ?: WebConfig(
                version = FALLBACK_VERSION,
                visitorData = "",
                fetchedAtMs = nowLocked,
                ttlMs = TimeUnit.MINUTES.toMillis(10)
            )
            cachedConfig = resolved
            resolved
        }
    }

    private suspend fun scrapeWebConfig(previous: WebConfig?): WebConfig = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val req = Request.Builder()
            .url(YTM_ORIGIN)
            .header("User-Agent", WEB_UA)
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("Cookie", CONSENT_COOKIE)
            .get()
            .build()
        httpClient.newCall(req).execute().use { resp ->
            val finalUrl = resp.request.url.toString()
            if (isGoogleBotCheckUrl(finalUrl)) {
                return@use WebConfig(
                    version = previous?.version ?: FALLBACK_VERSION,
                    visitorData = previous?.visitorData.orEmpty(),
                    fetchedAtMs = now,
                    ttlMs = TimeUnit.MINUTES.toMillis(10)
                )
            }
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            val cookieVisitor = resp.headers("Set-Cookie").firstNotNullOfOrNull { line ->
                line.removePrefix("__Secure-YEC=")
                    .takeIf { line.startsWith("__Secure-YEC=") }
                    ?.substringBefore(';')
                    ?.takeIf { it.isNotBlank() }
            }
            val html = resp.body?.string().orEmpty()
            val visitor = cookieVisitor
                ?: between(html, "\"VISITOR_DATA\":\"", "\"")
                ?: previous?.visitorData
                ?: ""
            val version = between(html, "\"INNERTUBE_CLIENT_VERSION\":\"", "\"")
                ?: between(html, "\"INNERTUBE_CONTEXT_CLIENT_VERSION\":\"", "\"")

            if (version == null) {
                if (html.length < 32_768 && classifyShortPage(html) == ShortPageKind.REGION_UNAVAILABLE) {
                    throw IOException("YouTube Music isn't available in your country")
                }
                return@use WebConfig(
                    version = previous?.version ?: FALLBACK_VERSION,
                    visitorData = visitor,
                    fetchedAtMs = now,
                    ttlMs = TimeUnit.MINUTES.toMillis(10)
                )
            }
            WebConfig(version = version, visitorData = visitor, fetchedAtMs = now)
        }
    }

    private suspend fun callWebRemix(
        endpoint: String,
        extraBody: Map<String, JsonElement>,
        session: GoogleSession? = null
    ): JsonObject = withContext(Dispatchers.IO) {
        val cfg = ensureConfig()
        val visitor = session?.visitorData?.takeIf { it.isNotBlank() } ?: cfg.visitorData
        val tz = TimeZone.getDefault()
        val offsetMinutes = tz.getOffset(System.currentTimeMillis()) / 60_000
        val body = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", "WEB_REMIX")
                    put("clientVersion", cfg.version)
                    put("platform", "DESKTOP")
                    put("originalUrl", YTM_ORIGIN)
                    put("visitorData", visitor)
                    put("hl", "en")
                    put("gl", "US")
                    put("timeZone", tz.id)
                    put("utcOffsetMinutes", offsetMinutes)
                }
                putJsonObject("request") { put("useSsl", true) }
                putJsonObject("user") {
                    put("lockedSafetyMode", false)
                    if (restrictedModeEnabled) put("enableSafetyMode", true)
                }
            }
            for ((k, v) in extraBody) {
                put(k, v)
            }
        }

        val reqBuilder = Request.Builder()
            .url("$YTM_ORIGIN/youtubei/v1/$endpoint?prettyPrint=false")
            .header("User-Agent", WEB_UA)
            .header("Origin", YTM_ORIGIN)
            .header("X-Origin", YTM_ORIGIN)
            .header("Referer", YTM_ORIGIN)
            .header("X-YouTube-Client-Name", "67")
            .header("X-YouTube-Client-Version", cfg.version)
            .post(body.toString().toRequestBody(mediaTypeJson))

        if (visitor.isNotEmpty()) {
            reqBuilder.header("X-Goog-Visitor-Id", visitor)
        }

        val authHeader = session?.let { AuthHelpers.computeSapisidAuth(it.cookie, YTM_ORIGIN) }
        if (session != null && authHeader != null) {
            reqBuilder.header("Cookie", session.cookie)
            reqBuilder.header("Authorization", authHeader)
            reqBuilder.header("X-Goog-AuthUser", session.sessionIndex.toString())
            session.pageId?.let { reqBuilder.header("X-Goog-PageId", it) }
        } else {
            reqBuilder.header("Cookie", CONSENT_COOKIE)
        }

        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (session != null) {
                val updatedCookie = AuthHelpers.mergeSetCookies(session.cookie, resp.headers("Set-Cookie"))
                if (updatedCookie != null) {
                    onCookieRotated?.invoke(updatedCookie)
                }
            }
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IOException("InnerTube $endpoint failed: HTTP ${resp.code}")
            }
            val parsed = json.parseToJsonElement(text).jsonObject
            // Recover visitorData from API responses if the initial web page scrape missed it.
            val curCfg = cachedConfig
            if (curCfg != null && curCfg.visitorData.isBlank()) {
                val respVisitor = (parsed["responseContext"] as? JsonObject)
                    ?.let { it["visitorData"] as? JsonPrimitive }
                    ?.content
                    ?.takeIf { it.isNotBlank() }
                if (respVisitor != null) {
                    cachedConfig = curCfg.copy(visitorData = respVisitor)
                }
            }
            parsed
        }
    }

    suspend fun verifySession(rawCookie: String): GoogleSession = withContext(Dispatchers.IO) {
        val cleanCookie = AuthHelpers.normalizeCookieHeader(rawCookie)
        val req = Request.Builder()
            .url("$YT_ORIGIN/results?search_query=")
            .header("User-Agent", WEB_UA)
            .header("Cookie", cleanCookie)
            .get()
            .build()
        val (sessionIndex, pageId, visitorData, mergedCookie) = httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("Sign-in verification failed: HTTP ${resp.code}")
            val html = resp.body?.string().orEmpty()
            if (!html.contains("\"USER_SESSION_ID\":\"")) {
                throw IOException("Google sign-in not detected. Please finish signing in.")
            }
            val updated = AuthHelpers.mergeSetCookies(cleanCookie, resp.headers("Set-Cookie")) ?: cleanCookie
            if (!AuthHelpers.hasAuthCookie(updated)) {
                throw IOException("These cookies have no SAPISID cookie, so they aren't from a signed-in session.")
            }
            val datasync = between(html, "\"datasyncId\":\"", "\"")
            val page = datasync?.let { d ->
                val idx = d.indexOf("||")
                if (idx > 0 && idx + 2 < d.length) d.substring(0, idx) else null
            }
            val sIdx = between(html, "\"SESSION_INDEX\":\"", "\"")?.toIntOrNull() ?: 0
            val vData = between(html, "\"VISITOR_DATA\":\"", "\"")?.takeIf { it.isNotBlank() }
            Quad(sIdx, page, vData, updated)
        }

        val initialSession = GoogleSession(
            cookie = mergedCookie,
            sessionIndex = sessionIndex,
            pageId = pageId,
            visitorData = visitorData
        )
        val menuRoot = runCatching {
            callWebRemix("account/account_menu", emptyMap(), initialSession)
        }.getOrNull()
        val (name, photo) = menuRoot?.let { YtmParser.parseAccountMenu(it) } ?: (null to null)
        initialSession.copy(accountName = name, accountPhotoUrl = photo)
    }

    suspend fun fetchHome(
        params: String? = null,
        continuation: String? = null,
        session: GoogleSession? = null
    ): HomePage {
        val body = buildMap {
            if (continuation != null) {
                put("continuation", JsonPrimitive(continuation))
            } else {
                put("browseId", JsonPrimitive("FEmusic_home"))
                if (params != null) put("params", JsonPrimitive(params))
            }
        }
        return YtmParser.parseHome(callWebRemix("browse", body, session))
    }

    suspend fun search(
        query: String,
        filter: SearchFilter,
        continuation: String? = null,
        session: GoogleSession? = null
    ): SearchResult {
        val body = buildMap {
            if (continuation != null) {
                put("continuation", JsonPrimitive(continuation))
            } else {
                put("query", JsonPrimitive(query))
                put("params", JsonPrimitive(filter.params))
            }
        }
        return YtmParser.parseSearch(callWebRemix("search", body, session), filter)
    }

    suspend fun fetchSearchSuggestions(query: String, session: GoogleSession? = null): List<String> {
        val clean = query.trim()
        if (clean.isEmpty()) return emptyList()
        val root = callWebRemix("music/get_search_suggestions", mapOf("input" to JsonPrimitive(clean)), session)
        return YtmParser.parseSearchSuggestions(root)
    }

    suspend fun fetchAlbum(browseId: String, session: GoogleSession? = null): CollectionPage {
        val root = callWebRemix("browse", mapOf("browseId" to JsonPrimitive(browseId)), session)
        return YtmParser.parseAlbum(root, browseId)
            ?: throw IOException("YouTube Music returned an empty album")
    }

    suspend fun fetchPlaylist(playlistId: String, session: GoogleSession? = null): CollectionPage {
        val cleanId = playlistId.removePrefix("VL")
        val browseId = if (cleanId.startsWith("MPSP")) cleanId else "VL$cleanId"
        val root = callWebRemix("browse", mapOf("browseId" to JsonPrimitive(browseId)), session)
        val first = YtmParser.parsePlaylistPage(root, cleanId)
            ?: throw IOException("YouTube Music returned an empty playlist")

        val allTracks = first.page.tracks.toMutableList()
        val seenIds = allTracks.mapTo(HashSet()) { it.id }
        var cont = first.continuation
        val seenTokens = HashSet<String>()
        var pageCount = 0
        while (cont != null && pageCount < 10 && seenTokens.add(cont)) {
            pageCount++
            val nextRoot = runCatching {
                callWebRemix("browse", mapOf("continuation" to JsonPrimitive(cont)), session)
            }.getOrNull() ?: break
            val (moreTracks, nextToken) = YtmParser.parsePlaylistContinuation(nextRoot)
            for (t in moreTracks) {
                if (seenIds.add(t.id)) allTracks.add(t)
            }
            cont = nextToken
        }
        return first.page.copy(tracks = allTracks)
    }

    suspend fun fetchArtist(channelId: String, session: GoogleSession? = null): ArtistPage {
        val root = callWebRemix("browse", mapOf("browseId" to JsonPrimitive(channelId)), session)
        return YtmParser.parseArtist(root, channelId)
            ?: throw IOException("YouTube Music returned an empty artist page")
    }

    suspend fun fetchRadio(videoId: String, session: GoogleSession? = null): List<Track> {
        return fetchRadioWithChips(videoId, session).tracks
    }

    suspend fun fetchRadioWithChips(
        videoId: String,
        session: GoogleSession? = null,
        customPlaylistId: String? = null,
        customParams: String? = null
    ): RadioResult {
        val root = callWebRemix(
            "next",
            mapOf(
                "videoId" to JsonPrimitive(videoId),
                "playlistId" to JsonPrimitive(customPlaylistId ?: "RDAMVM$videoId"),
                "params" to JsonPrimitive(customParams ?: "wAEB8gECeAE%3D"),
                "enablePersistentPlaylistPanel" to JsonPrimitive(true),
                "isAudioOnly" to JsonPrimitive(true),
                "tunerSettingValue" to JsonPrimitive("AUTOMIX_SETTING_NORMAL")
            ),
            session
        )
        return YtmParser.parseRadioWithChips(root)
    }

    suspend fun addVideoToPlaylist(playlistId: String, videoId: String, session: GoogleSession) {
        val cleanId = playlistId.removePrefix("VL").removePrefix("MPSP")
        val actions = buildJsonArray {
            add(
                buildJsonObject {
                    put("action", "ACTION_ADD_VIDEO")
                    put("addedVideoId", videoId)
                    put("dedupeOption", "DEDUPE_OPTION_SKIP")
                }
            )
        }
        callWebRemix(
            "browse/edit_playlist",
            mapOf(
                "playlistId" to JsonPrimitive(cleanId),
                "actions" to actions
            ),
            session = session
        )
    }

    suspend fun createPlaylist(
        title: String,
        description: String = "",
        videoIds: List<String> = emptyList(),
        session: GoogleSession
    ): String {
        val sanitizedTitle = title.filterNot { it == '<' || it == '>' }.trim().ifBlank { "Imported Playlist" }
        val body = buildMap<String, JsonElement> {
            put("title", JsonPrimitive(sanitizedTitle))
            put("description", JsonPrimitive(description))
            put("privacyStatus", JsonPrimitive("PRIVATE"))
            if (videoIds.isNotEmpty()) {
                put("videoIds", buildJsonArray { videoIds.forEach { add(JsonPrimitive(it)) } })
            }
        }
        val resp = callWebRemix("playlist/create", body, session = session)
        val status = (resp["status"] as? JsonPrimitive)?.content
        if (status != null && !status.contains("SUCCEEDED", ignoreCase = true)) {
            throw IOException("YouTube Music rejected playlist creation ($status)")
        }
        val createdId = (resp["playlistId"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
            ?: throw IOException("YouTube Music did not return a playlist ID")
        return createdId
    }

    suspend fun addVideosToPlaylist(
        playlistId: String,
        videoIds: List<String>,
        allowDuplicates: Boolean = false,
        session: GoogleSession
    ) {
        if (videoIds.isEmpty()) return
        val cleanId = playlistId.removePrefix("VL").removePrefix("MPSP")
        val dedupeOption = if (allowDuplicates) "DEDUPE_OPTION_SKIP" else "DEDUPE_OPTION_DROP_DUPLICATE"
        val actions = buildJsonArray {
            for (id in videoIds) {
                add(
                    buildJsonObject {
                        put("action", "ACTION_ADD_VIDEO")
                        put("addedVideoId", id)
                        put("dedupeOption", dedupeOption)
                    }
                )
            }
        }
        val resp = callWebRemix(
            "browse/edit_playlist",
            mapOf(
                "playlistId" to JsonPrimitive(cleanId),
                "actions" to actions
            ),
            session = session
        )
        val status = (resp["status"] as? JsonPrimitive)?.content
        if (status != null && !status.contains("SUCCEEDED", ignoreCase = true)) {
            throw IOException("YouTube Music rejected adding tracks ($status)")
        }
    }

    suspend fun fetchLikedSongs(session: GoogleSession): List<Track> {
        val root = callWebRemix(
            "browse",
            mapOf("browseId" to JsonPrimitive("FEmusic_liked_videos")),
            session
        )
        return YtmParser.parseLibrarySongs(root)
    }

    suspend fun fetchSavedPlaylists(session: GoogleSession): List<CardItem> {
        val root = callWebRemix(
            "browse",
            mapOf("continuation" to JsonPrimitive("4qmFsgIrEhdGRW11c2ljX2xpa2VkX3BsYXlsaXN0cxoQZ2dNR0tnUUlBQkFCb0FZQg%3D%3D")),
            session
        )
        return YtmParser.parseLibraryGrid(root)
    }

    suspend fun fetchSavedAlbums(session: GoogleSession): List<CardItem> {
        val root = callWebRemix(
            "browse",
            mapOf("continuation" to JsonPrimitive("4qmFsgIoEhRGRW11c2ljX2xpa2VkX2FsYnVtcxoQZ2dNR0tnUUlBQkFCb0FZQg%3D%3D")),
            session
        )
        return YtmParser.parseLibraryGrid(root)
    }

    suspend fun fetchHistory(session: GoogleSession): List<Track> {
        val root = callWebRemix(
            "browse",
            mapOf(
                "browseId" to JsonPrimitive("FEmusic_history"),
                "params" to JsonPrimitive("oggECgIIAQ%3D%3D")
            ),
            session
        )
        return YtmParser.parseHistory(root)
    }

    suspend fun fetchSubscribedArtists(session: GoogleSession): List<CardItem> {
        val root = callWebRemix(
            "browse",
            mapOf("browseId" to JsonPrimitive("FEmusic_library_corpus_artists")),
            session
        )
        return YtmParser.parseSubscribedArtists(root)
    }

    suspend fun fetchExplorePage(
        browseId: String,
        title: String,
        params: String? = null,
        session: GoogleSession? = null
    ): com.ytmandroid.app.data.model.ExplorePage {
        val body = buildMap {
            put("browseId", JsonPrimitive(browseId))
            if (!params.isNullOrBlank()) put("params", JsonPrimitive(params))
        }
        val root = callWebRemix("browse", body, session)
        return YtmParser.parseExplorePage(root, title)
    }

    suspend fun fetchYoutubePlainLyrics(videoId: String): String? {
        val watch = callWebRemix("next", mapOf("videoId" to JsonPrimitive(videoId)), session = null)
        val browseId = YtmParser.parseYoutubeLyricsBrowseId(watch) ?: return null
        val page = callWebRemix("browse", mapOf("browseId" to JsonPrimitive(browseId)), session = null)
        return YtmParser.parseYoutubeLyricsPage(page)
    }

    suspend fun fetchTrackWatchInfo(videoId: String, session: GoogleSession? = null): TrackWatchInfo {
        val watch = callWebRemix("next", mapOf("videoId" to JsonPrimitive(videoId)), session = session)
        return YtmParser.parseTrackWatchInfo(watch, videoId)
    }

    suspend fun fetchComments(continuation: String, session: GoogleSession? = null): List<SongComment> {
        val page = callWebRemix("next", mapOf("continuation" to JsonPrimitive(continuation)), session = session)
        return YtmParser.parseComments(page)
    }

    suspend fun rateTrack(videoId: String, rating: SongRating, session: GoogleSession) {
        val endpoint = when (rating) {
            SongRating.LIKE -> "like/like"
            SongRating.DISLIKE -> "like/dislike"
            SongRating.INDIFFERENT -> "like/removelike"
        }
        val targetObj = buildJsonObject { put("videoId", videoId) }
        callWebRemix(endpoint, mapOf("target" to targetObj), session = session)
    }

    /**
     * Resolves ordered candidate direct-file streams for offline downloads (`VISIONOS` first,
     * falling back to `IOS_PRODUCER`) so an HTTP 403/refused stream automatically retries on
     * the next source, matching upstream `ytm-rs` #853.
     */
    suspend fun resolveDownloadStreams(
        videoId: String,
        quality: AudioQuality = AudioQuality.HIGH,
        wantAacOnly: Boolean = false
    ): List<ResolvedStream> {
        val cfg = ensureConfig()
        val results = mutableListOf<ResolvedStream>()
        runCatching {
            val visionResp = callPlayer(
                videoId = videoId,
                visitorData = cfg.visitorData,
                clientName = "VISIONOS",
                clientId = "101",
                clientVersion = "1.02",
                ua = VISIONOS_UA,
                model = "RealityDevice17,1",
                os = "visionOS",
                osVersion = "26.5.23O471"
            )
            YtmParser.pickAudioStream(visionResp, VISIONOS_UA, quality, preferHls = false, wantAacOnly = wantAacOnly)
                ?.takeIf { !it.isHls }
                ?.let { results.add(it) }
        }
        runCatching {
            val iosResp = callPlayer(
                videoId = videoId,
                visitorData = cfg.visitorData,
                clientName = "IOS_PRODUCER",
                clientId = "92",
                clientVersion = "0.147.945",
                ua = IOS_PRODUCER_UA,
                model = "iPhone16,2",
                os = "iPhone",
                osVersion = "18.3.2.22D82"
            )
            YtmParser.pickAudioStream(iosResp, IOS_PRODUCER_UA, quality, preferHls = false, wantAacOnly = wantAacOnly)
                ?.takeIf { !it.isHls }
                ?.let { results.add(it) }
        }
        if (results.isEmpty()) {
            throw IOException("Direct audio file unavailable for $videoId")
        }
        return results
    }

    suspend fun resolveStream(
        videoId: String,
        quality: AudioQuality = AudioQuality.HIGH,
        preferHls: Boolean = false,
        wantAacOnly: Boolean = false,
        isUploadedTrack: Boolean = false
    ): ResolvedStream {
        val cfg = ensureConfig()
        var bestPlayabilityError: String? = null
        var firstTransportError: Throwable? = null

        val visionResult = runCatching {
            callPlayer(
                videoId = videoId,
                visitorData = cfg.visitorData,
                clientName = "VISIONOS",
                clientId = "101",
                clientVersion = "1.02",
                ua = VISIONOS_UA,
                model = "RealityDevice17,1",
                os = "visionOS",
                osVersion = "26.5.23O471"
            )
        }
        visionResult.onSuccess { visionResp ->
            YtmParser.pickAudioStream(visionResp, VISIONOS_UA, quality, preferHls, wantAacOnly)?.let { return it }
            bestPlayabilityError = YtmParser.describePlayabilityError(visionResp, isUploadedTrack)
        }.onFailure { err ->
            firstTransportError = err
        }

        val iosResult = runCatching {
            callPlayer(
                videoId = videoId,
                visitorData = cfg.visitorData,
                clientName = "IOS_PRODUCER",
                clientId = "92",
                clientVersion = "0.147.945",
                ua = IOS_PRODUCER_UA,
                model = "iPhone16,2",
                os = "iPhone",
                osVersion = "18.3.2.22D82"
            )
        }
        iosResult.onSuccess { iosResp ->
            YtmParser.pickAudioStream(iosResp, IOS_PRODUCER_UA, quality, preferHls, wantAacOnly)?.let { return it }
            bestPlayabilityError = bestPlayabilityError ?: YtmParser.describePlayabilityError(iosResp, isUploadedTrack)
        }.onFailure { err ->
            if (firstTransportError == null) firstTransportError = err
        }

        throw IOException(
            bestPlayabilityError
                ?: firstTransportError?.message
                ?: "No playable audio stream found for $videoId"
        )
    }

    private suspend fun callPlayer(
        videoId: String,
        visitorData: String,
        clientName: String,
        clientId: String,
        clientVersion: String,
        ua: String,
        model: String,
        os: String,
        osVersion: String
    ): JsonObject = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", clientName)
                    put("clientVersion", clientVersion)
                    put("deviceMake", "Apple")
                    put("deviceModel", model)
                    put("userAgent", ua)
                    put("osName", os)
                    put("osVersion", osVersion)
                    put("hl", "en")
                    put("gl", "US")
                    if (visitorData.isNotEmpty()) put("visitorData", visitorData)
                }
            }
            put("videoId", videoId)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }

        val reqBuilder = Request.Builder()
            .url("$YT_ORIGIN/youtubei/v1/player?prettyPrint=false")
            .header("User-Agent", ua)
            .header("X-YouTube-Client-Name", clientId)
            .header("X-YouTube-Client-Version", clientVersion)
            .header("Origin", YT_ORIGIN)
            .post(body.toString().toRequestBody(mediaTypeJson))

        if (visitorData.isNotEmpty()) {
            reqBuilder.header("X-Goog-Visitor-Id", visitorData)
        }

        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IOException("Player API ($clientName) failed: HTTP ${resp.code}")
            }
            json.parseToJsonElement(text).jsonObject
        }
    }

    private fun between(s: String, start: String, end: String): String? {
        val i = s.indexOf(start)
        if (i < 0) return null
        val from = i + start.length
        val j = s.indexOf(end, from)
        if (j < 0) return null
        return s.substring(from, j)
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
