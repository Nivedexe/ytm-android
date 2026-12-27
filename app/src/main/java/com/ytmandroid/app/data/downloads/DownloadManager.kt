package com.ytmandroid.app.data.downloads

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.ytmandroid.app.data.api.InnerTubeClient
import com.ytmandroid.app.data.lyrics.LyricsClient
import com.ytmandroid.app.data.model.DownloadedTrack
import com.ytmandroid.app.data.model.Track
import com.ytmandroid.app.data.settings.AudioQuality
import com.ytmandroid.app.data.settings.DownloadFormat
import com.ytmandroid.app.data.settings.DownloadLyricsMode
import com.ytmandroid.app.data.settings.LyricsSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

class DownloadManager(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }

    private val indexFile = File(appContext.filesDir, "downloads.json")
    private val downloadDir: File
        get() {
            val base = appContext.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: appContext.filesDir
            return File(base, "ytm_downloads").apply { mkdirs() }
        }

    private val _downloads = MutableStateFlow(loadIndex())
    val downloads: StateFlow<List<DownloadedTrack>> = _downloads.asStateFlow()

    private val _activeProgress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val activeProgress: StateFlow<Map<String, Float>> = _activeProgress.asStateFlow()

    private val _errors = MutableStateFlow<Map<String, String>>(emptyMap())
    val errors: StateFlow<Map<String, String>> = _errors.asStateFlow()

    private fun loadIndex(): List<DownloadedTrack> {
        if (!indexFile.exists()) return emptyList()
        return runCatching {
            val list = json.decodeFromString<List<DownloadedTrack>>(indexFile.readText())
            list.filter { File(it.localPath).exists() }
        }.getOrDefault(emptyList())
    }

    private fun saveIndex(items: List<DownloadedTrack>) {
        runCatching {
            indexFile.writeText(json.encodeToString(items))
        }
    }

    fun getLocalFile(videoId: String): DownloadedTrack? {
        return _downloads.value.firstOrNull { it.id == videoId && File(it.localPath).exists() }
    }

    fun reloadFromDisk(): List<DownloadedTrack> {
        val loaded = loadIndex()
        _downloads.value = loaded
        return loaded
    }

    fun isDownloaded(videoId: String): Boolean = getLocalFile(videoId) != null

    fun downloadTrack(
        track: Track,
        format: DownloadFormat,
        saveToPublicMusic: Boolean,
        lyricsMode: DownloadLyricsMode = DownloadLyricsMode.OFF,
        subfolderName: String? = null
    ) {
        if (_activeProgress.value.containsKey(track.id)) return
        _errors.update { it - track.id }
        _activeProgress.update { it + (track.id to 0f) }

        scope.launch {
            runCatching {
                val wantAac = format == DownloadFormat.M4A_AAC
                val candidates = InnerTubeClient.resolveDownloadStreams(
                    videoId = track.id,
                    quality = AudioQuality.HIGH,
                    wantAacOnly = wantAac
                )
                val destDir = if (!subfolderName.isNullOrBlank()) {
                    File(downloadDir, sanitizeFilename(subfolderName)).apply { mkdirs() }
                } else {
                    downloadDir
                }

                var wonExt = "m4a"
                var wonFormatLabel = "M4A"
                var wonTargetFile = File(destDir, "${track.id}.m4a")
                var lastErr: Throwable? = null
                var succeeded = false

                for (stream in candidates) {
                    val ext = if (wantAac || !stream.codecLabel.startsWith("OPUS")) "m4a" else "webm"
                    val formatLabel = if (ext == "m4a") "M4A" else "OPUS"
                    val targetFile = File(destDir, "${track.id}.$ext")
                    val partFile = File(destDir, "${track.id}.$ext.part")

                    val attempt = runCatching {
                        val req = Request.Builder()
                            .url(stream.url)
                            .header("User-Agent", stream.userAgent)
                            .get()
                            .build()

                        InnerTubeClient.httpClient.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) throw IOException("Download HTTP ${resp.code}")
                            val body = resp.body ?: throw IOException("Empty download body")
                            val total = body.contentLength()
                            var downloaded = 0L
                            val buf = ByteArray(32 * 1024)
                            body.byteStream().use { input ->
                                FileOutputStream(partFile).use { output ->
                                    while (true) {
                                        val read = input.read(buf)
                                        if (read < 0) break
                                        output.write(buf, 0, read)
                                        downloaded += read
                                        if (total > 0L) {
                                            val pct = (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                                            _activeProgress.update { it + (track.id to pct) }
                                        }
                                    }
                                }
                            }
                        }

                        if (targetFile.exists()) targetFile.delete()
                        if (!partFile.renameTo(targetFile)) {
                            partFile.copyTo(targetFile, overwrite = true)
                            partFile.delete()
                        }
                    }

                    if (attempt.isSuccess) {
                        wonExt = ext
                        wonFormatLabel = formatLabel
                        wonTargetFile = targetFile
                        succeeded = true
                        break
                    } else {
                        partFile.delete()
                        lastErr = attempt.exceptionOrNull()
                    }
                }

                if (!succeeded) {
                    throw lastErr ?: IOException("Download failed")
                }

                val ext = wonExt
                val formatLabel = wonFormatLabel
                val targetFile = wonTargetFile

                if (lyricsMode != DownloadLyricsMode.OFF) {
                    runCatching {
                        val lyrics = LyricsClient.fetchLyrics(track, LyricsSource.AUTO)
                        if (lyrics != null) {
                            val lrcExt = if (lyricsMode == DownloadLyricsMode.TIMED && lyrics.isSynced) "lrc" else "txt"
                            val lrcText = if (lrcExt == "lrc") lyrics.toLrcString() else lyrics.toPlainString()
                            File(destDir, "${track.id}.$lrcExt").writeText(lrcText)
                        }
                    }
                }

                if (saveToPublicMusic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    runCatching { exportToPublicMusic(track, targetFile, ext, subfolderName) }
                }

                val entry = DownloadedTrack(
                    id = track.id,
                    title = track.title,
                    artist = track.artist,
                    album = track.album,
                    durationSec = track.durationSec,
                    thumbnailUrl = track.thumbnailUrl,
                    localPath = targetFile.absolutePath,
                    sizeBytes = targetFile.length(),
                    formatLabel = formatLabel,
                    downloadedAtMs = System.currentTimeMillis()
                )
                _downloads.update { list ->
                    val next = listOf(entry) + list.filterNot { it.id == track.id }
                    saveIndex(next)
                    next
                }
            }.onFailure { err ->
                _errors.update { it + (track.id to (err.message ?: "Download failed")) }
            }
            _activeProgress.update { it - track.id }
        }
    }

    private fun exportToPublicMusic(track: Track, file: File, ext: String, subfolder: String?) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val mime = if (ext == "m4a") "audio/mp4" else "audio/webm"
        val safeName = sanitizeFilename("${track.artist.ifBlank { "YouTube Music" }} - ${track.title}") + ".$ext"
        val relPath = if (!subfolder.isNullOrBlank()) {
            "${Environment.DIRECTORY_MUSIC}/YTM Mobile/${sanitizeFilename(subfolder)}"
        } else {
            "${Environment.DIRECTORY_MUSIC}/YTM Mobile"
        }
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, safeName)
            put(MediaStore.Audio.Media.TITLE, track.title)
            put(MediaStore.Audio.Media.ARTIST, track.artist)
            put(MediaStore.Audio.Media.MIME_TYPE, mime)
            put(MediaStore.Audio.Media.RELATIVE_PATH, relPath)
            put(MediaStore.Audio.Media.IS_MUSIC, 1)
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val resolver = appContext.contentResolver
        val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) ?: return
        try {
            resolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { input -> input.copyTo(out) }
            }
            values.clear()
            values.put(MediaStore.Audio.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    private fun sanitizeFilename(name: String): String {
        return name.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(100).trim().ifEmpty { "YTM" }
    }

    suspend fun deleteDownload(videoId: String) = withContext(Dispatchers.IO) {
        val existing = _downloads.value.firstOrNull { it.id == videoId }
        if (existing != null) {
            val f = File(existing.localPath)
            runCatching { f.delete() }
            runCatching { File(f.parentFile, "$videoId.lrc").delete() }
            runCatching { File(f.parentFile, "$videoId.txt").delete() }
        }
        _downloads.update { list ->
            val next = list.filterNot { it.id == videoId }
            saveIndex(next)
            next
        }
    }

    suspend fun deleteAllDownloads() = withContext(Dispatchers.IO) {
        for (item in _downloads.value) {
            runCatching { File(item.localPath).delete() }
        }
        _downloads.value = emptyList()
        saveIndex(emptyList())
    }
}
