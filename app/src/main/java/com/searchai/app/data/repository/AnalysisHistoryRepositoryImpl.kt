package com.searchai.app.data.repository

import com.searchai.app.data.image.HistoryImageManager
import com.searchai.app.data.local.dao.AnalysisHistoryDao
import com.searchai.app.data.local.dao.ImageMetadataDao
import com.searchai.app.data.local.entity.AnalysisHistoryEntity
import com.searchai.app.data.local.entity.ImageMetadataEntity
import com.searchai.app.domain.model.AnalysisHistoryItem
import com.searchai.app.domain.model.AnalysisStatus
import com.searchai.app.domain.model.SaveReportRequest
import com.searchai.app.domain.model.SaveReportResult
import com.searchai.app.domain.model.SavedAnalysisPayload
import com.searchai.app.domain.model.SavedHistoryReport
import com.searchai.app.domain.repository.AnalysisHistoryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.MessageDigest

/**
 * Room-backed implementation of [AnalysisHistoryRepository] with persistent app-private
 * image management, duplicate detection, and reference-counted image cleanup.
 */
class AnalysisHistoryRepositoryImpl(
    private val historyDao: AnalysisHistoryDao,
    private val imageMetadataDao: ImageMetadataDao? = null,
    private val imageManager: HistoryImageManager? = null,
) : AnalysisHistoryRepository {
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    override fun observeHistory(): Flow<List<AnalysisHistoryItem>> {
        return historyDao.observeAll().map { entities ->
            entities.map { entity -> entity.toHistoryItem() }
        }
    }

    override fun observeSavedReports(): Flow<List<SavedHistoryReport>> {
        return historyDao.observeAll().map { entities ->
            entities.map { entity -> entity.toSavedReport() }
        }
    }

    override fun searchSavedReports(query: String): Flow<List<SavedHistoryReport>> {
        val cleaned = query.trim()
        val source = if (cleaned.isEmpty()) historyDao.observeAll() else historyDao.search(cleaned)
        return source.map { entities -> entities.map { it.toSavedReport() } }
    }

    override suspend fun getReportById(id: Long): SavedHistoryReport? = withContext(Dispatchers.IO) {
        historyDao.getById(id)?.toSavedReport()
    }

    override suspend fun saveReport(request: SaveReportRequest): SaveReportResult =
        withContext(Dispatchers.IO) {
            val structured = request.payload.structured
            val hasAiResult = structured != null || request.payload.rawAiOutput.isNotBlank()
            val hasOcrResult = !request.payload.ocr?.rawText.isNullOrBlank()
            if (!hasAiResult && !hasOcrResult) {
                return@withContext SaveReportResult.Rejected(
                    "Cannot save an empty or incomplete analysis report.",
                )
            }
            if (structured != null && structured.status.equals("error", ignoreCase = true)) {
                return@withContext SaveReportResult.Rejected(
                    "Failed analysis results cannot be saved as a completed report.",
                )
            }

            val serializedPayload = json.encodeToString(request.payload)
            val now = System.currentTimeMillis()
            val safeTitle = request.title.trim().ifBlank {
                structured?.mainSubject?.takeIf { it.isNotBlank() }
                    ?: request.imageName.ifBlank { "Untitled Report" }
            }

            // Persist image into app-private history storage (content-addressed, no duplicates).
            val persistedImage = imageManager?.persistImage(
                sourceFilePath = request.sourceFilePath,
                sourceUriString = request.imageUri,
                preferredMimeType = request.mimeType,
            )?.getOrNull()

            val managedPath = persistedImage?.managedPath.orEmpty()
            val imageHash = persistedImage?.contentHash.orEmpty()
            val fingerprint = computeContentFingerprint(imageHash, serializedPayload)

            // Update existing report path
            if (request.existingReportId != null && !request.forceSaveAsNew) {
                val existing = historyDao.getById(request.existingReportId)
                if (existing != null) {
                    val finalPath = managedPath.ifBlank { existing.managedImagePath }
                    val updatedEntity = buildEntityFromRequest(
                        id = existing.id,
                        imageMetadataId = existing.imageMetadataId,
                        title = safeTitle,
                        request = request,
                        serializedPayload = serializedPayload,
                        managedPath = finalPath,
                        imageHash = imageHash.ifBlank { existing.imageContentHash },
                        fingerprint = fingerprint,
                        isFavourite = existing.isFavourite,
                        createdAt = existing.createdAtEpochMs,
                        analysisDate = now,
                    )
                    historyDao.update(updatedEntity)
                    // Cleanup old image only if replaced and no other report references it.
                    if (existing.managedImagePath.isNotBlank() &&
                        existing.managedImagePath != finalPath &&
                        historyDao.countImageReferences(existing.managedImagePath) == 0
                    ) {
                        imageManager?.deleteIfOwned(existing.managedImagePath)
                    }
                    return@withContext SaveReportResult.Saved(existing.id, updatedExisting = true)
                }
            }

            // Duplicate prevention (skipped when user explicitly chooses Save Analysis As)
            if (!request.forceSaveAsNew) {
                val duplicate = historyDao.findByFingerprint(fingerprint)
                if (duplicate != null) {
                    return@withContext SaveReportResult.DuplicateDetected(
                        existingReportId = duplicate.id,
                        existingTitle = duplicate.title.ifBlank { duplicate.imageName },
                    )
                }
            }

            val metaDao = imageMetadataDao
                ?: return@withContext SaveReportResult.Rejected("Database metadata store unavailable.")

            val metadataId = metaDao.insert(
                ImageMetadataEntity(
                    localUri = managedPath.ifBlank { request.imageUri },
                    fileName = request.imageName.ifBlank { "image" },
                    mimeType = request.mimeType ?: "image/jpeg",
                    widthPx = request.imageWidth,
                    heightPx = request.imageHeight,
                    sizeBytes = request.imageSize,
                    capturedAtEpochMs = null,
                    createdAtEpochMs = now,
                ),
            )

            val insertedId = historyDao.insert(
                buildEntityFromRequest(
                    id = 0L,
                    imageMetadataId = metadataId,
                    title = safeTitle,
                    request = request,
                    serializedPayload = serializedPayload,
                    managedPath = managedPath,
                    imageHash = imageHash,
                    fingerprint = fingerprint,
                    isFavourite = false,
                    createdAt = now,
                    analysisDate = now,
                ),
            )

            SaveReportResult.Saved(insertedId, updatedExisting = false)
        }

    override suspend fun renameReport(id: Long, newTitle: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val cleaned = newTitle.trim()
            if (cleaned.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("Report title cannot be empty."))
            }
            runCatching { historyDao.renameReport(id, cleaned) }
        }

    override suspend fun setFavourite(id: Long, isFavourite: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching { historyDao.setFavourite(id, isFavourite) }
        }

    override suspend fun deleteReport(id: Long): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val existing = historyDao.getById(id) ?: return@runCatching
            val path = existing.managedImagePath
            historyDao.deleteById(id)
            if (path.isNotBlank() && historyDao.countImageReferences(path) == 0) {
                imageManager?.deleteIfOwned(path)
            }
        }
    }

    override suspend fun deleteReports(ids: List<Long>): Result<Unit> = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext Result.success(Unit)
        runCatching {
            val candidatePaths = historyDao.getManagedImagePathsByIds(ids).distinct()
            historyDao.deleteByIds(ids)
            candidatePaths.forEach { path ->
                if (path.isNotBlank() && historyDao.countImageReferences(path) == 0) {
                    imageManager?.deleteIfOwned(path)
                }
            }
        }
    }

    override suspend fun deleteAllReports(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val allPaths = historyDao.getAllManagedImagePaths()
            historyDao.deleteAll()
            allPaths.forEach { path ->
                imageManager?.deleteIfOwned(path)
            }
        }
    }

    private fun buildEntityFromRequest(
        id: Long,
        imageMetadataId: Long,
        title: String,
        request: SaveReportRequest,
        serializedPayload: String,
        managedPath: String,
        imageHash: String,
        fingerprint: String,
        isFavourite: Boolean,
        createdAt: Long,
        analysisDate: Long,
    ): AnalysisHistoryEntity {
        val structured = request.payload.structured
        val characterNames = structured?.characters.orEmpty()
            .map { it.name }
            .filter { it.isNotBlank() }
            .joinToString(" | ")
        val dialogueTexts = structured?.dialogues.orEmpty()
            .flatMap { entry ->
                listOfNotNull(
                    entry.text.takeIf { it.isNotBlank() },
                    request.payload.editedDialogues[entry.dialogueId]?.takeIf { it.isNotBlank() },
                )
            }
            .distinct()
            .joinToString(" | ")

        return AnalysisHistoryEntity(
            id = id,
            imageMetadataId = imageMetadataId,
            prompt = null,
            status = AnalysisStatus.COMPLETED.name,
            modelIdentifier = request.modelIdentifier,
            createdAtEpochMs = createdAt,
            completedAtEpochMs = analysisDate,
            title = title,
            imageUri = request.imageUri,
            managedImagePath = managedPath,
            imageName = request.imageName,
            imageWidth = request.imageWidth,
            imageHeight = request.imageHeight,
            imageSize = request.imageSize,
            analysisDate = analysisDate,
            imageDescription = structured?.imageDescription.orEmpty().ifBlank { request.payload.rawAiOutput.take(280) },
            mainSubject = structured?.mainSubject.orEmpty(),
            completeAnalysisJson = serializedPayload,
            ocrText = request.payload.ocr?.rawText.orEmpty(),
            characterNamesSearch = characterNames,
            dialogueTextSearch = dialogueTexts,
            characterCount = structured?.let { maxOf(it.characterCount, it.characters.size) } ?: 0,
            dialogueCount = structured?.dialogues?.size ?: 0,
            isFavourite = isFavourite,
            imageContentHash = imageHash,
            contentFingerprint = fingerprint,
        )
    }

    private fun AnalysisHistoryEntity.toHistoryItem(): AnalysisHistoryItem {
        val parsedStatus = runCatching { AnalysisStatus.valueOf(status) }
            .getOrDefault(AnalysisStatus.PENDING)
        return AnalysisHistoryItem(
            id = id,
            imageMetadataId = imageMetadataId,
            prompt = prompt,
            status = parsedStatus,
            modelIdentifier = modelIdentifier,
            createdAtEpochMs = createdAtEpochMs,
            completedAtEpochMs = completedAtEpochMs,
        )
    }

    private fun AnalysisHistoryEntity.toSavedReport(): SavedHistoryReport {
        val decodedPayload = if (completeAnalysisJson.isNotBlank()) {
            runCatching { json.decodeFromString<SavedAnalysisPayload>(completeAnalysisJson) }
                .getOrDefault(SavedAnalysisPayload())
        } else {
            SavedAnalysisPayload()
        }
        return SavedHistoryReport(
            id = id,
            title = title.ifBlank { imageName.ifBlank { "Report #$id" } },
            imageUri = imageUri,
            managedImagePath = managedImagePath,
            imageName = imageName.ifBlank { "Unnamed Image" },
            imageWidth = imageWidth,
            imageHeight = imageHeight,
            imageSize = imageSize,
            analysisDateEpochMs = if (analysisDate > 0L) analysisDate else createdAtEpochMs,
            imageDescription = imageDescription,
            mainSubject = mainSubject,
            characterCount = characterCount,
            dialogueCount = dialogueCount,
            isFavourite = isFavourite,
            modelIdentifier = modelIdentifier,
            completeAnalysisJson = completeAnalysisJson,
            payload = decodedPayload,
        )
    }

    companion object {
        fun computeContentFingerprint(imageHash: String, serializedPayload: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
            digest.update(imageHash.toByteArray(Charsets.UTF_8))
            digest.update("|".toByteArray(Charsets.UTF_8))
            digest.update(serializedPayload.toByteArray(Charsets.UTF_8))
            return digest.digest().joinToString("") { "%02x".format(it) }.take(32)
        }
    }
}
