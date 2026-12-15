package com.kitsoft.quanlysan.voice

import kotlinx.coroutines.flow.StateFlow

data class ChatbotTtsState(
    val isSpeaking: Boolean = false,
    val speakingMessageId: Long? = null,
    val voiceLabel: String = "",
    val errorMessage: String? = null
)

/**
 * Bộ đọc văn bản thành giọng nói Tiếng Việt (TTS) tận dụng trực tiếp engine có sẵn của hệ điều hành:
 *  - Android: `android.speech.tts.TextToSpeech` (Google Speech / Samsung TTS, ưu tiên giọng vi-VN chất lượng cao offline).
 *  - Windows/macOS Desktop: Windows SpeechSynthesizer (SAPI/OneCore) / macOS `say`.
 *  - iOS: `AVSpeechSynthesizer` (`vi-VN`).
 */
expect object ChatbotTtsPlatform {
    val isSupported: Boolean
    val stateFlow: StateFlow<ChatbotTtsState>

    fun speak(text: String, messageId: Long? = null)
    fun stop()
}

/**
 * Chuẩn hóa câu trả lời Markdown của Chatbot sang văn bản tiếng Việt tự nhiên để TTS đọc mượt,
 * không đọc thô ký tự Markdown, emoji, URL hay chữ viết tắt POS.
 */
object ChatbotTtsTextCleaner {

    private val urlRegex = Regex("https?://\\S+", RegexOption.IGNORE_CASE)
    private val latexGteRegex = Regex("""\$\\ge\s*([0-9.,]+)\s*\\%\$""")
    private val moneyDotRegex = Regex("""(\d{1,3}(?:[.,]\d{3})+|\d+)\s*đ\b""", RegexOption.IGNORE_CASE)
    private val multiSpaceRegex = Regex("""\s+""")

    fun toSpeechText(markdown: String, maxLength: Int = 1100): String {
        if (markdown.isBlank()) return ""

        var s = markdown
            // Bỏ link URL dài
            .replace(urlRegex, "đường dẫn trên màn hình")
            // Xử lý ký hiệu toán học phổ biến trong câu trả lời AI
            .replace(latexGteRegex, "từ $1 phần trăm")
            .replace("≥", " từ ")
            .replace("≤", " tối đa ")
            .replace("→", ", sau đó ")
            .replace("->", ", sau đó ")
            // Bỏ định dạng Markdown
            .replace("**", "")
            .replace("__", "")
            .replace("`", "")
            // Chuyển gạch đầu dòng thành dấu ngắt câu tự nhiên
            .replace(Regex("(?m)^\\s*[•\\-*]+\\s*"), "")
            .replace(" • ", ", ")
            .replace("•", ", ")
            .replace("\r\n", "\n")

        // Chuẩn hóa tiền tệ tiếng Việt (VD: "25.000 đ" -> "25.000 đồng")
        s = moneyDotRegex.replace(s) { m -> "${m.groupValues[1]} đồng" }

        // Chuyển các viết tắt POS sang từ đầy đủ để giọng đọc mượt hơn
        s = s
            .replace(Regex("""\bĐVT\b"""), "đơn vị tính")
            .replace(Regex("""\bCTKM\b"""), "chương trình khuyến mãi")
            .replace(Regex("""\bNCC\b"""), "nhà cung cấp")
            .replace(Regex("""\bSL\b"""), "số lượng")
            .replace(Regex("""\bTB\b"""), "trung bình")
            .replace(Regex("""\bNV\b"""), "nhân viên")
            .replace(Regex("""\bHSD\b"""), "hạn sử dụng")
            .replace(Regex("""\bVD:""", RegexOption.IGNORE_CASE), "ví dụ:")
            .replace(Regex("""\bKM\b"""), "khuyến mãi")
            .replace("%", " phần trăm")

        // Giữ lại chữ cái Unicode (bao gồm đầy đủ tiếng Việt), số, khoảng trắng và dấu câu ngắt nghỉ; lọc sạch emoji/ký hiệu lạ
        val sb = StringBuilder(s.length)
        for (ch in s) {
            when {
                ch == '\n' -> sb.append(". ")
                ch.isLetterOrDigit() || ch == ' ' || ch in ".,;:?!()-/" -> sb.append(ch)
                else -> sb.append(' ')
            }
        }

        var cleaned = sb.toString()
            .replace(Regex("""\s*\.\s*\.+"""), ". ")
            .replace(Regex("""\s*,\s*,+"""), ", ")
            .replace(Regex("""\(\s*\)"""), "")
            .replace(multiSpaceRegex, " ")
            .trim()
            .trimStart('.', ',', ':', ';', '-')
            .trim()

        if (cleaned.length > maxLength) {
            val cut = cleaned.lastIndexOf('.', startIndex = maxLength)
                .takeIf { it >= maxLength / 2 }
                ?: cleaned.lastIndexOf(' ', startIndex = maxLength).takeIf { it > 0 }
                ?: maxLength
            cleaned = cleaned.substring(0, cut).trim()
        }

        return cleaned
    }
}
