package com.ytmandroid.app.playback

import com.ytmandroid.app.data.model.Track

sealed interface AutoMediaNode {
    data object Root : AutoMediaNode
    data object TabHome : AutoMediaNode
    data object TabPlaylists : AutoMediaNode
    data object TabLibrary : AutoMediaNode
    data object TabDownloads : AutoMediaNode
    data object LikedSongs : AutoMediaNode
    data object History : AutoMediaNode
    data object SavedAlbums : AutoMediaNode
    data class Playlist(val playlistId: String) : AutoMediaNode
    data class Album(val browseId: String) : AutoMediaNode
    data class Playable(val contextKey: String, val videoId: String) : AutoMediaNode
    data class RawTrack(val videoId: String) : AutoMediaNode
    data object Unknown : AutoMediaNode
}

object AndroidAutoMediaTree {
    const val ROOT_ID = "auto_root"
    const val TAB_HOME = "auto_tab_home"
    const val TAB_PLAYLISTS = "auto_tab_playlists"
    const val TAB_LIBRARY = "auto_tab_library"
    const val TAB_DOWNLOADS = "auto_tab_downloads"
    const val NODE_LIKED = "auto_liked"
    const val NODE_HISTORY = "auto_history"
    const val NODE_ALBUMS = "auto_albums"
    const val PREFIX_PLAYLIST = "auto_playlist:"
    const val PREFIX_ALBUM = "auto_album:"
    const val PREFIX_PLAY = "auto_play:"

    fun playlistNodeId(playlistId: String): String = "$PREFIX_PLAYLIST$playlistId"

    fun albumNodeId(browseId: String): String = "$PREFIX_ALBUM$browseId"

    fun playableId(contextKey: String, videoId: String): String = "$PREFIX_PLAY$contextKey|$videoId"

    fun parseNode(mediaId: String): AutoMediaNode = when {
        mediaId == ROOT_ID -> AutoMediaNode.Root
        mediaId == TAB_HOME -> AutoMediaNode.TabHome
        mediaId == TAB_PLAYLISTS -> AutoMediaNode.TabPlaylists
        mediaId == TAB_LIBRARY -> AutoMediaNode.TabLibrary
        mediaId == TAB_DOWNLOADS -> AutoMediaNode.TabDownloads
        mediaId == NODE_LIKED -> AutoMediaNode.LikedSongs
        mediaId == NODE_HISTORY -> AutoMediaNode.History
        mediaId == NODE_ALBUMS -> AutoMediaNode.SavedAlbums
        mediaId.startsWith(PREFIX_PLAYLIST) -> {
            val id = mediaId.removePrefix(PREFIX_PLAYLIST)
            if (id.isNotBlank()) AutoMediaNode.Playlist(id) else AutoMediaNode.Unknown
        }
        mediaId.startsWith(PREFIX_ALBUM) -> {
            val id = mediaId.removePrefix(PREFIX_ALBUM)
            if (id.isNotBlank()) AutoMediaNode.Album(id) else AutoMediaNode.Unknown
        }
        mediaId.startsWith(PREFIX_PLAY) -> {
            val payload = mediaId.removePrefix(PREFIX_PLAY)
            val sep = payload.lastIndexOf('|')
            if (sep > 0 && sep + 1 < payload.length) {
                AutoMediaNode.Playable(
                    contextKey = payload.substring(0, sep),
                    videoId = payload.substring(sep + 1)
                )
            } else {
                AutoMediaNode.Unknown
            }
        }
        mediaId.length == 11 && mediaId.all { it.isLetterOrDigit() || it == '-' || it == '_' } ->
            AutoMediaNode.RawTrack(mediaId)
        else -> AutoMediaNode.Unknown
    }

    fun <T> paginate(items: List<T>, page: Int, pageSize: Int): List<T> {
        if (page < 0 || pageSize <= 0 || items.isEmpty()) return emptyList()
        val fromLong = page.toLong() * pageSize.toLong()
        if (fromLong >= items.size) return emptyList()
        val from = fromLong.toInt()
        val to = (fromLong + pageSize.toLong()).coerceAtMost(items.size.toLong()).toInt()
        return items.subList(from, to)
    }
}

class AutoTrackCache(
    private val maxContexts: Int = 32,
    private val maxTracks: Int = 500,
    private val maxSearchQueries: Int = 16
) {
    private val contextQueues = object : LinkedHashMap<String, List<Track>>(maxContexts + 2, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Track>>?): Boolean = size > maxContexts
    }
    private val tracksById = object : LinkedHashMap<String, Track>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Track>?): Boolean = size > maxTracks
    }
    private val searchResults = object : LinkedHashMap<String, List<Track>>(maxSearchQueries + 2, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Track>>?): Boolean = size > maxSearchQueries
    }

    @Synchronized
    fun putContext(contextKey: String, tracks: List<Track>) {
        contextQueues[contextKey] = tracks
        for (t in tracks) {
            tracksById[t.id] = t
        }
    }

    @Synchronized
    fun putTrack(track: Track) {
        tracksById[track.id] = track
    }

    @Synchronized
    fun putSearchResults(query: String, tracks: List<Track>) {
        val key = query.trim().lowercase()
        if (key.isEmpty()) return
        searchResults[key] = tracks
        putContext("search:$key", tracks)
    }

    @Synchronized
    fun getSearchResults(query: String): List<Track> {
        return searchResults[query.trim().lowercase()].orEmpty()
    }

    @Synchronized
    fun getTrack(videoId: String): Track? = tracksById[videoId]

    @Synchronized
    fun resolveSelection(contextKey: String?, videoId: String): Pair<List<Track>, Int>? {
        if (!contextKey.isNullOrBlank()) {
            val list = contextQueues[contextKey]
            if (!list.isNullOrEmpty()) {
                val idx = list.indexOfFirst { it.id == videoId }
                if (idx >= 0) return list to idx
            }
        }
        val single = tracksById[videoId] ?: return null
        return listOf(single) to 0
    }
}
