package com.kitsoft.quanlysan.voice

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import platform.AVFAudio.AVSpeechBoundary
import platform.AVFAudio.AVSpeechSynthesisVoice
import platform.AVFAudio.AVSpeechSynthesizer
import platform.AVFAudio.AVSpeechUtterance

actual object ChatbotTtsPlatform {

    actual val isSupported: Boolean = true

    private val _state = MutableStateFlow(ChatbotTtsState(voiceLabel = "iOS Tiếng Việt"))
    actual val stateFlow: StateFlow<ChatbotTtsState> = _state.asStateFlow()

    private val synthesizer = AVSpeechSynthesizer()

    actual fun speak(text: String, messageId: Long?) {
        val speechText = ChatbotTtsTextCleaner.toSpeechText(text)
        if (speechText.isBlank()) return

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
