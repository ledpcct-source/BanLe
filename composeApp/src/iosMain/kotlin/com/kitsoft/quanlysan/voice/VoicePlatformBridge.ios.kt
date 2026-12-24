package com.kitsoft.quanlysan.voice

import com.kitsoft.quanlysan.model.D_FOOD_MON
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

actual object VoicePlatformBridge {
    actual val supportsExternalJsonFile: Boolean = false
    actual val supportsOfflineAiEngine: Boolean = false

    private val _state = MutableStateFlow(OfflineVoiceAiState(isSupportedOnPlatform = false))
    actual val offlineAiStateFlow: StateFlow<OfflineVoiceAiState> = _state.asStateFlow()

    actual fun getExternalDictionaryFilePath(): String = ""
    actual fun getDevRepoDictionaryFilePath(): String? = null
    actual fun readBundledOrDevRepoDictionaryJson(): String? = null
    actual fun readExternalDictionaryJsonIfModified(lastKnownMtime: Long): Pair<String, Long>? = null
    actual fun writeExternalDictionaryJson(jsonContent: String): Long = 0L
    actual fun openExternalDictionaryInEditor(): Boolean = false

    actual fun updateCatalogHotwordsHint(catalog: List<D_FOOD_MON>) {}
    actual fun setPreferOfflineAiEngine(prefer: Boolean) {}
    actual fun downloadAndInstallOfflineAiModel() {}
    actual fun deleteOfflineAiModel() {}
}
