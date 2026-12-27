package com.ytmandroid.app.data.api

import com.ytmandroid.app.data.auth.GoogleSession
import com.ytmandroid.app.data.model.BrowseTarget
import com.ytmandroid.app.data.model.SearchFilter
import com.ytmandroid.app.data.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.text.Normalizer
import java.util.concurrent.TimeUnit
import kotlin.math.abs

sealed interface ParsedMusicLink {
    data class SpotifyTrack(val id: String) : ParsedMusicLink
    data class SpotifyAlbum(val id: String) : ParsedMusicLink
    data class SpotifyPlaylist(val id: String, val originalUrl: String) : ParsedMusicLink
    data class AppleSong(val id: String, val country: String) : ParsedMusicLink
    data class AppleAlbum(val id: String, val country: String) : ParsedMusicLink
    data class ShazamTrack(val id: String) : ParsedMusicLink
    data class TikTokVideo(val user: String, val id: String) : ParsedMusicLink
    data class TikTokSound(val query: String) : ParsedMusicLink
    data class ShortLink(val url: String) : ParsedMusicLink
    data class YouTubeVideo(val videoId: String) : ParsedMusicLink
    data class YouTubePlaylist(val playlistId: String) : ParsedMusicLink
}

sealed interface ResolvedExternalLink {
    data class PlayTrack(val track: Track) : ResolvedExternalLink
    data class OpenAlbum(val browseId: String) : ResolvedExternalLink
    data class OpenPlaylist(val playlistId: String) : ResolvedExternalLink
    data class ImportSpotifyPlaylist(val url: String) : ResolvedExternalLink
    data class FallbackSearch(val query: String) : ResolvedExternalLink
    data class Message(val text: String) : ResolvedExternalLink
}

internal data class ExternalMediaMeta(
    val title: String,
    val artist: String,
    val durationSec: Int? = null,
    val isAlbum: Boolean = false
)

internal sealed interface TikTokExtract {
    data class AppleId(val id: String) : TikTokExtract
    data class SpotifyTrackId(val id: String) : TikTokExtract
    data class Song(val title: String, val artist: String, val durationSec: Int? = null) : TikTokExtract
    data object OwnSound : TikTokExtract
}

object ExternalLinkResolver {
    private val json = Json { ignoreUnknownKeys = true }
    private const val MAX_BODY_BYTES = 2 * 1024 * 1024

    private val allowedExternalHosts = setOf(
        "open.spotify.com",
        "spotify.link",
        "itunes.apple.com",
        "amp.shazam.com",
        "www.tiktok.com",
        "m.tiktok.com",
        "vm.tiktok.com",
        "vt.tiktok.com"
    )

    private val externalHttp: OkHttpClient by lazy {
        InnerTubeClient.httpClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    fun parseUrl(rawInput: String): ParsedMusicLink? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty() || trimmed.contains(' ')) return null
        val normalizedUrl = when {
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            trimmed.startsWith("http://", ignoreCase = true) -> "https://" + trimmed.substring(7)
            else -> return null
        }
        val uri = runCatching { URI(normalizedUrl) }.getOrNull() ?: return null
        if (!uri.userInfo.isNullOrEmpty() || uri.port != -1) return null
        val rawHost = uri.host?.lowercase()?.trimEnd('.') ?: return null
        val host = when {
            rawHost.startsWith("www.") -> rawHost.removePrefix("www.")
            rawHost.startsWith("m.") -> rawHost.removePrefix("m.")
            else -> rawHost
        }
        val path = uri.rawPath.orEmpty()
        val query = uri.rawQuery.orEmpty()
        val parts = path.split('/').filter { it.isNotEmpty() }

