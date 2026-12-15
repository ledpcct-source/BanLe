package com.kitsoft.quanlysan.voice

import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.kitsoft.quanlysan.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

actual object ChatbotTtsPlatform {

    actual val isSupported: Boolean = true

    private val _state = MutableStateFlow(ChatbotTtsState())
    actual val stateFlow: StateFlow<ChatbotTtsState> = _state.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())
    private val viLocale = Locale("vi", "VN")

    private var tts: TextToSpeech? = null
    private var isInitialized: Boolean = false
    private var isInitializing: Boolean = false
    private var pendingSpeak: Pair<String, Long?>? = null
    private var activeSessionSeq: Long = 0L

    actual fun speak(text: String, messageId: Long?) {
        val speechText = ChatbotTtsTextCleaner.toSpeechText(text)
        if (speechText.isBlank()) return

        mainHandler.post {
            val act = MainActivity.currentActivity?.get()
            if (act == null) {
                _state.value = ChatbotTtsState(
                    isSpeaking = false,
                    errorMessage = "Không thể khởi tạo loa đọc trên thiết bị."
                )
                return@post
            }

            if (tts != null && isInitialized) {
                speakNowOnMain(speechText, messageId)
                return@post
            }

            pendingSpeak = speechText to messageId
            if (isInitializing) return@post

            isInitializing = true
            _state.update { it.copy(errorMessage = null) }

            tts = TextToSpeech(act.applicationContext) { status ->
                mainHandler.post {
                    isInitializing = false
                    if (status != TextToSpeech.SUCCESS) {
                        isInitialized = false
                        pendingSpeak = null
                        _state.value = ChatbotTtsState(
                            isSpeaking = false,
                            errorMessage = "Không khởi tạo được bộ đọc giọng nói trên máy Android."
                        )
                        return@post
                    }

                    val engine = tts ?: return@post
                    isInitialized = true
                    configureVietnameseVoice(engine)

                    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            val expectedPrefix = "ks_tts_${activeSessionSeq}_"
                            if (utteranceId?.startsWith(expectedPrefix) == true) {
                                _state.update { it.copy(isSpeaking = true, errorMessage = null) }
                            }
                        }

                        override fun onDone(utteranceId: String?) {
                            val finalId = "ks_tts_${activeSessionSeq}_last"
                            if (utteranceId == finalId) {
                                _state.update { it.copy(isSpeaking = false, speakingMessageId = null) }
                            }
                        }

                        @Deprecated("Deprecated in Android API")
                        override fun onError(utteranceId: String?) {
                            val expectedPrefix = "ks_tts_${activeSessionSeq}_"
                            if (utteranceId?.startsWith(expectedPrefix) == true) {
                                _state.update { it.copy(isSpeaking = false, speakingMessageId = null) }
                            }
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            val expectedPrefix = "ks_tts_${activeSessionSeq}_"
                            if (utteranceId?.startsWith(expectedPrefix) == true) {
                                _state.update {
                                    it.copy(
                                        isSpeaking = false,
                                        speakingMessageId = null,
                                        errorMessage = "Lỗi phát giọng đọc (mã $errorCode)."
                                    )
                                }
                            }
                        }
                    })

                    val queued = pendingSpeak
                    pendingSpeak = null
                    if (queued != null) {
                        speakNowOnMain(queued.first, queued.second)
                    }
                }
            }
        }
    }

    actual fun stop() {
        mainHandler.post {
            pendingSpeak = null
            activeSessionSeq++
            runCatching { tts?.stop() }
            _state.update { it.copy(isSpeaking = false, speakingMessageId = null) }
        }
    }

    private fun configureVietnameseVoice(engine: TextToSpeech) {
        val langResult = engine.setLanguage(viLocale)
        var pickedLabel = "Tiếng Việt (Hệ thống)"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            val voices = runCatching { engine.voices }.getOrNull().orEmpty()
            val viVoices = voices.filter { v ->
                v.locale?.language.equals("vi", ignoreCase = true)
            }
            if (viVoices.isNotEmpty()) {
                // Ưu tiên giọng Offline chất lượng cao nhất để phản hồi tức thì, không phụ thuộc mạng
                val best = viVoices.sortedWith(
                    compareBy<Voice> { it.isNetworkConnectionRequired }
                        .thenByDescending { it.quality }
                        .thenBy { it.latency }
                ).firstOrNull()
                if (best != null) {
                    runCatching { engine.voice = best }
                    pickedLabel = "Tiếng Việt (${if (best.isNetworkConnectionRequired) "Online" else "Offline"})"
                }
            }
        }

        // Tốc độ đọc hơi nhanh nhẹ (1.03f) nghe tự nhiên, gọn gàng cho trợ lý bán hàng
        engine.setSpeechRate(1.03f)
        engine.setPitch(1.0f)

        if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
            _state.update {
                it.copy(
                    voiceLabel = pickedLabel,
                    errorMessage = "Máy chưa cài gói giọng Tiếng Việt trong Cài đặt Chuyển văn bản thành giọng nói."
                )
            }
        } else {
            _state.update { it.copy(voiceLabel = pickedLabel, errorMessage = null) }
        }
    }

    private fun speakNowOnMain(speechText: String, messageId: Long?) {
        val engine = tts ?: return
        activeSessionSeq++
        val seq = activeSessionSeq

        val chunks = splitIntoChunks(speechText, maxChunkLen = 3200)
        if (chunks.isEmpty()) return

        _state.update {
            it.copy(
                isSpeaking = true,
                speakingMessageId = messageId,
                errorMessage = null
            )
        }

        chunks.forEachIndexed { idx, chunk ->
            val queueMode = if (idx == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val isLast = idx == chunks.lastIndex
            val utteranceId = if (isLast) "ks_tts_${seq}_last" else "ks_tts_${seq}_$idx"
            engine.speak(chunk, queueMode, null, utteranceId)
        }
    }

    private fun splitIntoChunks(text: String, maxChunkLen: Int): List<String> {
        if (text.length <= maxChunkLen) return listOf(text)
        val out = mutableListOf<String>()
        var start = 0
        while (start < text.length) {
            val endLimit = (start + maxChunkLen).coerceAtMost(text.length)
            if (endLimit == text.length) {
                out.add(text.substring(start).trim())
                break
            }
            val splitAt = text.lastIndexOf('.', startIndex = endLimit)
                .takeIf { it > start + maxChunkLen / 2 }
                ?: text.lastIndexOf(' ', startIndex = endLimit).takeIf { it > start }
                ?: endLimit
            out.add(text.substring(start, splitAt).trim())
            start = splitAt
            while (start < text.length && (text[start] == ' ' || text[start] == '.')) start++
        }
        return out.filter { it.isNotBlank() }
    }
}
