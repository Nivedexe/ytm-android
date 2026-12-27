package com.ytmandroid.app.data.importer

import android.content.Context
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

interface ImportStateStorage {
    fun read(): String?
    fun write(content: String)
    fun clear()
}

class FileImportStateStorage(private val targetFile: File) : ImportStateStorage {
    constructor(context: Context) : this(File(context.applicationContext.filesDir, STATE_FILE_NAME))

    override fun read(): String? {
        if (!targetFile.exists()) return null
        return runCatching { targetFile.readText(Charsets.UTF_8) }.getOrNull()
    }

    override fun write(content: String) {
        targetFile.parentFile?.mkdirs()
        val tmp = File(targetFile.parentFile, "${targetFile.name}.tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (!tmp.renameTo(targetFile)) {
            targetFile.writeText(content, Charsets.UTF_8)
            tmp.delete()
        }
    }

    override fun clear() {
        runCatching { targetFile.delete() }
    }

    private companion object {
        const val STATE_FILE_NAME = "ytm_playlist_import_state.json"
    }
}

/**
 * Persists active import drafts, partial playlist creation progress, and completed import history
 * so interrupted imports recover safely across process restarts without duplicate playlists.
 */
class ImportProgressManager(
    private val storage: ImportStateStorage
) {
    private val json = Json { ignoreUnknownKeys = true }
    private var state: PersistedImportState = loadFromStorage()

    private fun loadFromStorage(): PersistedImportState {
        val raw = storage.read()?.takeIf { it.isNotBlank() } ?: return PersistedImportState()
        return runCatching { json.decodeFromString<PersistedImportState>(raw) }
            .getOrDefault(PersistedImportState())
    }

    @Synchronized
    fun currentState(): PersistedImportState = state

    @Synchronized
    fun updateActiveSession(
        drafts: List<PlaylistImportDraft>,
        activeIndex: Int,
        stage: ImportStage
    ) {
        state = state.copy(
            activeDrafts = drafts,
            activeDraftIndex = activeIndex.coerceIn(0, (drafts.size - 1).coerceAtLeast(0)),
            stage = stage
        )
        persist()
    }

    @Synchronized
    fun recordCompletedImport(record: CompletedImportRecord) {
        val deduped = state.completedImports.filterNot { it.sourceKey == record.sourceKey }
        state = state.copy(
            completedImports = (listOf(record) + deduped).take(50)
        )
        persist()
    }

    @Synchronized
    fun findPreviousImport(sourceKey: String): CompletedImportRecord? =
        state.completedImports.firstOrNull { it.sourceKey == sourceKey }

    @Synchronized
    fun clearActiveDrafts() {
        state = state.copy(
            activeDrafts = emptyList(),
            activeDraftIndex = 0,
            stage = ImportStage.IDLE
        )
        persist()
    }

    private fun persist() {
        runCatching {
            storage.write(json.encodeToString(state))
        }
    }
}
