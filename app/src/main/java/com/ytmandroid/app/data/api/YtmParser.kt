package com.ytmandroid.app.data.api

import com.ytmandroid.app.data.model.ArtistPage
import com.ytmandroid.app.data.model.BrowseTarget
import com.ytmandroid.app.data.model.CardItem
import com.ytmandroid.app.data.model.Chip
import com.ytmandroid.app.data.model.CollectionPage
import com.ytmandroid.app.data.model.HomePage
import com.ytmandroid.app.data.model.RadioChip
import com.ytmandroid.app.data.model.RadioResult
import com.ytmandroid.app.data.model.ResolvedStream
import com.ytmandroid.app.data.model.SearchFilter
import com.ytmandroid.app.data.model.SearchResult
import com.ytmandroid.app.data.model.Shelf
import com.ytmandroid.app.data.model.SongComment
import com.ytmandroid.app.data.model.SongRating
import com.ytmandroid.app.data.model.Track
import com.ytmandroid.app.data.model.TrackWatchInfo
import com.ytmandroid.app.data.settings.AudioQuality
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import java.util.Base64

object YtmParser {

    fun parseHome(root: JsonObject): HomePage {
        val contSec = root.obj("continuationContents")?.obj("sectionListContinuation")
        if (contSec != null) {
            return HomePage(
                chips = emptyList(),
                shelves = parseShelves(contSec.arr("contents")),
                continuation = continuationToken(contSec)
            )
        }

        val sec = root.obj("contents")
            ?.obj("singleColumnBrowseResultsRenderer")
            ?.arr("tabs")
            ?.firstOrNull()
            ?.asObj()
            ?.obj("tabRenderer")
            ?.obj("content")
            ?.obj("sectionListRenderer")
            ?: return HomePage(emptyList(), emptyList(), null)

        val chips = sec.obj("header")
            ?.obj("chipCloudRenderer")
            ?.arr("chips")
            ?.mapNotNull { chipElem ->
                val c = chipElem.asObj()?.obj("chipCloudChipRenderer") ?: return@mapNotNull null
                val title = text(c.obj("text")) ?: return@mapNotNull null
                val selected = c.bool("isSelected") ?: false
                val ep = if (selected) c.obj("onDeselectedCommand") else c.obj("navigationEndpoint")
                val params = ep?.obj("browseEndpoint")?.str("params")
                Chip(title = title, params = params, selected = selected)
            }
            .orEmpty()

        return HomePage(
            chips = chips,
            shelves = parseShelves(sec.arr("contents")),
            continuation = continuationToken(sec)
        )
    }

    fun parseSearch(root: JsonObject, filter: SearchFilter): SearchResult {
        val (rows, token) = searchRows(root)
        return when (filter) {
            SearchFilter.SONGS, SearchFilter.VIDEOS -> {
                val tracks = rows.mapNotNull { row ->
                    parseListItem(row.asObj()?.obj("musicResponsiveListItemRenderer"))
                }
                SearchResult(tracks = tracks, continuation = token)
            }
            SearchFilter.ALBUMS, SearchFilter.PLAYLISTS, SearchFilter.ARTISTS -> {
                val cards = rows.mapNotNull { row ->
                    parseListCard(row.asObj()?.obj("musicResponsiveListItemRenderer"))
                }
                SearchResult(cards = cards, continuation = token)
            }
        }
    }

    fun parseAlbum(root: JsonObject, id: String): CollectionPage? {
        val two = root.obj("contents")?.obj("twoColumnBrowseResultsRenderer")
        if (two != null) {
            val h = collectionHeader(two) ?: return null
            val title = text(h.obj("title")) ?: return null
            val words = h.obj("subtitle")?.arr("runs")
                ?.mapNotNull { it.asObj()?.str("text") }
                ?.filter { it.trim() != "•" }
                .orEmpty()
            val kind = words.firstOrNull() ?: "Album"
            val year = words.lastOrNull { it.trim().length == 4 && it.trim().all(Char::isDigit) }
            val artists = joinNames(h.obj("straplineTextOne"))
            val subtitle = listOfNotNull(kind, artists.takeIf { it.isNotBlank() }, year)
                .joinToString(" • ")
            val thumb = bestThumb(h.obj("thumbnail")?.obj("musicThumbnailRenderer"))
            val rows = two.obj("secondaryContents")
                ?.obj("sectionListRenderer")
                ?.arr("contents")
                ?.flatMap { it.asObj()?.obj("musicShelfRenderer")?.arr("contents").orEmpty() }
                .orEmpty()
            val tracks = rows.mapNotNull { row ->
                parseListItem(row.asObj()?.obj("musicResponsiveListItemRenderer"))?.let { track ->
                    track.copy(
                        artist = track.artist.ifBlank { artists },
                        album = track.album ?: title,
                        thumbnailUrl = track.thumbnailUrl ?: thumb
                    )
                }
            }
            return CollectionPage(
                id = id,
                title = title,
                subtitle = subtitle,
                thumbnailUrl = thumb,
                isAlbum = true,
                tracks = tracks
            )
        }

        val sec = root.obj("contents")
            ?.obj("singleColumnBrowseResultsRenderer")
            ?.arr("tabs")
            ?.firstOrNull()
            ?.asObj()
            ?.obj("tabRenderer")
            ?.obj("content")
            ?.obj("sectionListRenderer") ?: return null
        val h = root.obj("header")?.obj("musicDetailHeaderRenderer") ?: return null
        val title = text(h.obj("title")) ?: return null
        val subtitle = text(h.obj("subtitle")).orEmpty()
        val thumb = bestThumb(h.obj("thumbnail")?.obj("croppedSquareThumbnailRenderer"))
        val tracks = sec.arr("contents")
            .flatMap { it.asObj()?.obj("musicShelfRenderer")?.arr("contents").orEmpty() }
            .mapNotNull { parseListItem(it.asObj()?.obj("musicResponsiveListItemRenderer")) }
            .map { it.copy(album = it.album ?: title, thumbnailUrl = it.thumbnailUrl ?: thumb) }
        return CollectionPage(id, title, subtitle, thumb, isAlbum = true, tracks = tracks)
    }

    fun parsePlaylist(root: JsonObject, id: String): CollectionPage? = parsePlaylistPage(root, id)?.page

    data class PlaylistPageResult(
        val page: CollectionPage,
        val continuation: String?
    )

