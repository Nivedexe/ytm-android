package com.ytmandroid.app.data.importer

import com.ytmandroid.app.data.model.Track
import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class VersionTag(val isStrict: Boolean) {
    REMIX(true),
    LIVE(true),
    ACOUSTIC(true),
    INSTRUMENTAL(true),
    KARAOKE(true),
    COVER(true),
    SPED_UP(true),
    SLOWED(true),
    MASHUP(true),
    DEMO(true),
    UNPLUGGED(true),
    ORCHESTRAL(true),
    EXTENDED(false),
    DELUXE(false),
    REMASTERED(false)
}

object TrackNormalizer {
    private val DIACRITICS_REGEX = Regex("\\p{M}+")
    private val FEAT_BRACKET_REGEX = Regex("(?i)\\s*[\\(\\[]\\s*(?:feat\\.?|ft\\.?|featuring|with)\\s+([^\\)\\]]+)[\\)\\]]")
    private val FEAT_INLINE_REGEX = Regex("(?i)\\s+(?:feat\\.?|ft\\.?|featuring)\\s+(.+)$")
    private val REMASTER_PAREN_REGEX = Regex("(?i)[\\(\\[]\\s*(?:\\d{4}\\s+)?remaster(?:ed)?(?:\\s+\\d{4})?(?:\\s+version)?\\s*[\\)\\]]")
    private val REMASTER_DASH_REGEX = Regex("(?i)\\s+-\\s+(?:\\d{4}\\s+)?remaster(?:ed)?(?:\\s+\\d{4})?(?:\\s+version)?\\s*$")
    private val BENIGN_SUFFIX_REGEX = Regex(
        "(?i)[\\(\\[]\\s*(?:explicit|clean|single\\s+version|album\\s+version|radio\\s+edit|deluxe(?:\\s+edition)?|bonus\\s+track|original\\s+motion\\s+picture\\s+soundtrack|from\\s+[^\\)\\]]+)\\s*[\\)\\]]"
    )
    private val NON_ALNUM_REGEX = Regex("[^\\p{L}\\p{N}\\s]")
    private val MULTI_SPACE_REGEX = Regex("\\s+")

    fun normalizeText(raw: String): String {
        if (raw.isBlank()) return ""
        val decomposed = Normalizer.normalize(raw, Normalizer.Form.NFKD)
        val withoutAccents = DIACRITICS_REGEX.replace(decomposed, "")
        val replaced = withoutAccents
            .lowercase()
            .replace('&', ' ')
            .replace('’', '\'')
            .replace('‘', '\'')
            .replace('“', ' ')
            .replace('”', ' ')
            .replace('–', '-')
            .replace('—', '-')
            .replace('\'', ' ')
        val alnum = NON_ALNUM_REGEX.replace(replaced, " ")
        return MULTI_SPACE_REGEX.replace(alnum, " ").trim()
    }

    fun extractFeaturedArtists(title: String): Pair<String, List<String>> {
        val extras = mutableListOf<String>()
        var cleaned = FEAT_BRACKET_REGEX.replace(title) { match ->
            extras.addAll(splitArtistSegment(match.groupValues[1]))
            ""
        }
        cleaned = FEAT_INLINE_REGEX.replace(cleaned) { match ->
            extras.addAll(splitArtistSegment(match.groupValues[1]))
            ""
        }
        return cleaned.trim() to extras.distinct()
    }

    fun stripNonVersionSuffixes(title: String): String {
        var s = REMASTER_PAREN_REGEX.replace(title, "")
        s = REMASTER_DASH_REGEX.replace(s, "")
        s = BENIGN_SUFFIX_REGEX.replace(s, "")
        return MULTI_SPACE_REGEX.replace(s, " ").trim()
    }

    fun cleanBaseTitle(title: String): String {
        val (withoutFeat, _) = extractFeaturedArtists(title)
        return stripNonVersionSuffixes(withoutFeat)
    }

