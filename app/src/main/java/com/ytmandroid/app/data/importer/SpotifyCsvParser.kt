package com.ytmandroid.app.data.importer

/**
 * RFC 4180 CSV parser tailored for Spotify CSV exports (e.g., Exportify) and user-created CSV files.
 * Keeps original row order via 0-based `playlistPosition` and gracefully flags missing titles.
 */
object SpotifyCsvParser {
    private val BOM = "\uFEFF"

    fun parse(csvContent: String): List<SpotifyTrackItem> {
        val cleaned = csvContent.removePrefix(BOM).trim()
        if (cleaned.isEmpty()) return emptyList()

        val rows = parseRows(cleaned)
        if (rows.size < 2) return emptyList()

        val headers = rows.first().map { normalizeHeader(it) }
        val titleIdx = findColumn(headers, listOf("track name", "title", "track", "song", "name"))
            ?: throw IllegalArgumentException("CSV must contain a Track Name / Title column.")
        val artistIdx = findColumn(headers, listOf("artist names", "artist name", "artists", "artist", "primary artist"))
            ?: throw IllegalArgumentException("CSV must contain an Artist Name(s) column.")
        val albumIdx = findColumn(headers, listOf("album name", "album", "release"))
        val durationMsIdx = findColumn(headers, listOf("track duration ms", "duration ms", "durationms"))
        val durationTextIdx = findColumn(headers, listOf("duration", "length"))
        val isrcIdx = findColumn(headers, listOf("isrc", "track isrc"))
        val explicitIdx = findColumn(headers, listOf("explicit", "is explicit"))
        val uriIdx = findColumn(headers, listOf("track uri", "spotify uri", "spotify id", "track id", "uri", "id"))

        val items = mutableListOf<SpotifyTrackItem>()
        for ((rowOffset, row) in rows.drop(1).withIndex()) {
            if (row.all { it.isBlank() }) continue
            val rawTitle = row.getOrNull(titleIdx)?.trim().orEmpty()
            val rawArtists = row.getOrNull(artistIdx)?.trim().orEmpty()
            val artists = splitArtists(rawArtists)
            val primaryArtist = artists.firstOrNull().orEmpty()
            val additionalArtists = if (artists.size > 1) artists.drop(1) else emptyList()
            val album = albumIdx?.let { row.getOrNull(it)?.trim()?.takeIf { v -> v.isNotEmpty() } }
            val durationMs = parseDurationMs(
                msField = durationMsIdx?.let { row.getOrNull(it) },
                textField = durationTextIdx?.let { row.getOrNull(it) }
            )
            val isrc = isrcIdx?.let { row.getOrNull(it)?.trim()?.takeIf { v -> v.isNotEmpty() } }
            val explicit = explicitIdx?.let { parseBoolean(row.getOrNull(it)) } ?: false
            val spotifyId = uriIdx?.let { extractSpotifyId(row.getOrNull(it)) }

            val availability = if (rawTitle.isBlank()) {
                SpotifyItemAvailability.UNAVAILABLE
            } else {
                SpotifyItemAvailability.AVAILABLE
            }

            items.add(
                SpotifyTrackItem(
                    playlistPosition = rowOffset,
                    spotifyId = spotifyId,
                    title = rawTitle.ifBlank { "Unavailable CSV row #${rowOffset + 1}" },
                    primaryArtist = primaryArtist,
                    additionalArtists = additionalArtists,
                    albumName = album,
                    durationMs = durationMs,
                    isrc = isrc,
                    explicit = explicit,
                    availability = availability,
                    unavailableReason = if (availability != SpotifyItemAvailability.AVAILABLE) "Missing track title in CSV" else null
                )
            )
        }
        return items
    }

    private fun parseRows(input: String): List<List<String>> {
        val result = mutableListOf<List<String>>()
        var currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < input.length) {
            val c = input[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < input.length && input[i + 1] == '"') {
                        field.append('"')
                        i += 2
                        continue
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(c)
                }
            } else {
                when (c) {
                    '"' -> inQuotes = true
                    ',' -> {
                        currentRow.add(field.toString())
                        field.clear()
                    }
                    '\r' -> {
                        if (i + 1 < input.length && input[i + 1] == '\n') i++
                        currentRow.add(field.toString())
                        field.clear()
                        result.add(currentRow)
                        currentRow = mutableListOf()
                    }
                    '\n' -> {
                        currentRow.add(field.toString())
                        field.clear()
                        result.add(currentRow)
                        currentRow = mutableListOf()
                    }
                    else -> field.append(c)
                }
            }
            i++
        }
        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString())
            result.add(currentRow)
        }
        return result
    }

    private fun normalizeHeader(raw: String): String =
        raw.trim()
            .lowercase()
            .replace("(", "")
            .replace(")", "")
            .replace("_", " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun findColumn(headers: List<String>, aliases: List<String>): Int? {
        for (alias in aliases) {
            val idx = headers.indexOf(alias)
            if (idx >= 0) return idx
        }
        return null
    }

    private fun splitArtists(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        val sep = when {
            raw.contains(';') -> ';'
            raw.contains(" / ") -> '/'
            else -> ','
        }
        return raw.split(sep).map { it.trim() }.filter { it.isNotEmpty() }
    }

    private fun parseDurationMs(msField: String?, textField: String?): Long? {
        val rawMs = msField?.trim()?.toLongOrNull()
        if (rawMs != null && rawMs > 0L) return rawMs
        val txt = (textField?.trim()?.takeIf { it.isNotEmpty() }
            ?: msField?.trim()?.takeIf { it.isNotEmpty() }) ?: return null
        txt.toLongOrNull()?.let { numeric ->
            return if (numeric > 1000L) numeric else numeric * 1000L
        }
        val parts = txt.split(':').mapNotNull { it.trim().toLongOrNull() }
        return when (parts.size) {
            2 -> (parts[0] * 60L + parts[1]) * 1000L
            3 -> (parts[0] * 3600L + parts[1] * 60L + parts[2]) * 1000L
            else -> null
        }
    }

    private fun parseBoolean(raw: String?): Boolean {
        val v = raw?.trim()?.lowercase().orEmpty()
        return v == "true" || v == "1" || v == "yes"
    }

    private fun extractSpotifyId(raw: String?): String? {
        val v = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (v.startsWith("spotify:track:", ignoreCase = true)) {
            return v.substringAfter("spotify:track:").trim().takeIf { it.isNotEmpty() }
        }
        if (v.contains("/track/")) {
            return v.substringAfter("/track/").substringBefore('?').substringBefore('/').trim().takeIf { it.isNotEmpty() }
        }
        return v
    }
}
