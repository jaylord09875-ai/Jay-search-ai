package com.searchai.app

import com.searchai.app.ai.analysis.CharacterAnalysis
import com.searchai.app.ai.analysis.DialogueEntry
import com.searchai.app.ai.analysis.StructuredSceneInfo
import com.searchai.app.ai.analysis.StructuredImageAnalysis
import com.searchai.app.ai.engine.ExecutionBackend
import com.searchai.app.data.image.HistoryImageManager
import com.searchai.app.data.local.dao.AnalysisHistoryDao
import com.searchai.app.data.local.dao.ImageMetadataDao
import com.searchai.app.data.local.entity.AnalysisHistoryEntity
import com.searchai.app.data.local.entity.ImageMetadataEntity
import com.searchai.app.data.repository.AnalysisHistoryRepositoryImpl
import com.searchai.app.domain.model.ExportFormat
import com.searchai.app.domain.model.HistoryFilter
import com.searchai.app.domain.model.SaveReportRequest
import com.searchai.app.domain.model.SaveReportResult
import com.searchai.app.domain.model.SavedAnalysisPayload
import com.searchai.app.domain.model.SavedHistoryReport
import com.searchai.app.domain.model.SavedOcrPayload
import com.searchai.app.domain.usecase.DeleteAnalysisUseCase
import com.searchai.app.domain.usecase.ExportAnalysisUseCase
import com.searchai.app.domain.usecase.GetAnalysisHistoryUseCase
import com.searchai.app.domain.usecase.SaveAnalysisUseCase
import com.searchai.app.domain.usecase.SearchAnalysisHistoryUseCase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryStep6Test {

    private fun sampleStructured(
        status: String = "success",
        mainSubject: String = "Harbor dusk",
        characters: List<CharacterAnalysis> = listOf(
            CharacterAnalysis(
                characterId = "char_1",
                name = "Aoi",
                ageGroup = "Young Adult",
                clothing = listOf("Coat"),
                estimatedEmotion = "Neutral",
                emotionConfidence = 72,
            ),
            CharacterAnalysis(
                characterId = "char_2",
                name = "Unknown Character",
                ageGroup = "Unknown",
                estimatedEmotion = "Unclear",
                emotionConfidence = 20,
            ),
        ),
        dialogues: List<DialogueEntry> = listOf(
            DialogueEntry(
                dialogueId = "dlg_1",
                characterId = "char_1",
                characterName = "Aoi",
                text = "Hold steady!",
                language = "en",
                sourceType = "speech bubble",
                confidence = 91,
                isUncertain = false,
            ),
        ),
    ): StructuredImageAnalysis = StructuredImageAnalysis(
        status = status,
        imageDescription = "Two characters stand by a calm harbor at sunset.",
        mainSubject = mainSubject,
        objects = listOf("boat", "lantern"),
        scene = StructuredSceneInfo(
            environment = "Outdoor harbor",
            foreground = "Pier railing",
            background = "Distant skyline",
        ),
        characters = characters,
        characterCount = characters.size,
        dialogues = dialogues,
        colours = listOf("amber", "indigo"),
        lighting = "Warm sunset backlight",
        artStyle = "Anime",
        imageQuality = "Sharp",
        uncertainties = listOf("Background figure face is obscured."),
    )

    private fun samplePayload(
        structured: StructuredImageAnalysis? = sampleStructured(),
        rawAiOutput: String = """{"status":"success"}""",
        editedDialogues: Map<String, String> = mapOf("dlg_1" to "Hold steady, now!"),
        ocrText: String = "HARBOR PIER 4",
    ): SavedAnalysisPayload = SavedAnalysisPayload(
        structured = structured,
        ocr = SavedOcrPayload(
            rawText = ocrText,
            detectedLanguages = listOf("en"),
            engineName = "ML Kit v2 (Offline)",
            durationMs = 140L,
        ),
        rawAiOutput = rawAiOutput,
        backendUsed = ExecutionBackend.CPU,
        inferenceDurationMs = 820L,
        visionInputVerified = true,
        editedDialogues = editedDialogues,
        mimeType = "image/png",
        formatLabel = "PNG",
        orientationDegrees = 0,
    )

    @Test
    fun safeFileNameAndMimeExtensions_preventTraversalAndAreDeterministic() {
        assertEquals("png", HistoryImageManager.extensionForMime("image/png"))
        assertEquals("webp", HistoryImageManager.extensionForMime("image/webp"))
        assertEquals("jpg", HistoryImageManager.extensionForMime("image/jpeg"))
        assertEquals("jpg", HistoryImageManager.extensionForMime(null))

        val name = HistoryImageManager.buildSafeFileName("../../ABCDEF0123456789ffff", "../png!")
        assertEquals("img_abcdef0123456789.png", name)
        assertFalse(name.contains(".."))
        assertFalse(name.contains("/"))

        val fallback = HistoryImageManager.buildSafeFileName("!!!", "")
        assertEquals("img_unknown.jpg", fallback)
    }

    @Test
    fun contentFingerprint_isDeterministicAndSensitiveToChanges() {
        val a = AnalysisHistoryRepositoryImpl.computeContentFingerprint("hash1", """{"k":"v1"}""")
        val b = AnalysisHistoryRepositoryImpl.computeContentFingerprint("hash1", """{"k":"v1"}""")
        val c = AnalysisHistoryRepositoryImpl.computeContentFingerprint("hash2", """{"k":"v1"}""")
        val d = AnalysisHistoryRepositoryImpl.computeContentFingerprint("hash1", """{"k":"v2"}""")

        assertEquals(a, b)
        assertEquals(32, a.length)
        assertNotEquals(a, c)
        assertNotEquals(a, d)
    }

    @Test
    fun saveUseCase_rejectsEmptyAndFailedReports() = runBlocking {
        val historyDao = FakeAnalysisHistoryDao()
        val metaDao = FakeImageMetadataDao()
        val repo = AnalysisHistoryRepositoryImpl(historyDao, metaDao, imageManager = null)
        val save = SaveAnalysisUseCase(repo)

        val emptyRes = save(
            SaveReportRequest(
                title = "Empty",
                imageUri = "",
                sourceFilePath = null,
                imageName = "empty.jpg",
                imageWidth = 100,
                imageHeight = 100,
                imageSize = 1024L,
                mimeType = "image/jpeg",
                modelIdentifier = "Gemma 4 E2B",
                payload = SavedAnalysisPayload(structured = null, ocr = null, rawAiOutput = ""),
            ),
        )
        assertTrue(emptyRes is SaveReportResult.Rejected)

        val errorRes = save(
            SaveReportRequest(
                title = "Failed",
                imageUri = "",
                sourceFilePath = null,
                imageName = "err.jpg",
                imageWidth = 100,
                imageHeight = 100,
                imageSize = 1024L,
                mimeType = "image/jpeg",
                modelIdentifier = "Gemma 4 E2B",
                payload = SavedAnalysisPayload(
                    structured = sampleStructured(status = "error"),
                    rawAiOutput = "error",
                ),
            ),
        )
        assertTrue(errorRes is SaveReportResult.Rejected)
        assertTrue(historyDao.observeAll().first().isEmpty())
    }

    @Test
    fun repository_supportsSaveDuplicateDetectionUpdateRenameFavouriteAndSafeDelete() = runBlocking {
        val historyDao = FakeAnalysisHistoryDao()
        val metaDao = FakeImageMetadataDao()
        val repo = AnalysisHistoryRepositoryImpl(historyDao, metaDao, imageManager = null)
        val save = SaveAnalysisUseCase(repo)
        val get = GetAnalysisHistoryUseCase(repo)
        val delete = DeleteAnalysisUseCase(repo)

        val baseRequest = SaveReportRequest(
            title = "Harbor Report",
            imageUri = "content://picker/1",
            sourceFilePath = null,
            imageName = "harbor.png",
            imageWidth = 1280,
            imageHeight = 720,
            imageSize = 204_800L,
            mimeType = "image/png",
            modelIdentifier = "Gemma 4 E2B",
            payload = samplePayload(),
        )

        val first = save(baseRequest) as SaveReportResult.Saved
        assertFalse(first.updatedExisting)

        // Duplicate blocked unless forceSaveAsNew
        val dup = save(baseRequest)
        assertTrue(dup is SaveReportResult.DuplicateDetected)
        assertEquals(first.reportId, (dup as SaveReportResult.DuplicateDetected).existingReportId)

        val second = save(baseRequest.copy(title = "Harbor Copy", forceSaveAsNew = true)) as SaveReportResult.Saved
        assertNotEquals(first.reportId, second.reportId)

        // Rename validation and update
        assertTrue(save.rename(first.reportId, "   ").isFailure)
        assertTrue(save.rename(first.reportId, "Renamed Harbor").isSuccess)
        assertEquals("Renamed Harbor", get.getById(first.reportId)?.title)

        // Favourite toggle preserved across update
        save.setFavourite(first.reportId, true)
        val updated = save(
            baseRequest.copy(
                existingReportId = first.reportId,
                title = "Updated Harbor",
            ),
        ) as SaveReportResult.Saved
        assertTrue(updated.updatedExisting)
        val reopened = get.getById(first.reportId)
        assertNotNull(reopened)
        assertTrue(reopened!!.isFavourite)
        assertEquals("Updated Harbor", reopened.title)
        assertEquals("Hold steady!", reopened.payload.structured!!.dialogues.first().text)
        assertEquals("Hold steady, now!", reopened.payload.editedDialogues["dlg_1"])

        // Delete one keeps the second report intact
        delete.deleteOne(first.reportId)
        assertEquals(1, get().first().size)
        assertEquals(second.reportId, get().first().first().id)

        // Delete selected clears remaining
        delete.deleteSelected(listOf(second.reportId))
        assertTrue(get().first().isEmpty())
    }

    @Test
    fun repository_referenceCountKeepsSharedImagePathUntilLastReportDeleted() = runBlocking {
        val historyDao = FakeAnalysisHistoryDao()
        val sharedPath = "/data/user/0/com.searchai.app/files/history_images/img_abcd.png"
        val id1 = historyDao.insert(
            AnalysisHistoryEntity(
                imageMetadataId = 1L,
                status = "COMPLETED",
                createdAtEpochMs = 1_000L,
                completedAtEpochMs = 1_000L,
                title = "R1",
                managedImagePath = sharedPath,
            ),
        )
        val id2 = historyDao.insert(
            AnalysisHistoryEntity(
                imageMetadataId = 2L,
                status = "COMPLETED",
                createdAtEpochMs = 2_000L,
                completedAtEpochMs = 2_000L,
                title = "R2",
                managedImagePath = sharedPath,
            ),
        )
        assertEquals(2, historyDao.countImageReferences(sharedPath))
        historyDao.deleteById(id1)
        assertEquals(1, historyDao.countImageReferences(sharedPath))
        historyDao.deleteById(id2)
        assertEquals(0, historyDao.countImageReferences(sharedPath))
    }

    @Test
    fun searchAndFilters_coverAllFieldsAndCategories() = runBlocking {
        val now = 1_700_000_000_000L
        val tenDaysAgo = now - (10L * 24L * 60L * 60L * 1000L)

        val report1 = SavedHistoryReport(
            id = 1L,
            title = "Harbor Scene",
            imageUri = "",
            managedImagePath = "",
            imageName = "harbor_shot.png",
            imageWidth = 1000,
            imageHeight = 800,
            imageSize = 10_000L,
            analysisDateEpochMs = now - 60_000L,
            imageDescription = "Sunset pier",
            mainSubject = "Lantern pier",
            characterCount = 2,
            dialogueCount = 1,
            isFavourite = true,
            modelIdentifier = "Gemma 4 E2B",
            completeAnalysisJson = "",
            payload = samplePayload(),
        )
        val report2 = SavedHistoryReport(
            id = 2L,
            title = "Quiet Mountain",
            imageUri = "",
            managedImagePath = "",
            imageName = "mountain_old.jpg",
            imageWidth = 1200,
            imageHeight = 800,
            imageSize = 12_000L,
            analysisDateEpochMs = tenDaysAgo,
            imageDescription = "Snowy ridge",
            mainSubject = "Alpine peak",
            characterCount = 0,
            dialogueCount = 0,
            isFavourite = false,
            modelIdentifier = "Gemma 4 E2B",
            completeAnalysisJson = "",
            payload = SavedAnalysisPayload(structured = sampleStructured(characters = emptyList(), dialogues = emptyList())),
        )

        // Search matching across fields
        assertTrue(SearchAnalysisHistoryUseCase.matchesQuery(report1, ""))
        assertTrue(SearchAnalysisHistoryUseCase.matchesQuery(report1, "harbor"))
        assertTrue(SearchAnalysisHistoryUseCase.matchesQuery(report1, "harbor_shot"))
        assertTrue(SearchAnalysisHistoryUseCase.matchesQuery(report1, "lantern"))
        assertTrue(SearchAnalysisHistoryUseCase.matchesQuery(report1, "aoi"))
        assertTrue(SearchAnalysisHistoryUseCase.matchesQuery(report1, "hold steady!"))
        assertTrue(SearchAnalysisHistoryUseCase.matchesQuery(report1, "steady, now!"))
        assertFalse(SearchAnalysisHistoryUseCase.matchesQuery(report1, "volcano"))

        // Filter coverage
        val all = listOf(report1, report2)
        assertEquals(2, GetAnalysisHistoryUseCase.applyFilter(all, HistoryFilter.ALL, now).size)
        assertEquals(listOf(1L), GetAnalysisHistoryUseCase.applyFilter(all, HistoryFilter.FAVOURITES, now).map { it.id })
        assertEquals(listOf(1L), GetAnalysisHistoryUseCase.applyFilter(all, HistoryFilter.RECENT, now).map { it.id })
        assertEquals(listOf(1L), GetAnalysisHistoryUseCase.applyFilter(all, HistoryFilter.WITH_DIALOGUES, now).map { it.id })
        assertEquals(listOf(1L), GetAnalysisHistoryUseCase.applyFilter(all, HistoryFilter.MULTIPLE_CHARACTERS, now).map { it.id })

        // Reactive search use case via fake repository
        val historyDao = FakeAnalysisHistoryDao()
        val metaDao = FakeImageMetadataDao()
        val repo = AnalysisHistoryRepositoryImpl(historyDao, metaDao, imageManager = null)
        SaveAnalysisUseCase(repo)(
            SaveReportRequest(
                title = "Harbor Scene",
                imageUri = "",
                sourceFilePath = null,
                imageName = "harbor_shot.png",
                imageWidth = 1000,
                imageHeight = 800,
                imageSize = 10_000L,
                mimeType = "image/png",
                modelIdentifier = "Gemma 4 E2B",
                payload = samplePayload(),
            ),
        )
        val searchResults = SearchAnalysisHistoryUseCase(repo)("Aoi", HistoryFilter.WITH_DIALOGUES).first()
        assertEquals(1, searchResults.size)
        assertEquals("Harbor Scene", searchResults.first().title)
    }

    @Test
    fun exportUseCase_preservesOriginalDialogueAlongsideUserEditInTxtAndJson() {
        val exporter = ExportAnalysisUseCase()
        val report = SavedHistoryReport(
            id = 42L,
            title = "Harbor / Scene: Ep. 1",
            imageUri = "content://img/42",
            managedImagePath = "/private/img_1234.png",
            imageName = "harbor.png",
            imageWidth = 1280,
            imageHeight = 720,
            imageSize = 204_800L,
            analysisDateEpochMs = 1_700_000_000_000L,
            imageDescription = "Sunset harbor",
            mainSubject = "Harbor dusk",
            characterCount = 2,
            dialogueCount = 1,
            isFavourite = true,
            modelIdentifier = "Gemma 4 E2B",
            completeAnalysisJson = "",
            payload = samplePayload(),
        )

        val txt = exporter.export(report, ExportFormat.TXT)
        assertTrue(txt.contains("Harbor / Scene: Ep. 1"))
        assertTrue(txt.contains("Aoi"))
        assertTrue(txt.contains("Original: \"Hold steady!\""))
        assertTrue(txt.contains("User Edit: \"Hold steady, now!\""))
        assertTrue(txt.contains("HARBOR PIER 4"))
        assertTrue(txt.contains("Background figure face is obscured."))

        val json = exporter.export(report, ExportFormat.JSON)
        assertTrue(json.contains("\"original_text\": \"Hold steady!\""))
        assertTrue(json.contains("\"edited_text\": \"Hold steady, now!\""))
        assertTrue(json.contains("\"ocr_text\": \"HARBOR PIER 4\""))
        assertTrue(json.contains("\"name\": \"Aoi\""))
        assertTrue(json.contains("Background figure face is obscured."))

        assertEquals("harbor_scene_ep_1.txt", exporter.buildSuggestedFileName(report.title, ExportFormat.TXT))
        assertEquals("harbor_scene_ep_1.json", exporter.buildSuggestedFileName(report.title, ExportFormat.JSON))
        assertEquals("search_ai_report.txt", exporter.buildSuggestedFileName("///", ExportFormat.TXT))
    }

    // --- Lightweight in-memory fakes for fast JVM unit tests ---

    private class FakeImageMetadataDao : ImageMetadataDao {
        private var nextId = 1L
        private val items = mutableMapOf<Long, ImageMetadataEntity>()
        private val flow = MutableStateFlow<List<ImageMetadataEntity>>(emptyList())

        override suspend fun insert(entity: ImageMetadataEntity): Long {
            val id = if (entity.id == 0L) nextId++ else entity.id
            items[id] = entity.copy(id = id)
            flow.value = items.values.sortedByDescending { it.createdAtEpochMs }
            return id
        }

        override suspend fun getById(id: Long): ImageMetadataEntity? = items[id]

        override fun observeAll(): Flow<List<ImageMetadataEntity>> = flow

        override suspend fun deleteById(id: Long) {
            items.remove(id)
            flow.value = items.values.sortedByDescending { it.createdAtEpochMs }
        }
    }

    private class FakeAnalysisHistoryDao : AnalysisHistoryDao {
        private var nextId = 1L
        private val items = mutableMapOf<Long, AnalysisHistoryEntity>()
        private val flow = MutableStateFlow<List<AnalysisHistoryEntity>>(emptyList())

        private fun emit() {
            flow.value = items.values.sortedByDescending {
                if (it.analysisDate > 0L) it.analysisDate else it.createdAtEpochMs
            }
        }

        override suspend fun insert(entity: AnalysisHistoryEntity): Long {
            val id = if (entity.id == 0L) nextId++ else entity.id
            items[id] = entity.copy(id = id)
            emit()
            return id
        }

        override suspend fun update(entity: AnalysisHistoryEntity) {
            items[entity.id] = entity
            emit()
        }

        override suspend fun getById(id: Long): AnalysisHistoryEntity? = items[id]

        override fun observeAll(): Flow<List<AnalysisHistoryEntity>> = flow

        override fun observeFavourites(): Flow<List<AnalysisHistoryEntity>> =
            flow.map { list -> list.filter { it.isFavourite } }

        override fun search(query: String): Flow<List<AnalysisHistoryEntity>> {
            val q = query.lowercase()
            return flow.map { list ->
                list.filter { e ->
                    e.title.lowercase().contains(q) ||
                        e.imageName.lowercase().contains(q) ||
                        e.mainSubject.lowercase().contains(q) ||
                        e.characterNamesSearch.lowercase().contains(q) ||
                        e.dialogueTextSearch.lowercase().contains(q)
                }
            }
        }

        override suspend fun findByFingerprint(fingerprint: String): AnalysisHistoryEntity? =
            items.values.firstOrNull { it.contentFingerprint == fingerprint }

        override suspend fun renameReport(id: Long, title: String) {
            val current = items[id] ?: return
            items[id] = current.copy(title = title)
            emit()
        }

        override suspend fun setFavourite(id: Long, isFavourite: Boolean) {
            val current = items[id] ?: return
            items[id] = current.copy(isFavourite = isFavourite)
            emit()
        }

        override suspend fun countImageReferences(managedImagePath: String): Int =
            items.values.count { it.managedImagePath == managedImagePath && it.managedImagePath.isNotBlank() }

        override suspend fun getManagedImagePathsByIds(ids: List<Long>): List<String> =
            ids.mapNotNull { items[it]?.managedImagePath?.takeIf(String::isNotBlank) }

        override suspend fun getAllManagedImagePaths(): List<String> =
            items.values.mapNotNull { it.managedImagePath.takeIf(String::isNotBlank) }.distinct()

        override suspend fun deleteById(id: Long) {
            items.remove(id)
            emit()
        }

        override suspend fun deleteByIds(ids: List<Long>) {
            ids.forEach { items.remove(it) }
            emit()
        }

        override suspend fun deleteAll() {
            items.clear()
            emit()
        }
    }
}