    fun parsePlaylistPage(root: JsonObject, id: String): PlaylistPageResult? {
        val two = root.obj("contents")?.obj("twoColumnBrowseResultsRenderer")
        if (two != null) {
            val h = collectionHeader(two) ?: return null
            val title = text(h.obj("title")) ?: return null
            val shelfNode = two.obj("secondaryContents")
                ?.obj("sectionListRenderer")
                ?.arr("contents")
                ?.firstOrNull()
                ?.asObj()
            val shelf = shelfNode?.obj("musicPlaylistShelfRenderer")
                ?: shelfNode?.obj("musicShelfRenderer")
            val rawContents = shelf?.arr("contents").orEmpty()
            val tracks = rawContents
                .mapNotNull { parseListItem(it.asObj()?.obj("musicResponsiveListItemRenderer")) }

            val ownerName = h.obj("facepile")?.obj("avatarStackViewModel")?.obj("text")?.str("content")
                ?: joinNames(h.obj("straplineTextOne")).takeIf { it.isNotBlank() }
            val secondSub = text(h.obj("secondSubtitle"))
            val subtitle = listOfNotNull(ownerName, secondSub).joinToString(" • ")

            val thumbObj = h.obj("thumbnail")
            val thumb = bestThumb(
                thumbObj?.obj("musicThumbnailRenderer")
                    ?: thumbObj?.obj("croppedSquareThumbnailRenderer")
            )
            val cont = extractContinuationItemToken(rawContents) ?: shelf?.let { continuationToken(it) }

            return PlaylistPageResult(
                page = CollectionPage(
                    id = id,
                    title = title,
                    subtitle = subtitle,
                    thumbnailUrl = thumb,
                    isAlbum = false,
                    tracks = tracks
                ),
                continuation = cont
            )
        }

        // Single-column fallback for playlist layouts
        val sec = root.obj("contents")
            ?.obj("singleColumnBrowseResultsRenderer")
            ?.arr("tabs")
            ?.firstOrNull()
            ?.asObj()
            ?.obj("tabRenderer")
            ?.obj("content")
            ?.obj("sectionListRenderer") ?: return null
        val h = root.obj("header")?.obj("musicDetailHeaderRenderer")
            ?: root.obj("header")?.obj("musicResponsiveHeaderRenderer")
            ?: return null
        val title = text(h.obj("title")) ?: return null
        val shelfNode = sec.arr("contents").firstOrNull()?.asObj()
        val shelf = shelfNode?.obj("musicPlaylistShelfRenderer")
            ?: shelfNode?.obj("musicShelfRenderer")
        val rawContents = shelf?.arr("contents").orEmpty()
        val tracks = rawContents.mapNotNull { parseListItem(it.asObj()?.obj("musicResponsiveListItemRenderer")) }
        val subtitle = text(h.obj("subtitle")) ?: text(h.obj("secondSubtitle")).orEmpty()
        val thumb = bestThumb(
            h.obj("thumbnail")?.obj("croppedSquareThumbnailRenderer")
                ?: h.obj("thumbnail")?.obj("musicThumbnailRenderer")
        )
        val cont = extractContinuationItemToken(rawContents) ?: shelf?.let { continuationToken(it) }
        return PlaylistPageResult(
            page = CollectionPage(id, title, subtitle, thumb, isAlbum = false, tracks = tracks),
            continuation = cont
        )
    }

    fun parsePlaylistContinuation(root: JsonObject): Pair<List<Track>, String?> {
        val appended = root.arr("onResponseReceivedActions")
            .firstNotNullOfOrNull {
                it.asObj()?.obj("appendContinuationItemsAction")?.arr("continuationItems")
            }
        if (!appended.isNullOrEmpty()) {
            val tracks = appended.mapNotNull { parseListItem(it.asObj()?.obj("musicResponsiveListItemRenderer")) }
            val next = extractContinuationItemToken(appended)
            return tracks to next
        }

        val contObj = root.obj("continuationContents")?.obj("musicPlaylistShelfContinuation")
            ?: root.obj("continuationContents")?.obj("musicShelfContinuation")
        if (contObj != null) {
            val items = contObj.arr("contents")
            val tracks = items.mapNotNull { parseListItem(it.asObj()?.obj("musicResponsiveListItemRenderer")) }
            val next = extractContinuationItemToken(items) ?: continuationToken(contObj)
            return tracks to next
        }
        return emptyList<Track>() to null
    }

    /**
     * Extracts the next-page continuation token from a trailing `continuationItemRenderer`,
     * supporting both direct `continuationCommand` and `commandExecutorCommand.commands[]`
     * (used by vote-sorted playlists).
     */
    fun extractContinuationItemToken(items: List<JsonElement>): String? {
        for (item in items) {
            val endpoint = item.asObj()
                ?.obj("continuationItemRenderer")
                ?.obj("continuationEndpoint")
                ?: continue
            endpoint.obj("continuationCommand")?.str("token")?.takeIf { it.isNotBlank() }?.let { return it }
            for (cmd in endpoint.obj("commandExecutorCommand")?.arr("commands").orEmpty()) {
                cmd.asObj()?.obj("continuationCommand")?.str("token")?.takeIf { it.isNotBlank() }?.let { return it }
            }
        }
        return null
    }

    fun parseSearchSuggestions(root: JsonObject): List<String> {
        val items = suggestionItems(root)
        val out = mutableListOf<String>()
        val seen = HashSet<String>()
        for (elem in items) {
            val obj = elem.asObj() ?: continue
            val r = obj.obj("historySuggestionRenderer")
                ?: obj.obj("searchSuggestionRenderer")
                ?: continue
            val label = text(r.obj("suggestion"))
                ?: r.obj("navigationEndpoint")?.obj("searchEndpoint")?.str("query")
                ?: continue
            val clean = label.trim()
            if (clean.isNotEmpty() && seen.add(clean.lowercase())) {
                out.add(clean)
                if (out.size >= 8) break
            }
        }
        return out
    }

    private fun suggestionItems(root: JsonObject): List<JsonElement> {
        val top = root.arr("contents")
        val legacy = top.flatMap { it.asObj()?.obj("searchSuggestionsSectionRenderer")?.arr("contents").orEmpty() }
        if (legacy.isNotEmpty()) return legacy
        return top.flatMap { elem ->
            elem.asObj()
                ?.obj("sectionListRenderer")
                ?.arr("contents")
                .orEmpty()
                .flatMap { sec -> sec.asObj()?.obj("musicShelfRenderer")?.arr("contents").orEmpty() }
        }
    }

    fun parseArtist(root: JsonObject, id: String): ArtistPage? {
        val headerObj = root.obj("header") ?: return null
        val h = headerObj.obj("musicImmersiveHeaderRenderer")
            ?: headerObj.obj("musicVisualHeaderRenderer")
            ?: return null
        val name = text(h.obj("title")) ?: return null
        val thumb = bestThumb(h.obj("thumbnail")?.obj("musicThumbnailRenderer"))
        val subRenderer = h.obj("subscriptionButton")?.obj("subscribeButtonRenderer")
        val rawSubs = text(subRenderer?.obj("subscriberCountText"))
            ?: text(subRenderer?.obj("shortSubscriberCountText"))
        val subscribersText = rawSubs?.let { s ->
            val clean = s.trim()
            if (clean.contains("subscriber", ignoreCase = true)) clean else "$clean subscribers"
        }
        val monthlyAudienceText = text(h.obj("monthlyListenerCount"))?.trim()?.takeIf { it.isNotEmpty() }
        var description = text(h.obj("description"))

        val sections = root.obj("contents")
            ?.obj("singleColumnBrowseResultsRenderer")
            ?.arr("tabs")
            ?.firstOrNull()
            ?.asObj()
            ?.obj("tabRenderer")
            ?.obj("content")
            ?.obj("sectionListRenderer")
            ?.arr("contents")
            .orEmpty()

        var topSongs = emptyList<Track>()
        val shelves = mutableListOf<Shelf>()

        for (secElem in sections) {
            val s = secElem.asObj() ?: continue
            val musicShelf = s.obj("musicShelfRenderer")
            if (musicShelf != null && topSongs.isEmpty()) {
                topSongs = musicShelf.arr("contents").mapNotNull {
                    parseListItem(it.asObj()?.obj("musicResponsiveListItemRenderer"))
                }
                continue
            }
            if (description == null) {
                description = text(s.obj("musicDescriptionShelfRenderer")?.obj("description"))
            }
            parseCarouselShelf(s)?.let { shelves.add(it) }
        }

        return ArtistPage(
            id = id,
            name = name,
            description = description,
            thumbnailUrl = thumb,
            subscribersText = subscribersText,
            monthlyAudienceText = monthlyAudienceText,
            topSongs = topSongs,
            shelves = shelves
        )
    }

