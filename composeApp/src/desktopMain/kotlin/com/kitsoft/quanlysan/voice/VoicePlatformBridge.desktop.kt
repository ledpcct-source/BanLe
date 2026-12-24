package com.kitsoft.quanlysan.voice

import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.model.D_FOOD_MON
import com.kitsoft.quanlysan.utils.DesktopRuntimeEnv
import kotlinx.coroutines.flow.StateFlow
import java.awt.Desktop
import java.io.File

actual object VoicePlatformBridge {
    actual val supportsExternalJsonFile: Boolean = true
    actual val supportsOfflineAiEngine: Boolean
        get() = SherpaOnnxDesktopEngine.isPlatformSupported

    actual val offlineAiStateFlow: StateFlow<OfflineVoiceAiState>
        get() = SherpaOnnxDesktopEngine.aiStateFlow

    private const val REPO_REL_PATH = "composeApp/src/commonMain/composeResources/files/voice_dictionary.json"

    private fun resolveUserDictFile(): File =
        File(DesktopRuntimeEnv.resolveAppDataDir(), "voice_dictionary.json")

    /**
     * Khi chạy ở chế độ Dev / Debug trên máy lập trình (`run-desktop.bat`, `!AppConfig.IS_PRODUCTION_MODE`),
     * tự động tìm file `composeApp/src/commonMain/composeResources/files/voice_dictionary.json` trong cây thư mục dự án
     * để mọi từ mới học được ghi thẳng vào mã nguồn, giúp các bản build MSI / MSIX / APK sau tự động thừa hưởng từ điển phong phú hơn.
     */
    private fun resolveDevRepoDictFile(): File? {
        if (AppConfig.IS_PRODUCTION_MODE) return null
        val startDir = runCatching { File(System.getProperty("user.dir", ".")).canonicalFile }.getOrNull() ?: return null
        var cursor: File? = startDir
        repeat(4) {
            val dir = cursor ?: return@repeat
            val candidate = File(dir, REPO_REL_PATH)
            if (candidate.isFile && candidate.canWrite()) {
                return candidate
            }
            cursor = dir.parentFile
        }
        return null
    }

    actual fun getExternalDictionaryFilePath(): String =
        resolveDevRepoDictFile()?.absolutePath ?: resolveUserDictFile().absolutePath

    actual fun getDevRepoDictionaryFilePath(): String? =
        resolveDevRepoDictFile()?.absolutePath

    actual fun readBundledOrDevRepoDictionaryJson(): String? = runCatching {
        // 1. Ưu tiên đọc từ file nguồn repo khi đang chạy Dev
        val devFile = resolveDevRepoDictFile()
        if (devFile != null && devFile.isFile && devFile.length() > 10L) {
            return@runCatching devFile.readText(Charsets.UTF_8)
        }
        // 2. Đọc từ tài nguyên đóng gói sẵn trong JAR của ứng dụng
        val resourcePaths = listOf(
            "composeResources/quanlysan.composeapp.generated.resources/files/voice_dictionary.json",
            "files/voice_dictionary.json"
        )
        val loader = Thread.currentThread().contextClassLoader ?: VoicePlatformBridge::class.java.classLoader
        for (p in resourcePaths) {
            val stream = loader?.getResourceAsStream(p)
            if (stream != null) {
                return@runCatching stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            }
        }
        null
    }.getOrNull()

    actual fun readExternalDictionaryJsonIfModified(lastKnownMtime: Long): Pair<String, Long>? = runCatching {
        // Ở chế độ Dev Desktop: ưu tiên theo dõi trực tiếp file trong repo để sửa trên IDE cũng hot-reload ngay
        val devFile = resolveDevRepoDictFile()
        val primary = if (devFile != null && devFile.isFile && devFile.length() > 2L) devFile else resolveUserDictFile()
        if (!primary.isFile || primary.length() <= 2L) return null
        val mtime = primary.lastModified()
        if (lastKnownMtime >= 0L && mtime == lastKnownMtime) return null
        val text = primary.readText(Charsets.UTF_8)
        text to mtime
    }.getOrNull()

    actual fun writeExternalDictionaryJson(jsonContent: String): Long = runCatching {
        val userFile = resolveUserDictFile()
        userFile.parentFile?.mkdirs()
        userFile.writeText(jsonContent, Charsets.UTF_8)
        var trackedMtime = userFile.lastModified()

        // Nếu đang ở chế độ Dev/Debug và tìm thấy file voice_dictionary.json của source project -> ghi đồng bộ luôn!
        val devFile = resolveDevRepoDictFile()
        if (devFile != null) {
            runCatching {
                devFile.writeText(jsonContent, Charsets.UTF_8)
                trackedMtime = devFile.lastModified()
            }
        }
        trackedMtime
    }.getOrDefault(0L)

    actual fun openExternalDictionaryInEditor(): Boolean {
        VoiceDictionaryManager.ensureInitializedAndHotReload()
        val targetFile = resolveDevRepoDictFile() ?: resolveUserDictFile()
        if (!targetFile.isFile) return false

        val os = System.getProperty("os.name").orEmpty().lowercase()
        if (os.contains("win")) {
            val openedNotepad = runCatching {
                ProcessBuilder("notepad.exe", targetFile.absolutePath).start()
                true
            }.getOrDefault(false)
            if (openedNotepad) return true
        }

        return runCatching {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                Desktop.getDesktop().open(targetFile)
                true
            } else {
                false
            }
        }.getOrDefault(false)
    }

    actual fun updateCatalogHotwordsHint(catalog: List<D_FOOD_MON>) {
        SherpaOnnxDesktopEngine.updateCatalogHint(catalog)
    }

    actual fun setPreferOfflineAiEngine(prefer: Boolean) {
        SherpaOnnxDesktopEngine.setPreferOfflineEngine(prefer)
    }

    actual fun downloadAndInstallOfflineAiModel() {
        SherpaOnnxDesktopEngine.startDownloadAndInstall()
    }

    actual fun deleteOfflineAiModel() {
        SherpaOnnxDesktopEngine.deleteInstalledModel()
    }
}
