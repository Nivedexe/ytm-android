package com.ytmandroid.app.data.importer

import java.net.URI

/**
 * Parses and validates official Spotify playlist URLs and URIs.
 *
 * Supported formats:
 * - https://open.spotify.com/playlist/{id}
 * - https://open.spotify.com/intl-xx/playlist/{id}?si=...
 * - http://open.spotify.com/playlist/{id}
 * - spotify:playlist:{id}
 * - spotify:user:{user}:playlist:{id}
 */
object SpotifyUrlParser {
    private val ID_REGEX = Regex("^[A-Za-z0-9]{10,40}$")
    private val NON_PLAYLIST_TYPES = setOf("track", "album", "artist", "episode", "show", "user")

    fun parsePlaylistId(input: String): Result<String> {
        val raw = input.trim()
        if (raw.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter a Spotify playlist link or URI."))
        }

        if (raw.startsWith("spotify:", ignoreCase = true)) {
            val parts = raw.split(':').filter { it.isNotEmpty() }
            if (parts.size == 3 && parts[1].equals("playlist", ignoreCase = true)) {
                val id = parts[2].trim()
                return validateId(id)
            }
            if (parts.size == 5 &&
                parts[1].equals("user", ignoreCase = true) &&
                parts[3].equals("playlist", ignoreCase = true)
            ) {
                val id = parts[4].trim()
                return validateId(id)
            }
            return Result.failure(IllegalArgumentException("That Spotify URI is not a playlist URI."))
        }

        val uri = runCatching { URI(raw) }.getOrNull()
            ?: return Result.failure(IllegalArgumentException("Invalid Spotify playlist URL."))
        val scheme = uri.scheme?.lowercase().orEmpty()
        if (scheme != "https" && scheme != "http") {
            return Result.failure(IllegalArgumentException("Unsupported URL scheme. Paste an open.spotify.com playlist link."))
        }
        val host = uri.host?.lowercase().orEmpty()
        if (host != "open.spotify.com" && host != "play.spotify.com") {
            return Result.failure(IllegalArgumentException("URL must point to open.spotify.com."))
        }

        val segments = uri.path.orEmpty().split('/').filter { it.isNotBlank() }
        val normalized = if (segments.firstOrNull()?.startsWith("intl-", ignoreCase = true) == true) {
            segments.drop(1)
        } else {
            segments
        }

        if (normalized.size >= 2 && normalized[0].equals("playlist", ignoreCase = true)) {
            val id = normalized[1].trim()
            return validateId(id)
        }

        // Legacy /user/{id}/playlist/{playlistId} URLs
        if (normalized.size >= 4 &&
            normalized[0].equals("user", ignoreCase = true) &&
            normalized[2].equals("playlist", ignoreCase = true)
        ) {
            val id = normalized[3].trim()
            return validateId(id)
        }

        val kind = normalized.firstOrNull()?.lowercase()
        if (kind != null && kind in NON_PLAYLIST_TYPES) {
            return Result.failure(
                IllegalArgumentException("That link is a Spotify $kind, not a playlist.")
            )
        }

        return Result.failure(IllegalArgumentException("Could not find a Spotify playlist ID in that URL."))
    }

    private fun validateId(id: String): Result<String> {
        if (!ID_REGEX.matches(id)) {
            return Result.failure(IllegalArgumentException("Invalid Spotify playlist ID format."))
        }
        return Result.success(id)
    }
}
