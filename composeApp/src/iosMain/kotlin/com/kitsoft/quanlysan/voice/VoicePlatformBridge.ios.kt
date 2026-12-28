package com.kitsoft.quanlysan.voice

import com.kitsoft.quanlysan.model.D_FOOD_MON
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import platform.Foundation.NSBundle
import platform.Foundation.NSFileManager
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.stringWithContentsOfFile

@OptIn(ExperimentalForeignApi::class)
actual object VoicePlatformBridge {
    actual val supportsExternalJsonFile: Boolean = false
    actual val supportsOfflineAiEngine: Boolean = false

    private val _state = MutableStateFlow(OfflineVoiceAiState(isSupportedOnPlatform = false))
    actual val offlineAiStateFlow: StateFlow<OfflineVoiceAiState> = _state.asStateFlow()

    actual fun getExternalDictionaryFilePath(): String = ""
    actual fun getDevRepoDictionaryFilePath(): String? = null

    actual fun readBundledOrDevRepoDictionaryJson(): String? = runCatching {
        val base = NSBundle.mainBundle.resourcePath ?: return@runCatching null
        val path = "$base/compose-resources/composeResources/banle.composeapp.generated.resources/files/voice_dictionary.json"
        if (!NSFileManager.defaultManager.fileExistsAtPath(path)) return@runCatching null
        NSString.stringWithContentsOfFile(path, encoding = NSUTF8StringEncoding, error = null)
    }.getOrNull()
    actual fun readExternalDictionaryJsonIfModified(lastKnownMtime: Long): Pair<String, Long>? = null
    actual fun writeExternalDictionaryJson(jsonContent: String): Long = 0L
    actual fun openExternalDictionaryInEditor(): Boolean = false

    actual fun updateCatalogHotwordsHint(catalog: List<D_FOOD_MON>) {}
    actual fun setPreferOfflineAiEngine(prefer: Boolean) {}
    actual fun downloadAndInstallOfflineAiModel() {}
    actual fun deleteOfflineAiModel() {}
}
