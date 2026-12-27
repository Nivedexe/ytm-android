package com.ytmandroid.app.data.importer

import com.ytmandroid.app.data.model.Track
import kotlinx.serialization.Serializable
import java.io.IOException

@Serializable
data class SpotifyTokenData(
    val accessToken: String,
    val refreshToken: String? = null,
    val expiresAtEpochMs: Long,
    val scope: String = "",
    val tokenType: String = "Bearer"
) {
    fun isExpired(nowMs: Long = System.currentTimeMillis(), skewMs: Long = 60_000L): Boolean =
        accessToken.isBlank() || (nowMs + skewMs) >= expiresAtEpochMs
}

@Serializable
data class SpotifyUserProfile(
    val id: String,
    val displayName: String,
    val imageUrl: String? = null
)

@Serializable
data class SpotifyPlaylistSummary(
    val id: String,
    val name: String,
    val ownerName: String,
    val trackCount: Int,
    val description: String = "",
    val imageUrl: String? = null,
    val isPublic: Boolean? = null,
    val collaborative: Boolean = false,
    val snapshotId: String? = null
)

@Serializable
enum class SpotifyItemAvailability {
    AVAILABLE,
    LOCAL_FILE,
    EPISODE,
    NULL_TRACK,
    UNAVAILABLE
}

@Serializable
data class SpotifyTrackItem(
    val playlistPosition: Int,
    val spotifyId: String?,
    val title: String,
    val primaryArtist: String,
    val additionalArtists: List<String> = emptyList(),
    val albumName: String? = null,
    val durationMs: Long? = null,
    val isrc: String? = null,
    val explicit: Boolean = false,
    val availability: SpotifyItemAvailability = SpotifyItemAvailability.AVAILABLE,
    val unavailableReason: String? = null
) {
    val allArtistsLabel: String
        get() = (listOf(primaryArtist) + additionalArtists)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(", ")

    val isMatchable: Boolean
        get() = availability == SpotifyItemAvailability.AVAILABLE && title.isNotBlank()
}

@Serializable
enum class MatchConfidence {
    HIGH,
    MEDIUM,
    LOW
}

@Serializable
data class TrackMatchCandidate(
    val videoId: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationSec: Int? = null,
    val thumbnailUrl: String? = null,
    val explicit: Boolean = false,
    val score: Double,
    val confidence: MatchConfidence,
    val matchedByIsrc: Boolean = false,
    val matchNotes: List<String> = emptyList()
) {
    fun toTrack(): Track = Track(
        id = videoId,
        title = title,
        artist = artist,
        album = album,
        durationSec = durationSec,
        thumbnailUrl = thumbnailUrl,
        explicit = explicit
    )
}

@Serializable
data class TrackReviewItem(
    val source: SpotifyTrackItem,
    val candidates: List<TrackMatchCandidate> = emptyList(),
    val selectedCandidate: TrackMatchCandidate? = null,
    val confidence: MatchConfidence = MatchConfidence.LOW,
    val skipped: Boolean = false,
    val isDuplicate: Boolean = false,
    val duplicateOfPosition: Int? = null,
    val manuallySelected: Boolean = false
) {
    val willImport: Boolean
        get() = !skipped && source.isMatchable && selectedCandidate != null
}

@Serializable
enum class ImportStage {
    IDLE,
    FETCHING_SOURCE,
    MATCHING,
    REVIEW,
    CREATING_PLAYLIST,
    COMPLETED,
    FAILED,
    CANCELLED
}

@Serializable
enum class ImportSourceType {
    SPOTIFY_ACCOUNT,
    SPOTIFY_URL,
    CSV
}

@Serializable
data class PlaylistImportDraft(
    val draftId: String,
    val sourceType: ImportSourceType,
    val sourcePlaylistId: String?,
    val sourceName: String,
    val targetName: String,
    val ownerName: String = "",
    val sourceTrackCount: Int = 0,
    val items: List<TrackReviewItem> = emptyList(),
    val keepDuplicates: Boolean = false,
    val createdYtmPlaylistId: String? = null,
    val addedSourcePositions: Set<Int> = emptySet(),
    val failedSourcePositions: Set<Int> = emptySet(),
    val duplicateWarning: String? = null,
    val lastError: String? = null
) {
    val totalCount: Int
        get() = items.size

    val matchedHighCount: Int
        get() = items.count { it.source.isMatchable && it.selectedCandidate != null && it.confidence == MatchConfidence.HIGH && !it.skipped }

    val needsReviewCount: Int
        get() = items.count {
            it.source.isMatchable && !it.skipped && (it.confidence != MatchConfidence.HIGH || it.selectedCandidate == null)
        }

    val unavailableCount: Int
        get() = items.count { !it.source.isMatchable }

    val duplicateCount: Int
        get() = items.count { it.isDuplicate }

    fun selectedToImportItems(): List<TrackReviewItem> =
        items.filter { item ->
            item.source.isMatchable &&
                !item.skipped &&
                item.selectedCandidate != null &&
                (keepDuplicates || !item.isDuplicate)
        }.sortedBy { it.source.playlistPosition }
}

@Serializable
data class CompletedImportRecord(
    val sourceKey: String,
    val sourceName: String,
    val ytmPlaylistId: String,
    val ytmPlaylistName: String,
    val importedAtMs: Long,
    val addedCount: Int,
    val skippedCount: Int
)

@Serializable
data class PersistedImportState(
    val activeDrafts: List<PlaylistImportDraft> = emptyList(),
    val activeDraftIndex: Int = 0,
    val stage: ImportStage = ImportStage.IDLE,
    val completedImports: List<CompletedImportRecord> = emptyList()
)

sealed class SpotifyApiException(
    message: String,
    cause: Throwable? = null
) : IOException(message, cause) {
    class NotAuthenticated(
        message: String = "Connect your Spotify account to access Spotify playlists."
    ) : SpotifyApiException(message)

    class TokenExpired(
        message: String = "Your Spotify session expired. Please reconnect your Spotify account."
    ) : SpotifyApiException(message)

    class AccessDenied(
        val playlistId: String?,
        val statusCode: Int,
        message: String
    ) : SpotifyApiException(message)

    class RateLimited(
        val retryAfterSec: Long?,
        message: String = "Spotify API rate limit reached. Please try again shortly."
    ) : SpotifyApiException(message)

    class InvalidRequest(message: String) : SpotifyApiException(message)

    class NetworkFailure(
        message: String,
        cause: Throwable? = null
    ) : SpotifyApiException(message, cause)
}
