package com.ytmandroid.app.data.importer

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Pure mapper converting official Spotify Web API playlist track items into normalized [SpotifyTrackItem]s.
 * Handles unavailable tracks, null track entries, podcast episodes, and local files safely.
 */
object SpotifyTrackMapper {
    fun mapPlaylistEntry(entry: JsonObject, playlistPosition: Int): SpotifyTrackItem {
        val isLocal = entry.bool("is_local") == true
        val trackElem = entry["track"]
        if (trackElem == null || trackElem is JsonNull) {
            return SpotifyTrackItem(
                playlistPosition = playlistPosition,
                spotifyId = null,
                title = "Unavailable track #${playlistPosition + 1}",
                primaryArtist = "",
                availability = SpotifyItemAvailability.NULL_TRACK,
                unavailableReason = "Track metadata removed or null in Spotify playlist"
            )
        }
        val trackObj = trackElem as? JsonObject
            ?: return SpotifyTrackItem(
                playlistPosition = playlistPosition,
                spotifyId = null,
                title = "Unavailable track #${playlistPosition + 1}",
                primaryArtist = "",
                availability = SpotifyItemAvailability.NULL_TRACK,
                unavailableReason = "Unrecognized Spotify playlist item"
            )

        val itemType = trackObj.str("type").orEmpty().lowercase()
        val rawTitle = trackObj.str("name")?.trim().orEmpty()
        val trackId = trackObj.str("id")?.takeIf { it.isNotBlank() }
        val durationMs = trackObj.long("duration_ms")?.takeIf { it > 0L }
        val explicit = trackObj.bool("explicit") == true

        if (isLocal || trackObj.bool("is_local") == true) {
            val localArtists = extractArtists(trackObj)
            return SpotifyTrackItem(
                playlistPosition = playlistPosition,
                spotifyId = trackId,
                title = rawTitle.ifBlank { "Local file #${playlistPosition + 1}" },
                primaryArtist = localArtists.firstOrNull().orEmpty(),
                additionalArtists = if (localArtists.size > 1) localArtists.drop(1) else emptyList(),
                albumName = trackObj.obj("album")?.str("name")?.takeIf { it.isNotBlank() },
                durationMs = durationMs,
                explicit = explicit,
                availability = SpotifyItemAvailability.LOCAL_FILE,
                unavailableReason = "Spotify local files are stored only on your originating device"
            )
        }

        if (itemType == "episode") {
            val showName = trackObj.obj("show")?.str("name").orEmpty()
            return SpotifyTrackItem(
                playlistPosition = playlistPosition,
                spotifyId = trackId,
                title = rawTitle.ifBlank { "Podcast episode #${playlistPosition + 1}" },
                primaryArtist = showName,
                durationMs = durationMs,
                explicit = explicit,
                availability = SpotifyItemAvailability.EPISODE,
                unavailableReason = "Podcast episodes cannot be matched as music tracks automatically"
            )
        }

        val artists = extractArtists(trackObj)
        val primaryArtist = artists.firstOrNull().orEmpty()
        val additionalArtists = if (artists.size > 1) artists.drop(1) else emptyList()
        val albumName = trackObj.obj("album")?.str("name")?.trim()?.takeIf { it.isNotEmpty() }
        val isrc = trackObj.obj("external_ids")?.str("isrc")?.trim()?.takeIf { it.isNotEmpty() }
        val explicitlyBlocked = trackObj.bool("is_playable") == false

        val availability = when {
            rawTitle.isBlank() -> SpotifyItemAvailability.UNAVAILABLE
            explicitlyBlocked -> SpotifyItemAvailability.UNAVAILABLE
            else -> SpotifyItemAvailability.AVAILABLE
        }
        val reason = when (availability) {
            SpotifyItemAvailability.UNAVAILABLE ->
                if (explicitlyBlocked) "Track marked unavailable in Spotify market" else "Missing track title"
            else -> null
        }

        return SpotifyTrackItem(
            playlistPosition = playlistPosition,
            spotifyId = trackId,
            title = rawTitle.ifBlank { "Unavailable track #${playlistPosition + 1}" },
            primaryArtist = primaryArtist,
            additionalArtists = additionalArtists,
            albumName = albumName,
            durationMs = durationMs,
            isrc = isrc,
            explicit = explicit,
            availability = availability,
            unavailableReason = reason
        )
    }

    private fun extractArtists(trackObj: JsonObject): List<String> {
        val arr = trackObj["artists"] as? JsonArray ?: return emptyList()
        return arr.mapNotNull { el ->
            (el as? JsonObject)?.str("name")?.trim()?.takeIf { it.isNotEmpty() }
        }
    }

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.bool(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.content?.toBooleanStrictOrNull()

    private fun JsonObject.long(key: String): Long? =
        (this[key] as? JsonPrimitive)?.content?.toLongOrNull()
}
