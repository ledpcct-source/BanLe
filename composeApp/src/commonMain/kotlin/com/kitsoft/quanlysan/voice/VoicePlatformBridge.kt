package com.kitsoft.quanlysan.voice

import com.kitsoft.quanlysan.model.D_FOOD_MON
import kotlinx.coroutines.flow.StateFlow

enum class OfflineVoiceAiStatus {
    UNSUPPORTED,
    NOT_INSTALLED,
    DOWNLOADING,
    READY,
    ERROR
}

data class OfflineVoiceAiState(
    val isSupportedOnPlatform: Boolean = false,
    val status: OfflineVoiceAiStatus = OfflineVoiceAiStatus.UNSUPPORTED,
    val preferOfflineEngine: Boolean = true,
    val progressPercent: Int = 0,
    val statusMessage: String = "",
    val errorMessage: String? = null,
    val installedSizeMb: Double = 0.0,
    val installDirPath: String = ""
)

/**
 * Cầu nối đa nền tảng cho:
 *  1) Đọc/ghi trực tiếp file `voice_dictionary.json` ngoài ổ đĩa (`%USERPROFILE%\.quanlysan_pos\voice_dictionary.json`)
 *     VÀ tự động ghi đồng bộ thẳng vào `composeApp/src/commonMain/composeResources/files/voice_dictionary.json`
 *     khi đang chạy chế độ Dev/Debug trên Desktop (`!AppConfig.IS_PRODUCTION_MODE`) để lần build sau tự có từ điển phong phú hơn.
 *  2) Tải & quản lý gói AI Giọng nói Tiếng Việt Offline (`sherpa-onnx Zipformer-Vi-30M-int8` + `Silero VAD`, giấy phép Apache-2.0) trên Desktop.
 *  3) Đồng bộ danh mục món hiện tại làm `Hotwords` (Contextual Biasing) cho bộ nhận diện âm thanh Offline.
 */
expect object VoicePlatformBridge {
    val supportsExternalJsonFile: Boolean
    val supportsOfflineAiEngine: Boolean
    val offlineAiStateFlow: StateFlow<OfflineVoiceAiState>

    fun getExternalDictionaryFilePath(): String
    fun getDevRepoDictionaryFilePath(): String?
    fun readBundledOrDevRepoDictionaryJson(): String?
    fun readExternalDictionaryJsonIfModified(lastKnownMtime: Long): Pair<String, Long>?
    fun writeExternalDictionaryJson(jsonContent: String): Long
    fun openExternalDictionaryInEditor(): Boolean

    fun updateCatalogHotwordsHint(catalog: List<D_FOOD_MON>)
    fun setPreferOfflineAiEngine(prefer: Boolean)
    fun downloadAndInstallOfflineAiModel()
    fun deleteOfflineAiModel()
}
