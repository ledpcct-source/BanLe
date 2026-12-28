package com.kitsoft.quanlysan.voice

import com.kitsoft.quanlysan.utils.KitStorage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class VoiceDictionaryConfig(
    val version: Int = 1,
    val onlyMatchExistingCatalog: Boolean = false,
    val filterNoiseAndChatter: Boolean = true,
    val minWordsForNewDish: Int = 2,
    val maxWordsForNewDish: Int = 5,
    val fuzzyMatchThreshold: Int = 78,
    val optionalCategoryPrefixes: List<String> = DEFAULT_CATEGORY_PREFIXES,
    val phraseCorrections: Map<String, String> = DEFAULT_PHRASE_CORRECTIONS,
    val noiseSingleWords: List<String> = DEFAULT_NOISE_SINGLE_WORDS,
    val conversationIgnorePhrases: List<String> = DEFAULT_CONVERSATION_IGNORE_PHRASES,
    val rejectedPhrases: List<String> = emptyList()
) {
    companion object {
        val DEFAULT_CATEGORY_PREFIXES = listOf(
            "trà", "nước", "nước ép", "sinh tố", "sữa", "cà phê", "bánh", "món",
            "cơm", "bún", "mì", "phở", "chè", "kem", "đồ uống",
            "phần", "tô", "đĩa", "dĩa", "ly", "cốc", "chai", "lon"
        )

        val DEFAULT_PHRASE_CORRECTIONS = linkedMapOf(
            "cam xã" to "cam sả",
            "cam xả" to "cam sả",
            "đào cam xã" to "trà đào cam sả",
            "đào cam xả" to "trà đào cam sả",
            "trà đào cam xã" to "trà đào cam sả",
            "trà đào cam xả" to "trà đào cam sả",
            "bạc sỉu" to "bạc xỉu",
            "bạc xĩu" to "bạc xỉu",
            "bạc sỉu đá" to "bạc xỉu đá",
            "chân trâu" to "trân châu",
            "trân trâu" to "trân châu",
            "chân châu" to "trân châu",
            "ô lông" to "oolong",
            "ô long" to "oolong",
            "u lông" to "oolong",
            "mắc cha" to "matcha",
            "mát cha" to "matcha",
            "ma cha" to "matcha",
            "lát tê" to "latte",
            "lát te" to "latte",
            "ti ra mi su" to "tiramisu",
            "ti la mi su" to "tiramisu",
            "cờ roa xăng" to "croissant",
            "croa xăng" to "croissant",
            "bánh sừng bò" to "croissant",
            "cà phê muỗi" to "cà phê muối",
            "cafe" to "cà phê",
            "ca fe" to "cà phê",
            "mãn cầu" to "mãng cầu",
            "mẵng cầu" to "mãng cầu",
            "xương xáo" to "sương sáo",
            "xinh tố" to "sinh tố",
            "xữa đá" to "sữa đá",
            "xữa tươi" to "sữa tươi",
            "xữa đặc" to "sữa đặc",
            "nước xuối" to "nước suối",
            "hướng giương" to "hướng dương",
            "bánh mỳ" to "bánh mì",
            "xà phòng" to "xà bông"
        )

        val DEFAULT_NOISE_SINGLE_WORDS = listOf(
            "alo", "a", "ơ", "ờ", "ừ", "ư", "ạ", "ơi", "nha", "nhé", "nhỉ", "hả", "hở",
            "vâng", "dạ", "ok", "oke", "okay", "không", "thôi", "khoan", "được", "rồi",
            "này", "đó", "kia", "ấy", "xã", "xả", "tính", "mới", "xong", "đây", "đấy"
        )

        val DEFAULT_CONVERSATION_IGNORE_PHRASES = listOf(
            "bao nhiêu", "mấy giờ", "ở đâu", "khi nào", "sao vậy", "tại sao",
            "đợi chút", "đợi xíu", "chờ chút", "chờ xíu", "từ từ", "hỏi thử",
            "uống gì", "ăn gì", "gọi gì", "chưa biết", "hôm nay", "hôm qua", "ngày mai",
            "trời nắng", "trời mưa", "đông khách", "ngồi đâu", "bàn nào",
            "nhắn tin", "điện thoại", "chuyển khoản chưa", "có wifi", "mật khẩu wifi"
        )
    }
}

