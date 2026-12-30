package com.searchai.app

import com.searchai.app.ai.analysis.AnalysisResultParser
import com.searchai.app.ai.analysis.BatchAnalysisCoordinator
import com.searchai.app.ai.analysis.CharacterAnalysis
import com.searchai.app.ai.analysis.DialogueEntry
import com.searchai.app.ai.analysis.MultiImageComparisonEngine
import com.searchai.app.ai.analysis.SingleImageExecutionOutput
import com.searchai.app.ai.analysis.StructuredImageAnalysis
import com.searchai.app.ai.analysis.StructuredSceneInfo
import com.searchai.app.ai.engine.ExecutionBackend
import com.searchai.app.data.local.dao.BatchReportDao
import com.searchai.app.data.local.entity.BatchReportEntity
import com.searchai.app.data.repository.BatchReportRepository
import com.searchai.app.domain.model.BatchImageItem
import com.searchai.app.domain.model.BatchItemStatus
import com.searchai.app.domain.model.ExportFormat
import com.searchai.app.domain.model.IndividualBatchReport
import com.searchai.app.domain.model.SavedOcrPayload
import com.searchai.app.utils.BatchReportExporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Step 8 JVM tests covering batch queue ordering, sequential execution, progress tracking,
 * failed image handling, cancellation, resume, OOM handling, 12-dimension comparison,
 * character similarity labeling, verbatim dialogue copy/export, Room repository persistence,
 * and memory-aware batch size limits.
 *
 * NOTE: Physical-device tests with real Gemma 4 E2B weights and Photo Picker URIs are NOT executed on JVM.
 */
class MultiImageStep8Test {

    private fun sampleItem(index: Int, name: String = "img_$index.jpg"): BatchImageItem = BatchImageItem(
        index = index,
        itemId = "item_$index",
        uriString = "content://picker/$index",
        fileName = name,
        widthPx = 1024,
        heightPx = 768,
        sizeBytes = 120_000L,
        processingFilePath = "/cache/proc_$index.jpg",
    )

    private fun sampleStructured1(): StructuredImageAnalysis = StructuredImageAnalysis(
        status = "success",
        imageDescription = "Two travelers stand on a station platform at sunset.",
        mainSubject = "Train platform",
        objects = listOf("bench", "lantern", "luggage"),
        scene = StructuredSceneInfo(environment = "Outdoor station", background = "Mountains"),
        colours = listOf("amber", "navy"),
        lighting = "Warm sunset",
        artStyle = "Anime",
        composition = "Rule of thirds",
        characters = listOf(
            CharacterAnalysis(
                characterId = "C1",
                name = "Aoi",
                ageGroup = "Young Adult",
                clothing = listOf("coat", "scarf"),
                accessories = listOf("bag"),
                hairAppearance = "short dark",
                bodyPose = "standing",
                estimatedEmotion = "Neutral",
                emotionConfidence = 70,
                position = "left",
            ),
        ),
        dialogues = listOf(
            DialogueEntry(
                dialogueId = "D1",
                characterId = "C1",
                characterName = "Aoi",
                text = "Hold on... wait!",
                language = "en",
                sourceType = "Speech bubble",
                confidence = 90,
            ),
        ),
    )

    private fun sampleStructured2(): StructuredImageAnalysis = StructuredImageAnalysis(
        status = "success",
        imageDescription = "A traveler waits near a train door at dusk.",
        mainSubject = "Train door",
        objects = listOf("lantern", "ticket"),
        scene = StructuredSceneInfo(environment = "Outdoor station", background = "City lights"),
        colours = listOf("amber", "teal"),
        lighting = "Warm sunset",
        artStyle = "Anime",
        composition = "Centered",
        characters = listOf(
            CharacterAnalysis(
                characterId = "C1",
                name = "Unknown Character",
                ageGroup = "Young Adult",
                clothing = listOf("coat", "scarf"),
                accessories = listOf("watch"),
                hairAppearance = "short dark",
                bodyPose = "walking",
                estimatedEmotion = "Surprised",
                emotionConfidence = 68,
                position = "center",
            ),
        ),
        dialogues = listOf(
            DialogueEntry(
                dialogueId = "D1",
                characterId = "C1",
                characterName = "Unknown Character",
                text = "Did you see that?!",
                language = "en",
                sourceType = "Speech bubble",
                confidence = 45,
                isUncertain = true,
            ),
        ),
    )

