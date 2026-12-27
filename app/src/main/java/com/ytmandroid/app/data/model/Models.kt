package com.ytmandroid.app.data.model

import kotlinx.serialization.Serializable

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationSec: Int? = null,
    val thumbnailUrl: String? = null,
    val explicit: Boolean = false
)

sealed interface BrowseTarget {
    data class Song(val track: Track) : BrowseTarget
    data class Album(val browseId: String) : BrowseTarget
    data class Playlist(val playlistId: String) : BrowseTarget
    data class Artist(val channelId: String) : BrowseTarget
    data class Explore(val browseId: String, val title: String, val params: String? = null) : BrowseTarget
}

data class CardItem(
    val title: String,
    val subtitle: String,
    val thumbnailUrl: String?,
    val target: BrowseTarget,
    val isRound: Boolean = false
)

data class Shelf(
    val title: String,
    val strapline: String? = null,
    val songs: List<Track> = emptyList(),
    val cards: List<CardItem> = emptyList()
)

data class Chip(
    val title: String,
    val params: String?,
    val selected: Boolean
)

data class HomePage(
    val chips: List<Chip>,
    val shelves: List<Shelf>,
    val continuation: String? = null
)

enum class SearchFilter(val label: String, val params: String) {
    SONGS("Songs", "EgWKAQIIAWoQEAMQBBAJEAoQBRAREBAQFQ%3D%3D"),
    VIDEOS("Videos", "EgWKAQIQAWoQEAMQBBAJEAoQBRAREBAQFQ%3D%3D"),
    ALBUMS("Albums", "EgWKAQIYAWoQEAMQBBAJEAoQBRAREBAQFQ%3D%3D"),
    PLAYLISTS("Playlists", "EgeKAQQoADgBahIQAxAEEAkQDhAKEAUQERAQEBU%3D"),
    ARTISTS("Artists", "EgWKAQIgAWoQEAMQBBAJEAoQBRAREBAQFQ%3D%3D")
}

data class SearchResult(
    val tracks: List<Track> = emptyList(),
    val cards: List<CardItem> = emptyList(),
    val continuation: String? = null
)

data class CollectionPage(
    val id: String,
    val title: String,
    val subtitle: String,
    val thumbnailUrl: String?,
    val isAlbum: Boolean,
    val tracks: List<Track>
)

data class ArtistPage(
    val id: String,
    val name: String,
    val description: String?,
    val thumbnailUrl: String?,
    val subscribersText: String? = null,
    val monthlyAudienceText: String? = null,
    val topSongs: List<Track>,
    val shelves: List<Shelf>
)

data class ExplorePage(
    val title: String,
    val shelves: List<Shelf>
)

enum class SongRating {
    LIKE,
    DISLIKE,
    INDIFFERENT
}

data class SongComment(
    val id: String,
    val author: String,
    val avatarUrl: String? = null,
    val publishedTime: String = "",
    val text: String,
    val likeCount: String = ""
)

data class TrackWatchInfo(
    val rating: SongRating = SongRating.INDIFFERENT,
    val likeCountText: String? = null,
    val commentCountText: String? = null,
    val commentsContinuation: String? = null
)

data class RadioChip(
    val title: String,
    val playlistId: String? = null,
    val params: String? = null,
    val selected: Boolean = false
)

data class RadioResult(
    val tracks: List<Track>,
    val chips: List<RadioChip> = emptyList()
)

data class ResolvedStream(
    val url: String,
    val fallbackHlsUrl: String? = null,
    val userAgent: String,
    val isHls: Boolean = false,
    val isLive: Boolean = false,
    val durationMs: Long = 0L,
    val codecLabel: String = "",
    val bitrateKbps: Int = 0
)

@Serializable
data class DownloadedTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationSec: Int? = null,
    val thumbnailUrl: String? = null,
    val localPath: String,
    val sizeBytes: Long,
    val formatLabel: String,
    val downloadedAtMs: Long
) {
    fun toTrack(): Track = Track(
        id = id,
        title = title,
        artist = artist,
        album = album,
        durationSec = durationSec,
        thumbnailUrl = thumbnailUrl
    )
}
