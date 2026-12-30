package com.searchai.app

import androidx.exifinterface.media.ExifInterface
import com.searchai.app.data.image.ImageErrorType
import com.searchai.app.data.image.ImageMetadataReader
import com.searchai.app.data.image.ImageProcessor
import com.searchai.app.data.image.ImageSource
import com.searchai.app.data.image.ImageValidator
import com.searchai.app.data.image.SelectedImageMetadata
import com.searchai.app.ui.screens.ImageUploadUiModel
import com.searchai.app.ui.screens.UploadFlowStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageValidationAndProcessingTest {
    @Test
    fun detectMimeFromMagicBytes_recognizesJpgPngWebpHeifAndRejectsGarbage() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val webp = "RIFF\u0000\u0000\u0000\u0000WEBP".toByteArray(Charsets.ISO_8859_1)
        val heif = "\u0000\u0000\u0000\u0018ftypheic".toByteArray(Charsets.ISO_8859_1)
        val invalid = "NOTANIMAGE123456".toByteArray(Charsets.ISO_8859_1)

        assertEquals("image/jpeg", ImageValidator.detectMimeFromMagicBytes(jpeg))
        assertEquals("image/png", ImageValidator.detectMimeFromMagicBytes(png))
        assertEquals("image/webp", ImageValidator.detectMimeFromMagicBytes(webp))
        assertEquals("image/heif", ImageValidator.detectMimeFromMagicBytes(heif))
        assertNull(ImageValidator.detectMimeFromMagicBytes(invalid))
    }

    @Test
    fun supportedMimeTypes_handlesCommonFormatsAndRejectsOthers() {
        assertTrue(ImageValidator.isSupportedMimeType("image/jpeg"))
        assertTrue(ImageValidator.isSupportedMimeType("image/PNG"))
        assertTrue(ImageValidator.isSupportedMimeType("image/webp"))
        assertTrue(ImageValidator.isSupportedMimeType("image/heic"))
        assertFalse(ImageValidator.isSupportedMimeType("application/pdf"))
        assertFalse(ImageValidator.isSupportedMimeType(null))
    }

    @Test
    fun validateFileSize_rejectsEmptyAndOversizedFiles() {
        assertEquals(
            ImageErrorType.EMPTY_DATA,
            ImageValidator.validateFileSize(0L)?.errorType,
        )
        assertEquals(
            ImageErrorType.FILE_TOO_LARGE,
            ImageValidator.validateFileSize(ImageValidator.MAX_FILE_SIZE_BYTES + 1L)?.errorType,
        )
        assertNull(ImageValidator.validateFileSize(256_000L))
        assertNull(ImageValidator.validateFileSize(null))
    }

    @Test
    fun validateDimensions_rejectsInvalidAndExcessiveBounds() {
        assertEquals(
            ImageErrorType.INVALID_DIMENSIONS,
            ImageValidator.validateDimensions(0, 100)?.errorType,
        )
        assertEquals(
            ImageErrorType.INVALID_DIMENSIONS,
            ImageValidator.validateDimensions(null, null)?.errorType,
        )
        assertEquals(
            ImageErrorType.INVALID_DIMENSIONS,
            ImageValidator.validateDimensions(20_000, 1000)?.errorType,
        )
        assertNull(ImageValidator.validateDimensions(4032, 3024))
    }

    @Test
    fun imageProcessor_downsamplesLargeImagesAndPreservesAspectRatio() {
        val sample = ImageProcessor.calculateInSampleSize(
            srcWidth = 12_000,
            srcHeight = 9_000,
            reqWidth = 1280,
            reqHeight = 1280,
        )
        assertTrue(sample >= 4)

        val landscape = ImageProcessor.calculateScaledDimensions(4000, 2000, 1000)
        assertEquals(1000 to 500, landscape)

        val portrait = ImageProcessor.calculateScaledDimensions(2000, 4000, 1000)
        assertEquals(500 to 1000, portrait)

        val alreadySmall = ImageProcessor.calculateScaledDimensions(800, 600, 1280)
        assertEquals(800 to 600, alreadySmall)
    }

    @Test
    fun imageProcessor_exifOrientationSwapsEffectiveDimensionsFor90And270() {
        assertEquals(90, ImageProcessor.orientationToDegrees(ExifInterface.ORIENTATION_ROTATE_90))
        assertEquals(270, ImageProcessor.orientationToDegrees(ExifInterface.ORIENTATION_ROTATE_270))
        assertEquals(0, ImageProcessor.orientationToDegrees(ExifInterface.ORIENTATION_NORMAL))
        assertNull(ImageProcessor.orientationToDegrees(ExifInterface.ORIENTATION_UNDEFINED))

        assertEquals(3000 to 4000, ImageProcessor.effectiveDimensions(4000, 3000, 90))
        assertEquals(3000 to 4000, ImageProcessor.effectiveDimensions(4000, 3000, 270))
        assertEquals(4000 to 3000, ImageProcessor.effectiveDimensions(4000, 3000, 180))
        assertEquals(4000 to 3000, ImageProcessor.effectiveDimensions(4000, 3000, 0))
    }

    @Test
    fun metadataReaderHelpers_formatSizeAndFormatLabelsGracefully() {
        assertEquals("JPEG", ImageMetadataReader.detectFormatLabel("image/jpeg"))
        assertEquals("PNG", ImageMetadataReader.detectFormatLabel("image/png"))
        assertEquals("WEBP", ImageMetadataReader.detectFormatLabel("image/webp"))
        assertNull(ImageMetadataReader.detectFormatLabel("text/plain"))
        assertNull(ImageMetadataReader.detectFormatLabel(null))

        assertEquals("512 B", ImageMetadataReader.formatFileSize(512L))
        assertEquals("2.0 KB", ImageMetadataReader.formatFileSize(2048L))
        assertEquals("1.50 MB", ImageMetadataReader.formatFileSize((1.5 * 1024 * 1024).toLong()))
        assertNull(ImageMetadataReader.formatFileSize(null))
    }

    @Test
    fun uploadUiModel_hasValidImageReflectsReadyStatusAndMetadata() {
        val empty = ImageUploadUiModel()
        assertFalse(empty.hasValidImage)
        assertFalse(empty.isBusy)

        val validating = empty.copy(status = UploadFlowStatus.IMAGE_VALIDATING)
        assertTrue(validating.isBusy)
        assertFalse(validating.hasValidImage)

        val meta = SelectedImageMetadata(
            uriString = "content://test/1",
            fileName = "photo.jpg",
            mimeType = "image/jpeg",
            formatLabel = "JPEG",
            widthPx = 1920,
            heightPx = 1080,
            source = ImageSource.GALLERY,
        )
        assertEquals("1920 × 1080 px", meta.resolutionLabel)

        val ready = ImageUploadUiModel(
            status = UploadFlowStatus.IMAGE_READY,
            selectedUri = meta.uriString,
            metadata = meta,
            imageSource = ImageSource.GALLERY,
        )
        assertTrue(ready.hasValidImage)
        assertNotNull(ready.metadata)
    }
}
