package com.kitsoft.quanlysan.utils

/**
 * Tiện ích xử lý chuỗi ký tự, hỗ trợ tìm kiếm không dấu tiếng Việt
 * và không phân biệt chữ hoa, chữ thường cho toàn bộ dự án.
 */
object StringUtils {

    /**
     * Cắt bỏ toàn bộ dấu tiếng Việt (mũ, móc, thanh điệu) và chuyển đ/Đ thành d/D.
     */
    fun removeVietnameseAccents(input: String?): String {
        if (input.isNullOrEmpty()) return ""
        val sb = StringBuilder(input.length)
        for (ch in input) {
            val unaccented = when (ch) {
                // Ký tự thường
                'a', 'à', 'á', 'ả', 'ã', 'ạ',
                'ă', 'ằ', 'ắ', 'ẳ', 'ẵ', 'ặ',
                'â', 'ầ', 'ấ', 'ẩ', 'ẫ', 'ậ' -> 'a'

                'd', 'đ' -> 'd'

                'e', 'è', 'é', 'ẻ', 'ẽ', 'ẹ',
                'ê', 'ề', 'ế', 'ể', 'ễ', 'ệ' -> 'e'

                'i', 'ì', 'í', 'ỉ', 'ĩ', 'ị' -> 'i'

                'o', 'ò', 'ó', 'ỏ', 'õ', 'ọ',
                'ô', 'ồ', 'ố', 'ổ', 'ỗ', 'ộ',
                'ơ', 'ờ', 'ớ', 'ở', 'ỡ', 'ợ' -> 'o'

                'u', 'ù', 'ú', 'ủ', 'ũ', 'ụ',
                'ư', 'ừ', 'ứ', 'ử', 'ữ', 'ự' -> 'u'

                'y', 'ỳ', 'ý', 'ỷ', 'ỹ', 'ỵ' -> 'y'

                // Ký tự hoa
                'A', 'À', 'Á', 'Ả', 'Ã', 'Ạ',
                'Ă', 'Ằ', 'Ắ', 'Ẳ', 'Ẵ', 'Ặ',
                'Â', 'Ầ', 'Ấ', 'Ẩ', 'Ẫ', 'Ậ' -> 'A'

                'D', 'Đ' -> 'D'

                'E', 'È', 'É', 'Ẻ', 'Ẽ', 'Ẹ',
                'Ê', 'Ề', 'Ế', 'Ể', 'Ễ', 'Ệ' -> 'E'

                'I', 'Ì', 'Í', 'Ỉ', 'Ĩ', 'Ị' -> 'I'

                'O', 'Ò', 'Ó', 'Ỏ', 'Õ', 'Ọ',
                'Ô', 'Ồ', 'Ố', 'Ổ', 'Ỗ', 'Ộ',
                'Ơ', 'Ờ', 'Ớ', 'Ở', 'Ỡ', 'Ợ' -> 'O'

                'U', 'Ù', 'Ú', 'Ủ', 'Ũ', 'Ụ',
                'Ư', 'Ừ', 'Ứ', 'Ử', 'Ữ', 'Ự' -> 'U'

                'Y', 'Ỳ', 'Ý', 'Ỷ', 'Ỹ', 'Ỵ' -> 'Y'

                else -> ch
            }
            sb.append(unaccented)
        }
        return sb.toString()
    }
}

/**
 * Extension function cắt bỏ dấu tiếng Việt trên String
 */
fun String?.removeVietnameseAccents(): String = StringUtils.removeVietnameseAccents(this)

/**
 * Kiểm tra xem chuỗi nguồn có chứa từ khóa tìm kiếm hay không.
 * Tự động bỏ dấu tiếng Việt và không phân biệt chữ hoa / chữ thường.
 */
fun String?.containsVietnamese(keyword: String?): Boolean {
    if (keyword.isNullOrBlank()) return true
    if (this.isNullOrBlank()) return false

    val normalizedSource = this.removeVietnameseAccents().lowercase()
    val normalizedKey = keyword.removeVietnameseAccents().lowercase()

    return normalizedSource.contains(normalizedKey)
}

/**
 * Chuyển đổi số tiền VNĐ sang chữ Tiếng Việt chuẩn kế toán / hóa đơn bán hàng.
 * VD:
 *  - 0 -> "Không đồng"
 *  - 155000 -> "Một trăm năm mươi lăm nghìn đồng"
 *  - 1005000 -> "Một triệu không trăm linh năm nghìn đồng"
 */
fun docSoTienBangChu(amount: Long): String {
    if (amount == 0L) return "Không đồng"
    val isNegative = amount < 0L
    var remaining = kotlin.math.abs(amount)

    val digits = arrayOf("không", "một", "hai", "ba", "bốn", "năm", "sáu", "bảy", "tám", "chín")
    val units = arrayOf("", "nghìn", "triệu", "tỷ", "nghìn tỷ", "triệu tỷ")

    val groups = mutableListOf<Int>()
    while (remaining > 0L) {
        groups.add((remaining % 1000L).toInt())
        remaining /= 1000L
    }

    fun readThreeDigits(num: Int, isHighestGroup: Boolean): String {
        val hundreds = num / 100
        val tens = (num % 100) / 10
        val ones = num % 10
        val parts = mutableListOf<String>()

        if (!isHighestGroup || hundreds > 0) {
            parts.add("${digits[hundreds]} trăm")
        }

        when (tens) {
            0 -> {
                if (ones > 0) {
                    if (!isHighestGroup || hundreds > 0) {
                        parts.add("linh")
                    }
                    parts.add(digits[ones])
                }
            }
            1 -> {
                parts.add("mười")
                when (ones) {
                    0 -> Unit
                    5 -> parts.add("lăm")
                    else -> parts.add(digits[ones])
                }
            }
            else -> {
                parts.add("${digits[tens]} mươi")
                when (ones) {
                    0 -> Unit
                    1 -> parts.add("mốt")
                    4 -> parts.add("tư")
                    5 -> parts.add("lăm")
                    else -> parts.add(digits[ones])
                }
            }
        }
        return parts.joinToString(" ")
    }

    val highestIdx = groups.lastIndex
    val groupTexts = mutableListOf<String>()
    for (idx in highestIdx downTo 0) {
        val g = groups[idx]
        if (g == 0) continue
        val blockWords = readThreeDigits(g, isHighestGroup = idx == highestIdx)
        val unitLabel = units.getOrElse(idx) { "" }
        if (unitLabel.isNotEmpty()) {
            groupTexts.add("$blockWords $unitLabel")
        } else {
            groupTexts.add(blockWords)
        }
    }

    val rawSentence = buildString {
        if (isNegative) append("âm ")
        append(groupTexts.joinToString(" ").trim())
        append(" đồng")
    }.trim()

    return rawSentence.replaceFirstChar { ch ->
        if (ch.isLowerCase()) ch.titlecase() else ch.toString()
    }
}