    @Test
    fun batchLimits_matchDeviceMemoryProfile() {
        val gb = 1024L * 1024L * 1024L
        assertEquals(2, BatchAnalysisCoordinator.recommendedMaxImages(4 * gb, isLowRamDevice = true))
        assertEquals(4, BatchAnalysisCoordinator.recommendedMaxImages(4 * gb, isLowRamDevice = false))
        assertEquals(6, BatchAnalysisCoordinator.recommendedMaxImages(6 * gb, isLowRamDevice = false))
        assertEquals(8, BatchAnalysisCoordinator.recommendedMaxImages(8 * gb, isLowRamDevice = false))
    }

    @Test
    fun coordinator_executesSequentiallyInOrderTracksProgressAndHandlesFailure() = runBlocking {
        val coordinator = BatchAnalysisCoordinator()
        val executionOrder = mutableListOf<Int>()
        val progressSeen = mutableListOf<Float>()
        val savedIncrementally = mutableListOf<Int>()

        val items = listOf(sampleItem(1), sampleItem(2), sampleItem(3))
        val result = coordinator.runBatch(
            batchId = "batch_test_1",
            title = "Test Batch",
            initialItems = items,
            analyzeSingle = { item ->
                executionOrder.add(item.index)
                when (item.index) {
                    1 -> Result.success(
                        SingleImageExecutionOutput(
                            response = AnalysisResultParser.parseFullAnalysis(
                                """{"main_subject":"A","objects":["bench"]}""",
                                ExecutionBackend.CPU,
                                50L,
                                true,
                            ),
                            ocrOutput = null,
                        ),
                    )
                    2 -> Result.failure(IllegalStateException("Corrupted frame"))
                    else -> Result.success(
                        SingleImageExecutionOutput(
                            response = AnalysisResultParser.parseFullAnalysis(
                                """{"main_subject":"B","objects":["bench","cat"]}""",
                                ExecutionBackend.CPU,
                                60L,
                                true,
                            ),
                        ),
                    )
                }
            },
            onItemCompleted = { item, _ -> savedIncrementally.add(item.index) },
            onProgress = { snap -> progressSeen.add(snap.overallProgressFraction) },
        ).getOrThrow()

        assertEquals(listOf(1, 2, 3), executionOrder)
        assertEquals(listOf(1, 3), savedIncrementally)
        assertEquals(3, result.totalImages)
        assertEquals(2, result.completedImages)
        assertEquals(1, result.failedImages)
        assertEquals(0, result.cancelledImages)
        assertTrue(progressSeen.last() >= 0.99f)
        assertTrue(MultiImageComparisonEngine.validateCombinedReport(result).isEmpty())
    }

    @Test
    fun coordinator_cancellationPreservesCompletedResultsAndSupportsResume() = runBlocking {
        val coordinator = BatchAnalysisCoordinator()
        val items = listOf(sampleItem(1), sampleItem(2), sampleItem(3))
        val completedBuffer = mutableListOf<IndividualBatchReport>()
        val completedItems = mutableListOf<BatchImageItem>()

        val cancelledReport = coordinator.runBatch(
            batchId = "batch_cancel",
            title = "Cancel Test",
            initialItems = items,
            analyzeSingle = { item ->
                if (item.index == 2) throw CancellationException("User cancelled")
                Result.success(
                    SingleImageExecutionOutput(
                        response = AnalysisResultParser.parseFullAnalysis(
                            """{"main_subject":"Done ${item.index}"}""",
                            ExecutionBackend.CPU,
                            20L,
                            true,
                        ),
                    ),
                )
            },
            onItemCompleted = { doneItem, ind ->
                completedItems.add(doneItem)
                completedBuffer.add(ind)
            },
        ).getOrThrow()

        assertEquals(1, cancelledReport.completedImages)
        assertEquals(2, cancelledReport.cancelledImages)

        // Resume remaining pending items without re-running image 1.
        val resumedCalls = mutableListOf<Int>()
        val resumeInput = listOf(completedItems.first(), items[1], items[2])
        val resumed = coordinator.runBatch(
            batchId = "batch_cancel",
            title = "Cancel Test",
            initialItems = resumeInput,
            existingReports = completedBuffer,
            analyzeSingle = { item ->
                resumedCalls.add(item.index)
                Result.success(
                    SingleImageExecutionOutput(
                        response = AnalysisResultParser.parseFullAnalysis(
                            """{"main_subject":"Resumed ${item.index}"}""",
                            ExecutionBackend.CPU,
                            25L,
                            true,
                        ),
                    ),
                )
            },
        ).getOrThrow()

        assertEquals(listOf(2, 3), resumedCalls)
        assertEquals(3, resumed.completedImages)
        assertEquals(0, resumed.cancelledImages)
    }

