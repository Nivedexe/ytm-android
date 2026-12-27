package com.ytmandroid.app.data.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import java.security.MessageDigest
import kotlin.math.abs

data class SkipSegment(
    val startMs: Long,
    val endMs: Long,
    val videoDurationSec: Double
) {
    fun fits(streamDurationSec: Double): Boolean {
        return videoDurationSec <= 0.0 || streamDurationSec <= 0.0 || abs(videoDurationSec - streamDurationSec) < 3.0
    }
}

object SponsorBlockClient {
    private const val API = "https://sponsor.ajay.app/api/skipSegments"
    private const val CATEGORIES = """["music_offtopic","sponsor","selfpromo","interaction"]"""
    private val json = Json { ignoreUnknownKeys = true }

    fun hashPrefix4(videoId: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(videoId.toByteArray(Charsets.UTF_8))
        return "%02x%02x".format(digest[0].toInt() and 0xFF, digest[1].toInt() and 0xFF)
    }

    suspend fun fetchSegments(videoId: String): List<SkipSegment> = withContext(Dispatchers.IO) {
        val prefix = hashPrefix4(videoId)
        val url = "$API/$prefix".toHttpUrl().newBuilder()
            .addQueryParameter("categories", CATEGORIES)
            .addQueryParameter("actionType", "skip")
            .build()
        val req = Request.Builder().url(url).get().build()
        InnerTubeClient.httpClient.newCall(req).execute().use { resp ->
            if (resp.code == 404 || !resp.isSuccessful) return@withContext emptyList()
            val body = resp.body?.string().orEmpty()
            parseSegments(body, videoId)
        }
    }

    fun parseSegments(jsonText: String, videoId: String): List<SkipSegment> {
        val arr = runCatching { json.parseToJsonElement(jsonText) as? JsonArray }.getOrNull() ?: return emptyList()
        val out = mutableListOf<SkipSegment>()
        for (elem in arr) {
            val video = elem as? JsonObject ?: continue
            val vid = (video["videoID"] as? JsonPrimitive)?.contentOrNull ?: continue
            if (vid != videoId) continue
            val segs = video["segments"] as? JsonArray ?: continue
            for (segElem in segs) {
                val segObj = segElem as? JsonObject ?: continue
                val action = (segObj["actionType"] as? JsonPrimitive)?.contentOrNull
                if (action != "skip") continue
                val bounds = segObj["segment"] as? JsonArray ?: continue
                val startSec = (bounds.getOrNull(0) as? JsonPrimitive)?.doubleOrNull ?: continue
                val endSec = (bounds.getOrNull(1) as? JsonPrimitive)?.doubleOrNull ?: continue
                if (endSec <= startSec + 0.5) continue
                val vDur = (segObj["videoDuration"] as? JsonPrimitive)?.doubleOrNull ?: 0.0
                out.add(
                    SkipSegment(
                        startMs = (startSec * 1000.0).toLong(),
                        endMs = (endSec * 1000.0).toLong(),
                        videoDurationSec = vDur
                    )
                )
            }
        }
        return out.sortedBy { it.startMs }
    }
}