    fun parseRadio(root: JsonObject): List<Track> = parseRadioWithChips(root).tracks

    fun parseRadioWithChips(root: JsonObject): RadioResult {
        val queueRenderer = root.obj("contents")
            ?.obj("singleColumnMusicWatchNextResultsRenderer")
            ?.obj("tabbedRenderer")
            ?.obj("watchNextTabbedResultsRenderer")
            ?.arr("tabs")
            ?.firstOrNull()
            ?.asObj()
            ?.obj("tabRenderer")
            ?.obj("content")
            ?.obj("musicQueueRenderer")
            ?: return RadioResult(emptyList(), emptyList())

        val panel = queueRenderer.obj("content")?.obj("playlistPanelRenderer")
        val tracks = panel?.arr("contents").orEmpty().mapNotNull { item ->
            val obj = item.asObj() ?: return@mapNotNull null
            val r = obj.obj("playlistPanelVideoWrapperRenderer")
                ?.obj("primaryRenderer")
                ?.obj("playlistPanelVideoRenderer")
                ?: obj.obj("playlistPanelVideoRenderer")
                ?: return@mapNotNull null
            parsePanelItem(r)
        }

        val chips = queueRenderer
            .obj("subHeaderChipCloud")
            ?.obj("chipCloudRenderer")
            ?.arr("chips")
            ?.mapNotNull { chipElem ->
                val c = chipElem.asObj()?.obj("chipCloudChipRenderer") ?: return@mapNotNull null
                val title = text(c.obj("text")) ?: return@mapNotNull null
                val selected = c.bool("isSelected") ?: false
                val ep = if (selected) c.obj("onDeselectedCommand") else c.obj("navigationEndpoint")
                val watchEp = ep?.obj("queueUpdateCommand")
                    ?.obj("fetchContentsCommand")
                    ?.obj("watchEndpoint")
                    ?: ep?.obj("watchEndpoint")
                RadioChip(
                    title = title,
                    playlistId = watchEp?.str("playlistId"),
                    params = watchEp?.str("params"),
                    selected = selected
                )
            }
            .orEmpty()

        return RadioResult(tracks = tracks, chips = chips)
    }

    fun parseAccountMenu(root: JsonObject): Pair<String?, String?> {
        val header = findKey(root, "activeAccountHeaderRenderer")?.asObj() ?: return null to null
        val name = text(header.obj("accountName"))
        val rawPhoto = header.obj("accountPhoto")
            ?.arr("thumbnails")
            ?.lastOrNull()
            ?.asObj()
            ?.str("url")
        val photo = ArtworkUtils.upgradeThumbnail(rawPhoto, targetPx = 256, highResEnabled = true)
        return name to photo
    }

    fun parseLibraryGrid(root: JsonObject): List<CardItem> {
        val contSections = root.obj("continuationContents")
            ?.obj("sectionListContinuation")
            ?.arr("contents")
        val singleSections = root.obj("contents")
            ?.obj("singleColumnBrowseResultsRenderer")
            ?.arr("tabs")
            ?.firstOrNull()
            ?.asObj()
            ?.obj("tabRenderer")
            ?.obj("content")
            ?.obj("sectionListRenderer")
            ?.arr("contents")

        val sections = contSections ?: singleSections ?: emptyList()
        val cards = mutableListOf<CardItem>()
        for (sec in sections) {
            val grid = sec.asObj()?.obj("gridRenderer") ?: continue
            for (item in grid.arr("items")) {
                parseTwoRowItem(item.asObj()?.obj("musicTwoRowItemRenderer"))?.let { cards.add(it) }
            }
        }
        return cards
    }

    fun parseHistory(root: JsonObject): List<Track> {
        val sections = root.obj("contents")
            ?.obj("singleColumnBrowseResultsRenderer")
            ?.arr("tabs")
            ?.firstOrNull()
            ?.asObj()
            ?.obj("tabRenderer")
            ?.obj("content")
            ?.obj("sectionListRenderer")
            ?.arr("contents")
            .orEmpty()
        val seen = HashSet<String>()
        val tracks = mutableListOf<Track>()
        for (sec in sections) {
            val shelf = sec.asObj()?.obj("musicShelfRenderer") ?: continue
            for (item in shelf.arr("contents")) {
                val track = parseListItem(item.asObj()?.obj("musicResponsiveListItemRenderer")) ?: continue
                if (seen.add(track.id)) tracks.add(track)
            }
        }
        return tracks
    }

    fun parseLibrarySongs(root: JsonObject): List<Track> {
        val sections = root.obj("contents")
            ?.obj("singleColumnBrowseResultsRenderer")
            ?.arr("tabs")
            ?.firstOrNull()
            ?.asObj()
            ?.obj("tabRenderer")
            ?.obj("content")
            ?.obj("sectionListRenderer")
            ?.arr("contents")
            .orEmpty()
        val shelf = sections.firstNotNullOfOrNull { it.asObj()?.obj("musicShelfRenderer") } ?: return emptyList()
        return shelf.arr("contents").mapNotNull {
            parseListItem(it.asObj()?.obj("musicResponsiveListItemRenderer"))
        }
    }

    fun parseYoutubeLyricsBrowseId(nextRoot: JsonObject): String? {
        val tabs = nextRoot.obj("contents")
            ?.obj("singleColumnMusicWatchNextResultsRenderer")
            ?.obj("tabbedRenderer")
            ?.obj("watchNextTabbedResultsRenderer")
            ?.arr("tabs")
            .orEmpty()
        return tabs.firstNotNullOfOrNull { tab ->
            tab.asObj()
                ?.obj("tabRenderer")
                ?.obj("endpoint")
                ?.obj("browseEndpoint")
                ?.str("browseId")
                ?.takeIf { it.startsWith("MPLY") }
        }
    }

    fun parseYoutubeLyricsPage(browseRoot: JsonObject): String? {
        val contents = browseRoot.obj("contents")
            ?.obj("sectionListRenderer")
            ?.arr("contents")
            .orEmpty()
        val joined = contents.mapNotNull { sec ->
            text(sec.asObj()?.obj("musicDescriptionShelfRenderer")?.obj("description"))
        }.joinToString("\n\n").trim()
        return joined.ifEmpty { null }
    }

    fun parseExplorePage(root: JsonObject, fallbackTitle: String): com.ytmandroid.app.data.model.ExplorePage {
        val title = text(root.obj("header")?.obj("musicHeaderRenderer")?.obj("title")) ?: fallbackTitle
        val sections = root.obj("contents")
            ?.obj("singleColumnBrowseResultsRenderer")
            ?.arr("tabs")
            ?.firstOrNull()
            ?.asObj()
            ?.obj("tabRenderer")
            ?.obj("content")
            ?.obj("sectionListRenderer")
            ?.arr("contents")
            .orEmpty()

        val resultShelves = mutableListOf<Shelf>()
        for (secElem in sections) {
            val s = secElem.asObj() ?: continue
            val carousel = parseCarouselShelf(s)
            if (carousel != null) {
                resultShelves.add(carousel)
                continue
            }
            val grid = s.obj("gridRenderer")
            if (grid != null) {
                val gTitle = text(grid.obj("header")?.obj("gridHeaderRenderer")?.obj("title")) ?: title
                val cards = grid.arr("items").mapNotNull { item ->
                    val obj = item.asObj() ?: return@mapNotNull null
                    parseTwoRowItem(obj.obj("musicTwoRowItemRenderer")) ?: run {
                        val navBtn = obj.obj("musicNavigationButtonRenderer") ?: return@run null
                        val btnTitle = text(navBtn.obj("buttonText")) ?: return@run null
                        val params = navBtn.obj("clickCommand")?.obj("browseEndpoint")?.str("params")
                            ?: return@run null
                        CardItem(
                            title = btnTitle,
                            subtitle = "Mood / Genre",
                            thumbnailUrl = null,
                            target = BrowseTarget.Explore(
                                browseId = "FEmusic_moods_and_genres_category",
                                title = btnTitle,
                                params = params
                            )
                        )
                    }
                }
                if (cards.isNotEmpty()) {
                    resultShelves.add(Shelf(title = gTitle, cards = cards))
                }
            }
            val musicShelf = s.obj("musicShelfRenderer")
            if (musicShelf != null) {
                val mTitle = text(musicShelf.obj("title")) ?: title
                val tracks = musicShelf.arr("contents").mapNotNull {
                    parseListItem(it.asObj()?.obj("musicResponsiveListItemRenderer"))
                }
                if (tracks.isNotEmpty()) {
                    resultShelves.add(Shelf(title = mTitle, songs = tracks))
                }
            }
        }
        return com.ytmandroid.app.data.model.ExplorePage(title = title, shelves = resultShelves)
    }

