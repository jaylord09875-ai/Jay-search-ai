package com.searchai.app.ai.compatibility

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.StatFs
import androidx.compose.runtime.Immutable
import com.searchai.app.ai.engine.ExecutionBackend
import com.searchai.app.ai.model.OfficialGemmaModelSpec
import java.io.File

/**
 * Structured compatibility snapshot computed on-device before downloading or loading Gemma 4 E2B.
 * Never assumes every Android device can run this model.
 */
@Immutable
data class DeviceCompatibilityReport(
    val totalRamBytes: Long,
    val availableRamBytes: Long,
    val availableStorageBytes: Long,
    val isLowRamDevice: Boolean,
    val supportedAbis: List<String>,
    val hasRequiredAbi: Boolean,
    val hasOpenClLibrary: Boolean,
    val isStorageSufficient: Boolean,
    val isMemorySufficient: Boolean,
    val recommendedBackend: ExecutionBackend,
    val summaryMessage: String,
    val warnings: List<String>,
) {
    val canDownloadModel: Boolean
        get() = hasRequiredAbi && isStorageSufficient

    val canLoadModel: Boolean
        get() = hasRequiredAbi && isMemorySufficient && !isLowRamDevice

    /**
     * Conservative recommendation for sequential multi-pass vs reduced single-pass mode (Module 6 & 9).
     */
    val supportsMultiPass: Boolean
        get() = canLoadModel &&
            totalRamBytes >= 5L * 1024L * 1024L * 1024L &&
            availableRamBytes >= 1800L * 1024L * 1024L

    val maxRecommendedImageDimension: Int
        get() = when {
            isLowRamDevice || availableRamBytes < 1500L * 1024L * 1024L -> 768
            totalRamBytes >= 7L * 1024L * 1024L * 1024L -> 1280
            else -> 1024
        }
}

/**
 * Evaluates RAM, app-specific storage, CPU ABI, and optional OpenCL availability.
 */
class DeviceCompatibilityChecker(
    private val context: Context,
) {
    fun evaluate(requiredModelBytes: Long = OfficialGemmaModelSpec.EXPECTED_SIZE_BYTES): DeviceCompatibilityReport {
        val memoryInfo = ActivityManager.MemoryInfo()
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        activityManager?.getMemoryInfo(memoryInfo)

        val totalRam = memoryInfo.totalMem
        val availableRam = memoryInfo.availMem
        val isLowRam = activityManager?.isLowRamDevice == true

        val availableStorage = queryAvailableStorageBytes(context.filesDir)
        val abis = Build.SUPPORTED_ABIS?.toList().orEmpty()
        val hasOpenCl = detectOpenClLibrary()

        return buildReport(
            totalRamBytes = totalRam,
            availableRamBytes = availableRam,
            availableStorageBytes = availableStorage,
            isLowRamDevice = isLowRam,
            supportedAbis = abis,
            hasOpenClLibrary = hasOpenCl,
            requiredModelBytes = requiredModelBytes,
        )
    }

    private fun queryAvailableStorageBytes(dir: File): Long {
        return try {
            dir.apply { if (!exists()) mkdirs() }
            val stat = StatFs(dir.absolutePath)
            stat.availableBytes
        } catch (_: Exception) {
            0L
        }
    }

    private fun detectOpenClLibrary(): Boolean {
        val candidates = listOf(
            "/system/vendor/lib64/libOpenCL.so",
            "/vendor/lib64/libOpenCL.so",
            "/system/lib64/libOpenCL.so",
        )
        return candidates.any { File(it).exists() }
    }

    companion object {
        val SUPPORTED_NATIVE_ABIS: Set<String> = setOf("arm64-v8a", "x86_64")

        /**
         * Pure decision helper covered by unit tests.
         */
        fun buildReport(
            totalRamBytes: Long,
            availableRamBytes: Long,
            availableStorageBytes: Long,
            isLowRamDevice: Boolean,
            supportedAbis: List<String>,
            hasOpenClLibrary: Boolean,
            requiredModelBytes: Long = OfficialGemmaModelSpec.EXPECTED_SIZE_BYTES,
        ): DeviceCompatibilityReport {
            val requiredStorage = requiredModelBytes + OfficialGemmaModelSpec.STORAGE_BUFFER_BYTES
            val hasRequiredAbi = supportedAbis.any { it in SUPPORTED_NATIVE_ABIS }
            val isStorageSufficient = availableStorageBytes >= requiredStorage
            val isMemorySufficient = totalRamBytes >= OfficialGemmaModelSpec.RECOMMENDED_MIN_RAM_BYTES &&
                availableRamBytes >= OfficialGemmaModelSpec.RECOMMENDED_FREE_RAM_BYTES

            val warnings = mutableListOf<String>()
            if (!hasRequiredAbi) {
                warnings.add("Unsupported CPU architecture. LiteRT-LM requires 64-bit arm64-v8a or x86_64.")
            }
            if (isLowRamDevice) {
                warnings.add("Device reports low-RAM mode; Gemma 4 E2B is likely to fail to load.")
            }
            if (totalRamBytes < OfficialGemmaModelSpec.RECOMMENDED_MIN_RAM_BYTES) {
                warnings.add("Less than 4 GB total RAM detected. On-device loading may crash or be slow.")
            } else if (availableRamBytes < OfficialGemmaModelSpec.RECOMMENDED_FREE_RAM_BYTES) {
                warnings.add("Currently available RAM is below ~1.5 GB. Close background apps before loading.")
            }
            if (!isStorageSufficient) {
                warnings.add("At least ~3.0 GB of free internal storage is required for model + cache.")
            }
            if (!hasOpenClLibrary) {
                warnings.add("libOpenCL.so not detected; defaulting safely to CPU backend.")
            }

            // Conservative default: select GPU only when OpenCL exists AND device RAM is comfortable (>= 6 GB).
            val recommendedBackend = when {
                !hasRequiredAbi -> ExecutionBackend.CPU
                hasOpenClLibrary && !isLowRamDevice && totalRamBytes >= 6L * 1024L * 1024L * 1024L ->
                    ExecutionBackend.GPU
                else -> ExecutionBackend.CPU
            }

            val summary = when {
                !hasRequiredAbi -> "Incompatible architecture"
                isLowRamDevice -> "Low-RAM device — not recommended"
                !isStorageSufficient -> "Insufficient storage for model download"
                !isMemorySufficient -> "Low available memory — close other apps"
                recommendedBackend == ExecutionBackend.GPU -> "Compatible (GPU candidate, CPU fallback)"
                else -> "Compatible (CPU backend)"
            }

            return DeviceCompatibilityReport(
                totalRamBytes = totalRamBytes,
                availableRamBytes = availableRamBytes,
                availableStorageBytes = availableStorageBytes,
                isLowRamDevice = isLowRamDevice,
                supportedAbis = supportedAbis,
                hasRequiredAbi = hasRequiredAbi,
                hasOpenClLibrary = hasOpenClLibrary,
                isStorageSufficient = isStorageSufficient,
                isMemorySufficient = isMemorySufficient,
                recommendedBackend = recommendedBackend,
                summaryMessage = summary,
                warnings = warnings,
            )
        }
    }
}
