package com.kitsoft.quanlysan.voice

import kotlinx.coroutines.flow.StateFlow

data class VoiceEngineState(
    val isListening: Boolean = false,
    val statusText: String = "",
    val partialTranscript: String = "",
    val rmsLevel: Float = 0f,
    val errorMessage: String? = null
)

/**
 * Bộ thu âm & nhận diện giọng nói Tiếng Việt (vi-VN) liên tục đa nền tảng:
 *  - Android: Sử dụng trực tiếp `android.speech.SpeechRecognizer` (tự động nối vòng nghe liên tục không ngắt quãng).
 *  - Desktop (Windows/macOS/Linux): Cầu nối Loopback Web-Speech (`vi-VN`, `continuous = true`, `interimResults = true`) siêu nhẹ.
 *  - iOS: Hỗ trợ nhập liệu giọng nói trực tiếp qua Dictation tiếng Việt trên thanh gọi món.
 */
expect object VoiceOrderPlatform {
    val isSupported: Boolean
    val stateFlow: StateFlow<VoiceEngineState>

    fun startContinuousListening(onUtterance: (String) -> Unit)
    fun stopContinuousListening()
}