data class VoiceLearnResult(
    val learnedKey: String,
    val targetName: String,
    val syncedToDevRepoJson: Boolean
)

data class VoiceRejectResult(
    val rejectedPhrase: String,
    val syncedToDevRepoJson: Boolean
)

/**
 * Quản lý cấu hình & từ điển sửa lỗi nhận diện giọng nói (`voice_dictionary.json`):
 *  - Tự động hợp nhất các cặp từ mới từ tài nguyên đóng gói `composeResources/files/voice_dictionary.json` với dữ liệu máy người dùng.
 *  - Ở chế độ Dev / Debug trên Desktop (`run-desktop.bat`), khi người dùng chạm chọn Chip sửa món hoặc tập đọc trong Phòng Huấn Luyện,
 *    tự động ghi thẳng vào cả `%USERPROFILE%\.quanlysan_pos\voice_dictionary.json` LẪN `composeApp/src/commonMain/composeResources/files/voice_dictionary.json`!
 *  - Tự động đọc lại (hot-reload) ngay khi phát hiện thời gian sửa file (`lastModified`) thay đổi.
 */
object VoiceDictionaryManager {
    private const val KEY_VOICE_DICT_JSON_V1 = "KS_VOICE_DICTIONARY_JSON_V1"

    private val prettyJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
        prettyPrint = true
    }

    private val _configFlow = MutableStateFlow(VoiceDictionaryConfig())
    val configFlow: StateFlow<VoiceDictionaryConfig> = _configFlow.asStateFlow()

    @kotlin.concurrent.Volatile
    private var initialized: Boolean = false

    @kotlin.concurrent.Volatile
    private var lastExternalMtime: Long = -1L

    val current: VoiceDictionaryConfig
        get() {
            ensureInitializedAndHotReload()
            return _configFlow.value
        }

    private fun loadBundledBaseConfig(): VoiceDictionaryConfig {
        val raw = VoicePlatformBridge.readBundledOrDevRepoDictionaryJson()
        if (!raw.isNullOrBlank()) {
            val parsed = runCatching { prettyJson.decodeFromString<VoiceDictionaryConfig>(raw) }.getOrNull()
            if (parsed != null) return sanitize(parsed)
        }
        return VoiceDictionaryConfig()
    }

    private fun mergeBaseIntoUser(base: VoiceDictionaryConfig, user: VoiceDictionaryConfig): VoiceDictionaryConfig {
        val mergedPhrases = LinkedHashMap<String, String>()
        mergedPhrases.putAll(base.phraseCorrections)
        mergedPhrases.putAll(user.phraseCorrections)
        return sanitize(
            user.copy(
                phraseCorrections = mergedPhrases,
                optionalCategoryPrefixes = (base.optionalCategoryPrefixes + user.optionalCategoryPrefixes).distinct(),
                noiseSingleWords = (base.noiseSingleWords + user.noiseSingleWords).distinct(),
                conversationIgnorePhrases = (base.conversationIgnorePhrases + user.conversationIgnorePhrases).distinct(),
                rejectedPhrases = (base.rejectedPhrases + user.rejectedPhrases).distinct()
            )
        )
    }

    fun ensureInitializedAndHotReload() {
        if (!initialized) {
            initialized = true
            val bundledBase = loadBundledBaseConfig()

            // 1. Thử đọc từ file JSON ngoài ổ đĩa (hoặc file repo ở chế độ Dev Desktop)
            if (VoicePlatformBridge.supportsExternalJsonFile) {
                val ext = VoicePlatformBridge.readExternalDictionaryJsonIfModified(-1L)
                if (ext != null && ext.first.isNotBlank()) {
                    val parsed = runCatching { prettyJson.decodeFromString<VoiceDictionaryConfig>(ext.first) }.getOrNull()
                    if (parsed != null) {
                        val merged = mergeBaseIntoUser(bundledBase, parsed)
                        lastExternalMtime = ext.second
                        _configFlow.value = merged
                        val serialized = prettyJson.encodeToString(merged)
                        KitStorage.putString(KEY_VOICE_DICT_JSON_V1, serialized)
                        if (merged.phraseCorrections.size > parsed.phraseCorrections.size) {
                            lastExternalMtime = VoicePlatformBridge.writeExternalDictionaryJson(serialized)
                        }
                        return
                    }
                }
            }

            // 2. Đọc từ KitStorage (nếu đã lưu trước đó) và hợp nhất thêm từ mới từ bản build mới
            val savedRaw = KitStorage.getString(KEY_VOICE_DICT_JSON_V1, "")
            val initialCfg = if (savedRaw.isNotBlank()) {
                val userCfg = runCatching { prettyJson.decodeFromString<VoiceDictionaryConfig>(savedRaw) }.getOrNull()
                if (userCfg != null) mergeBaseIntoUser(bundledBase, userCfg) else bundledBase
            } else {
                bundledBase
            }
            _configFlow.value = initialCfg

            if (VoicePlatformBridge.supportsExternalJsonFile) {
                val serialized = prettyJson.encodeToString(initialCfg)
                lastExternalMtime = VoicePlatformBridge.writeExternalDictionaryJson(serialized)
            }
            return
        }

        // Kiểm tra sửa nóng (Hot-Reload) file JSON ngoài ổ đĩa / trên IDE
        if (VoicePlatformBridge.supportsExternalJsonFile) {
            val ext = VoicePlatformBridge.readExternalDictionaryJsonIfModified(lastExternalMtime)
            if (ext != null && ext.first.isNotBlank()) {
                val parsed = runCatching { prettyJson.decodeFromString<VoiceDictionaryConfig>(ext.first) }.getOrNull()
                if (parsed != null) {
                    lastExternalMtime = ext.second
                    _configFlow.value = sanitize(parsed)
                    KitStorage.putString(KEY_VOICE_DICT_JSON_V1, ext.first)
                }
            }
        }
    }

    fun saveConfig(newConfig: VoiceDictionaryConfig) {
        val clean = sanitize(newConfig)
        _configFlow.value = clean
        val raw = prettyJson.encodeToString(clean)
        KitStorage.putString(KEY_VOICE_DICT_JSON_V1, raw)
        if (VoicePlatformBridge.supportsExternalJsonFile) {
            lastExternalMtime = VoicePlatformBridge.writeExternalDictionaryJson(raw)
        }
    }

    fun saveFromRawJson(rawJson: String): Result<VoiceDictionaryConfig> = runCatching {
        val decoded = prettyJson.decodeFromString<VoiceDictionaryConfig>(rawJson)
        val clean = sanitize(decoded)
        saveConfig(clean)
        clean
    }

    fun exportPrettyJson(): String {
        ensureInitializedAndHotReload()
        return prettyJson.encodeToString(_configFlow.value)
    }

    fun resetToDefault() {
        saveConfig(loadBundledBaseConfig())
    }

    fun upsertPhraseCorrection(wrongPhrase: String, correctPhrase: String): VoiceLearnResult? {
        val w = PosVoiceOrderParser.extractCleanTrainingPhrase(wrongPhrase)
        val c = correctPhrase.trim().replace(Regex("\\s+"), " ")
        if (w.isEmpty() || c.isEmpty() || w.equals(c, ignoreCase = true)) return null
        val updatedMap = LinkedHashMap(current.phraseCorrections)
        updatedMap[w] = c
        // Nếu cụm này trước đó từng nằm trong nhóm từ sai thì gỡ ra khi người dùng chủ động gán vào món thật
        val updatedRejected = current.rejectedPhrases.filterNot { it.equals(w, ignoreCase = true) }
        saveConfig(current.copy(phraseCorrections = updatedMap, rejectedPhrases = updatedRejected))
        return VoiceLearnResult(
            learnedKey = w,
            targetName = c,
            syncedToDevRepoJson = !VoicePlatformBridge.getDevRepoDictionaryFilePath().isNullOrBlank()
        )
    }

    /**
     * Đưa cụm từ nhận diện sai / tạp âm (VD: "Đục nhau") vào nhóm `rejectedPhrases` trong `voice_dictionary.json`
     * để những lần thu âm sau tự động loại bỏ hoàn toàn không tạo món 0đ và không khớp nhầm.
     */
    fun addRejectedPhrase(wrongPhrase: String): VoiceRejectResult? {
        val clean = PosVoiceOrderParser.extractCleanTrainingPhrase(wrongPhrase)
            .ifBlank { wrongPhrase.trim().lowercase().replace(Regex("\\s+"), " ") }
        if (clean.isEmpty()) return null
        val updatedMap = LinkedHashMap(current.phraseCorrections).apply { remove(clean) }
        val updatedRejected = (current.rejectedPhrases + clean)
            .map { it.trim().lowercase().replace(Regex("\\s+"), " ") }
            .filter { it.isNotEmpty() }
            .distinct()
        saveConfig(current.copy(phraseCorrections = updatedMap, rejectedPhrases = updatedRejected))
        return VoiceRejectResult(
            rejectedPhrase = clean,
            syncedToDevRepoJson = !VoicePlatformBridge.getDevRepoDictionaryFilePath().isNullOrBlank()
        )
    }

    fun removeRejectedPhrase(phrase: String) {
        val target = phrase.trim().lowercase().replace(Regex("\\s+"), " ")
        val updatedRejected = current.rejectedPhrases.filterNot { it.equals(target, ignoreCase = true) }
        saveConfig(current.copy(rejectedPhrases = updatedRejected))
    }

    fun removePhraseCorrection(wrongPhrase: String) {
        val updatedMap = LinkedHashMap(current.phraseCorrections)
        updatedMap.remove(wrongPhrase)
        saveConfig(current.copy(phraseCorrections = updatedMap))
    }

    /**
     * Lấy danh sách các cách phát âm / từ khóa đã học đang trỏ về món [dishName].
     */
    fun getLearnedAliasesForDish(dishName: String): List<String> {
        val targetLow = dishName.trim().lowercase().replace(Regex("\\s+"), " ")
        if (targetLow.isEmpty()) return emptyList()
        return current.phraseCorrections.entries
            .filter { it.value.trim().lowercase().replace(Regex("\\s+"), " ") == targetLow }
            .map { it.key }
    }

    private fun sanitize(cfg: VoiceDictionaryConfig): VoiceDictionaryConfig {
        val minW = cfg.minWordsForNewDish.coerceIn(1, 5)
        val maxW = cfg.maxWordsForNewDish.coerceIn(minW, 12)
        val thresh = cfg.fuzzyMatchThreshold.coerceIn(60, 98)
        val cleanMap = LinkedHashMap<String, String>()
        cfg.phraseCorrections.forEach { (k, v) ->
            val ck = k.trim().lowercase().replace(Regex("\\s+"), " ")
            val cv = v.trim().replace(Regex("\\s+"), " ")
            if (ck.isNotEmpty() && cv.isNotEmpty() && !ck.equals(cv, ignoreCase = true)) {
                cleanMap[ck] = cv
            }
        }
        return cfg.copy(
            minWordsForNewDish = minW,
            maxWordsForNewDish = maxW,
            fuzzyMatchThreshold = thresh,
            phraseCorrections = cleanMap,
            optionalCategoryPrefixes = cfg.optionalCategoryPrefixes.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct(),
            noiseSingleWords = cfg.noiseSingleWords.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct(),
            conversationIgnorePhrases = cfg.conversationIgnorePhrases.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct(),
            rejectedPhrases = cfg.rejectedPhrases.map { it.trim().lowercase().replace(Regex("\\s+"), " ") }.filter { it.isNotEmpty() }.distinct()
        )
    }
}
