package com.kitsoft.quanlysan.voice

import com.kitsoft.quanlysan.utils.removeVietnameseAccents
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.get
import kotlinx.cinterop.value
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import platform.AVFAudio.AVAudioEngine
import platform.AVFAudio.AVAudioPCMBuffer
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryOptionAllowBluetooth
import platform.AVFAudio.AVAudioSessionCategoryOptionDefaultToSpeaker
import platform.AVFAudio.AVAudioSessionCategoryPlayAndRecord
import platform.AVFAudio.AVAudioSessionModeMeasurement
import platform.AVFAudio.AVAudioSessionSetActiveOptionNotifyOthersOnDeactivation
import platform.AVFAudio.setActive
import platform.Foundation.NSDate
import platform.Foundation.NSLocale
import platform.Foundation.timeIntervalSince1970
import platform.Speech.SFSpeechAudioBufferRecognitionRequest
import platform.Speech.SFSpeechRecognitionTask
import platform.Speech.SFSpeechRecognitionTaskHintDictation
import platform.Speech.SFSpeechRecognizer
import platform.Speech.SFSpeechRecognizerAuthorizationStatus
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kotlin.math.sqrt

@OptIn(ExperimentalForeignApi::class)
actual object VoiceOrderPlatform {

    actual val isSupported: Boolean = true

    private val _state = MutableStateFlow(VoiceEngineState())
    actual val stateFlow: StateFlow<VoiceEngineState> = _state.asStateFlow()

    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    @kotlin.concurrent.Volatile
    private var keepListening: Boolean = false

    @kotlin.concurrent.Volatile
    private var activeRequest: SFSpeechAudioBufferRecognitionRequest? = null

    private var audioEngine: AVAudioEngine? = null
    private var speechRecognizer: SFSpeechRecognizer? = null
    private var recognitionTask: SFSpeechRecognitionTask? = null
    private var watchdogJob: Job? = null
    private var utteranceCallback: ((String) -> Unit)? = null

    private var cycleGeneration: Long = 0L
    private var cycleStartedAtMs: Long = 0L
    private var lastTranscriptChangedAtMs: Long = 0L
    private var lastRmsUpdateAtMs: Long = 0L
    private var deliveredInCurrentCycle: Boolean = false
    private var latestPartialInCycle: String = ""
    private var lastDeliveredText: String = ""
    private var lastDeliveredAtMs: Long = 0L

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

    private fun nowEpochMs(): Long = (NSDate().timeIntervalSince1970 * 1000.0).toLong()

    private fun runOnMain(block: () -> Unit) {
        dispatch_async(dispatch_get_main_queue()) {
            block()
        }
    }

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
        _state.value = VoiceEngineState(
            isListening = false,
            statusText = "Đang kiểm tra quyền Micro & Nhận diện giọng nói...",
            partialTranscript = "",
            rmsLevel = 0f,
            errorMessage = null
        )

        // Bước 1: Xin quyền Nhận diện giọng nói (NSSpeechRecognitionUsageDescription)
        SFSpeechRecognizer.requestAuthorization { speechStatus ->
            if (speechStatus != SFSpeechRecognizerAuthorizationStatus.SFSpeechRecognizerAuthorizationStatusAuthorized) {
                runOnMain {
                    val msg = when (speechStatus) {
                        SFSpeechRecognizerAuthorizationStatus.SFSpeechRecognizerAuthorizationStatusDenied ->
                            "Bạn đã tắt quyền 'Nhận dạng giọng nói'. Hãy vào Cài đặt iPhone -> BanLe để bật lại!"
                        SFSpeechRecognizerAuthorizationStatus.SFSpeechRecognizerAuthorizationStatusRestricted ->
                            "Thiết bị này bị giới hạn quyền Nhận dạng giọng nói (Screen Time / MDM)."
                        else ->
                            "Vui lòng cho phép quyền Nhận dạng giọng nói để gọi món!"
                    }
                    _state.value = VoiceEngineState(
                        isListening = false,
                        statusText = "Chưa cấp quyền Nhận diện giọng nói",
                        errorMessage = msg
                    )
                }
                return@requestAuthorization
            }

            // Bước 2: Xin quyền Thu âm Micro (NSMicrophoneUsageDescription)
            AVAudioSession.sharedInstance().requestRecordPermission { micGranted ->
                runOnMain {
                    if (!micGranted) {
                        _state.value = VoiceEngineState(
                            isListening = false,
                            statusText = "Chưa cấp quyền Micro",
                            errorMessage = "Bạn đã tắt quyền 'Micro'. Hãy vào Cài đặt iPhone -> BanLe để bật Micro!"
                        )
                        return@runOnMain
                    }
                    startEngineAndRecognitionOnMain(onUtterance)
                }
            }
        }
    }

    actual fun stopContinuousListening() {
        keepListening = false
        runOnMain {
            teardownEverythingOnMain()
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

    private fun startEngineAndRecognitionOnMain(onUtterance: (String) -> Unit) {
        teardownEverythingOnMain()

        val recognizer = SFSpeechRecognizer(locale = NSLocale(localeIdentifier = "vi-VN"))
            ?: SFSpeechRecognizer(locale = NSLocale(localeIdentifier = "vi"))
        if (recognizer == null) {
            _state.value = VoiceEngineState(
                isListening = false,
                errorMessage = "iPhone này chưa hỗ trợ bộ nhận diện giọng nói Tiếng Việt (vi-VN)."
            )
            return
        }
        recognizer.defaultTaskHint = SFSpeechRecognitionTaskHintDictation
        speechRecognizer = recognizer

        // Cấu hình phiên âm thanh PlayAndRecord + DefaultToSpeaker để vừa thu Micro nhạy vừa phát loa rõ
        val session = AVAudioSession.sharedInstance()
        val catOk = session.setCategory(
            category = AVAudioSessionCategoryPlayAndRecord,
            mode = AVAudioSessionModeMeasurement,
            options = AVAudioSessionCategoryOptionDefaultToSpeaker or AVAudioSessionCategoryOptionAllowBluetooth,
            error = null
        )
        val actOk = session.setActive(true, error = null)
        if (!catOk || !actOk) {
            _state.value = VoiceEngineState(
                isListening = false,
                errorMessage = "Không thể kích hoạt kênh âm thanh Micro trên iPhone (đang bận cuộc gọi khác)."
            )
            return
        }

        val engine = AVAudioEngine()
        val inputNode = engine.inputNode
        inputNode.removeTapOnBus(0uL)
        val recordingFormat = inputNode.outputFormatForBus(0uL)
        if (recordingFormat.sampleRate <= 0.0 || recordingFormat.channelCount == 0u) {
            _state.value = VoiceEngineState(
                isListening = false,
                errorMessage = "Định dạng đầu vào Micro không hợp lệ trên thiết bị."
            )
            return
        }

        utteranceCallback = onUtterance
        keepListening = true
        audioEngine = engine

        // Bắt đầu phiên nhận diện đầu tiên trước khi mở luồng âm thanh
        startNewRecognitionTaskCycleOnMain()

        inputNode.installTapOnBus(
            bus = 0uL,
            bufferSize = 1024u,
            format = recordingFormat
        ) { buffer, _ ->
            if (!keepListening || buffer == null) return@installTapOnBus
            activeRequest?.appendAudioPCMBuffer(buffer)
            updateRmsLevelThrottled(buffer)
        }

        engine.prepare()
        val started = engine.startAndReturnError(null)
        if (!started) {
            keepListening = false
            teardownEverythingOnMain()
            _state.value = VoiceEngineState(
                isListening = false,
                errorMessage = "Không thể khởi động bộ thu âm AVAudioEngine trên iPhone."
            )
            return
        }

        _state.value = VoiceEngineState(
            isListening = true,
            statusText = "Đang nghe liên tục — hãy nói tên món & số lượng...",
            partialTranscript = "",
            rmsLevel = 0.1f,
            errorMessage = null
        )

        startSilenceAndRotationWatchdog()
    }

    private fun startNewRecognitionTaskCycleOnMain() {
        if (!keepListening) return
        val recognizer = speechRecognizer ?: return

        // Đóng nhẹ nhàng task cũ (nếu có) trước khi mở chu kỳ nghe kế tiếp
        val prevReq = activeRequest
        val prevTask = recognitionTask
        activeRequest = null
        recognitionTask = null
        runCatching { prevReq?.endAudio() }
        runCatching { prevTask?.cancel() }

        cycleGeneration++
        val myGen = cycleGeneration
        val now = nowEpochMs()
        cycleStartedAtMs = now
        lastTranscriptChangedAtMs = now
        deliveredInCurrentCycle = false
        latestPartialInCycle = ""

        val req = SFSpeechAudioBufferRecognitionRequest().apply {
            shouldReportPartialResults = true
        }
        activeRequest = req

        recognitionTask = recognizer.recognitionTaskWithRequest(req) { result, error ->
            runOnMain {
                if (!keepListening || myGen != cycleGeneration) return@runOnMain

                if (result != null) {
                    val transcript = result.bestTranscription.formattedString.trim()
                    if (transcript.isNotEmpty() && transcript != latestPartialInCycle) {
                        latestPartialInCycle = transcript
                        lastTranscriptChangedAtMs = nowEpochMs()
                        _state.update {
                            it.copy(
                                isListening = true,
                                partialTranscript = transcript,
                                errorMessage = null
                            )
                        }
                    }

                    if (result.isFinal()) {
                        commitCurrentCycleAndRotateOnMain()
                        return@runOnMain
                    }
                }

                if (error != null) {
                    // Nếu đã nghe được chữ trước khi Apple ngắt nghỉ -> vẫn chốt món rồi mở lượt nghe mới ngay
                    if (!deliveredInCurrentCycle && latestPartialInCycle.trim().length >= 2) {
                        commitCurrentCycleAndRotateOnMain()
                    } else {
                        _state.update { it.copy(partialTranscript = "", rmsLevel = 0.06f) }
                        startNewRecognitionTaskCycleOnMain()
                    }
                }
            }
        }
    }

    private fun commitCurrentCycleAndRotateOnMain() {
        if (!keepListening) return
        val committed = latestPartialInCycle.trim()
        deliveredInCurrentCycle = true
        latestPartialInCycle = ""
        _state.update { it.copy(partialTranscript = "", rmsLevel = 0.08f) }
        if (committed.length >= 2) {
            deliverUtteranceDedup(committed)
        }
        startNewRecognitionTaskCycleOnMain()
    }

    private fun startSilenceAndRotationWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = mainScope.launch {
            while (keepListening) {
                delay(120L)
                if (!keepListening) break
                val now = nowEpochMs()
                val text = latestPartialInCycle.trim()
                if (!deliveredInCurrentCycle && text.length >= 2) {
                    val silenceMs = now - lastTranscriptChangedAtMs
                    val requiredSilenceMs = if (looksLikeCompleteOrderPhrase(text)) 700L else 1250L
                    if (silenceMs >= requiredSilenceMs) {
                        commitCurrentCycleAndRotateOnMain()
                        continue
                    }
                }
                // Apple SFSpeechRecognizer giới hạn ~60 giây mỗi task -> tự xoay mới êm ái ở giây 50 khi đang im lặng
                if (text.isEmpty() && (now - cycleStartedAtMs) >= 50_000L) {
                    startNewRecognitionTaskCycleOnMain()
                }
            }
        }
    }

    private fun updateRmsLevelThrottled(buffer: AVAudioPCMBuffer) {
        val now = nowEpochMs()
        if (now - lastRmsUpdateAtMs < 85L) return
        lastRmsUpdateAtMs = now

        val frames = buffer.frameLength.toInt()
        val channelsPtr = buffer.floatChannelData ?: return
        val ch0 = channelsPtr[0] ?: return
        if (frames <= 0) return

        val step = (frames / 64).coerceAtLeast(1)
        var sumSq = 0.0
        var count = 0
        var i = 0
        while (i < frames) {
            val sample = ch0[i].toDouble()
            sumSq += sample * sample
            count++
            i += step
        }
        if (count <= 0) return
        val rms = sqrt(sumSq / count).toFloat()
        val normalized = (rms * 7.5f).coerceIn(0.05f, 1.0f)
        _state.update {
            if (it.isListening) it.copy(rmsLevel = normalized) else it
        }
    }

    private fun deliverUtteranceDedup(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val now = nowEpochMs()
        if (clean.equals(lastDeliveredText, ignoreCase = true) && (now - lastDeliveredAtMs) < 450L) {
            return
        }
        lastDeliveredText = clean
        lastDeliveredAtMs = now
        utteranceCallback?.invoke(clean)
    }

    private fun teardownEverythingOnMain() {
        watchdogJob?.cancel()
        watchdogJob = null
        cycleGeneration++

        val req = activeRequest
        val task = recognitionTask
        activeRequest = null
        recognitionTask = null
        runCatching { req?.endAudio() }
        runCatching { task?.cancel() }

        val eng = audioEngine
        audioEngine = null
        if (eng != null) {
            runCatching { eng.inputNode.removeTapOnBus(0uL) }
            runCatching { if (eng.running) eng.stop() }
        }
        speechRecognizer = null

        runCatching {
            AVAudioSession.sharedInstance().setActive(
                false,
                withOptions = AVAudioSessionSetActiveOptionNotifyOthersOnDeactivation,
                error = null
            )
        }
    }
}
