package com.ytmandroid.app.playback

import android.content.Context
import com.ytmandroid.app.data.model.Track
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
internal data class SavedTrackRecord(
    val id: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationSec: Int? = null,
    val thumbnailUrl: String? = null
) {
    fun toTrack(): Track = Track(
        id = id,
        title = title,
        artist = artist,
        album = album,
        durationSec = durationSec,
        thumbnailUrl = thumbnailUrl
    )

    companion object {
        fun fromTrack(track: Track): SavedTrackRecord = SavedTrackRecord(
            id = track.id,
            title = track.title,
            artist = track.artist,
            album = track.album,
            durationSec = track.durationSec,
            thumbnailUrl = track.thumbnailUrl
        )
    }
}

internal object LastPlayedCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(track: Track): String = json.encodeToString(SavedTrackRecord.fromTrack(track))

    fun decode(raw: String?): Track? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val rec = json.decodeFromString<SavedTrackRecord>(raw)
            if (rec.id.isBlank()) null else rec.toTrack()
        }.getOrNull()
    }
}

class LastPlayedStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("ytm_last_played", Context.MODE_PRIVATE)

    fun save(track: Track) {
        runCatching {
            prefs.edit().putString("last_track", LastPlayedCodec.encode(track)).apply()
        }
    }

    fun load(): Track? = LastPlayedCodec.decode(prefs.getString("last_track", null))
}
