package com.kitsoft.quanlysan.voice

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.kitsoft.quanlysan.MainActivity
import com.kitsoft.quanlysan.utils.removeVietnameseAccents
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

actual object VoiceOrderPlatform {

    actual val isSupported: Boolean = true

    private val _state = MutableStateFlow(VoiceEngineState())
    actual val stateFlow: StateFlow<VoiceEngineState> = _state.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var keepListening: Boolean = false

    private var recognizer: SpeechRecognizer? = null
    private var utteranceCallback: ((String) -> Unit)? = null

    private var deliveredInCurrentCycle: Boolean = false
    private var latestPartialInCycle: String = ""
    private var lastDeliveredText: String = ""
    private var lastDeliveredAtMs: Long = 0L
    private var consecutiveBusyErrors: Int = 0

    private val restartRunnable = Runnable {
        if (keepListening) {
            startSingleCycleOnMain()
        }
    }

    // Chốt nhanh ngay khi đã nghe đủ số lượng + tên món và người dùng ngừng nói ngắn (không phải chờ bộ STT im lặng quá lâu)
    private val fastCommitRunnable = Runnable {
        if (!keepListening || deliveredInCurrentCycle) return@Runnable
        val committed = latestPartialInCycle.trim()
        if (committed.length >= 2) {
            deliveredInCurrentCycle = true
            latestPartialInCycle = ""
            _state.update { it.copy(partialTranscript = "", rmsLevel = 0.08f) }
            deliverUtteranceDedup(committed)
            runCatching { recognizer?.cancel() }
            scheduleNextCycle(55L)
        }
    }

    private val bareUnitWords = setOf(
        "ly", "coc", "tach", "chai", "lon", "goi", "bich", "bao", "tui", "hop",
        "thung", "loc", "phan", "suat", "to", "dia", "chen", "bat", "cai", "chiec",
        "kg", "ky", "ki", "kilo", "g", "gam", "gram", "ml", "lit"
    )

    private val incompleteChatbotLeadPhrases = setOf(
        "them", "them mon", "them mon moi", "tao", "tao mon", "tao mon moi",
        "them do uong", "them thuc uong", "them san pham", "them mat hang",
        "them hang", "them hang hoa", "them nuoc", "cho them mon", "muon them mon"
    )

    private fun looksLikeCompleteOrderPhrase(text: String): Boolean {
        val fullNorm = text.removeVietnameseAccents().lowercase().replace("đ", "d").replace(Regex("\\s+"), " ").trim()
        if (fullNorm in incompleteChatbotLeadPhrases) return false
        val parsed = PosVoiceOrderParser.parse(text, emptyList())
        if (parsed.repeatLastQuantity > 0 || parsed.isClearCartCommand || parsed.isCheckoutCommand) {
            return true
        }
        return parsed.unmatchedPhrases.any { u ->
            val norm = u.rawPhrase.removeVietnameseAccents().trim().lowercase()
            norm.length >= 2 && norm !in bareUnitWords
        }
    }

    actual fun startContinuousListening(onUtterance: (String) -> Unit) {
        MainActivity.ensureRecordAudioPermission { granted ->
            if (!granted) {
                _state.value = VoiceEngineState(
                    isListening = false,
                    statusText = "Chưa cấp quyền Micro",
                    errorMessage = "Vui lòng cho phép quyền Thu âm (Micro) để gọi món bằng giọng nói!"
                )
                return@ensureRecordAudioPermission
            }

            mainHandler.post {
                val act = MainActivity.currentActivity?.get()
                if (act == null) {
                    _state.value = VoiceEngineState(
                        isListening = false,
                        errorMessage = "Không khởi tạo được ngữ cảnh Micro trên thiết bị."
                    )
                    return@post
                }

                if (!SpeechRecognizer.isRecognitionAvailable(act)) {
                    _state.value = VoiceEngineState(
                        isListening = false,
                        errorMessage = "Thiết bị chưa cài đặt Dịch vụ nhận diện giọng nói của Google (Google Voice Services)."
                    )
                    return@post
                }

                utteranceCallback = onUtterance
                keepListening = true
                consecutiveBusyErrors = 0
                _state.value = VoiceEngineState(
                    isListening = true,
                    statusText = "Đang nghe liên tục (Tiếng Việt)...",
                    partialTranscript = "",
                    rmsLevel = 0.1f,
                    errorMessage = null
                )
                recreateRecognizerOnMain()
                startSingleCycleOnMain()
            }
        }
    }

    actual fun stopContinuousListening() {
        keepListening = false
        mainHandler.removeCallbacks(restartRunnable)
        mainHandler.removeCallbacks(fastCommitRunnable)
        mainHandler.post {
            destroyRecognizerOnMain()
            utteranceCallback = null
            _state.value = VoiceEngineState(
                isListening = false,
                statusText = "",
                partialTranscript = "",
                rmsLevel = 0f,
                errorMessage = null
            )
        }
    }

    private fun recreateRecognizerOnMain() {
        destroyRecognizerOnMain()
        val ctx = MainActivity.currentActivity?.get()?.applicationContext ?: return
        val sr = SpeechRecognizer.createSpeechRecognizer(ctx)
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                if (!keepListening) return
                consecutiveBusyErrors = 0
                _state.update {
                    it.copy(
                        isListening = true,
                        statusText = "Đang nghe liên tục — hãy nói tên món & số lượng...",
                        errorMessage = null
                    )
                }
            }

            override fun onBeginningOfSpeech() {
                deliveredInCurrentCycle = false
            }

            override fun onRmsChanged(rmsdB: Float) {
                if (!keepListening) return
                val norm = ((rmsdB + 2f) / 12f).coerceIn(0.05f, 1f)
                _state.update { it.copy(rmsLevel = norm) }
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                if (!keepListening) return
                _state.update { it.copy(rmsLevel = 0.08f) }
                // Người dùng vừa dứt lời và đã có cụm số lượng + tên món -> chốt rất nhanh sau 220ms nếu onResults chưa kịp về
                if (!deliveredInCurrentCycle && latestPartialInCycle.trim().length >= 2 &&
                    looksLikeCompleteOrderPhrase(latestPartialInCycle)
                ) {
                    mainHandler.removeCallbacks(fastCommitRunnable)
                    mainHandler.postDelayed(fastCommitRunnable, 220L)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                if (!keepListening || deliveredInCurrentCycle) return
                val text = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (text.isNotEmpty() && text != latestPartialInCycle) {
                    latestPartialInCycle = text
                    _state.update { it.copy(partialTranscript = text) }
                    mainHandler.removeCallbacks(fastCommitRunnable)
                    // Khi câu nói đã nhận diện đủ số lượng + món: nếu ngừng nói ~650ms sẽ tự chốt & mở lượt nghe mới ngay
                    if (looksLikeCompleteOrderPhrase(text)) {
                        mainHandler.postDelayed(fastCommitRunnable, 650L)
                    }
                }
            }

            override fun onResults(results: Bundle?) {
                if (!keepListening) return
                mainHandler.removeCallbacks(fastCommitRunnable)
                if (deliveredInCurrentCycle) {
                    scheduleNextCycle(45L)
                    return
                }
                val best = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                    .ifBlank { latestPartialInCycle.trim() }

                deliveredInCurrentCycle = true
                latestPartialInCycle = ""
                _state.update { it.copy(partialTranscript = "", rmsLevel = 0.08f) }

                if (best.isNotEmpty()) {
                    deliverUtteranceDedup(best)
                }
                scheduleNextCycle(45L)
            }

            override fun onError(error: Int) {
                if (!keepListening) return
                mainHandler.removeCallbacks(fastCommitRunnable)

                // Nếu vừa chốt nhanh từ partial (gọi cancel()), bỏ qua lỗi giả phát sinh từ cancel()
                if (deliveredInCurrentCycle) {
                    return
                }

                // Nếu người dùng vừa nói rõ từ (đã lên partialResults) rồi ngắt nghỉ hơi lâu làm OEM bắn TIMEOUT/NO_MATCH,
                // vẫn chốt cụm partial đó vào hóa đơn trước khi mở chu kỳ nghe kế tiếp
                if (latestPartialInCycle.trim().length >= 2 &&
                    (error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT || error == SpeechRecognizer.ERROR_NO_MATCH)
                ) {
                    val salvaged = latestPartialInCycle.trim()
                    deliveredInCurrentCycle = true
                    latestPartialInCycle = ""
                    deliverUtteranceDedup(salvaged)
                } else {
                    latestPartialInCycle = ""
                }

                _state.update { it.copy(partialTranscript = "", rmsLevel = 0.05f) }

                when (error) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                        keepListening = false
                        destroyRecognizerOnMain()
                        _state.value = VoiceEngineState(
                            isListening = false,
                            errorMessage = "Thiếu quyền Micro (RECORD_AUDIO). Vui lòng cấp quyền trong Cài đặt ứng dụng!"
                        )
                    }

                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                    SpeechRecognizer.ERROR_CLIENT,
                    SpeechRecognizer.ERROR_SERVER -> {
                        consecutiveBusyErrors++
                        recreateRecognizerOnMain()
                        val delayMs = (180L * consecutiveBusyErrors.coerceAtMost(3))
                        scheduleNextCycle(delayMs)
                    }

                    SpeechRecognizer.ERROR_NETWORK,
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> {
                        _state.update {
                            it.copy(
                                statusText = "Mạng chậm — đang tự kết nối lại bộ nhận diện giọng nói...",
                            )
                        }
                        scheduleNextCycle(500L)
                    }

                    else -> {
                        // ERROR_NO_MATCH (7) / ERROR_SPEECH_TIMEOUT (6): trạng thái im lặng bình thường giữa 2 món -> mở nghe lại thật nhanh
                        scheduleNextCycle(65L)
                    }
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        recognizer = sr
    }

    private fun startSingleCycleOnMain() {
        if (!keepListening) return
        if (recognizer == null) {
            recreateRecognizerOnMain()
        }
        val sr = recognizer ?: return
        mainHandler.removeCallbacks(fastCommitRunnable)
        deliveredInCurrentCycle = false
        latestPartialInCycle = ""

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "vi-VN")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "vi-VN")
            putExtra("android.speech.extra.EXTRA_ADDITIONAL_LANGUAGES", arrayOf("vi-VN"))
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 650L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 600L)
        }

        try {
            sr.startListening(intent)
        } catch (_: Throwable) {
            recreateRecognizerOnMain()
            scheduleNextCycle(350L)
        }
    }

    private fun scheduleNextCycle(delayMs: Long) {
        if (!keepListening) return
        mainHandler.removeCallbacks(restartRunnable)
        mainHandler.postDelayed(restartRunnable, delayMs)
    }

    private fun deliverUtteranceDedup(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val now = System.currentTimeMillis()
        if (clean.equals(lastDeliveredText, ignoreCase = true) && (now - lastDeliveredAtMs) < 350L) {
            return
        }
        lastDeliveredText = clean
        lastDeliveredAtMs = now
        utteranceCallback?.invoke(clean)
    }

    private fun destroyRecognizerOnMain() {
        val sr = recognizer
        recognizer = null
        if (sr != null) {
            runCatching { sr.cancel() }
            runCatching { sr.destroy() }
        }
    }
}