        return when (host) {
            "open.spotify.com" -> {
                val clean = parts.filter { !it.startsWith("intl-") && it != "embed" }
                if (clean.size != 2) return null
                val id = clean[1]
                if (!isSpotifyId(id)) return null
                when (clean[0]) {
                    "track" -> ParsedMusicLink.SpotifyTrack(id)
                    "album" -> ParsedMusicLink.SpotifyAlbum(id)
                    "playlist" -> ParsedMusicLink.SpotifyPlaylist(id, normalizedUrl)
                    else -> null
                }
            }
            "spotify.link" -> {
                if (parts.size == 1 && isShortCode(parts[0])) {
                    ParsedMusicLink.ShortLink("https://spotify.link/${parts[0]}")
                } else {
                    null
                }
            }
            "music.apple.com", "geo.music.apple.com" -> {
                val first = parts.firstOrNull() ?: return null
                val (country, rest) = if (first.length == 2 && first.all { it in 'a'..'z' || it in 'A'..'Z' }) {
                    first.lowercase() to parts.drop(1)
                } else {
                    "us" to parts
                }
                if (rest.size !in 2..3) return null
                val id = rest.last().takeIf(::isDigits) ?: return null
                when (rest.first()) {
                    "song" -> ParsedMusicLink.AppleSong(id, country)
                    "album" -> {
                        val songOverride = queryParam(query, "i")?.takeIf(::isDigits)
                        if (songOverride != null) {
                            ParsedMusicLink.AppleSong(songOverride, country)
                        } else {
                            ParsedMusicLink.AppleAlbum(id, country)
                        }
                    }
                    else -> null
                }
            }
            "shazam.com" -> {
                val first = parts.firstOrNull() ?: return null
                val rest = if (first != "song" && first != "track" &&
                    first.length <= 5 && first.all { it.isLetter() || it == '-' }
                ) {
                    parts.drop(1)
                } else {
                    parts
                }
                val kind = rest.getOrNull(0)
                val id = rest.getOrNull(1)
                if ((kind == "song" || kind == "track") && id != null && isDigits(id)) {
                    ParsedMusicLink.ShazamTrack(id)
                } else {
                    null
                }
            }
            "tiktok.com" -> when {
                parts.size == 3 && parts[1] == "video" &&
                    parts[0].startsWith("@") && isHandle(parts[0].drop(1)) && isDigits(parts[2]) ->
                    ParsedMusicLink.TikTokVideo(parts[0].drop(1), parts[2])
                parts.size == 2 && parts[0] == "music" ->
                    parseTikTokSoundName(parts[1])?.let { ParsedMusicLink.TikTokSound(it) }
                parts.size == 2 && parts[0] == "t" && isShortCode(parts[1]) ->
                    ParsedMusicLink.ShortLink("https://www.tiktok.com/t/${parts[1]}/")
                else -> null
            }
            "vm.tiktok.com", "vt.tiktok.com" -> {
                if (parts.size == 1 && isShortCode(parts[0])) {
                    ParsedMusicLink.ShortLink("https://$host/${parts[0]}/")
                } else {
                    null
                }
            }
            "youtu.be" -> {
                val id = parts.firstOrNull()?.takeIf(::isYoutubeVideoId) ?: return null
                ParsedMusicLink.YouTubeVideo(id)
            }
            "youtube.com", "music.youtube.com" -> {
                val v = queryParam(query, "v")?.takeIf(::isYoutubeVideoId)
                if (v != null) {
                    return ParsedMusicLink.YouTubeVideo(v)
                }
                if (parts.size >= 2 && (parts[0] == "shorts" || parts[0] == "live") && isYoutubeVideoId(parts[1])) {
                    return ParsedMusicLink.YouTubeVideo(parts[1])
                }
                val listId = queryParam(query, "list")?.takeIf { it.length in 6..64 }
                if (listId != null && (parts.firstOrNull() == "playlist" || parts.isEmpty())) {
                    return ParsedMusicLink.YouTubePlaylist(listId)
                }
                null
            }
            else -> null
        }
    }

    suspend fun resolve(link: ParsedMusicLink, session: GoogleSession? = null): ResolvedExternalLink {
        return when (link) {
            is ParsedMusicLink.SpotifyPlaylist -> ResolvedExternalLink.ImportSpotifyPlaylist(link.originalUrl)
            is ParsedMusicLink.YouTubePlaylist -> ResolvedExternalLink.OpenPlaylist(link.playlistId)
            is ParsedMusicLink.YouTubeVideo -> resolveYouTubeVideo(link.videoId, session)
            is ParsedMusicLink.TikTokSound -> ResolvedExternalLink.FallbackSearch(link.query)
            is ParsedMusicLink.ShortLink -> resolveShortLink(link.url, session)
            is ParsedMusicLink.SpotifyTrack -> {
                val meta = readSpotifyMeta(isAlbum = false, id = link.id)
                if (meta != null) matchMetaOnYtm(meta, session)
                else ResolvedExternalLink.Message("Could not read Spotify track details.")
            }
            is ParsedMusicLink.SpotifyAlbum -> {
                val meta = readSpotifyMeta(isAlbum = true, id = link.id)
                if (meta != null) matchMetaOnYtm(meta, session)
                else ResolvedExternalLink.Message("Could not read Spotify album details.")
            }
            is ParsedMusicLink.AppleSong -> {
                val meta = readAppleMeta(id = link.id, country = link.country, isAlbum = false)
                if (meta != null) matchMetaOnYtm(meta, session)
                else ResolvedExternalLink.Message("Could not read Apple Music track details.")
            }
            is ParsedMusicLink.AppleAlbum -> {
                val meta = readAppleMeta(id = link.id, country = link.country, isAlbum = true)
                if (meta != null) matchMetaOnYtm(meta, session)
                else ResolvedExternalLink.Message("Could not read Apple Music album details.")
            }
            is ParsedMusicLink.ShazamTrack -> {
                val meta = readShazamMeta(link.id)
                if (meta != null) matchMetaOnYtm(meta, session)
                else ResolvedExternalLink.Message("Could not read Shazam track details.")
            }
            is ParsedMusicLink.TikTokVideo -> resolveTikTokVideo(link.user, link.id, preloadedHtml = null, session = session)
        }
    }

    private suspend fun resolveShortLink(url: String, session: GoogleSession?): ResolvedExternalLink {
        val fetched = runCatching { fetchAllowlisted(url) }.getOrNull()
            ?: return ResolvedExternalLink.Message("Unable to open short music link.")
        val next = parseUrl(fetched.finalUrl)
        return when (next) {
            null, is ParsedMusicLink.ShortLink -> ResolvedExternalLink.Message("Short link did not point to a supported song or playlist.")
            is ParsedMusicLink.TikTokVideo -> resolveTikTokVideo(next.user, next.id, preloadedHtml = fetched.body, session = session)
            else -> resolve(next, session)
        }
    }

    private suspend fun resolveTikTokVideo(
        user: String,
        id: String,
        preloadedHtml: String?,
        session: GoogleSession?
    ): ResolvedExternalLink {
        val html = preloadedHtml ?: runCatching {
            fetchAllowlisted("https://www.tiktok.com/@$user/video/$id").body
        }.getOrNull() ?: return ResolvedExternalLink.Message("Could not load TikTok video details.")

        return when (val extracted = parseTikTokHtml(html)) {
            null -> ResolvedExternalLink.Message("No song information found on that TikTok video.")
            TikTokExtract.OwnSound -> ResolvedExternalLink.Message("That TikTok uses an original sound, not a music track.")
            is TikTokExtract.AppleId -> {
                val meta = readAppleMeta(extracted.id, "us", isAlbum = false)
                if (meta != null) matchMetaOnYtm(meta, session) else ResolvedExternalLink.Message("Track not found.")
            }
            is TikTokExtract.SpotifyTrackId -> {
                val meta = readSpotifyMeta(isAlbum = false, id = extracted.id)
                if (meta != null) matchMetaOnYtm(meta, session) else ResolvedExternalLink.Message("Track not found.")
            }
            is TikTokExtract.Song -> {
                matchMetaOnYtm(ExternalMediaMeta(extracted.title, extracted.artist, extracted.durationSec), session)
            }
        }
    }

    private suspend fun resolveYouTubeVideo(videoId: String, session: GoogleSession?): ResolvedExternalLink {
        val fallback = Track(id = videoId, title = "YouTube Track", artist = "")
        val tracks = runCatching { InnerTubeClient.fetchRadio(videoId, session) }.getOrNull().orEmpty()
        val matched = tracks.firstOrNull { it.id == videoId } ?: fallback
        return ResolvedExternalLink.PlayTrack(matched)
    }

    private suspend fun readSpotifyMeta(isAlbum: Boolean, id: String): ExternalMediaMeta? = withContext(Dispatchers.IO) {
        val kind = if (isAlbum) "album" else "track"
        val embed = runCatching {
            fetchAllowlisted("https://open.spotify.com/embed/$kind/$id").body
        }.getOrNull()
        val fromEmbed = embed?.let { parseSpotifyEmbedHtml(it) }
        if (fromEmbed != null) return@withContext fromEmbed.copy(isAlbum = isAlbum)

        val oembed = runCatching {
            fetchAllowlisted("https://open.spotify.com/oembed?url=https://open.spotify.com/$kind/$id").body
        }.getOrNull()
        oembed?.let { parseSpotifyOEmbedJson(it) }?.copy(isAlbum = isAlbum)
    }

    private suspend fun readAppleMeta(id: String, country: String, isAlbum: Boolean): ExternalMediaMeta? =
        withContext(Dispatchers.IO) {
            val body = runCatching {
                fetchAllowlisted("https://itunes.apple.com/lookup?id=$id&country=$country").body
            }.getOrNull() ?: return@withContext null
            parseItunesLookupJson(body)?.copy(isAlbum = isAlbum)
        }

    private suspend fun readShazamMeta(id: String): ExternalMediaMeta? = withContext(Dispatchers.IO) {
        val body = runCatching {
            fetchAllowlisted("https://amp.shazam.com/discovery/v5/en/US/web/-/track/$id").body
        }.getOrNull() ?: return@withContext null
        parseShazamDiscoveryJson(body)
    }

    private suspend fun matchMetaOnYtm(meta: ExternalMediaMeta, session: GoogleSession?): ResolvedExternalLink {
        val query = listOf(meta.title, meta.artist).filter { it.isNotBlank() }.joinToString(" ").trim()
        if (query.isEmpty()) return ResolvedExternalLink.Message("Empty metadata in link.")

        if (meta.isAlbum) {
            val res = runCatching { InnerTubeClient.search(query, SearchFilter.ALBUMS, session = session) }.getOrNull()
            val normTargetTitle = normalize(meta.title)
            val normTargetArtist = normalize(meta.artist)
            val hit = res?.cards.orEmpty().firstOrNull { card ->
                card.target is BrowseTarget.Album &&
                    normalize(card.title) == normTargetTitle &&
                    (normTargetArtist.isEmpty() || normalize(card.subtitle).contains(normTargetArtist))
            }
            return if (hit != null && hit.target is BrowseTarget.Album) {
                ResolvedExternalLink.OpenAlbum(hit.target.browseId)
            } else {
                ResolvedExternalLink.FallbackSearch(query)
            }
        }

        val res = runCatching { InnerTubeClient.search(query, SearchFilter.SONGS, session = session) }.getOrNull()
        val candidates = res?.tracks.orEmpty()
        if (candidates.isEmpty()) return ResolvedExternalLink.FallbackSearch(query)

        val normTitle = normalize(meta.title)
        val normArtist = normalize(meta.artist)
        val scored = candidates.mapNotNull { track ->
            val tNorm = normalize(track.title)
            val aNorm = normalize(track.artist)
            val titleMatch = tNorm == normTitle || tNorm.contains(normTitle) || normTitle.contains(tNorm)
            val artistMatch = normArtist.isEmpty() || aNorm.contains(normArtist) || normArtist.contains(aNorm)
            if (!titleMatch || !artistMatch) return@mapNotNull null

            val wantsRemixOrLive = normTitle.contains("remix") || normTitle.contains("live") || normTitle.contains("acoustic")
            val isRemixOrLive = tNorm.contains("remix") || tNorm.contains("live") || tNorm.contains("acoustic")
            if (wantsRemixOrLive != isRemixOrLive) return@mapNotNull null

            val durPenalty = if (meta.durationSec != null && track.durationSec != null) {
                val diff = abs(meta.durationSec - track.durationSec)
                if (diff > 15) return@mapNotNull null
                diff
            } else {
                0
            }
            val exactBonus = if (tNorm == normTitle) 0 else 20
            track to (exactBonus + durPenalty)
        }.minByOrNull { it.second }?.first

        return if (scored != null) {
            ResolvedExternalLink.PlayTrack(scored)
        } else {
            ResolvedExternalLink.FallbackSearch(query)
        }
    }

    private data class FetchedPage(val finalUrl: String, val body: String)

    private fun fetchAllowlisted(url: String): FetchedPage {
        var currentUrl = url
        var redirects = 0
        while (true) {
            val uri = URI(currentUrl)
            val host = uri.host?.lowercase() ?: throw IOException("Missing host")
            if (!uri.scheme.equals("https", ignoreCase = true) || uri.port != -1 || host !in allowedExternalHosts) {
                throw IOException("Host not allowlisted: $host")
            }
            val req = Request.Builder()
                .url(currentUrl)
                .header("User-Agent", InnerTubeClient.WEB_UA)
                .get()
                .build()
            externalHttp.newCall(req).execute().use { resp ->
                if (resp.code in 300..399) {
                    val loc = resp.header("Location") ?: throw IOException("Redirect without Location")
                    redirects++
                    if (redirects > 5) throw IOException("Too many redirects")
                    currentUrl = uri.resolve(loc).toString()
                    return@use
                }
                if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                val source = resp.body?.source() ?: throw IOException("Empty response")
                val bytes = source.readByteArray().let {
                    if (it.size > MAX_BODY_BYTES) throw IOException("Page too large")
                    it
                }
                return FetchedPage(currentUrl, String(bytes, StandardCharsets.UTF_8))
            }
        }
    }

    internal fun parseSpotifyEmbedHtml(html: String): ExternalMediaMeta? {
        val marker = "<script id=\"__NEXT_DATA__\" type=\"application/json\">"
        val start = html.indexOf(marker)
        if (start < 0) return null
        val from = start + marker.length
        val end = html.indexOf("</script>", from)
        if (end < 0) return null
        val root = runCatching { json.parseToJsonElement(html.substring(from, end)) as? JsonObject }.getOrNull()
            ?: return null
        val entity = (((root["props"] as? JsonObject)
            ?.get("pageProps") as? JsonObject)
            ?.get("state") as? JsonObject)
            ?.let { it["data"] as? JsonObject }
            ?.let { it["entity"] as? JsonObject }
            ?: return null

        val name = (entity["name"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            ?: return null
        val artists = (entity["artists"] as? JsonArray).orEmpty().mapNotNull { elem ->
            ((elem as? JsonObject)?.get("name") as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        }.joinToString(", ")
        val durMs = (entity["duration"] as? JsonPrimitive)?.longOrNull
        val durSec = durMs?.takeIf { it > 0L }?.let { (it / 1000L).toInt() }
        return ExternalMediaMeta(title = name, artist = artists, durationSec = durSec)
    }

    internal fun parseSpotifyOEmbedJson(body: String): ExternalMediaMeta? {
        val obj = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return null
        val title = (obj["title"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val author = (obj["author_name"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        return ExternalMediaMeta(title = title, artist = author)
    }

    internal fun parseItunesLookupJson(body: String): ExternalMediaMeta? {
        val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return null
        val first = (root["results"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return null
        val title = (first["trackName"] as? JsonPrimitive)?.contentOrNull
            ?: (first["collectionName"] as? JsonPrimitive)?.contentOrNull
            ?: return null
        val artist = (first["artistName"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val durMs = (first["trackTimeMillis"] as? JsonPrimitive)?.longOrNull
        return ExternalMediaMeta(
            title = title.trim(),
            artist = artist.trim(),
            durationSec = durMs?.takeIf { it > 0L }?.let { (it / 1000L).toInt() }
        )
    }

    internal fun parseShazamDiscoveryJson(body: String): ExternalMediaMeta? {
        val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return null
        val title = (root["title"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val artist = (root["subtitle"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        return ExternalMediaMeta(title = title, artist = artist)
    }

    internal fun parseTikTokHtml(html: String): TikTokExtract? {
        val marker = "<script id=\"__UNIVERSAL_DATA_FOR_REHYDRATION__\" type=\"application/json\">"
        val start = html.indexOf(marker)
        if (start < 0) return null
        val from = start + marker.length
        val end = html.indexOf("</script>", from)
        if (end < 0) return null
        val root = runCatching { json.parseToJsonElement(html.substring(from, end)) as? JsonObject }.getOrNull()
            ?: return null

        val music = ((((root["__DEFAULT_SCOPE__"] as? JsonObject)
            ?.get("webapp.video-detail") as? JsonObject)
            ?.get("itemInfo") as? JsonObject)
            ?.get("itemStruct") as? JsonObject)
            ?.let { it["music"] as? JsonObject }
            ?: findMusicObject(root)
            ?: return null

        val infos = ((music["tt2dsp"] as? JsonObject)?.get("tt_to_dsp_song_infos") as? JsonArray).orEmpty()
        var spotifyFallback: String? = null
        for (elem in infos) {
            val info = elem as? JsonObject ?: continue
            val platform = (info["Platform"] as? JsonPrimitive)?.intOrNull
            val songId = (info["SongId"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            if (platform == 1 && isDigits(songId)) {
                return TikTokExtract.AppleId(songId)
            }
            if ((platform == 3 || platform == null) && isSpotifyId(songId) && spotifyFallback == null) {
                spotifyFallback = songId
            }
        }
        if (spotifyFallback != null) {
            return TikTokExtract.SpotifyTrackId(spotifyFallback)
        }

        val title = (music["title"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val artist = (music["authorName"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val isOriginal = (music["original"] as? JsonPrimitive)?.booleanOrNull == true
        val lower = title.lowercase()
        if (isOriginal && (lower.startsWith("original sound") || lower.startsWith("sonido original") || lower == "original")) {
            return TikTokExtract.OwnSound
        }
        if (title.isEmpty()) return null
        val durSec = (music["duration"] as? JsonPrimitive)?.intOrNull
        return TikTokExtract.Song(title = title, artist = artist, durationSec = durSec)
    }

    private fun findMusicObject(elem: JsonElement): JsonObject? {
        return when (elem) {
            is JsonObject -> {
                (elem["music"] as? JsonObject)?.let { return it }
                for (v in elem.values) {
                    findMusicObject(v)?.let { return it }
                }
                null
            }
            is JsonArray -> {
                for (item in elem) {
                    findMusicObject(item)?.let { return it }
                }
                null
            }
            else -> null
        }
    }

    private fun queryParam(query: String, name: String): String? {
        if (query.isEmpty()) return null
        val prefix = "$name="
        for (part in query.split('&')) {
            if (part.startsWith(prefix)) {
                return runCatching {
                    URLDecoder.decode(part.substring(prefix.length), "UTF-8")
                }.getOrNull()
            }
        }
        return null
    }

    private fun parseTikTokSoundName(slug: String): String? {
        val lastDash = slug.lastIndexOf('-')
        if (lastDash <= 0) return null
        val namePart = slug.substring(0, lastDash)
        val idPart = slug.substring(lastDash + 1)
        if (!isDigits(idPart)) return null
        val decoded = runCatching { URLDecoder.decode(namePart, "UTF-8") }.getOrNull() ?: namePart
        val cleaned = decoded.replace('-', ' ').trim().replace(Regex("\\s+"), " ")
        return cleaned.takeIf { it.isNotEmpty() }
    }

    private fun normalize(s: String): String {
        val decomposed = Normalizer.normalize(s, Normalizer.Form.NFD)
        val noMarks = decomposed.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
        return noMarks.lowercase()
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun isDigits(s: String): Boolean = s.isNotEmpty() && s.length <= 20 && s.all { it in '0'..'9' }
    private fun isSpotifyId(s: String): Boolean = s.length == 22 && s.all { it in '0'..'9' || it in 'a'..'z' || it in 'A'..'Z' }
    private fun isShortCode(s: String): Boolean = s.length in 4..32 && s.all { it in '0'..'9' || it in 'a'..'z' || it in 'A'..'Z' }
    private fun isHandle(s: String): Boolean = s.length in 1..40 && s.all { it in '0'..'9' || it in 'a'..'z' || it in 'A'..'Z' || it == '_' || it == '.' }
    private fun isYoutubeVideoId(s: String): Boolean = s.length == 11 && s.all { it in '0'..'9' || it in 'a'..'z' || it in 'A'..'Z' || it == '-' || it == '_' }
}