    fun parseSubscribedArtists(root: JsonObject): List<CardItem> {
        val sections = root.obj("contents")
            ?.obj("singleColumnBrowseResultsRenderer")
            ?.arr("tabs")
            ?.firstOrNull()
            ?.asObj()
            ?.obj("tabRenderer")
            ?.obj("content")
            ?.obj("sectionListRenderer")
            ?.arr("contents")
            .orEmpty()
        val shelf = sections.firstNotNullOfOrNull { it.asObj()?.obj("musicShelfRenderer") } ?: return emptyList()
        return shelf.arr("contents").mapNotNull {
            parseListCard(it.asObj()?.obj("musicResponsiveListItemRenderer"))
        }
    }

    fun parseTrackWatchInfo(root: JsonObject, videoId: String): TrackWatchInfo {
        val overlay = root.obj("playerOverlays")?.obj("playerOverlayRenderer")
        var rating = SongRating.INDIFFERENT
        var likeCountText: String? = null

        // Check segmentedLikeDislikeButtonViewModel first, then legacy likeButtonRenderer
        val actions = overlay?.arr("actions").orEmpty()
        for (actElem in actions) {
            val a = actElem.asObj() ?: continue
            val seg = a.obj("buttonViewModel")?.obj("segmentedLikeDislikeButtonViewModel")
                ?: a.obj("segmentedLikeDislikeButtonViewModel")
            if (seg != null) {
                val likeOuter = seg.obj("likeButtonViewModel")
                val likeInner = likeOuter?.obj("likeButtonViewModel") ?: likeOuter
                val toggleBtn = likeInner?.obj("toggleButtonViewModel")?.obj("toggleButtonViewModel")
                val defaultTitle = toggleBtn?.obj("defaultButtonViewModel")?.obj("buttonViewModel")?.str("title")
                if (!defaultTitle.isNullOrBlank() && defaultTitle.any(Char::isDigit)) {
                    likeCountText = defaultTitle
                }
                val entity = likeInner?.obj("likeStatusEntity")
                val key = likeInner?.str("likeStatusEntityKey") ?: entity?.str("key")
                val mutated = if (!key.isNullOrBlank()) {
                    root.obj("frameworkUpdates")?.obj("entityBatchUpdate")?.arr("mutations")
                        ?.lastOrNull { m ->
                            m.asObj()?.obj("payload")?.obj("likeStatusEntity")?.str("key") == key
                        }
                        ?.asObj()?.obj("payload")?.obj("likeStatusEntity")?.str("likeStatus")
                } else {
                    null
                }
                val rawStatus = mutated ?: entity?.str("likeStatus")
                parseRatingString(rawStatus)?.let { rating = it }
            }
            val legacy = a.obj("likeButtonRenderer")
            if (legacy != null) {
                val targetId = legacy.obj("target")?.str("videoId")
                if (targetId == null || targetId == videoId) {
                    parseRatingString(legacy.str("likeStatus"))?.let { rating = it }
                    val cnt = text(legacy.obj("likeCountText"))
                    if (!cnt.isNullOrBlank()) likeCountText = cnt
                }
            }
        }

        // Also check mutations for engagement / like count if still null
        val tabs = root.obj("contents")
            ?.obj("singleColumnMusicWatchNextResultsRenderer")
            ?.obj("tabbedRenderer")
            ?.obj("watchNextTabbedResultsRenderer")
            ?.arr("tabs")
            .orEmpty()

        var commentCont: String? = null
        var commentCountText: String? = null
        val commentsTab = tabs.firstOrNull {
            val tr = it.asObj()?.obj("tabRenderer")
            tr?.str("title")?.equals("Comments", ignoreCase = true) == true
        } ?: tabs.firstOrNull {
            it.asObj()?.obj("tabRenderer")?.obj("content")?.obj("sectionListRenderer") != null
        }

        if (commentsTab != null) {
            val content = commentsTab.asObj()?.obj("tabRenderer")?.obj("content")
            if (content != null) {
                commentCont = findStringValue(content, "continuation")
            }
        }
        // Check playerOverlayRenderer actions for comment count button if present
        for (actElem in actions) {
            val a = actElem.asObj() ?: continue
            val btn = a.obj("buttonRenderer")
            val iconType = btn?.obj("icon")?.str("iconType").orEmpty()
            if (iconType.contains("COMMENT", ignoreCase = true)) {
                val label = text(btn?.obj("text"))
                if (!label.isNullOrBlank()) commentCountText = label
            }
        }

        return TrackWatchInfo(
            rating = rating,
            likeCountText = likeCountText,
            commentCountText = commentCountText,
            commentsContinuation = commentCont
        )
    }

    fun parseComments(root: JsonObject): List<SongComment> {
        val results = mutableListOf<SongComment>()
        val seen = HashSet<String>()

        // 1. Modern entityBatchUpdate mutations (commentEntityPayload)
        val mutations = root.obj("frameworkUpdates")?.obj("entityBatchUpdate")?.arr("mutations").orEmpty()
        for (mElem in mutations) {
            val payload = mElem.asObj()?.obj("payload")?.obj("commentEntityPayload") ?: continue
            val props = payload.obj("properties") ?: continue
            val id = props.str("commentId") ?: payload.str("key") ?: continue
            val body = props.obj("content")?.str("content")?.trim().orEmpty()
            if (body.isEmpty() || !seen.add(id)) continue
            val authorObj = payload.obj("author")
            val author = authorObj?.str("displayName")?.takeIf { it.isNotBlank() } ?: "YouTube listener"
            val avatar = authorObj?.str("avatarThumbnailUrl")
            val published = props.str("publishedTime").orEmpty()
            val likes = payload.obj("toolbar")?.str("likeCountNotliked")
                ?.takeIf { it.isNotBlank() }
                ?: payload.obj("toolbar")?.str("likeCountLiked").orEmpty()
            results.add(
                SongComment(
                    id = id,
                    author = author,
                    avatarUrl = avatar,
                    publishedTime = published,
                    text = body,
                    likeCount = likes
                )
            )
        }
        if (results.isNotEmpty()) return results

        // 2. Fallback: legacy commentRenderer nodes anywhere in response
        collectLegacyComments(root, results, seen)
        return results
    }

