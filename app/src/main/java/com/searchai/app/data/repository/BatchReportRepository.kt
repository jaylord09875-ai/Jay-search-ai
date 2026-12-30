package com.searchai.app.data.repository

import com.searchai.app.data.local.dao.BatchReportDao
import com.searchai.app.data.local.entity.BatchReportEntity
import com.searchai.app.domain.model.CombinedBatchReport
import com.searchai.app.domain.model.SavedBatchReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Offline Room repository for combined multi-image batch reports (Module 9).
 * Deleting a batch report does NOT delete individual history entries or shared managed images.
 */
class BatchReportRepository(
    private val batchReportDao: BatchReportDao,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    fun observeAllBatchReports(): Flow<List<SavedBatchReport>> =
        batchReportDao.observeAll().map { list -> list.map { it.toDomain() } }

    fun searchBatchReports(query: String): Flow<List<SavedBatchReport>> {
        val cleaned = query.trim()
        val source = if (cleaned.isEmpty()) batchReportDao.observeAll() else batchReportDao.search(cleaned)
        return source.map { list -> list.map { it.toDomain() } }
    }

    suspend fun getById(id: Long): SavedBatchReport? = withContext(Dispatchers.IO) {
        batchReportDao.getById(id)?.toDomain()
    }

    suspend fun saveOrUpdate(report: CombinedBatchReport): Long = withContext(Dispatchers.IO) {
        val existing = batchReportDao.getByBatchId(report.batchId)
        val thumbPaths = report.individualReports
            .mapNotNull { it.managedImagePath.takeIf(String::isNotBlank) }
            .distinct()
        val searchTokens = buildSearchText(report)
        val serialized = json.encodeToString(report)
        val thumbsJson = json.encodeToString(thumbPaths)

        if (existing != null) {
            batchReportDao.update(
                existing.copy(
                    title = report.title,
                    totalImages = report.totalImages,
                    completedImages = report.completedImages,
                    failedImages = report.failedImages,
                    cancelledImages = report.cancelledImages,
                    searchText = searchTokens,
                    combinedReportJson = serialized,
                    thumbnailPathsJson = thumbsJson,
                ),
            )
            existing.id
        } else {
            batchReportDao.insert(
                BatchReportEntity(
                    batchId = report.batchId,
                    title = report.title,
                    createdAtEpochMs = report.createdAtEpochMs,
                    totalImages = report.totalImages,
                    completedImages = report.completedImages,
                    failedImages = report.failedImages,
                    cancelledImages = report.cancelledImages,
                    searchText = searchTokens,
                    combinedReportJson = serialized,
                    thumbnailPathsJson = thumbsJson,
                ),
            )
        }
    }

    suspend fun deleteBatchReport(id: Long): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching { batchReportDao.deleteById(id) }
    }

    private fun BatchReportEntity.toDomain(): SavedBatchReport {
        val decodedReport = runCatching {
            json.decodeFromString<CombinedBatchReport>(combinedReportJson)
        }.getOrElse {
            CombinedBatchReport(
                batchId = batchId,
                title = title,
                createdAtEpochMs = createdAtEpochMs,
                totalImages = totalImages,
                completedImages = completedImages,
                failedImages = failedImages,
                cancelledImages = cancelledImages,
            )
        }
        val decodedThumbs = runCatching {
            json.decodeFromString<List<String>>(thumbnailPathsJson)
        }.getOrDefault(emptyList())

        return SavedBatchReport(
            id = id,
            batchId = batchId,
            title = title,
            createdAtEpochMs = createdAtEpochMs,
            totalImages = totalImages,
            completedImages = completedImages,
            failedImages = failedImages,
            cancelledImages = cancelledImages,
            thumbnailPaths = decodedThumbs,
            report = decodedReport,
        )
    }

    companion object {
        fun buildSearchText(report: CombinedBatchReport): String = buildString {
            append(report.title).append(' ')
            report.individualReports.forEach { ind ->
                append(ind.imageName).append(' ')
                ind.structured?.let { s ->
                    append(s.mainSubject).append(' ')
                    s.characters.forEach { append(it.name).append(' ') }
                    s.dialogues.forEach { append(it.text).append(' ') }
                }
            }
        }.trim()
    }
}
