package com.ytmandroid.app.data.api

object ArtworkUtils {

    fun upgradeThumbnail(url: String?, targetPx: Int = 544, highResEnabled: Boolean = true): String? {
        if (url.isNullOrBlank()) return null
        val normalized = if (url.startsWith("//")) "https:$url" else url
        val px = if (highResEnabled) targetPx else minOf(targetPx, 256)

        if (normalized.contains("googleusercontent.com") || normalized.contains("ggpht.com")) {
            val eqIdx = normalized.lastIndexOf('=')
            if (eqIdx > 0) {
                val prefix = normalized.substring(0, eqIdx)
                val opts = normalized.substring(eqIdx + 1)
                val crop = isSquareCrop(opts)
                return "${prefix}=w${px}-h${px}${if (crop) "-p" else ""}-l90-rj"
            }
        }

        if (normalized.contains("i.ytimg.com/vi/") && highResEnabled) {
            val after = normalized.substringAfter("i.ytimg.com/vi/")
            val videoId = after.substringBefore('/').takeIf { it.isNotBlank() }
            if (videoId != null) {
                return "https://i.ytimg.com/vi/$videoId/hq720.jpg"
            }
        }

        return normalized
    }

    fun heroArtwork(url: String?, highResEnabled: Boolean = true): String? {
        return upgradeThumbnail(url, targetPx = 1080, highResEnabled = highResEnabled)
    }

    private fun isSquareCrop(opts: String): Boolean {
        val parts = opts.split('-')
        if (!parts.any { it == "p" || it == "c" }) return false
        if (parts.any { p -> p.startsWith("s") && p.drop(1).toIntOrNull() != null }) return true
        val w = parts.firstNotNullOfOrNull { p -> p.takeIf { it.startsWith("w") }?.drop(1)?.toIntOrNull() }
        val h = parts.firstNotNullOfOrNull { p -> p.takeIf { it.startsWith("h") }?.drop(1)?.toIntOrNull() }
        return w != null && h != null && w == h
    }
}
