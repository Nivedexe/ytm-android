package com.ytmandroid.app.data.api

import android.content.Context
import android.content.Intent

object ShareLinkUtils {
    fun trackUrl(videoId: String, useYoutubeLinks: Boolean): String {
        val host = if (useYoutubeLinks) "www.youtube.com" else "music.youtube.com"
        return "https://$host/watch?v=$videoId"
    }

    fun playlistUrl(playlistId: String, useYoutubeLinks: Boolean): String {
        val clean = playlistId.removePrefix("VL").removePrefix("MPSP")
        val host = if (useYoutubeLinks) "www.youtube.com" else "music.youtube.com"
        return "https://$host/playlist?list=$clean"
    }

    fun albumUrl(browseId: String, playlistId: String?, useYoutubeLinks: Boolean): String {
        if (useYoutubeLinks && !playlistId.isNullOrBlank()) {
            val clean = playlistId.removePrefix("VL").removePrefix("MPSP")
            return "https://www.youtube.com/playlist?list=$clean"
        }
        return "https://music.youtube.com/browse/$browseId"
    }

    fun artistUrl(channelId: String, useYoutubeLinks: Boolean): String {
        val host = if (useYoutubeLinks) "www.youtube.com" else "music.youtube.com"
        return "https://$host/channel/$channelId"
    }

    fun shareLink(context: Context, title: String, url: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, "$title\n$url")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, "Share link").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(chooser) }
    }
}
