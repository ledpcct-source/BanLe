package com.kitsoft.quanlysan.voice

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Base64

actual object ChatbotTtsPlatform {

    actual val isSupported: Boolean = true

    private val _state = MutableStateFlow(ChatbotTtsState())
    actual val stateFlow: StateFlow<ChatbotTtsState> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var activeProcess: Process? = null

    @Volatile
    private var activeJob: Job? = null

    actual fun speak(text: String, messageId: Long?) {
        val speechText = ChatbotTtsTextCleaner.toSpeechText(text)
        if (speechText.isBlank()) return

        stopInternal()

        val os = System.getProperty("os.name").orEmpty().lowercase()
        _state.value = ChatbotTtsState(
            isSpeaking = true,
            speakingMessageId = messageId,
            voiceLabel = when {
                os.contains("win") -> "Windows Speech"
                os.contains("mac") -> "macOS Speech"
                else -> "System TTS"
            },
            errorMessage = null
        )

        activeJob = scope.launch {
            try {
                val process = when {
                    os.contains("win") -> startWindowsSpeechProcess(speechText)
                    os.contains("mac") -> ProcessBuilder("say", "-v", "Linh", speechText).start()
                    else -> ProcessBuilder("espeak-ng", "-v", "vi", speechText).start()
                }
                activeProcess = process
                val exit = process.waitFor()
                if (activeProcess === process) {
                    activeProcess = null
                    _state.update {
                        it.copy(
                            isSpeaking = false,
                            speakingMessageId = null,
                            errorMessage = if (exit != 0 && os.contains("win")) {
                                "Máy tính chưa bật giọng đọc hoặc chưa có gói tiếng Việt Windows."
                            } else null
                        )
                    }
                }
            } catch (t: Throwable) {
                activeProcess = null
                _state.update {
                    it.copy(
                        isSpeaking = false,
                        speakingMessageId = null,
                        errorMessage = "Không thể chạy bộ đọc giọng nói hệ thống: ${t.message}"
                    )
                }
            }
        }
    }

    actual fun stop() {
        stopInternal()
        _state.update { it.copy(isSpeaking = false, speakingMessageId = null) }
    }

    private fun stopInternal() {
        activeJob?.cancel()
        activeJob = null
        val p = activeProcess
        activeProcess = null
        runCatching { p?.destroyForcibly() }
    }

    private fun startWindowsSpeechProcess(speechText: String): Process {
        // Truyền văn bản qua Base64 UTF-8 để tiếng Việt có dấu không bao giờ bị lỗi bảng mã trên PowerShell Windows
        val b64 = Base64.getEncoder().encodeToString(speechText.toByteArray(Charsets.UTF_8))
        val psScript = """
            [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
            Add-Type -AssemblyName System.Speech
            ${'$'}synth = New-Object System.Speech.Synthesis.SpeechSynthesizer
            ${'$'}viVoice = ${'$'}synth.GetInstalledVoices() | Where-Object {
                ${'$'}_.Enabled -and (${'$'}_.VoiceInfo.Culture.Name -like 'vi*' -or ${'$'}_.VoiceInfo.Name -like '*An*' -or ${'$'}_.VoiceInfo.Name -like '*Viet*')
            } | Select-Object -First 1
            if (${'$'}viVoice -ne ${'$'}null) { ${'$'}synth.SelectVoice(${'$'}viVoice.VoiceInfo.Name) }
            ${'$'}synth.Rate = 1
            ${'$'}text = [System.Text.Encoding]::UTF8.GetString([System.Convert]::FromBase64String('$b64'))
            ${'$'}synth.Speak(${'$'}text)
        """.trimIndent()

        return ProcessBuilder(
            "powershell.exe",
            "-NoProfile",
            "-NonInteractive",
            "-WindowStyle", "Hidden",
            "-Command", psScript
        ).redirectErrorStream(true).start()
    }
}