    @Test
    fun coordinator_handlesOutOfMemoryGracefullyKeepingCompletedReports() = runBlocking {
        val coordinator = BatchAnalysisCoordinator()
        val items = listOf(sampleItem(1), sampleItem(2))
        val report = coordinator.runBatch(
            batchId = "batch_oom",
            title = "OOM Test",
            initialItems = items,
            analyzeSingle = { item ->
                if (item.index == 2) throw OutOfMemoryError("Simulated OOM")
                Result.success(
                    SingleImageExecutionOutput(
                        response = AnalysisResultParser.parseFullAnalysis(
                            """{"main_subject":"Safe 1"}""",
                            ExecutionBackend.CPU,
                            10L,
                            true,
                        ),
                    ),
                )
            },
        ).getOrThrow()

        assertEquals(1, report.completedImages)
        assertEquals(1, report.failedImages)
        assertTrue(report.individualReports[1].errorMessage!!.contains("memory", ignoreCase = true))
    }

    @Test
    fun comparisonEngine_computesSimilaritiesDifferencesUniquesCautiousCharactersAndDialogues() {
        val r1 = IndividualBatchReport(
            imageIndex = 1,
            itemId = "i1",
            imageName = "scene_a.png",
            status = BatchItemStatus.COMPLETED,
            structured = sampleStructured1(),
            ocr = SavedOcrPayload(rawText = "Hold on... wait!", engineName = "ML Kit"),
        )
        val r2 = IndividualBatchReport(
            imageIndex = 2,
            itemId = "i2",
            imageName = "scene_b.png",
            status = BatchItemStatus.COMPLETED,
            structured = sampleStructured2(),
        )
        val combined = MultiImageComparisonEngine.buildCombinedReport("b_1", "Station Pair", listOf(r1, r2))
        assertTrue(MultiImageComparisonEngine.validateCombinedReport(combined).isEmpty())

        val comp = combined.comparison
        assertEquals(12, comp.aspectBreakdown.size)
        assertTrue(comp.similarities.any { it.contains("Anime") || it.contains("Warm sunset") })
        assertTrue(comp.differences.any { it.contains("Main Subjects") })
        assertTrue(comp.uniqueElements.first { it.imageIndex == 1 }.items.contains("bench"))
        assertTrue(comp.uniqueElements.first { it.imageIndex == 2 }.items.contains("ticket"))

        // Image-specific character IDs and cautious similarity wording (never asserts identity).
        val cc = comp.characterComparison.single()
        assertEquals("Img1:C1", cc.firstCharacterId)
        assertEquals("Img2:C1", cc.secondCharacterId)
        assertEquals("Potentially similar-looking characters", cc.label)
        assertTrue(cc.note.contains("does NOT confirm", ignoreCase = true))

        // Dialogue comparison preserves exact punctuation & spelling.
        assertEquals(2, comp.dialogueComparison.size)
        assertEquals("Hold on... wait!", comp.dialogueComparison[0].originalText)
        assertEquals("Did you see that?!", comp.dialogueComparison[1].originalText)
        assertTrue(comp.dialogueComparison[1].isUncertain)
    }