    fun extractVersionTags(text: String): Set<VersionTag> {
        val norm = " ${normalizeText(text)} "
        if (norm.isBlank()) return emptySet()
        val tags = LinkedHashSet<VersionTag>()
        if (norm.contains(" remix ") || norm.contains(" club mix ") || norm.contains(" dub mix ") || norm.contains(" vip mix ")) {
            tags.add(VersionTag.REMIX)
        }
        if (norm.contains(" live ") || norm.contains(" live at ") || norm.contains(" live from ") || norm.contains(" concert ")) {
            tags.add(VersionTag.LIVE)
        }
        if (norm.contains(" acoustic ")) tags.add(VersionTag.ACOUSTIC)
        if (norm.contains(" unplugged ")) tags.add(VersionTag.UNPLUGGED)
        if (norm.contains(" instrumental ")) tags.add(VersionTag.INSTRUMENTAL)
        if (norm.contains(" karaoke ")) tags.add(VersionTag.KARAOKE)
        if (norm.contains(" cover ")) tags.add(VersionTag.COVER)
        if (norm.contains(" sped up ") || norm.contains(" nightcore ")) tags.add(VersionTag.SPED_UP)
        if (norm.contains(" slowed ") || norm.contains(" reverb ")) tags.add(VersionTag.SLOWED)
        if (norm.contains(" mashup ")) tags.add(VersionTag.MASHUP)
        if (norm.contains(" demo ")) tags.add(VersionTag.DEMO)
        if (norm.contains(" orchestral ") || norm.contains(" symphony ")) tags.add(VersionTag.ORCHESTRAL)
        if (norm.contains(" extended ")) tags.add(VersionTag.EXTENDED)
        if (norm.contains(" remaster ") || norm.contains(" remastered ")) tags.add(VersionTag.REMASTERED)
        return tags
    }

    fun dedupeKey(item: SpotifyTrackItem): String {
        val normTitle = normalizeText(cleanBaseTitle(item.title))
        val normArtist = normalizeText(item.primaryArtist)
        if (!item.spotifyId.isNullOrBlank()) {
            return "id:${item.spotifyId}"
        }
        if (!item.isrc.isNullOrBlank()) {
            return "isrc:${item.isrc.trim().uppercase()}"
        }
        return "meta:$normTitle|$normArtist"
    }

    private fun splitArtistSegment(raw: String): List<String> =
        raw.split(',', '&', ';', '/')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
}

/**
 * Local deterministic matching engine comparing Spotify track metadata against results from
 * [YouTubeMusicSearchAdapter]. Strictly prevents remixes/live/cover/karaoke versions from
 * auto-matching studio tracks and never silently substitutes an unrelated track.
 */
