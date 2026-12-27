package com.ytmandroid.app.data.lyrics

import com.ytmandroid.app.data.api.InnerTubeClient
import com.ytmandroid.app.data.model.Track
import com.ytmandroid.app.data.settings.LyricsSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import java.util.Collections
import kotlin.math.abs

data class LyricsWord(
    val startMs: Long,
    val endMs: Long,
    val text: String
)

data class LyricsLine(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val romanized: String? = null,
    val translated: String? = null,
    val words: List<LyricsWord> = emptyList()
)

data class LyricsData(
    val sourceName: String,
    val isSynced: Boolean,
    val lines: List<LyricsLine>
) {
    fun toLrcString(): String {
        return lines.joinToString("\n") { line ->
            if (isSynced && line.startMs >= 0L) {
                val mins = line.startMs / 60_000L
                val secs = (line.startMs % 60_000L) / 1000L
                val hundredths = (line.startMs % 1000L) / 10L
                "[%02d:%02d.%02d]%s".format(mins, secs, hundredths, line.text)
            } else {
                line.text
            }
        }
    }

    fun toPlainString(): String = lines.joinToString("\n") { it.text }
}

object LyricsClient {
    private const val UNISON_URL = "https://unison.betterlyrics.org/lyrics"
    private const val LRCLIB_URL = "https://lrclib.net/api/search"
    private const val LYRICS_UA = "ytm-android/6.1 (https://github.com/Nivedexe/ytm-android)"

