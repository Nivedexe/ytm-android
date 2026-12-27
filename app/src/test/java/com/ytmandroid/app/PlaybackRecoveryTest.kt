package com.ytmandroid.app

import com.ytmandroid.app.data.model.ResolvedStream
import com.ytmandroid.app.data.settings.AudioQuality
import com.ytmandroid.app.playback.AudioFxState
import com.ytmandroid.app.playback.StreamPrefetchCache
import com.ytmandroid.app.playback.StreamRecoveryAction
import com.ytmandroid.app.playback.nextStreamRecoveryAction
import com.ytmandroid.app.playback.safeMediaPositionMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackRecoveryTest {
    @Test
    fun `stream recovery escalates fallback HLS, re-resolve, HLS re-resolve, then gives up`() {
        assertEquals(
            StreamRecoveryAction.SWITCH_TO_FALLBACK_HLS,
            nextStreamRecoveryAction(hasFallbackHls = true, usedHlsFallback = false, recoveryAttempts = 0)
        )
        assertEquals(
            StreamRecoveryAction.RE_RESOLVE_STREAM,
            nextStreamRecoveryAction(hasFallbackHls = true, usedHlsFallback = true, recoveryAttempts = 0)
        )
        assertEquals(
            StreamRecoveryAction.RE_RESOLVE_STREAM,
            nextStreamRecoveryAction(hasFallbackHls = false, usedHlsFallback = false, recoveryAttempts = 0)
        )
        assertEquals(
            StreamRecoveryAction.RE_RESOLVE_HLS,
            nextStreamRecoveryAction(hasFallbackHls = true, usedHlsFallback = true, recoveryAttempts = 1)
        )
        assertEquals(
            StreamRecoveryAction.GIVE_UP,
            nextStreamRecoveryAction(hasFallbackHls = true, usedHlsFallback = true, recoveryAttempts = 2)
        )
    }

    @Test
    fun `audio fx state equality deduplicates unrelated ui settings updates`() {
        val base = AudioFxState(
            playbackSpeed = 1.0f,
            skipSilence = false,
            eqEnabled = true,
            eqBandsMb = listOf(100, 0, 0, 100, 200),
            bassBoostStrength = 250,
            volumeNormalization = false,
            audioQuality = AudioQuality.HIGH,
            sessionId = 42
        )
        val same = base.copy()
        val diffSession = base.copy(sessionId = 43)
        val diffSpeed = base.copy(playbackSpeed = 1.15f)
        val diffQuality = base.copy(audioQuality = AudioQuality.LOW)
        assertEquals(base, same)
        assertNotEquals(base, diffSession)
        assertNotEquals(base, diffSpeed)
        assertNotEquals(base, diffQuality)
    }

    @Test
    fun `safeMediaPositionMs blocks previous song position from leaking into next track`() {
        assertEquals(135_000L, safeMediaPositionMs("songB", "songB", 135_000L))
        assertEquals(0L, safeMediaPositionMs("songB", "songA", 135_000L))
        assertEquals(0L, safeMediaPositionMs("songB", null, 135_000L))
        assertEquals(0L, safeMediaPositionMs(null, "songA", 135_000L))
        assertEquals(0L, safeMediaPositionMs("songB", "songB", -500L))
    }

    @Test
    fun `stream prefetch cache respects TTL, keys, eviction, and skips live streams`() {
        var now = 1_000L
        val cache = StreamPrefetchCache(ttlMs = 10_000L, maxEntries = 2) { now }
        val stream1 = ResolvedStream(url = "https://cdn/1", userAgent = "UA", codecLabel = "OPUS • 160 kbps")
        val stream2 = ResolvedStream(url = "https://cdn/2", userAgent = "UA", codecLabel = "OPUS • 160 kbps")
        val stream3 = ResolvedStream(url = "https://cdn/3", userAgent = "UA", codecLabel = "OPUS • 160 kbps")
        val liveStream = ResolvedStream(url = "https://cdn/live.m3u8", userAgent = "UA", isHls = true, isLive = true)

        cache.put("v1", AudioQuality.HIGH, false, stream1)
        assertNotNull(cache.get("v1", AudioQuality.HIGH, false))
        assertNull(cache.get("v1", AudioQuality.LOW, false))
        assertNull(cache.get("v1", AudioQuality.HIGH, true))

        cache.put("live1", AudioQuality.HIGH, false, liveStream)
        assertNull(cache.get("live1", AudioQuality.HIGH, false))

        cache.put("v2", AudioQuality.HIGH, false, stream2)
        cache.put("v3", AudioQuality.HIGH, false, stream3)
        // LRU capacity is 2 -> v1 should be evicted
        assertNull(cache.get("v1", AudioQuality.HIGH, false))
        assertNotNull(cache.get("v2", AudioQuality.HIGH, false))
        assertNotNull(cache.get("v3", AudioQuality.HIGH, false))

        cache.evict("v2")
        assertNull(cache.get("v2", AudioQuality.HIGH, false))

        now += 15_000L
        assertNull(cache.get("v3", AudioQuality.HIGH, false))
    }
}
