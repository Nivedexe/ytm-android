package com.ytmandroid.app

import com.ytmandroid.app.data.model.Track
import com.ytmandroid.app.playback.QueueManager
import com.ytmandroid.app.playback.RepeatMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class QueueManagerTest {
    private fun track(id: String) = Track(id = id, title = "Song $id", artist = "Artist")

    @Test
    fun setQueue_playNext_addToQueue_remove_move() {
        val qm = QueueManager()
        qm.setQueue(listOf(track("1"), track("2"), track("3")), startIndex = 1)
        assertEquals("2", qm.currentTrack?.id)

        qm.playNext(track("next"))
        assertEquals(listOf("1", "2", "next", "3"), qm.queue.map { it.id })
        assertEquals(1, qm.currentIndex)

        qm.addToQueue(track("end"))
        assertEquals(listOf("1", "2", "next", "3", "end"), qm.queue.map { it.id })

        qm.move(1, 3)
        assertEquals(listOf("1", "next", "3", "2", "end"), qm.queue.map { it.id })
        assertEquals(3, qm.currentIndex)

        qm.removeAt(0)
        assertEquals(listOf("next", "3", "2", "end"), qm.queue.map { it.id })
        assertEquals(2, qm.currentIndex)
    }

    @Test
    fun repeatAndShuffleNavigation() {
        val qm = QueueManager()
        qm.setQueue(listOf(track("1"), track("2")), startIndex = 1)

        assertEquals(RepeatMode.OFF, qm.repeatMode)
        assertNull(qm.nextIndex(fromTrackEnd = true))

        assertEquals(RepeatMode.ALL, qm.cycleRepeat())
        assertEquals(0, qm.nextIndex(fromTrackEnd = true))

        assertEquals(RepeatMode.ONE, qm.cycleRepeat())
        assertEquals(1, qm.nextIndex(fromTrackEnd = true))
        assertEquals(0, qm.nextIndex(fromTrackEnd = false))

        assertEquals(RepeatMode.OFF, qm.cycleRepeat())

        // Prev behavior: > 3s restarts track, <= 3s goes to previous
        assertEquals(1, qm.prevIndex(4000L))
        assertEquals(0, qm.prevIndex(1000L))

        assertTrue(qm.toggleShuffle())
        val nextShuffled = qm.nextIndex(fromTrackEnd = true, random = Random(42))
        assertEquals(0, nextShuffled)
        assertFalse(qm.toggleShuffle())
    }

    @Test
    fun shuffleUnplayedOnlyNeverRepeatsUntilFinished() {
        val qm = QueueManager()
        qm.setQueue(listOf(track("a"), track("b"), track("c"), track("d")), startIndex = 0)
        qm.toggleShuffle()

        val visited = mutableListOf(qm.currentTrack!!.id)
        val rng = Random(7)
        repeat(3) {
            val nextIdx = qm.nextIndex(fromTrackEnd = true, unplayedOnly = true, random = rng)
            assertTrue(nextIdx != null)
            qm.jumpTo(nextIdx!!)
            visited.add(qm.currentTrack!!.id)
        }
        assertEquals(4, visited.toSet().size)
        // RepeatMode.OFF: no unplayed tracks left -> null
        assertNull(qm.nextIndex(fromTrackEnd = true, unplayedOnly = true, random = rng))

        // RepeatMode.ALL: resets unplayed pool and continues
        qm.cycleRepeat()
        assertTrue(qm.nextIndex(fromTrackEnd = true, unplayedOnly = true, random = rng) != null)
    }

    @Test
    fun stepBackRemembersPreviousTrackAcrossQueueChangesAndDoubleClick() {
        val qm = QueueManager()
        qm.setQueue(listOf(track("a"), track("a_radio")), startIndex = 0)
        // Playing a new song from Home/Search replaces the queue, but history remembers "a"
        qm.setQueue(listOf(track("b"), track("b_radio")), startIndex = 0)
        assertEquals("b", qm.currentTrack?.id)

        // Single tap after 3s returns null so player restarts current song
        assertNull(qm.stepBack(currentPositionMs = 45_000L, forcePrevious = false))
        assertEquals("b", qm.currentTrack?.id)

        // Double-click (forcePrevious = true) goes straight back to "a" and keeps "b" right after it
        val prev = qm.stepBack(currentPositionMs = 45_000L, forcePrevious = true)
        assertEquals("a", prev?.id)
        assertEquals("a", qm.currentTrack?.id)
        assertEquals("b", qm.queue.getOrNull(qm.currentIndex + 1)?.id)
    }

    @Test
    fun stepBackInShuffleReturnsToActualPreviouslyPlayedTrack() {
        val qm = QueueManager()
        qm.setQueue(listOf(track("0"), track("1"), track("2"), track("3")), startIndex = 0)
        qm.toggleShuffle()
        qm.jumpTo(3)
        qm.jumpTo(1)
        assertEquals("1", qm.currentTrack?.id)

        assertEquals("3", qm.stepBack(currentPositionMs = 500L)?.id)
        assertEquals("0", qm.stepBack(currentPositionMs = 500L)?.id)
    }
}