    private fun collectLegacyComments(element: JsonElement, out: MutableList<SongComment>, seen: MutableSet<String>) {
        when (element) {
            is JsonObject -> {
                val cr = element.obj("commentRenderer")
                if (cr != null) {
                    val id = cr.str("commentId") ?: "${out.size}"
                    val body = text(cr.obj("contentText")).orEmpty().trim()
                    if (body.isNotEmpty() && seen.add(id)) {
                        val author = text(cr.obj("authorText")) ?: "YouTube listener"
                        val avatar = cr.obj("authorThumbnail")?.arr("thumbnails")?.lastOrNull()?.asObj()?.str("url")
                        val time = text(cr.obj("publishedTimeText")).orEmpty()
                        val likes = text(cr.obj("voteCount")).orEmpty()
                        out.add(SongComment(id, author, avatar, time, body, likes))
                    }
                }
                element.values.forEach { collectLegacyComments(it, out, seen) }
            }
            is JsonArray -> element.forEach { collectLegacyComments(it, out, seen) }
            else -> Unit
        }
    }

    private fun parseRatingString(status: String?): SongRating? = when (status?.uppercase()) {
        "LIKE" -> SongRating.LIKE
        "DISLIKE" -> SongRating.DISLIKE
        "INDIFFERENT" -> SongRating.INDIFFERENT
        else -> null
    }

    private fun findStringValue(element: JsonElement, targetKey: String): String? {
        return when (element) {
            is JsonObject -> {
                element.str(targetKey)?.takeIf { it.isNotBlank() }?.let { return it }
                for (v in element.values) {
                    findStringValue(v, targetKey)?.let { return it }
                }
                null
            }
            is JsonArray -> {
                for (item in element) {
                    findStringValue(item, targetKey)?.let { return it }
                }
                null
            }
            else -> null
        }
    }

    fun describePlayabilityError(playerRoot: JsonObject, isUploadedTrack: Boolean = false): String? {
        val playability = playerRoot.obj("playabilityStatus") ?: return null
        val status = playability.str("status") ?: return null
        if (status == "OK") return null

        val reason = playability.str("reason")?.trim()?.takeIf { it.isNotEmpty() }
            ?: playability.obj("errorScreen")
                ?.obj("playerErrorMessageRenderer")
                ?.obj("subreason")
                ?.let { text(it) }
                ?.trim()
            ?: playability.obj("errorScreen")
                ?.obj("playerErrorMessageRenderer")
                ?.obj("reason")
                ?.let { text(it) }
                ?.trim()

        if (status == "LOGIN_REQUIRED" && reason != null &&
            (reason.contains("not a bot", ignoreCase = true) || reason.contains("bot", ignoreCase = true))
        ) {
            return "YouTube requested a bot check. Try switching networks or signing in."
        }
        if (isUploadedTrack && (
            status == "UNPLAYABLE" ||
                status == "ERROR" ||
                reason?.contains("unavailable", ignoreCase = true) == true
            )
        ) {
            return "Uploaded songs require YouTube Music Premium in this app."
        }
        return reason ?: "Playback unavailable ($status)"
    }

    fun pickAudioStream(
        playerRoot: JsonObject,
        userAgent: String,
        quality: AudioQuality = AudioQuality.HIGH,
        preferHls: Boolean = false,
        wantAacOnly: Boolean = false
    ): ResolvedStream? {
        val playability = playerRoot.obj("playabilityStatus")
        val status = playability?.str("status")
        if (status != "OK") return null

        val streamingData = playerRoot.obj("streamingData") ?: return null
        val hlsUrl = streamingData.str("hlsManifestUrl")
        val videoDetails = playerRoot.obj("videoDetails")
        val formats = streamingData.arr("adaptiveFormats").mapNotNull { it.asObj() }
        val hasDirectFormat = formats.any { !it.str("url").isNullOrBlank() }
        val isLive = videoDetails?.bool("isLive") == true ||
            (videoDetails?.bool("isLiveContent") == true && !hasDirectFormat) ||
            (playability.obj("liveStreamability") != null && !hasDirectFormat)

        if (isLive && !wantAacOnly && !hlsUrl.isNullOrBlank()) {
            return ResolvedStream(
                url = hlsUrl,
                fallbackHlsUrl = null,
                userAgent = userAgent,
                isHls = true,
                isLive = true,
                durationMs = 0L,
                codecLabel = "LIVE • HLS",
                bitrateKbps = 0
            )
        }

        if (preferHls && !wantAacOnly && !hlsUrl.isNullOrBlank()) {
            return ResolvedStream(
                url = hlsUrl,
                fallbackHlsUrl = null,
                userAgent = userAgent,
                isHls = true,
                isLive = false,
                durationMs = 0L,
                codecLabel = "HLS • AAC",
                bitrateKbps = 0
            )
        }

        val preferredItags = when {
            wantAacOnly -> listOf(141, 140, 139)
            quality == AudioQuality.HIGH -> listOf(251, 141, 140, 250, 139)
            quality == AudioQuality.MEDIUM -> listOf(140, 251, 250, 139)
            else -> listOf(139, 249, 250, 140, 251)
        }

        for (itag in preferredItags) {
            val candidates = formats.filter { it.int("itag") == itag && !it.str("url").isNullOrBlank() }
            if (candidates.isEmpty()) continue
            val chosen = candidates.sortedWith(
                compareByDescending<JsonObject> { isOriginalTrack(it.str("xtags")) }
                    .thenByDescending { it.obj("audioTrack")?.bool("audioIsDefault") == true }
                    .thenByDescending { it.int("averageBitrate") ?: it.int("bitrate") ?: 0 }
            ).first()
            val url = chosen.str("url") ?: continue
            val durMs = chosen.str("approxDurationMs")?.toLongOrNull() ?: 0L
            val kbps = ((chosen.int("averageBitrate") ?: chosen.int("bitrate") ?: 0) / 1000)
            val codecName = if (itag in listOf(251, 250, 249)) "OPUS" else "AAC"
            val label = if (kbps > 0) "$codecName • $kbps kbps" else codecName
            return ResolvedStream(
                url = url,
                fallbackHlsUrl = hlsUrl,
                userAgent = userAgent,
                isHls = false,
                isLive = false,
                durationMs = durMs,
                codecLabel = label,
                bitrateKbps = kbps
            )
        }

        if (!wantAacOnly && !hlsUrl.isNullOrBlank()) {
            return ResolvedStream(
                url = hlsUrl,
                fallbackHlsUrl = null,
                userAgent = userAgent,
                isHls = true,
                isLive = isLive,
                durationMs = 0L,
                codecLabel = if (isLive) "LIVE • HLS" else "HLS • AAC",
                bitrateKbps = 0
            )
        }
        return null
    }

    private fun findKey(element: JsonElement, targetKey: String): JsonElement? {
        return when (element) {
            is JsonObject -> {
                element[targetKey]?.let { return it }
                for (value in element.values) {
                    findKey(value, targetKey)?.let { return it }
                }
                null
            }
            is JsonArray -> {
                for (item in element) {
                    findKey(item, targetKey)?.let { return it }
                }
                null
            }
            else -> null
        }
    }