    @Test
    fun exporter_generatesValidTxtJsonAndDialogueCopyVariants() {
        val r1 = IndividualBatchReport(1, "i1", "a.png", status = BatchItemStatus.COMPLETED, structured = sampleStructured1())
        val r2 = IndividualBatchReport(2, "i2", "b.png", status = BatchItemStatus.COMPLETED, structured = sampleStructured2())
        val combined = MultiImageComparisonEngine.buildCombinedReport("b_exp", "Export / Pair: 1", listOf(r1, r2))

        val txt = BatchReportExporter.export(combined, ExportFormat.TXT)
        assertTrue(txt.contains("Combined Multi-Image Report"))
        assertTrue(txt.contains("Potentially similar-looking characters"))
        assertTrue(txt.contains("Hold on... wait!"))
        assertTrue(txt.contains("Did you see that?!"))

        val json = BatchReportExporter.export(combined, ExportFormat.JSON)
        assertTrue(json.contains("\"batch_id\": \"b_exp\""))
        assertTrue(json.contains("\"individual_reports\""))
        assertTrue(json.contains("\"character_comparison\""))
        assertTrue(json.contains("\"dialogue_comparison\""))

        val img1Dlg = BatchReportExporter.formatDialoguesByImage(combined, 1)
        assertTrue(img1Dlg.contains("Hold on... wait!"))
        assertFalse(img1Dlg.contains("Did you see that?!"))

        assertEquals("export_pair_1.txt", BatchReportExporter.buildSuggestedFileName(combined.title, ExportFormat.TXT))
        assertEquals("export_pair_1.json", BatchReportExporter.buildSuggestedFileName(combined.title, ExportFormat.JSON))
    }

    @Test
    fun batchRepository_savesReopensSearchesAndDeletesCleanly() = runBlocking {
        val dao = FakeBatchReportDao()
        val repo = BatchReportRepository(dao)
        val r1 = IndividualBatchReport(1, "i1", "station_a.png", managedImagePath = "/private/a.png", status = BatchItemStatus.COMPLETED, structured = sampleStructured1())
        val r2 = IndividualBatchReport(2, "i2", "station_b.png", managedImagePath = "/private/b.png", status = BatchItemStatus.COMPLETED, structured = sampleStructured2())
        val combined = MultiImageComparisonEngine.buildCombinedReport("b_room", "Station Set", listOf(r1, r2))

        val savedId = repo.saveOrUpdate(combined)
        val reopened = repo.getById(savedId)!!
        assertEquals("b_room", reopened.batchId)
        assertEquals(2, reopened.report.individualReports.size)
        assertEquals(listOf("/private/a.png", "/private/b.png"), reopened.thumbnailPaths)

        // Update same batch_id replaces cleanly without duplicating row.
        val updatedId = repo.saveOrUpdate(combined.copy(title = "Station Updated"))
        assertEquals(savedId, updatedId)
        assertEquals(1, repo.observeAllBatchReports().first().size)
        assertEquals("Station Updated", repo.searchBatchReports("Aoi").first().single().title)
        assertTrue(repo.searchBatchReports("volcano").first().isEmpty())

        repo.deleteBatchReport(savedId)
        assertTrue(repo.observeAllBatchReports().first().isEmpty())
    }

    private class FakeBatchReportDao : BatchReportDao {
        private var nextId = 1L
        private val items = mutableMapOf<Long, BatchReportEntity>()
        private val flow = MutableStateFlow<List<BatchReportEntity>>(emptyList())

        private fun emit() {
            flow.value = items.values.sortedByDescending { it.createdAtEpochMs }
        }

        override suspend fun insert(entity: BatchReportEntity): Long {
            val id = if (entity.id == 0L) nextId++ else entity.id
            items[id] = entity.copy(id = id)
            emit()
            return id
        }

        override suspend fun update(entity: BatchReportEntity) {
            items[entity.id] = entity
            emit()
        }

        override suspend fun getById(id: Long): BatchReportEntity? = items[id]

        override suspend fun getByBatchId(batchId: String): BatchReportEntity? =
            items.values.firstOrNull { it.batchId == batchId }

        override fun observeAll(): Flow<List<BatchReportEntity>> = flow

        override fun search(query: String): Flow<List<BatchReportEntity>> {
            val q = query.lowercase()
            return flow.map { list ->
                list.filter { it.title.lowercase().contains(q) || it.searchText.lowercase().contains(q) }
            }
        }

        override suspend fun deleteById(id: Long) {
            items.remove(id)
            emit()
        }

        override suspend fun deleteAll() {
            items.clear()
            emit()
        }
    }
}
