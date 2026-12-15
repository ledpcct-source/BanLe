package com.kitsoft.quanlysan.voice

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

actual object VoiceOrderPlatform {

    actual val isSupported: Boolean = true

    private val _state = MutableStateFlow(VoiceEngineState())
    actual val stateFlow: StateFlow<VoiceEngineState> = _state.asStateFlow()

    actual fun startContinuousListening(onUtterance: (String) -> Unit) {
        _state.value = VoiceEngineState(
            isListening = true,
            statusText = "Chạm biểu tượng Micro trên bàn phím iOS để đọc món liên tục vào ô gọi món...",
            partialTranscript = "",
            rmsLevel = 0.25f,
            errorMessage = null
        )
    }

    actual fun stopContinuousListening() {
        _state.value = VoiceEngineState(
            isListening = false,
            statusText = "",
            partialTranscript = "",
            rmsLevel = 0f,
            errorMessage = null
        )
    }
}