    private val json = Json { ignoreUnknownKeys = true }
    private val cache: MutableMap<String, LyricsData> = Collections.synchronizedMap(
        object : LinkedHashMap<String, LyricsData>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, LyricsData>?): Boolean {
                return size > 64
            }
        }
    )

    fun clearCache() {
        cache.clear()
    }

    suspend fun fetchLyrics(
        track: Track,
        source: LyricsSource,
        wantRomanization: Boolean = false,
        wantTranslation: Boolean = false,
        targetLang: String = "en"
    ): LyricsData? {
        val baseKey = "${track.id}_${source.name}"
        val fullKey = "${baseKey}_${wantRomanization}_${wantTranslation}_$targetLang"
        cache[fullKey]?.let { return it }

        val base = cache[baseKey] ?: run {
            val durationMs = (track.durationSec ?: 0) * 1000L
            val providers: List<suspend () -> LyricsData?> = when (source) {
                LyricsSource.AUTO -> listOf(
                    { fetchUnison(track, durationMs) },
                    { fetchLrclib(track, durationMs) },
                    { fetchYoutube(track) }
                )
                LyricsSource.UNISON -> listOf { fetchUnison(track, durationMs) }
                LyricsSource.LRCLIB -> listOf { fetchLrclib(track, durationMs) }
                LyricsSource.YOUTUBE -> listOf { fetchYoutube(track) }
            }

            var resolved: LyricsData? = null
            for (provider in providers) {
                val found = runCatching { provider() }.getOrNull()
                if (found != null && found.lines.isNotEmpty()) {
                    resolved = found
                    break
                }
            }
            resolved?.also { cache[baseKey] = it }
        } ?: return null

        if (!wantRomanization && !wantTranslation) {
            return base
        }

        val enriched = runCatching {
            enrichLyrics(base, wantRomanization, wantTranslation, targetLang)
        }.getOrDefault(base)
        cache[fullKey] = enriched
        return enriched
    }

    private suspend fun enrichLyrics(
        data: LyricsData,
        wantRomanization: Boolean,
        wantTranslation: Boolean,
        targetLang: String
    ): LyricsData = withContext(Dispatchers.IO) {
        val uniqueLines = data.lines.map { it.text.trim() }
            .filter { it.isNotEmpty() && it != "♪" }
            .distinct()
        if (uniqueLines.isEmpty()) return@withContext data

        val transMap = HashMap<String, String>()
        val romanMap = HashMap<String, String>()

        val chunked = uniqueLines.chunked(24)
        for (chunk in chunked) {
            val joined = chunk.joinToString("\n")
            val (tLines, rLines) = googleTranslateBatch(joined, targetLang, wantTranslation, wantRomanization)
            if (wantTranslation && tLines.size == chunk.size) {
                for (i in chunk.indices) {
                    val tr = tLines[i].trim()
                    if (tr.isNotEmpty() && !tr.equals(chunk[i], ignoreCase = true)) {
                        transMap[chunk[i]] = tr
                    }
                }
            }
            if (wantRomanization && rLines.size == chunk.size) {
                for (i in chunk.indices) {
                    val rm = rLines[i].trim()
                    if (rm.isNotEmpty() && hasNonLatin(chunk[i]) && !rm.equals(chunk[i], ignoreCase = true)) {
                        romanMap[chunk[i]] = rm
                    }
                }
            }
        }

        data.copy(
            lines = data.lines.map { line ->
                val key = line.text.trim()
                line.copy(
                    romanized = if (wantRomanization) romanMap[key] else null,
                    translated = if (wantTranslation) transMap[key] else null
                )
            }
        )
    }

    private fun googleTranslateBatch(
        text: String,
        targetLang: String,
        wantTranslation: Boolean,
        wantRomanization: Boolean
    ): Pair<List<String>, List<String>> {
        val endpoints = listOf(
            "https://translate.googleapis.com/translate_a/single" to "gtx",
            "https://clients5.google.com/translate_a/single" to "dict-chrome-ex"
        )
        for ((base, client) in endpoints) {
            val res = runCatching {
                val urlBuilder = base.toHttpUrl().newBuilder()
                    .addQueryParameter("client", client)
                    .addQueryParameter("sl", "auto")
                    .addQueryParameter("tl", targetLang)
                    .addQueryParameter("q", text)
                if (wantTranslation) urlBuilder.addQueryParameter("dt", "t")
                if (wantRomanization) urlBuilder.addQueryParameter("dt", "rm")

                val req = Request.Builder()
                    .url(urlBuilder.build())
                    .header("User-Agent", InnerTubeClient.WEB_UA)
                    .get()
                    .build()

                InnerTubeClient.httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body?.string().orEmpty()
                    val arr = json.parseToJsonElement(body) as? JsonArray ?: return@use null
                    val sentences = arr.getOrNull(0) as? JsonArray ?: return@use null
                    val transBuilder = StringBuilder()
                    val romanBuilder = StringBuilder()
                    for (elem in sentences) {
                        val row = elem as? JsonArray ?: continue
                        val trPart = (row.getOrNull(0) as? JsonPrimitive)?.contentOrNull
                        val rmPart = (row.getOrNull(3) as? JsonPrimitive)?.contentOrNull
                        if (trPart != null) transBuilder.append(trPart)
                        if (rmPart != null) romanBuilder.append(rmPart)
                    }
                    val tList = transBuilder.toString().lines().filter { it.isNotEmpty() }
                    val rList = romanBuilder.toString().lines().filter { it.isNotEmpty() }
                    tList to rList
                }
            }.getOrNull()
            if (res != null && (res.first.isNotEmpty() || res.second.isNotEmpty())) {
                return res
            }
        }
        return emptyList<String>() to emptyList()
    }

    private fun hasNonLatin(s: String): Boolean {
        return s.any { ch -> ch.code > 0x024F && ch.isLetter() }
    }

    private suspend fun fetchUnison(track: Track, durationMs: Long): LyricsData? = withContext(Dispatchers.IO) {
        val urlBuilder = UNISON_URL.toHttpUrl().newBuilder()
            .addQueryParameter("v", track.id)
            .addQueryParameter("song", cleanTrackTitle(track.title))
            .addQueryParameter("artist", mainArtist(track.artist))
            .addQueryParameter("duration", (track.durationSec ?: 0).toString())
        track.album?.takeIf { it.isNotBlank() }?.let { urlBuilder.addQueryParameter("album", it) }

        val req = Request.Builder()
            .url(urlBuilder.build())
            .header("User-Agent", LYRICS_UA)
            .get()
            .build()

        InnerTubeClient.httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@withContext null
            val body = resp.body?.string().orEmpty()
            val root = json.parseToJsonElement(body) as? JsonObject ?: return@withContext null
            val data = root["data"] as? JsonObject ?: return@withContext null
            val format = (data["format"] as? JsonPrimitive)?.contentOrNull ?: return@withContext null
            val text = (data["lyrics"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: return@withContext null
            when (format) {
                "ttml" -> {
                    val lines = parseTtml(text, durationMs)
                    if (lines.isEmpty()) null else LyricsData("Unison", true, lines)
                }
                "lrc" -> {
                    val lines = parseLrc(text, durationMs)
                    if (lines.isEmpty()) null else LyricsData("Unison", true, lines)
                }
                "plain" -> {
                    val lines = parsePlain(text)
                    if (lines.isEmpty()) null else LyricsData("Unison", false, lines)
                }
                else -> null
            }
        }
    }

    private suspend fun fetchLrclib(track: Track, durationMs: Long): LyricsData? = withContext(Dispatchers.IO) {
        val title = cleanTrackTitle(track.title)
        val artist = mainArtist(track.artist)
        if (title.isBlank() || artist.isBlank()) return@withContext null

        val url = LRCLIB_URL.toHttpUrl().newBuilder()
            .addQueryParameter("track_name", title)
            .addQueryParameter("artist_name", artist)
            .build()

        val req = Request.Builder()
            .url(url)
            .header("User-Agent", LYRICS_UA)
            .get()
            .build()

        InnerTubeClient.httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@withContext null
            val body = resp.body?.string().orEmpty()
            val hits = json.parseToJsonElement(body) as? JsonArray ?: return@withContext null
            val candidates = hits.mapNotNull { it as? JsonObject }
                .filter { (it["instrumental"] as? JsonPrimitive)?.booleanOrNull != true }
                .filter { obj ->
                    if (durationMs <= 0L) true
                    else {
                        val hitSec = (obj["duration"] as? JsonPrimitive)?.doubleOrNull ?: return@filter false
                        abs((hitSec * 1000.0).toLong() - durationMs) <= 4000L
                    }
                }
            val best = candidates.minByOrNull { obj ->
                val hasSynced = !((obj["syncedLyrics"] as? JsonPrimitive)?.contentOrNull.isNullOrBlank())
                val diff = (obj["duration"] as? JsonPrimitive)?.doubleOrNull?.let {
                    if (durationMs > 0L) abs((it * 1000.0).toLong() - durationMs) else 0L
                } ?: 10_000L
                (if (hasSynced) 0L else 100_000L) + diff
            } ?: return@withContext null

            val synced = (best["syncedLyrics"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
            if (synced != null) {
                val lines = parseLrc(synced, durationMs)
                if (lines.isNotEmpty()) return@withContext LyricsData("LRCLib", true, lines)
            }
            val plain = (best["plainLyrics"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
            if (plain != null) {
                val lines = parsePlain(plain)
                if (lines.isNotEmpty()) return@withContext LyricsData("LRCLib", false, lines)
            }
            null
        }
    }

    private suspend fun fetchYoutube(track: Track): LyricsData? {
        val text = InnerTubeClient.fetchYoutubePlainLyrics(track.id) ?: return null
        val lines = parsePlain(text)
        return if (lines.isEmpty()) null else LyricsData("YouTube Music", false, lines)
    }

    fun cleanTrackTitle(title: String): String {
        var s = title.trim()
        s = s.replace(Regex("\\s*[\\(\\[](?:feat\\.?|ft\\.?|featuring|official\\s+(?:music\\s+)?video|official\\s+audio|lyrics?|audio|hd|4k)[^\\)\\]]*[\\)\\]]", RegexOption.IGNORE_CASE), "")
        val dashIdx = s.indexOf(" - ")
        if (dashIdx > 0) {
            val tail = s.substring(dashIdx + 3).lowercase()
            if (tail.contains("remaster") || tail.contains("live") || tail.contains("official")) {
                s = s.substring(0, dashIdx)
            }
        }
        return s.trim().ifEmpty { title.trim() }
    }

    private fun mainArtist(artist: String): String {
        return artist.split(',', '&', '×').firstOrNull()?.trim().orEmpty()
    }

    fun parseLrc(lrcText: String, songDurationMs: Long = 0L): List<LyricsLine> {
        val tagRegex = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?\\]")
        val parsed = mutableListOf<Pair<Long, String>>()

        for (rawLine in lrcText.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            val matches = tagRegex.findAll(line).toList()
            if (matches.isEmpty()) continue

            val text = line.replace(tagRegex, "").trim()
            if (text.isEmpty()) continue

            for (m in matches) {
                val min = m.groupValues[1].toLongOrNull() ?: continue
                val sec = m.groupValues[2].toLongOrNull() ?: continue
                val fracRaw = m.groupValues[3]
                val ms = when (fracRaw.length) {
                    0 -> 0L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fracRaw.take(3).toLongOrNull() ?: 0L
                }
                val startMs = (min * 60_000L) + (sec * 1000L) + ms
                parsed.add(startMs to text)
            }
        }

        if (parsed.isEmpty()) return emptyList()
        parsed.sortBy { it.first }
        return parsed.mapIndexed { idx, (start, text) ->
            val nextStart = parsed.getOrNull(idx + 1)?.first
            val end = nextStart ?: if (songDurationMs > start) songDurationMs else (start + 5000L)
            LyricsLine(startMs = start, endMs = end.coerceAtLeast(start), text = text)
        }
    }

    fun parseTtml(ttmlXml: String, songDurationMs: Long = 0L): List<LyricsLine> {
        val pRegex = Regex("<p\\b([^>]*)>(.*?)</p>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val spanRegex = Regex("<span\\b([^>]*)>(.*?)</span>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val beginRegex = Regex("\\bbegin\\s*=\\s*\"([^\"]+)\"", RegexOption.IGNORE_CASE)
        val endRegex = Regex("\\bend\\s*=\\s*\"([^\"]+)\"", RegexOption.IGNORE_CASE)
        val tagStripRegex = Regex("<[^>]+>")

        val rawLines = mutableListOf<LyricsLine>()
        for (match in pRegex.findAll(ttmlXml)) {
            val attrs = match.groupValues[1]
            val inner = match.groupValues[2]
            val beginStr = beginRegex.find(attrs)?.groupValues?.get(1) ?: continue
            val startMs = parseTtmlTimestamp(beginStr) ?: continue
            val endMs = endRegex.find(attrs)?.groupValues?.get(1)?.let { parseTtmlTimestamp(it) } ?: -1L

            val words = mutableListOf<LyricsWord>()
            for (sp in spanRegex.findAll(inner)) {
                val spAttrs = sp.groupValues[1]
                val spInner = decodeXmlEntities(sp.groupValues[2].replace(tagStripRegex, ""))
                    .replace(Regex("\\s+"), " ")
                    .trim()
                if (spInner.isEmpty()) continue
                val wStart = beginRegex.find(spAttrs)?.groupValues?.get(1)?.let { parseTtmlTimestamp(it) }
                val wEnd = endRegex.find(spAttrs)?.groupValues?.get(1)?.let { parseTtmlTimestamp(it) }
                if (wStart != null && wEnd != null && wEnd >= wStart) {
                    words.add(LyricsWord(wStart, wEnd, spInner))
                }
            }

            val cleanText = decodeXmlEntities(inner.replace(tagStripRegex, " "))
                .replace(Regex("\\s+"), " ")
                .trim()
            if (cleanText.isNotEmpty()) {
                rawLines.add(
                    LyricsLine(
                        startMs = startMs,
                        endMs = endMs,
                        text = cleanText,
                        words = words
                    )
                )
            }
        }

        if (rawLines.isEmpty()) return emptyList()
        rawLines.sortBy { it.startMs }
        return rawLines.mapIndexed { idx, item ->
            val resolvedEnd = if (item.endMs >= item.startMs) {
                item.endMs
            } else {
                rawLines.getOrNull(idx + 1)?.startMs
                    ?: if (songDurationMs > item.startMs) songDurationMs else item.startMs + 5000L
            }
            item.copy(endMs = resolvedEnd)
        }
    }

    private fun parseTtmlTimestamp(ts: String): Long? {
        val trimmed = ts.trim()
        if (trimmed.endsWith("s", ignoreCase = true) && !trimmed.contains(":")) {
            val sec = trimmed.dropLast(1).toDoubleOrNull() ?: return null
            return (sec * 1000.0).toLong()
        }
        val parts = trimmed.split(':')
        return when (parts.size) {
            2 -> {
                val m = parts[0].toLongOrNull() ?: return null
                val s = parts[1].toDoubleOrNull() ?: return null
                (m * 60_000L) + (s * 1000.0).toLong()
            }
            3 -> {
                val h = parts[0].toLongOrNull() ?: return null
                val m = parts[1].toLongOrNull() ?: return null
                val s = parts[2].toDoubleOrNull() ?: return null
                (h * 3_600_000L) + (m * 60_000L) + (s * 1000.0).toLong()
            }
            else -> null
        }
    }

    private fun decodeXmlEntities(s: String): String {
        return s.replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
    }

    fun parsePlain(plainText: String): List<LyricsLine> {
        return plainText.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { LyricsLine(startMs = -1L, endMs = -1L, text = it) }
    }
}