class TrackMatchingEngine(
    private val searchAdapter: YouTubeMusicSearchAdapter
) {
    suspend fun matchTrack(source: SpotifyTrackItem): TrackReviewItem {
        if (!source.isMatchable) {
            return TrackReviewItem(
                source = source,
                candidates = emptyList(),
                selectedCandidate = null,
                confidence = MatchConfidence.LOW
            )
        }

        val cleanTitle = TrackNormalizer.cleanBaseTitle(source.title).ifBlank { source.title }
        val pool = LinkedHashMap<String, Pair<Track, Boolean>>() // videoId -> (Track, fromIsrcSearch)

        // 1. Priority: ISRC search if present
        val isrc = source.isrc?.trim()?.takeIf { it.isNotEmpty() }
        if (isrc != null) {
            val isrcTracks = runCatching { searchAdapter.searchSongs(isrc) }.getOrDefault(emptyList())
            for (t in isrcTracks) {
                pool.putIfAbsent(t.id, t to true)
            }
        }

        // 2. Primary query: normalized title + primary artist
        val primaryQuery = listOf(cleanTitle, source.primaryArtist)
            .filter { it.isNotBlank() }
            .joinToString(" ")
        val primaryTracks = runCatching { searchAdapter.searchSongs(primaryQuery) }.getOrDefault(emptyList())
        for (t in primaryTracks) {
            pool.putIfAbsent(t.id, t to false)
        }

        var scored = scorePool(source, pool.values.toList())
        val topScore = scored.firstOrNull()?.score ?: 0.0

        // 3. Fallback query with full title or album if top confidence is not yet high
        if (topScore < HIGH_CONFIDENCE_THRESHOLD) {
            val fullQuery = listOf(source.title, source.primaryArtist)
                .filter { it.isNotBlank() }
                .joinToString(" ")
            if (!fullQuery.equals(primaryQuery, ignoreCase = true)) {
                val extra = runCatching { searchAdapter.searchSongs(fullQuery) }.getOrDefault(emptyList())
                for (t in extra) {
                    pool.putIfAbsent(t.id, t to false)
                }
            }
            if ((scorePool(source, pool.values.toList()).firstOrNull()?.score ?: 0.0) < HIGH_CONFIDENCE_THRESHOLD &&
                !source.albumName.isNullOrBlank()
            ) {
                val albumQuery = listOf(cleanTitle, source.primaryArtist, source.albumName)
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
                val albumExtra = runCatching { searchAdapter.searchSongs(albumQuery) }.getOrDefault(emptyList())
                for (t in albumExtra) {
                    pool.putIfAbsent(t.id, t to false)
                }
            }
            scored = scorePool(source, pool.values.toList())
        }

        val ranked = scored.take(MAX_CANDIDATES_KEPT)
        val best = ranked.firstOrNull()
        val chosen = if (best != null && best.confidence != MatchConfidence.LOW) best else null
        val confidence = best?.confidence ?: MatchConfidence.LOW

        return TrackReviewItem(
            source = source,
            candidates = ranked,
            selectedCandidate = chosen,
            confidence = confidence
        )
    }

    internal fun scoreCandidate(
        source: SpotifyTrackItem,
        candidate: Track,
        fromIsrcSearch: Boolean = false
    ): TrackMatchCandidate {
        val (srcTitleRaw, srcFeaturedInTitle) = TrackNormalizer.extractFeaturedArtists(source.title)
        val srcBaseTitle = TrackNormalizer.normalizeText(TrackNormalizer.stripNonVersionSuffixes(srcTitleRaw))
        val candBaseTitle = TrackNormalizer.normalizeText(TrackNormalizer.cleanBaseTitle(candidate.title))

        val titleSim = textSimilarity(srcBaseTitle, candBaseTitle)

        val srcPrimaryArtist = TrackNormalizer.normalizeText(source.primaryArtist)
        val candArtistNorm = TrackNormalizer.normalizeText(candidate.artist)
        val allSrcArtists = (listOf(source.primaryArtist) + source.additionalArtists + srcFeaturedInTitle)
            .map { TrackNormalizer.normalizeText(it) }
            .filter { it.isNotEmpty() }
            .distinct()

        val primaryArtistSim = if (srcPrimaryArtist.isEmpty() && candArtistNorm.isEmpty()) {
            0.5
        } else if (srcPrimaryArtist.isEmpty() || candArtistNorm.isEmpty()) {
            0.0
        } else if (candArtistNorm.contains(srcPrimaryArtist) || srcPrimaryArtist.contains(candArtistNorm)) {
            1.0
        } else {
            textSimilarity(srcPrimaryArtist, candArtistNorm)
        }

        val bestMultiArtistSim = if (allSrcArtists.isEmpty()) {
            primaryArtistSim
        } else {
            max(
                primaryArtistSim,
                allSrcArtists.count { a -> candArtistNorm.contains(a) }.toDouble() / allSrcArtists.size.toDouble()
            )
        }
        val artistSim = primaryArtistSim * 0.75 + bestMultiArtistSim * 0.25

        val srcTags = TrackNormalizer.extractVersionTags("${source.title} ${source.albumName.orEmpty()}")
            .filter { it.isStrict }
            .toSet()
        val candTags = TrackNormalizer.extractVersionTags("${candidate.title} ${candidate.album.orEmpty()}")
            .filter { it.isStrict }
            .toSet()
        val versionConflict = srcTags != candTags

        val hasAlbum = !source.albumName.isNullOrBlank() && !candidate.album.isNullOrBlank()
        val albumSim = if (hasAlbum) {
            textSimilarity(
                TrackNormalizer.normalizeText(TrackNormalizer.stripNonVersionSuffixes(source.albumName.orEmpty())),
                TrackNormalizer.normalizeText(TrackNormalizer.stripNonVersionSuffixes(candidate.album.orEmpty()))
            )
        } else {
            null
        }

        val srcSec = source.durationMs?.let { (it / 1000L).toInt() }?.takeIf { it > 0 }
        val candSec = candidate.durationSec?.takeIf { it > 0 }
        val durationSim = if (srcSec != null && candSec != null) {
            val diff = abs(srcSec - candSec)
            when {
                diff <= 3 -> 1.0
                diff <= 8 -> 0.85
                diff <= 15 -> 0.55
                diff <= 30 -> 0.20
                diff <= 45 -> 0.0
                else -> -0.25
            }
        } else {
            null
        }

        val notes = mutableListOf<String>()
        var wTitle = 0.44
        var wArtist = 0.32
        var wAlbum = if (albumSim != null) 0.08 else 0.0
        var wDur = if (durationSim != null) 0.16 else 0.0
        val totalW = wTitle + wArtist + wAlbum + wDur
        wTitle /= totalW
        wArtist /= totalW
        wAlbum /= totalW
        wDur /= totalW

        var score = titleSim * wTitle +
            artistSim * wArtist +
            (albumSim ?: 0.0) * wAlbum +
            (durationSim ?: 0.0) * wDur

        val verifiedByIsrc = fromIsrcSearch && !versionConflict && (titleSim >= 0.40 || primaryArtistSim >= 0.50)
        if (verifiedByIsrc) {
            score += 0.24
            notes.add("ISRC verified")
        } else if (!source.isrc.isNullOrBlank() && fromIsrcSearch) {
            notes.add("ISRC returned candidate")
        }

        if (versionConflict) {
            val severeConflict = (VersionTag.COVER in candTags && VersionTag.COVER !in srcTags) ||
                (VersionTag.KARAOKE in candTags && VersionTag.KARAOKE !in srcTags)
            score -= if (severeConflict) 0.58 else 0.45
            val label = (candTags - srcTags).ifEmpty { srcTags - candTags }.joinToString(", ") { it.name.lowercase() }
            notes.add("Version mismatch ($label)")
        }

        // Prevent unrelated songs from slipping into Medium confidence just from coincidence
        val unrelatedGuardFailed = titleSim < 0.32 || (primaryArtistSim < 0.25 && !verifiedByIsrc)
        if (unrelatedGuardFailed) {
            score = min(score, 0.40)
            notes.add("Title or artist mismatch")
        }

        if (durationSim != null && durationSim >= 0.85) {
            notes.add("Duration match")
        }
        if (albumSim != null && albumSim >= 0.75) {
            notes.add("Album match")
        }

        val clamped = score.coerceIn(0.0, 1.0)
        val confidence = when {
            unrelatedGuardFailed -> MatchConfidence.LOW
            versionConflict -> if (clamped >= 0.50) MatchConfidence.MEDIUM else MatchConfidence.LOW
            clamped >= HIGH_CONFIDENCE_THRESHOLD -> MatchConfidence.HIGH
            clamped >= MEDIUM_CONFIDENCE_THRESHOLD -> MatchConfidence.MEDIUM
            else -> MatchConfidence.LOW
        }

        return TrackMatchCandidate(
            videoId = candidate.id,
            title = candidate.title,
            artist = candidate.artist,
            album = candidate.album,
            durationSec = candidate.durationSec,
            thumbnailUrl = candidate.thumbnailUrl,
            explicit = candidate.explicit,
            score = clamped,
            confidence = confidence,
            matchedByIsrc = verifiedByIsrc,
            matchNotes = notes
        )
    }

    private fun scorePool(
        source: SpotifyTrackItem,
        candidates: List<Pair<Track, Boolean>>
    ): List<TrackMatchCandidate> = candidates
        .map { (track, isIsrc) -> scoreCandidate(source, track, isIsrc) }
        .sortedWith(
            compareByDescending<TrackMatchCandidate> { it.matchedByIsrc }
                .thenByDescending { it.score }
        )

    private fun textSimilarity(a: String, b: String): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        if (a == b) return 1.0
        val tokensA = a.split(' ').filter { it.isNotEmpty() }.toSet()
        val tokensB = b.split(' ').filter { it.isNotEmpty() }.toSet()
        val inter = tokensA.intersect(tokensB).size.toDouble()
        val union = tokensA.union(tokensB).size.toDouble()
        val jaccard = if (union > 0.0) inter / union else 0.0

        val maxLen = max(a.length, b.length)
        val lev = 1.0 - (levenshtein(a, b).toDouble() / maxLen.toDouble())
        val containsBoost = if ((a.contains(b) || b.contains(a)) && min(a.length, b.length) >= 4) 0.12 else 0.0
        return (jaccard * 0.55 + lev * 0.45 + containsBoost).coerceIn(0.0, 1.0)
    }

    private fun levenshtein(s: String, t: String): Int {
        if (s == t) return 0
        if (s.isEmpty()) return t.length
        if (t.isEmpty()) return s.length
        var prev = IntArray(t.length + 1) { it }
        var cur = IntArray(t.length + 1)
        for (i in 1..s.length) {
            cur[0] = i
            val sc = s[i - 1]
            for (j in 1..t.length) {
                val cost = if (sc == t[j - 1]) 0 else 1
                cur[j] = min(min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            val tmp = prev
            prev = cur
            cur = tmp
        }
        return prev[t.length]
    }

    companion object {
        const val HIGH_CONFIDENCE_THRESHOLD = 0.80
        const val MEDIUM_CONFIDENCE_THRESHOLD = 0.55
        private const val MAX_CANDIDATES_KEPT = 5
    }
}
