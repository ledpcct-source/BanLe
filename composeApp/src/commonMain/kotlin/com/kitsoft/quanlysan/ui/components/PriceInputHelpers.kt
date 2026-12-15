package com.kitsoft.quanlysan.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import com.kitsoft.quanlysan.utils.KitStorage

/**
 * Bộ định dạng số tiền phân tách hàng nghìn bằng dấu chấm (VD: 13000 -> "13.000")
 * dùng cho ô nhập giá để người dùng dễ đọc ngay khi đang gõ.
 */
fun formatMoneyDots(amount: Long): String {
    val negative = amount < 0L
    val digits = kotlin.math.abs(amount).toString()
    val grouped = formatDigitStringWithDots(digits)
    return if (negative) "-$grouped" else grouped
}

fun formatDigitStringWithDots(rawDigits: String): String {
    val clean = rawDigits.filter { it.isDigit() }
    if (clean.length <= 3) return clean
    val sb = StringBuilder(clean.length + clean.length / 3)
    val firstGroupLen = clean.length % 3
    if (firstGroupLen > 0) {
        sb.append(clean.substring(0, firstGroupLen))
        if (clean.length > firstGroupLen) sb.append('.')
    }
    var i = firstGroupLen
    while (i < clean.length) {
        sb.append(clean.substring(i, i + 3))
        i += 3
        if (i < clean.length) sb.append('.')
    }
    return sb.toString()
}

/**
 * VisualTransformation hiển thị dấu chấm phân tách hàng nghìn (13000 -> 13.000) trong OutlinedTextField
 * trong khi vẫn giữ nguyên chuỗi chữ số thuần làm state và đảm bảo con trỏ không bao giờ lệch/crash.
 */
object MoneyThousandVisualTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        if (raw.isEmpty()) {
            return TransformedText(AnnotatedString(""), OffsetMapping.Identity)
        }
        val formatted = formatDigitStringWithDots(raw)
        if (formatted == raw) {
            return TransformedText(AnnotatedString(formatted), OffsetMapping.Identity)
        }

        // Xây bảng ánh xạ vị trí chính xác 2 chiều giữa raw (0..raw.length) và formatted (0..formatted.length)
        val origToTrans = IntArray(raw.length + 1)
        val transToOrig = IntArray(formatted.length + 1)

        var origIdx = 0
        for (transIdx in formatted.indices) {
            transToOrig[transIdx] = origIdx
            if (formatted[transIdx].isDigit() && origIdx < raw.length) {
                origToTrans[origIdx] = transIdx
                origIdx++
            }
        }
        origToTrans[raw.length] = formatted.length
        transToOrig[formatted.length] = raw.length

        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int {
                return origToTrans[offset.coerceIn(0, raw.length)]
            }

            override fun transformedToOriginal(offset: Int): Int {
                return transToOrig[offset.coerceIn(0, formatted.length)]
            }
        }

        return TransformedText(AnnotatedString(formatted), mapping)
    }
}

/**
 * Đề xuất mức giá tự động theo số người dùng đang gõ (VD: gõ "13" -> đề xuất 13.000, 130.000; gõ "5" -> 5.000, 50.000, 500.000).
 */
fun buildSmartPriceCompletions(rawDigits: String): List<Long> {
    val clean = rawDigits.filter { it.isDigit() }
    val num = clean.toLongOrNull() ?: return emptyList()
    if (num <= 0L) return emptyList()
    return when {
        num in 1L..9L -> listOf(num * 1_000L, num * 10_000L, num * 100_000L)
        num in 10L..99L -> listOf(num * 1_000L, num * 10_000L)
        num in 100L..999L -> listOf(num * 1_000L)
        else -> emptyList()
    }
}

/**
 * Nhãn gọn cho chip mức giá (VD: 13_000 -> "13k", 13_500 -> "13.500").
 */
fun formatPriceChipLabel(amount: Long): String {
    return if (amount >= 1_000L && amount % 1_000L == 0L) {
        "${amount / 1_000L}k"
    } else {
        formatMoneyDots(amount)
    }
}

/**
 * Lưu bền vững lịch sử các mức giá người dùng vừa nhập gần đây (ưu tiên hiển thị đầu tiên trên thanh chip đề xuất).
 */
object RecentPriceHistory {
    private const val STORAGE_KEY = "POS_RECENT_CUSTOM_PRICES_V1"
    private const val MAX_RECENT = 8

    val DEFAULT_QUICK_PRICES: List<Long> = listOf(10_000L, 15_000L, 20_000L, 30_000L, 50_000L, 100_000L)

    var recentPrices by mutableStateOf<List<Long>>(emptyList())
        private set

    init {
        loadFromStorage()
    }

    fun loadFromStorage() {
        val raw = KitStorage.getString(STORAGE_KEY, "")
        recentPrices = raw.split(",")
            .mapNotNull { it.trim().toLongOrNull() }
            .filter { it > 0L }
            .distinct()
            .take(MAX_RECENT)
    }

    fun recordPrice(price: Long) {
        if (price <= 0L) return
        val updated = (listOf(price) + recentPrices.filter { it != price }).take(MAX_RECENT)
        recentPrices = updated
        KitStorage.putString(STORAGE_KEY, updated.joinToString(","))
    }

    fun mergedQuickPrices(defaults: List<Long> = DEFAULT_QUICK_PRICES): List<Long> {
        return (recentPrices + defaults).distinct()
    }
}