    private fun isOriginalTrack(xtags: String?): Boolean {
        if (xtags.isNullOrBlank()) return false
        return try {
            val padded = xtags.trimEnd('=')
            val bytes = Base64.getUrlDecoder().decode(padded)
            val marker = byteArrayOf(0x05) + "acont".toByteArray() + byteArrayOf(0x12, 0x08) + "original".toByteArray()
            containsSubArray(bytes, marker)
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    private fun containsSubArray(haystack: ByteArray, needle: ByteArray): Boolean {
        if (needle.isEmpty() || haystack.size < needle.size) return false
        outer@ for (i in 0..(haystack.size - needle.size)) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return true
        }
        return false
    }

    private data class ParsedShelf(
        val isGridViewModel: Boolean,
        val isSpeedDial: Boolean,
        val shelf: Shelf
    )

    private fun parseShelves(contents: List<JsonElement>): List<Shelf> {
        val parsed = contents.mapNotNull { elem ->
            val obj = elem.asObj() ?: return@mapNotNull null
            val gridVm = obj.obj("musicGridCarouselShelfViewModel")
            if (gridVm != null) {
                parseGridCarouselViewModel(gridVm)
            } else {
                val carousel = obj.obj("musicCarouselShelfRenderer")
                if (carousel != null) {
                    val shelf = parseCarouselShelf(obj) ?: return@mapNotNull null
                    val h = carousel.obj("header")?.obj("musicCarouselShelfBasicHeaderRenderer")
                    val isOwnChannel = pageType(h?.obj("thumbnail")?.obj("musicThumbnailRenderer")?.obj("onTap")) ==
                        "MUSIC_PAGE_TYPE_USER_CHANNEL"
                    val isListenAgainEp = h?.obj("moreContentButton")
                        ?.obj("buttonRenderer")
                        ?.obj("navigationEndpoint")
                        ?.obj("browseEndpoint")
                        ?.str("browseId") == "FEmusic_listen_again" ||
                        h?.obj("title")
                            ?.arr("runs")
                            ?.firstOrNull()
                            ?.asObj()
                            ?.obj("navigationEndpoint")
                            ?.obj("browseEndpoint")
                            ?.str("browseId") == "FEmusic_listen_again"
                    ParsedShelf(
                        isGridViewModel = false,
                        isSpeedDial = isOwnChannel || isListenAgainEp,
                        shelf = shelf
                    )
                } else {
                    val shelf = parseImmersiveCarouselShelf(obj)
                        ?: parseListShelf(obj)
                        ?: parseGridShelf(obj)
                        ?: return@mapNotNull null
                    ParsedShelf(isGridViewModel = false, isSpeedDial = false, shelf = shelf)
                }
            }
        }

        // YouTube Music can send Speed Dial in both its old carousel and newer lockup grid view-model
        // while rolling out the layout; keep the grid version when it yielded cards, otherwise keep legacy.
        val hasGridSpeedDial = parsed.any { it.isGridViewModel && it.isSpeedDial }
        return parsed
            .filter { it.isGridViewModel || !(hasGridSpeedDial && it.isSpeedDial) }
            .map { it.shelf }
    }

    private fun parseGridCarouselViewModel(g: JsonObject): ParsedShelf? {
        val items = g.arr("contents")
        val headline = g.obj("header")?.obj("sectionHeaderViewModel")?.obj("headline")?.str("content")
            ?.trim()?.takeIf { it.isNotEmpty() }
        val speedDial = headline.equals("speed dial", ignoreCase = true) ||
            items.any { it.asObj()?.obj("lockupViewModel")?.str("contentType") == "LOCKUP_CONTENT_TYPE_SPEED_DIAL" }
        val title = headline ?: if (speedDial) "Speed dial" else return null
        val cards = items.mapNotNull { parseLockupCard(it.asObj()?.obj("lockupViewModel")) }
        if (cards.isEmpty()) return null
        return ParsedShelf(
            isGridViewModel = true,
            isSpeedDial = speedDial,
            shelf = Shelf(title = title, strapline = null, cards = cards)
        )
    }

    private fun parseLockupCard(r: JsonObject?): CardItem? {
        r ?: return null
        val meta = r.obj("metadata")?.obj("lockupMetadataViewModel") ?: return null
        val title = meta.obj("title")?.str("content")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val tap = r.obj("rendererContext")?.obj("commandContext")?.obj("onTap")?.obj("innertubeCommand")
            ?: return null

        val parts = meta.obj("metadata")
            ?.obj("contentMetadataViewModel")
            ?.arr("metadataRows")
            .orEmpty()
            .flatMap { it.asObj()?.arr("metadataParts").orEmpty() }
            .mapNotNull { it.asObj() }
        val subtitle = parts
            .mapNotNull { it.obj("text")?.str("content")?.trim()?.takeIf { s -> s.isNotEmpty() } }
            .joinToString(" • ")

        val linkedArtists = parts.flatMap { part ->
            val textObj = part.obj("text") ?: return@flatMap emptyList()
            val content = textObj.str("content").orEmpty()
            val runs = textObj.arr("commandRuns")
            runs.mapNotNull { runElem ->
                val run = runElem.asObj() ?: return@mapNotNull null
                val be = run.obj("onTap")?.obj("innertubeCommand")?.obj("browseEndpoint") ?: return@mapNotNull null
                val pt = be.obj("browseEndpointContextSupportedConfigs")
                    ?.obj("browseEndpointContextMusicConfig")
                    ?.str("pageType")
                if (pt != "MUSIC_PAGE_TYPE_ARTIST" && pt != "MUSIC_PAGE_TYPE_USER_CHANNEL") {
                    return@mapNotNull null
                }
                val start = run.int("startIndex")
                val length = run.int("length")
                if (start != null && length != null && start >= 0 && start + length <= content.length) {
                    content.substring(start, start + length).trim().takeIf { it.isNotEmpty() }
                } else if (runs.size == 1) {
                    content.trim().takeIf { it.isNotEmpty() }
                } else {
                    null
                }
            }
        }

        val contentImg = r.obj("contentImage")
        val thumbSources = contentImg?.obj("thumbnailViewModel")?.obj("image")?.arr("sources")
            ?.takeIf { it.isNotEmpty() }
            ?: contentImg?.obj("collectionThumbnailViewModel")
                ?.obj("primaryThumbnail")
                ?.obj("thumbnailViewModel")
                ?.obj("image")
                ?.arr("sources")
            .orEmpty()
        val rawThumb = thumbSources.lastOrNull()?.asObj()?.str("url")
        val thumb = ArtworkUtils.upgradeThumbnail(rawThumb, targetPx = 544, highResEnabled = true)

        val videoId = tap.obj("watchEndpoint")?.str("videoId")?.takeIf { it.isNotBlank() }
        val explicit = hasExplicitBadgeDeep(meta)
        val target: BrowseTarget = if (videoId != null) {
            val artistLine = linkedArtists.distinct().joinToString(", ").ifBlank { subtitle }
            BrowseTarget.Song(
                Track(
                    id = videoId,
                    title = title,
                    artist = artistLine,
                    thumbnailUrl = thumb,
                    explicit = explicit
                )
            )
        } else {
            val watchPlaylistId = tap.obj("watchPlaylistEndpoint")?.str("playlistId")?.takeIf { it.isNotBlank() }
            if (watchPlaylistId != null) {
                BrowseTarget.Playlist(watchPlaylistId.removePrefix("VL"))
            } else {
                parseBrowseTarget(tap) ?: return null
            }
        }

        return CardItem(
            title = title,
            subtitle = subtitle,
            thumbnailUrl = thumb,
            target = target,
            isRound = target is BrowseTarget.Artist
        )
    }

    private fun hasExplicitBadgeDeep(elem: JsonElement?): Boolean {
        return when (elem) {
            is JsonPrimitive -> elem.contentOrNull == "MUSIC_EXPLICIT_BADGE"
            is JsonObject -> elem.values.any { hasExplicitBadgeDeep(it) }
            is JsonArray -> elem.any { hasExplicitBadgeDeep(it) }
            else -> false
        }
    }

    private fun parseImmersiveCarouselShelf(s: JsonObject?): Shelf? {
        val r = s?.obj("musicImmersiveCarouselShelfRenderer") ?: return null
        val h = r.obj("header")?.obj("musicCarouselShelfBasicHeaderRenderer")
        val title = text(h?.obj("title")) ?: "Featured"
        val strapline = text(h?.obj("strapline"))
        val items = r.arr("contents").mapNotNull { it.asObj() }
        val songs = items.mapNotNull { parseListItem(it.obj("musicResponsiveListItemRenderer")) }
        if (songs.isNotEmpty()) return Shelf(title = title, strapline = strapline, songs = songs)
        val cards = items.mapNotNull { parseTwoRowItem(it.obj("musicTwoRowItemRenderer")) }
        if (cards.isEmpty()) return null
        return Shelf(title = title, strapline = strapline, cards = cards)
    }

    private fun parseListShelf(s: JsonObject?): Shelf? {
        val r = s?.obj("musicShelfRenderer") ?: return null
        val title = text(r.obj("title")) ?: return null
        val songs = r.arr("contents").mapNotNull { parseListItem(it.asObj()?.obj("musicResponsiveListItemRenderer")) }
        if (songs.isNotEmpty()) return Shelf(title = title, strapline = null, songs = songs)
        val cards = r.arr("contents").mapNotNull { parseListCard(it.asObj()?.obj("musicResponsiveListItemRenderer")) }
        if (cards.isEmpty()) return null
        return Shelf(title = title, strapline = null, cards = cards)
    }

    private fun parseGridShelf(s: JsonObject?): Shelf? {
        val g = s?.obj("gridRenderer") ?: return null
        val title = text(g.obj("header")?.obj("gridHeaderRenderer")?.obj("title")) ?: "Speed dial"
        val cards = g.arr("items").mapNotNull { parseTwoRowItem(it.asObj()?.obj("musicTwoRowItemRenderer")) }
        if (cards.isEmpty()) return null
        return Shelf(title = title, strapline = null, cards = cards)
    }

    private fun parseCarouselShelf(s: JsonObject?): Shelf? {
        val r = s?.obj("musicCarouselShelfRenderer") ?: return null
        val h = r.obj("header")?.obj("musicCarouselShelfBasicHeaderRenderer") ?: return null
        val title = text(h.obj("title")) ?: return null
        val strapline = text(h.obj("strapline"))
        val items = r.arr("contents").mapNotNull { it.asObj() }

        val songs = items.mapNotNull { item ->
            parseListItem(item.obj("musicResponsiveListItemRenderer"))
        }
        if (songs.isNotEmpty()) {
            return Shelf(title = title, strapline = strapline, songs = songs)
        }
        val cards = items.mapNotNull { item ->
            parseTwoRowItem(item.obj("musicTwoRowItemRenderer"))
        }
        if (cards.isEmpty()) return null
        return Shelf(title = title, strapline = strapline, cards = cards)
    }

    private fun parseTwoRowItem(r: JsonObject?): CardItem? {
        r ?: return null
        val title = text(r.obj("title")) ?: return null
        val subtitle = text(r.obj("subtitle")).orEmpty()
        val thumb = bestThumb(r.obj("thumbnailRenderer")?.obj("musicThumbnailRenderer"))
        val nav = r.obj("navigationEndpoint")
        val videoId = nav?.obj("watchEndpoint")?.str("videoId")
        val target: BrowseTarget = if (!videoId.isNullOrBlank()) {
            val artists = extractArtists(r.obj("subtitle")).ifBlank { subtitle }
            BrowseTarget.Song(
                Track(
                    id = videoId,
                    title = title,
                    artist = artists,
                    thumbnailUrl = thumb,
                    explicit = isExplicit(r.arr("subtitleBadges"))
                )
            )
        } else {
            val watchPlaylistId = nav?.obj("watchPlaylistEndpoint")?.str("playlistId")
            if (!watchPlaylistId.isNullOrBlank()) {
                BrowseTarget.Playlist(watchPlaylistId)
            } else {
                parseBrowseTarget(nav) ?: return null
            }
        }
        return CardItem(
            title = title,
            subtitle = subtitle,
            thumbnailUrl = thumb,
            target = target,
            isRound = target is BrowseTarget.Artist
        )
    }

    private fun parseListCard(r: JsonObject?): CardItem? {
        r ?: return null
        val target = parseBrowseTarget(r.obj("navigationEndpoint")) ?: return null
        val cols = r.arr("flexColumns")
        val col0 = cols.getOrNull(0)?.asObj()?.obj("musicResponsiveListItemFlexColumnRenderer")?.obj("text")
        val col1 = cols.getOrNull(1)?.asObj()?.obj("musicResponsiveListItemFlexColumnRenderer")?.obj("text")
        val title = text(col0) ?: return null
        val subtitle = text(col1).orEmpty()
        val thumb = bestThumb(r.obj("thumbnail")?.obj("musicThumbnailRenderer"))
        return CardItem(
            title = title,
            subtitle = subtitle,
            thumbnailUrl = thumb,
            target = target,
            isRound = target is BrowseTarget.Artist
        )
    }

    private fun parseListItem(r: JsonObject?): Track? {
        r ?: return null
        if (r.str("musicItemRendererDisplayPolicy") == "MUSIC_ITEM_RENDERER_DISPLAY_POLICY_GREY_OUT") {
            return null
        }
        val cols = r.arr("flexColumns")
        val colText: (Int) -> JsonObject? = { idx ->
            cols.getOrNull(idx)?.asObj()?.obj("musicResponsiveListItemFlexColumnRenderer")?.obj("text")
        }
        val titleObj = colText(0) ?: return null
        val title = text(titleObj) ?: return null
        val videoId = r.obj("playlistItemData")?.str("videoId")
            ?: titleObj.arr("runs").firstNotNullOfOrNull {
                it.asObj()?.obj("navigationEndpoint")?.obj("watchEndpoint")?.str("videoId")
            }
            ?: return null

        val artists = mutableListOf<String>()
        var album: String? = null
        var durationSec: Int? = null
        var inArtists = true

        for (c in 1 until cols.size) {
            val runs = colText(c)?.arr("runs").orEmpty()
            for (runElem in runs) {
                val run = runElem.asObj() ?: continue
                val runText = run.str("text").orEmpty()
                val kind = pageType(run)
                if (c == 1 && inArtists) {
                    val trimmed = runText.trim()
                    if (trimmed == "•") {
                        inArtists = false
                    } else if (kind == "MUSIC_PAGE_TYPE_ARTIST" || kind == "MUSIC_PAGE_TYPE_USER_CHANNEL") {
                        if (trimmed.isNotEmpty() && !artists.contains(trimmed)) {
                            artists.add(trimmed)
                        }
                    } else if (trimmed !in listOf("", ",", "&", "×", "Song", "Video", "Episode") &&
                        !looksLikeDuration(trimmed) && !endsWithPlays(trimmed) &&
                        run.obj("navigationEndpoint") == null && artists.isEmpty()
                    ) {
                        artists.add(trimmed)
                    }
                    if (inArtists) continue
                }
                when {
                    kind == "MUSIC_PAGE_TYPE_ARTIST" || kind == "MUSIC_PAGE_TYPE_USER_CHANNEL" -> {
                        val trimmed = runText.trim()
                        if (trimmed.isNotEmpty() && !artists.contains(trimmed)) artists.add(trimmed)
                    }
                    kind == "MUSIC_PAGE_TYPE_ALBUM" -> album = runText.trim().takeIf { it.isNotEmpty() }
                    durationSec == null && looksLikeDuration(runText.trim()) -> {
                        durationSec = parseDuration(runText.trim())
                    }
                }
            }
            inArtists = false
        }

        if (durationSec == null) {
            val fixedText = r.arr("fixedColumns")
                .firstOrNull()
                ?.asObj()
                ?.obj("musicResponsiveListItemFixedColumnRenderer")
                ?.obj("text")
                ?.arr("runs")
                ?.firstOrNull()
                ?.asObj()
                ?.str("text")
            if (fixedText != null && looksLikeDuration(fixedText.trim())) {
                durationSec = parseDuration(fixedText.trim())
            }
        }

        return Track(
            id = videoId,
            title = title,
            artist = artists.joinToString(", "),
            album = album,
            durationSec = durationSec,
            thumbnailUrl = bestThumb(r.obj("thumbnail")?.obj("musicThumbnailRenderer")),
            explicit = isExplicit(r.arr("badges"))
        )
    }

    private fun parsePanelItem(r: JsonObject): Track? {
        val id = r.str("videoId") ?: return null
        val title = text(r.obj("title")) ?: return null
        val byline = r.obj("longBylineText")
        var artist = extractArtists(byline)
        if (artist.isBlank()) {
            artist = byline?.arr("runs")?.firstOrNull()?.asObj()?.str("text").orEmpty()
        }
        val album = byline?.arr("runs")
            ?.firstOrNull { pageType(it.asObj()) == "MUSIC_PAGE_TYPE_ALBUM" }
            ?.asObj()?.str("text")
        val lengthText = text(r.obj("lengthText"))
        return Track(
            id = id,
            title = title,
            artist = artist,
            album = album,
            durationSec = lengthText?.let { parseDuration(it.trim()) },
            thumbnailUrl = bestThumb(r),
            explicit = isExplicit(r.arr("badges"))
        )
    }

    private fun parseBrowseTarget(nav: JsonObject?): BrowseTarget? {
        val browseEp = nav?.obj("browseEndpoint") ?: return null
        val id = browseEp.str("browseId") ?: return null
        return when (pageType(nav)) {
            "MUSIC_PAGE_TYPE_ALBUM", "MUSIC_PAGE_TYPE_AUDIOBOOK" -> BrowseTarget.Album(id)
            "MUSIC_PAGE_TYPE_ARTIST", "MUSIC_PAGE_TYPE_USER_CHANNEL" -> BrowseTarget.Artist(id)
            "MUSIC_PAGE_TYPE_LIBRARY_ARTIST" -> BrowseTarget.Artist(id.removePrefix("MPLA"))
            "MUSIC_PAGE_TYPE_PLAYLIST" -> BrowseTarget.Playlist(id.removePrefix("VL"))
            else -> null
        }
    }

    private fun searchRows(root: JsonObject): Pair<List<JsonElement>, String?> {
        val sections = root.obj("contents")
            ?.obj("tabbedSearchResultsRenderer")
            ?.arr("tabs")
            ?.firstOrNull()
            ?.asObj()
            ?.obj("tabRenderer")
            ?.obj("content")
            ?.obj("sectionListRenderer")
            ?.arr("contents")
            .orEmpty()

        if (sections.isNotEmpty()) {
            val rows = mutableListOf<JsonElement>()
            var token: String? = null
            for (sec in sections) {
                val shelf = sec.asObj()?.obj("musicShelfRenderer") ?: continue
                rows.addAll(shelf.arr("contents"))
                if (token == null) token = continuationToken(shelf)
            }
            return rows to token
        }

        val shelfCont = root.obj("continuationContents")?.obj("musicShelfContinuation")
        if (shelfCont != null) {
            return shelfCont.arr("contents") to continuationToken(shelfCont)
        }
        return emptyList<JsonElement>() to null
    }

    private fun collectionHeader(two: JsonObject): JsonObject? {
        val first = two.arr("tabs")
            .firstOrNull()
            ?.asObj()
            ?.obj("tabRenderer")
            ?.obj("content")
            ?.obj("sectionListRenderer")
            ?.arr("contents")
            ?.firstOrNull()
            ?.asObj()
            ?: return null
        return first.obj("musicResponsiveHeaderRenderer")
            ?: first.obj("musicEditablePlaylistDetailHeaderRenderer")
                ?.obj("header")
                ?.obj("musicResponsiveHeaderRenderer")
    }

    private fun extractArtists(v: JsonObject?): String {
        val runs = v?.arr("runs").orEmpty()
        val linked = runs.mapNotNull { elem ->
            val obj = elem.asObj() ?: return@mapNotNull null
            val kind = pageType(obj)
            if (kind == "MUSIC_PAGE_TYPE_ARTIST" || kind == "MUSIC_PAGE_TYPE_USER_CHANNEL") {
                obj.str("text")?.trim()?.takeIf { it.isNotEmpty() }
            } else {
                null
            }
        }
        return linked.joinToString(", ")
    }

    private fun joinNames(v: JsonObject?): String {
        val runs = v?.arr("runs").orEmpty()
        return runs.mapNotNull { elem ->
            val obj = elem.asObj() ?: return@mapNotNull null
            val t = obj.str("text")?.trim() ?: return@mapNotNull null
            if (t.isEmpty() || t in listOf(",", "&", "•", "×")) null else t
        }.joinToString(", ")
    }

    private fun continuationToken(container: JsonObject): String? {
        return container.arr("continuations")
            .firstOrNull()
            ?.asObj()
            ?.obj("nextContinuationData")
            ?.str("continuation")
    }

    private fun pageType(v: JsonObject?): String? {
        v ?: return null
        val nav = v.obj("navigationEndpoint") ?: v
        return nav.obj("browseEndpoint")
            ?.obj("browseEndpointContextSupportedConfigs")
            ?.obj("browseEndpointContextMusicConfig")
            ?.str("pageType")
    }

    private fun bestThumb(renderer: JsonObject?): String? {
        val list = renderer?.obj("thumbnail")?.arr("thumbnails").orEmpty()
        val raw = list.lastOrNull()?.asObj()?.str("url") ?: return null
        return ArtworkUtils.upgradeThumbnail(raw, targetPx = 544, highResEnabled = true)
    }

    private fun isExplicit(badges: List<JsonElement>): Boolean {
        return badges.any {
            it.asObj()?.obj("musicInlineBadgeRenderer")?.obj("icon")?.str("iconType") == "MUSIC_EXPLICIT_BADGE"
        }
    }

    private fun text(v: JsonObject?): String? {
        val s = v?.arr("runs")
            ?.mapNotNull { it.asObj()?.str("text") }
            ?.joinToString("")
            .orEmpty()
        return s.ifEmpty { null }
    }

    private fun looksLikeDuration(s: String): Boolean {
        return s.contains(':') && s.split(':').all { p -> p.isNotEmpty() && p.all(Char::isDigit) }
    }

    private fun endsWithPlays(s: String): Boolean {
        val lower = s.trim().lowercase()
        return lower.endsWith(" plays") ||
            lower.endsWith(" play") ||
            lower.endsWith(" views") ||
            lower.endsWith(" view") ||
            lower.contains(" plays") ||
            lower.contains("\u00A0plays") ||
            lower.contains(" views")
    }

    private fun parseDuration(s: String): Int? {
        val parts = s.split(':')
        var total = 0
        for (p in parts) {
            val n = p.trim().toIntOrNull() ?: return null
            total = total * 60 + n
        }
        return total
    }

    private fun JsonElement.asObj(): JsonObject? = this as? JsonObject
    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
    private fun JsonObject.arr(key: String): List<JsonElement> = (this[key] as? JsonArray) ?: emptyList()
    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
}
