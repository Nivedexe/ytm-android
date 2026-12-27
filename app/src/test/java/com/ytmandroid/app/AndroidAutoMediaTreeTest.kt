package com.ytmandroid.app

import com.ytmandroid.app.data.model.Track
import com.ytmandroid.app.playback.AndroidAutoMediaTree
import com.ytmandroid.app.playback.AutoMediaNode
import com.ytmandroid.app.playback.AutoTrackCache
import com.ytmandroid.app.playback.LastPlayedCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AndroidAutoMediaTreeTest {

    @Test
    fun parseNode_decodesTabsFoldersCollectionsPlayablesAndRawIds() {
        assertEquals(AutoMediaNode.Root, AndroidAutoMediaTree.parseNode(AndroidAutoMediaTree.ROOT_ID))
        assertEquals(AutoMediaNode.TabHome, AndroidAutoMediaTree.parseNode(AndroidAutoMediaTree.TAB_HOME))
        assertEquals(AutoMediaNode.TabPlaylists, AndroidAutoMediaTree.parseNode(AndroidAutoMediaTree.TAB_PLAYLISTS))
        assertEquals(AutoMediaNode.TabLibrary, AndroidAutoMediaTree.parseNode(AndroidAutoMediaTree.TAB_LIBRARY))
        assertEquals(AutoMediaNode.TabDownloads, AndroidAutoMediaTree.parseNode(AndroidAutoMediaTree.TAB_DOWNLOADS))
        assertEquals(AutoMediaNode.LikedSongs, AndroidAutoMediaTree.parseNode(AndroidAutoMediaTree.NODE_LIKED))
        assertEquals(AutoMediaNode.History, AndroidAutoMediaTree.parseNode(AndroidAutoMediaTree.NODE_HISTORY))
        assertEquals(AutoMediaNode.SavedAlbums, AndroidAutoMediaTree.parseNode(AndroidAutoMediaTree.NODE_ALBUMS))

        assertEquals(
            AutoMediaNode.Playlist("PL123abc"),
            AndroidAutoMediaTree.parseNode(AndroidAutoMediaTree.playlistNodeId("PL123abc"))
        )
        assertEquals(
            AutoMediaNode.Album("MPREb_99"),
            AndroidAutoMediaTree.parseNode(AndroidAutoMediaTree.albumNodeId("MPREb_99"))
        )
        assertEquals(
            AutoMediaNode.Playable("search:daft punk", "JhulBGMA7G4"),
            AndroidAutoMediaTree.parseNode(AndroidAutoMediaTree.playableId("search:daft punk", "JhulBGMA7G4"))
        )
        assertEquals(
            AutoMediaNode.RawTrack("dQw4w9WgXcQ"),
            AndroidAutoMediaTree.parseNode("dQw4w9WgXcQ")
        )
        assertEquals(AutoMediaNode.Unknown, AndroidAutoMediaTree.parseNode("invalid_node"))
    }

    @Test
    fun paginate_slicesSafelyWithinBounds() {
        val items = (1..10).toList()
        assertEquals(listOf(1, 2, 3, 4), AndroidAutoMediaTree.paginate(items, 0, 4))
        assertEquals(listOf(5, 6, 7, 8), AndroidAutoMediaTree.paginate(items, 1, 4))
        assertEquals(listOf(9, 10), AndroidAutoMediaTree.paginate(items, 2, 4))
        assertEquals(emptyList<Int>(), AndroidAutoMediaTree.paginate(items, 3, 4))
        assertEquals(emptyList<Int>(), AndroidAutoMediaTree.paginate(items, -1, 4))
        assertEquals(emptyList<Int>(), AndroidAutoMediaTree.paginate(items, 0, 0))
    }

    @Test
    fun autoTrackCache_resolvesFullContextQueueAndSearchResults() {
        val cache = AutoTrackCache()
        val tracks = listOf(
            Track(id = "v1", title = "Song 1", artist = "Artist A"),
            Track(id = "v2", title = "Song 2", artist = "Artist B"),
            Track(id = "v3", title = "Song 3", artist = "Artist C")
        )
        cache.putContext("playlist:PL1", tracks)
        cache.putSearchResults("Midnight", listOf(tracks[1]))

        val resolved = cache.resolveSelection("playlist:PL1", "v2")
        assertNotNull(resolved)
        assertEquals(3, resolved!!.first.size)
        assertEquals(1, resolved.second)

        val fallback = cache.resolveSelection("missing_ctx", "v3")
        assertNotNull(fallback)
        assertEquals(listOf(tracks[2]), fallback!!.first)
        assertEquals(0, fallback.second)

        assertEquals(listOf(tracks[1]), cache.getSearchResults("  midnight "))
        assertNull(cache.resolveSelection("missing_ctx", "unknown_id"))
    }

    @Test
    fun lastPlayedCodec_roundTripsAndHandlesCorruptInput() {
        val track = Track(
            id = "JhulBGMA7G4",
            title = "Harder, Better, Faster, Stronger",
            artist = "Daft Punk",
            album = "Discovery",
            durationSec = 224,
            thumbnailUrl = "https://lh3.googleusercontent.com/art"
        )
        val encoded = LastPlayedCodec.encode(track)
        val decoded = LastPlayedCodec.decode(encoded)
        assertEquals(track.id, decoded?.id)
        assertEquals(track.title, decoded?.title)
        assertEquals(track.artist, decoded?.artist)
        assertEquals(track.album, decoded?.album)
        assertEquals(track.durationSec, decoded?.durationSec)

        assertNull(LastPlayedCodec.decode(null))
        assertNull(LastPlayedCodec.decode("not valid json"))
        assertNull(LastPlayedCodec.decode("""{"id":"","title":"Empty"}"""))
    }
}
