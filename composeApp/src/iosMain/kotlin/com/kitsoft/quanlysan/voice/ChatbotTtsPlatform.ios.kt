package com.kitsoft.quanlysan.voice

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryOptionDuckOthers
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.AVSpeechBoundary
import platform.AVFAudio.AVSpeechSynthesisVoice
import platform.AVFAudio.AVSpeechSynthesizer
import platform.AVFAudio.AVSpeechUtterance
import platform.AVFAudio.setActive

@OptIn(ExperimentalForeignApi::class)
actual object ChatbotTtsPlatform {

    actual val isSupported: Boolean = true

    private val _state = MutableStateFlow(ChatbotTtsState(voiceLabel = "iOS Tiếng Việt"))
    actual val stateFlow: StateFlow<ChatbotTtsState> = _state.asStateFlow()

    private val synthesizer by lazy { AVSpeechSynthesizer() }

    actual fun speak(text: String, messageId: Long?) {
        val speechText = ChatbotTtsTextCleaner.toSpeechText(text)
        if (speechText.isBlank()) return

        // Cấu hình Playback để loa iPhone vẫn phát rõ ràng kể cả khi gạt cần gạt Rung/Im lặng bên hông máy
        if (!VoiceOrderPlatform.stateFlow.value.isListening) {
            runCatching {
                val session = AVAudioSession.sharedInstance()
                session.setCategory(
                    category = AVAudioSessionCategoryPlayback,
                    withOptions = AVAudioSessionCategoryOptionDuckOthers,
                    error = null
                )
                session.setActive(true, error = null)
            }
        }

        if (synthesizer.speaking) {
            synthesizer.stopSpeakingAtBoundary(AVSpeechBoundary.AVSpeechBoundaryImmediate)
        }
        val utterance = AVSpeechUtterance.speechUtteranceWithString(speechText)
        utterance.voice = AVSpeechSynthesisVoice.voiceWithLanguage("vi-VN")
        _state.update { it.copy(isSpeaking = true, speakingMessageId = messageId, errorMessage = null) }
        synthesizer.speakUtterance(utterance)
    }

    actual fun stop() {
        if (synthesizer.speaking) {
            synthesizer.stopSpeakingAtBoundary(AVSpeechBoundary.AVSpeechBoundaryImmediate)
        }
        _state.update { it.copy(isSpeaking = false, speakingMessageId = null) }
    }
}
