package com.ytmandroid.app.playback

import com.ytmandroid.app.data.model.Track
import kotlin.random.Random

enum class RepeatMode {
    OFF,
    ALL,
    ONE;

    fun next(): RepeatMode = when (this) {
        OFF -> ALL
        ALL -> ONE
        ONE -> OFF
    }
}

class QueueManager {
    private val items = mutableListOf<Track>()
    private val playedIds = LinkedHashSet<String>()
    private val playHistory = ArrayDeque<Track>()
    private var index: Int = -1
    var shuffle: Boolean = false
        private set
    var repeatMode: RepeatMode = RepeatMode.OFF
        private set

    val queue: List<Track> get() = items.toList()
    val currentIndex: Int get() = index
    val currentTrack: Track? get() = items.getOrNull(index)

    private fun pushHistory(track: Track?) {
        if (track == null) return
        if (playHistory.lastOrNull()?.id == track.id) return
        playHistory.addLast(track)
        while (playHistory.size > MAX_HISTORY) {
            playHistory.removeFirst()
        }
    }

    fun setQueue(tracks: List<Track>, startIndex: Int = 0) {
        val previous = currentTrack
        items.clear()
        playedIds.clear()
        items.addAll(tracks)
        index = if (items.isEmpty()) -1 else startIndex.coerceIn(0, items.lastIndex)
        val next = items.getOrNull(index)
        next?.let { playedIds.add(it.id) }
        if (previous != null && previous.id != next?.id) {
            pushHistory(previous)
        }
    }

    fun appendUnique(tracks: List<Track>) {
        val existingIds = items.mapTo(HashSet()) { it.id }
        for (track in tracks) {
            if (existingIds.add(track.id)) {
                items.add(track)
            }
        }
        if (index == -1 && items.isNotEmpty()) {
            index = 0
            playedIds.add(items[0].id)
        }
    }

    fun replaceUpcoming(tracks: List<Track>) {
        if (index < 0 || index !in items.indices) {
            setQueue(tracks, 0)
            return
        }
        val current = items[index]
        while (items.size > index + 1) {
            items.removeAt(items.lastIndex)
        }
        val existingIds = items.mapTo(HashSet()) { it.id }
        for (track in tracks) {
            if (track.id != current.id && existingIds.add(track.id)) {
                items.add(track)
            }
        }
    }

    fun playNext(track: Track) {
        if (items.isEmpty() || index < 0) {
            setQueue(listOf(track), 0)
            return
        }
        items.add(index + 1, track)
    }

    fun addToQueue(track: Track) {
        if (items.isEmpty()) {
            setQueue(listOf(track), 0)
        } else {
            items.add(track)
        }
    }

    fun removeAt(pos: Int) {
        if (pos !in items.indices) return
        items.removeAt(pos)
        when {
            items.isEmpty() -> {
                index = -1
                playedIds.clear()
            }
            pos < index -> index--
            pos == index -> index = index.coerceAtMost(items.lastIndex)
        }
    }

    fun move(from: Int, to: Int) {
        if (from !in items.indices || to !in items.indices || from == to) return
        val moved = items.removeAt(from)
        items.add(to, moved)
        index = when (index) {
            from -> to
            in (from + 1)..to -> index - 1
            in to until from -> index + 1
            else -> index
        }
    }

    fun jumpTo(pos: Int): Track? {
        if (pos !in items.indices) return null
        if (pos != index) {
            pushHistory(currentTrack)
        }
        index = pos
        val track = items[pos]
        playedIds.add(track.id)
        return track
    }

    fun clear() {
        items.clear()
        playedIds.clear()
        index = -1
    }

    fun toggleShuffle(): Boolean {
        shuffle = !shuffle
        if (shuffle) {
            currentTrack?.let { playedIds.add(it.id) }
        }
        return shuffle
    }

    fun cycleRepeat(): RepeatMode {
        repeatMode = repeatMode.next()
        return repeatMode
    }

    fun nextIndex(
        fromTrackEnd: Boolean,
        unplayedOnly: Boolean = false,
        random: Random = Random.Default
    ): Int? {
        if (items.isEmpty() || index < 0) return null
        if (fromTrackEnd && repeatMode == RepeatMode.ONE) return index
        if (shuffle && items.size > 1) {
            if (unplayedOnly) {
                val unplayed = items.indices.filter { it != index && items[it].id !in playedIds }
                if (unplayed.isNotEmpty()) {
                    return unplayed[random.nextInt(unplayed.size)]
                }
                if (repeatMode == RepeatMode.ALL) {
                    playedIds.clear()
                    currentTrack?.let { playedIds.add(it.id) }
                    val allOthers = items.indices.filter { it != index }
                    return allOthers[random.nextInt(allOthers.size)]
                }
                return null
            }
            val candidates = items.indices.filter { it != index }
            return candidates[random.nextInt(candidates.size)]
        }
        return if (index + 1 < items.size) {
            index + 1
        } else if (repeatMode == RepeatMode.ALL || (!fromTrackEnd && repeatMode == RepeatMode.ONE)) {
            0
        } else {
            null
        }
    }

    fun prevIndex(currentPositionMs: Long): Int? {
        if (items.isEmpty() || index < 0) return null
        if (currentPositionMs > 3000L) return index
        return if (index > 0) {
            index - 1
        } else if (repeatMode == RepeatMode.ALL) {
            items.lastIndex
        } else {
            index
        }
    }

    /**
     * Navigates back to the previously played track.
     *
     * When [forcePrevious] is false and [currentPositionMs] > 3000ms, returns `null` so the caller
     * restarts the current track. On double-click ([forcePrevious] = true) or within the first 3s,
     * pops the last played track from [playHistory] (jumping to it if present in the queue or
     * inserting it directly before the current song so Up Next stays intact), falling back to
     * `index - 1` or wrapping on [RepeatMode.ALL].
     */
    fun stepBack(currentPositionMs: Long, forcePrevious: Boolean = false): Track? {
        if (items.isEmpty() && playHistory.isEmpty()) return null
        if (!forcePrevious && currentPositionMs > 3000L) return null

        val curId = currentTrack?.id
        while (playHistory.isNotEmpty()) {
            val prevTrack = playHistory.removeLast()
            if (prevTrack.id == curId) continue
            val existingIdx = items.indexOfFirst { it.id == prevTrack.id }
            if (existingIdx >= 0) {
                index = existingIdx
                playedIds.add(prevTrack.id)
                return items[existingIdx]
            }
            val insertAt = index.coerceAtLeast(0).coerceAtMost(items.size)
            items.add(insertAt, prevTrack)
            index = insertAt
            playedIds.add(prevTrack.id)
            return prevTrack
        }

        if (index > 0) {
            index--
            val prev = items[index]
            playedIds.add(prev.id)
            return prev
        }
        if (repeatMode == RepeatMode.ALL && items.isNotEmpty()) {
            index = items.lastIndex
            val prev = items[index]
            playedIds.add(prev.id)
            return prev
        }
        return null
    }

    private companion object {
        const val MAX_HISTORY = 50
    }
}
