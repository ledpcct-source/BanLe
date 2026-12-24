package com.kitsoft.quanlysan.voice

import com.kitsoft.quanlysan.model.D_FOOD_MON
import com.kitsoft.quanlysan.utils.removeVietnameseAccents
import kotlin.math.roundToInt

/**
 * Kết quả khớp 1 cụm món từ câu nói liên tục của người bán / khách hàng.
 */
data class VoiceMatchedOrderItem(
    val mon: D_FOOD_MON,
    val quantity: Int,
    val isRemove: Boolean = false,
    val rawSpokenPhrase: String = ""
)

data class VoiceUnmatchedPhrase(
    val rawPhrase: String,
    val suggestedQuantity: Int = 1,
    val suggestedUnit: String = "",
    val isRemove: Boolean = false
)

/**
 * Món có phát âm / nhịp âm tiết gần giống nhất trong Thực đơn quán (dùng để hiện Chip đề xuất khi người bán bấm Sửa món 0đ).
 */
data class VoiceSuggestedDishCandidate(
    val mon: D_FOOD_MON,
    val similarityPercent: Int
)

data class VoiceOrderParseResult(
    val rawTranscript: String,
    val matchedItems: List<VoiceMatchedOrderItem> = emptyList(),
    val unmatchedPhrases: List<VoiceUnmatchedPhrase> = emptyList(),
    val isClearCartCommand: Boolean = false,
    val isCheckoutCommand: Boolean = false,
    val repeatLastQuantity: Int = 0
) {
    val hasAnyAction: Boolean
        get() = matchedItems.isNotEmpty() || unmatchedPhrases.isNotEmpty() || isClearCartCommand || isCheckoutCommand || repeatLastQuantity > 0
}

/**
 * Bộ phân tích ngôn ngữ tự nhiên Tiếng Việt chuyên dụng cho Gọi món / Bán hàng bằng Giọng nói liên tục:
 *  - Hiểu cả chữ số ("1", "5", "12") lẫn số đếm tiếng Việt ("một", "hai", "năm", "mười lăm", "hai mươi tư", "một chục"...).
 *  - Phân biệt thông minh giữa:
 *      + Lượng từ đứng trước tên món: "năm gói mì" -> SL = 5, Món = "Mì gói" / "Mì..."
 *      + Quy cách đóng gói đứng cuối tên món: "1 bịch xà bông 1 kg" -> SL = 1, Món = "Xà bông 1kg" (hoặc "Xà bông")
 *      + Đơn vị đo lường đứng trước tên món: "2 ký đường" -> SL = 2, Món = "Đường"
 *      + Số lượng đọc sau tên món: "cà phê sữa 2 ly" -> SL = 2, Món = "Cà phê sữa"
 *  - Chống tách nhầm các tên món có chứa từ trùng số đếm trong danh mục quán (VD: "Bánh mì ba tê", "Thịt ba chỉ", "Chè ba màu").
 */
object PosVoiceOrderParser {

    // Lượng từ / đơn vị đếm bao bì phổ biến trong bán lẻ & F&B Việt Nam (không dấu)
    private val PACK_CLASSIFIERS = setOf(
        "goi", "bich", "bao", "tui", "ly", "coc", "tach", "chai", "lon", "hop",
        "thung", "loc", "ket", "cai", "chiec", "phan", "suat", "to", "dia", "chen",
        "bat", "vien", "cay", "quyen", "cuon", "mieng", "hu", "lo", "tuyp", "vi",
        "bo", "qua", "trai", "con", "ong", "su", "khay", "xau", "chum", "bap"
    )

    // Đơn vị khối lượng / thể tích (vừa có thể là đơn vị bán, vừa hay xuất hiện làm quy cách cuối tên SP như "xà bông 1 kg", "nước suối 500 ml")
    private val MEASURE_UNITS = setOf(
        "kg", "ky", "ki", "kilo", "kilogram",
        "g", "gam", "gram", "gr", "lang",
        "ml", "lit", "l"
    )

    private val ALL_UNITS = PACK_CLASSIFIERS + MEASURE_UNITS

    // Lượng từ có thể đứng đầu cụm món ngay cả khi người nói lược bỏ chữ "một" (VD: "ly cà phê", "thêm gói mì nữa")
    // (Loại trừ "bo" để không nhầm chữ "bò" trong "bò kho / bò né / bò viên")
    private val STANDALONE_LEADING_CLASSIFIERS = setOf(
        "goi", "bich", "bao", "tui", "ly", "coc", "tach", "chai", "lon", "hop",
        "thung", "loc", "ket", "cai", "chiec", "phan", "suat", "to", "dia", "chen",
        "bat", "vien", "hu", "lo", "tuyp", "vi", "khay", "xau", "chum", "bap"
    )

    private val CONJUNCTION_WORDS = setOf(
        "voi", "va", "them", "roi", "cung", "kem", "nua"
    )

    private val LEADING_FILLER_WORDS = setOf(
        "cho", "lay", "ban", "order", "goi", "keu", "dat", "ghi", "nhap",
        "anh", "chi", "em", "minh", "khach", "xin", "tiep", "con", "lai", "vo", "vao"
    )

    private val TRAILING_FILLER_WORDS = setOf(
        "nha", "nhe", "a", "oi", "di", "luon", "dum", "gium", "nua", "them", "tiep", "ha", "hen", "nhi", "nghen", "nhen"
    )

    // Bắt buộc kiểm tra CÓ DẤU để tránh nhầm "bò kho"/"bơ dầm"/"bột giặt" thành lệnh xóa!
    private val REMOVE_TRIGGER_WORDS_ACCENTED = setOf(
        "bỏ", "xóa", "xoá", "hủy", "huỷ", "trừ", "giảm", "bớt"
    )
    private val REMOVE_TRIGGER_WORDS_UNAMBIGUOUS = setOf(
        "xoa", "huy", "tru", "giam"
    )

    private val BASE_DIGITS = mapOf(
        "khong" to 0,
        "mot" to 1,
        "hai" to 2,
        "doi" to 2,
        "cap" to 2,
        "ba" to 3,
        "bon" to 4,
        "nam" to 5,
        "sau" to 6,
        "bay" to 7,
        "tam" to 8,
        "chin" to 9
    )

    private val UNIT_AFTER_TENS = BASE_DIGITS + mapOf(
        "mot" to 1,
        "tu" to 4,
        "lam" to 5,
        "nham" to 5
    )

    // Các cụm từ cố định trong tên món tiếng Việt có từ đầu trùng với số đếm
    private val PROTECTED_NUMBER_BIGRAMS = setOf(
        "ba te", "ba chi", "ba roi", "ba mau", "ba co", "ba khia", "ba ba",
        "bay mau", "tu quy", "bon mua", "hai lua", "muoi gio", "mot nang", "chin tang", "tam xoan"
    )

    // Các câu giao tiếp xã giao / nhiễu ngắn không tự động tạo thành món khi không kèm số lượng
    private val CONVERSATIONAL_NOISE = setOf(
        "alo", "a lo", "a", "o", "u", "um", "uh", "ha", "ho", "hi", "he",
        "vang", "da", "ok", "oke", "okay", "khong", "thoi", "duoc", "duoc roi",
        "cam on", "xin chao", "chao", "tam biet", "doi chut", "cho chut", "khoan", "dung", "dung lai"
    )

    private fun canonicalDisplayUnit(classifierNorm: String, classifierOrig: String): String {
        if (classifierNorm.isBlank()) return ""
        return when (classifierNorm) {
            "kg", "ky", "ki", "kilo", "kilogram" -> "Kg"
            "g", "gam", "gram", "gr" -> "Gram"
            "ml" -> "Ml"
            "lit", "l" -> "Lít"
            "goi" -> "Gói"
            "bich" -> "Bịch"
            "bao" -> "Bao"
            "tui" -> "Túi"
            "ly" -> "Ly"
            "coc" -> "Cốc"
            "tach" -> "Tách"
            "chai" -> "Chai"
            "lon" -> "Lon"
            "hop" -> "Hộp"
            "thung" -> "Thùng"
            "loc" -> "Lốc"
            "ket" -> "Két"
            "cai" -> "Cái"
            "chiec" -> "Chiếc"
            "phan" -> "Phần"
            "suat" -> "Suất"
            "to" -> "Tô"
            "dia" -> "Đĩa"
            "chen" -> "Chén"
            "bat" -> "Bát"
            "vien" -> "Viên"
            "cay" -> "Cây"
            "quyen" -> "Quyển"
            "cuon" -> "Cuốn"
            "mieng" -> "Miếng"
            "hu" -> "Hũ"
            "lo" -> "Lọ"
            "tuyp" -> "Tuýp"
            "vi" -> "Vỉ"
            "bo" -> "Bó"
            "qua" -> "Quả"
            "trai" -> "Trái"
            "con" -> "Con"
            "ong" -> "Ống"
            "khay" -> "Khay"
            "xau" -> "Xâu"
            "chum" -> "Chùm"
            "bap" -> "Bắp"
            "lang" -> "Lạng"
            else -> classifierOrig.trim().replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase() else ch.toString()
            }
        }
    }

    private data class RawWord(
        val original: String,
        val norm: String
    )

    private sealed class StreamToken {
        data class Num(val value: Double, val rawText: String) : StreamToken()
        data class Word(val original: String, val norm: String) : StreamToken()
    }

    private data class ParsedClause(
        val quantity: Int,
        val hasExplicitQuantity: Boolean,
        val classifierNorm: String,
        val classifierOrig: String,
        val nameWords: List<RawWord>,
        val specNorm: String,
        val specOrig: String,
        val isRemove: Boolean
    ) {
        val rawDisplay: String
            get() = buildString {
                append(nameWords.joinToString(" ") { it.original })
                if (specOrig.isNotBlank()) {
                    append(" ").append(specOrig)
                }
            }.trim()

        val cleanNewDishName: String
            get() {
                val base = rawDisplay
                if (base.isBlank()) return ""
                // Nếu khách nói 1 từ ngắn gắn liền với lượng từ đặc trưng như "5 gói mì" -> tạo tên "Mì gói" cho dễ phân biệt
                val enriched = if (nameWords.size == 1 && specOrig.isBlank() &&
                    nameWords[0].norm == "mi" && classifierNorm in setOf("goi", "ly", "hop", "thung")
                ) {
                    "${nameWords[0].original} $classifierOrig"
                } else {
                    base
                }
                return enriched.trim().replaceFirstChar { ch ->
                    if (ch.isLowerCase()) ch.titlecase() else ch.toString()
                }
            }
    }

    fun parse(transcript: String, catalog: List<D_FOOD_MON>): VoiceOrderParseResult {
        if (catalog.isNotEmpty()) {
            runCatching { VoicePlatformBridge.updateCatalogHotwordsHint(catalog) }
        }
        val dict = VoiceDictionaryManager.current
        val rawTrimmed = transcript.trim()
        if (rawTrimmed.isEmpty()) return VoiceOrderParseResult(rawTranscript = transcript)

        val trimmed = applyDictionaryPhraseCorrections(rawTrimmed, dict)
        val wholeNorm = normalizeWhitespace(trimmed.removeVietnameseAccents().lowercase())
        if (wholeNorm in setOf("xoa het", "xoa gio hang", "lam moi don", "huy don nhap", "xoa don")) {
            return VoiceOrderParseResult(rawTranscript = rawTrimmed, isClearCartCommand = true)
        }
        if (wholeNorm in setOf("tinh tien", "chot tinh tien", "thanh toan", "thu tien")) {
            return VoiceOrderParseResult(rawTranscript = rawTrimmed, isCheckoutCommand = true)
        }

        // Xây dựng tập bigram có chứa số/từ số nằm thực sự trong tên món của cửa hàng (VD: "ba mau", "24 vi", "ba chi")
        val catalogBigrams = buildCatalogProtectedBigrams(catalog)
        val catalogPhoneticDocFreq = buildCatalogPhoneticDocFreq(catalog)

        // Tách câu theo dấu phẩy / chấm phẩy / xuống dòng trước (nếu bộ STT có chèn dấu câu)
        val majorParts = trimmed
            .split(Regex("[,;\\n]+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        // Nếu toàn bộ câu dài kiểu hội thoại xã giao và chứa cụm từ trò chuyện -> bỏ qua sớm để không tách nhầm số trong câu chuyện
        if (dict.filterNoiseAndChatter && majorParts.size == 1 && isWholeSentenceConversationalChatter(trimmed, catalog, dict)) {
            return VoiceOrderParseResult(rawTranscript = rawTrimmed)
        }

        val allClauses = mutableListOf<ParsedClause>()
        for (part in majorParts) {
            val rawWords = tokenizeWords(part)
            if (rawWords.isEmpty()) continue
            val stream = collapseNumbers(rawWords, catalogBigrams)
            allClauses.addAll(segmentClauses(stream, catalog))
        }

        val matched = mutableListOf<VoiceMatchedOrderItem>()
        val unmatched = mutableListOf<VoiceUnmatchedPhrase>()

        for (clause in allClauses) {
            if (clause.nameWords.isEmpty()) continue
            if (isClauseInRejectedDictionary(clause, catalog, dict)) continue
            val bestMon = matchClauseToCatalog(clause, catalog, dict, catalogPhoneticDocFreq)
            val cleanQty = clause.quantity.coerceIn(1, 999)
            if (bestMon != null) {
                matched.add(
                    VoiceMatchedOrderItem(
                        mon = bestMon,
                        quantity = cleanQty,
                        isRemove = clause.isRemove,
                        rawSpokenPhrase = clause.rawDisplay
                    )
                )
            } else if (shouldAcceptUnmatchedAsNewDish(clause, dict)) {
                unmatched.add(
                    VoiceUnmatchedPhrase(
                        rawPhrase = clause.cleanNewDishName,
                        suggestedQuantity = cleanQty,
                        suggestedUnit = canonicalDisplayUnit(clause.classifierNorm, clause.classifierOrig),
                        isRemove = clause.isRemove
                    )
                )
            }
        }

        // Gộp các món chưa có trùng tên trong cùng 1 câu nói để không tạo trùng món dịch vụ
        val consolidatedUnmatched = mutableListOf<VoiceUnmatchedPhrase>()
        for (u in unmatched) {
            val uKey = normalizeWhitespace(u.rawPhrase.removeVietnameseAccents().lowercase())
            val existingIdx = consolidatedUnmatched.indexOfFirst {
                normalizeWhitespace(it.rawPhrase.removeVietnameseAccents().lowercase()) == uKey && it.isRemove == u.isRemove
            }
            if (existingIdx >= 0) {
                val prev = consolidatedUnmatched[existingIdx]
                consolidatedUnmatched[existingIdx] = prev.copy(
                    suggestedQuantity = (prev.suggestedQuantity + u.suggestedQuantity).coerceAtMost(999)
                )
            } else {
                consolidatedUnmatched.add(u)
            }
        }

        // Gộp các món trùng nhau trong cùng 1 câu nói (VD: "2 gói mì ... thêm 1 gói mì")
        val consolidated = mutableListOf<VoiceMatchedOrderItem>()
        for (item in matched) {
            val existingIdx = consolidated.indexOfFirst {
                it.mon.idFood == item.mon.idFood && it.isRemove == item.isRemove
            }
            if (existingIdx >= 0) {
                val prev = consolidated[existingIdx]
                consolidated[existingIdx] = prev.copy(quantity = (prev.quantity + item.quantity).coerceAtMost(999))
            } else {
                consolidated.add(item)
            }
        }

        // Phát hiện câu gọi lặp ngắn không nhắc lại tên món (VD: "thêm một ly nữa", "cho thêm 2 ly nữa", "1 cái nữa")
        val repeatQty = if (consolidated.isEmpty() && consolidatedUnmatched.isEmpty()) {
            detectRepeatLastQuantity(trimmed)
        } else 0

        return VoiceOrderParseResult(
            rawTranscript = trimmed,
            matchedItems = consolidated,
            unmatchedPhrases = consolidatedUnmatched,
            repeatLastQuantity = repeatQty
        )
    }

    /**
     * Chuẩn hóa khóa định danh món để phát hiện trùng tên giữa "Ly cà phê" và "Cà phê" (khi người dùng gọi lặp).
     */
    fun canonicalItemKey(rawName: String): String {
        val words = tokenizeWords(rawName)
        if (words.isEmpty()) return ""
        val cleaned = trimFillerWords(words)
        if (cleaned.isEmpty()) return ""
        val withoutLeadingUnit = if (cleaned.size >= 2 && cleaned[0].norm in STANDALONE_LEADING_CLASSIFIERS) {
            cleaned.drop(1)
        } else {
            cleaned
        }
        return normalizeWhitespace(withoutLeadingUnit.joinToString(" ") { it.norm })
    }

    private fun detectRepeatLastQuantity(transcript: String): Int {
        val words = tokenizeWords(transcript)
        if (words.isEmpty()) return 0
        val hasRepeatCue = words.any { w ->
            w.norm == "them" || (w.norm == "nua" && !isHalfWord(w.original))
        }
        if (!hasRepeatCue) return 0
        val stream = collapseNumbers(words, PROTECTED_NUMBER_BIGRAMS)
        var foundNum: Double? = null
        for (tok in stream) {
            when (tok) {
                is StreamToken.Num -> if (foundNum == null) foundNum = tok.value
                is StreamToken.Word -> {
                    val allowed = tok.norm in CONJUNCTION_WORDS ||
                        tok.norm in LEADING_FILLER_WORDS ||
                        tok.norm in TRAILING_FILLER_WORDS ||
                        tok.norm in ALL_UNITS
                    if (!allowed) return 0
                }
            }
        }
        return (foundNum ?: 1.0).roundToInt().coerceIn(1, 99)
    }

    private fun isHalfWord(original: String): Boolean {
        val low = original.lowercase()
        // Chỉ khớp "nửa" có dấu để tránh nhầm với "nữa" (lặp lại / gọi thêm)
        return low == "nửa"
    }

    private fun buildCatalogProtectedBigrams(catalog: List<D_FOOD_MON>): Set<String> {
        val set = PROTECTED_NUMBER_BIGRAMS.toMutableSet()
        for (mon in catalog) {
            val words = tokenizeWords(mon.tenFood).map { it.norm }
            for (i in 0 until words.size - 1) {
                val w1 = words[i]
                val w2 = words[i + 1]
                // Chỉ bảo vệ các bigram dạng "ba mien", "bay mau" khi từ thứ 2 KHÔNG phải là đơn vị đo lường (như "1 kg")
                if ((w1 in BASE_DIGITS || w1 == "muoi" || w1.toIntOrNull() != null) && w2 !in ALL_UNITS) {
                    // Chỉ giữ khi w1 nằm sau 1 danh từ món (VD: "che ba mau", "banh mi ba te")
                    if (i > 0) {
                        set.add("$w1 $w2")
                    }
                }
            }
        }
        return set
    }

    /**
     * Tách từ và tự động tách số dính liền chữ (VD: "1kg" -> "1", "kg"; "500ml" -> "500", "ml"; "x3" -> "3").
     */
    private fun tokenizeWords(text: String): List<RawWord> {
        val preCleaned = text
            .replace('×', ' ')
            .replace('*', ' ')
            .replace(Regex("(?i)\\bx(\\d+)\\b"), "$1")
            // Tách số dính liền chữ phía sau: "1kg" -> "1 kg", "500ml" -> "500 ml"
            .replace(Regex("(\\d+(?:[.,]\\d+)?)([a-zA-ZÀ-ỹ]+)")) { m ->
                val numPart = m.groupValues[1]
                val wordPart = m.groupValues[2]
                "$numPart $wordPart"
            }

        return preCleaned
            .split(Regex("\\s+"))
            .mapNotNull { raw ->
                val cleanedOrig = raw.trim().trim('.', ',', '!', '?', ':', ';', '"', '\'', '(', ')')
                if (cleanedOrig.isEmpty()) return@mapNotNull null
                val norm = cleanedOrig.removeVietnameseAccents().lowercase()
                RawWord(original = cleanedOrig, norm = norm)
            }
    }

    /**
     * Gom các từ chỉ số đếm tiếng Việt liên tiếp thành StreamToken.Num,
     * nhưng giữ nguyên không gom nếu từ đó nằm trong cụm tên món cố định (VD: "chè ba màu", "bánh mì ba tê").
     */
    private fun collapseNumbers(words: List<RawWord>, protectedBigrams: Set<String>): List<StreamToken> {
        val out = mutableListOf<StreamToken>()
        var i = 0
        while (i < words.size) {
            val w = words[i]
            val nextNorm = words.getOrNull(i + 1)?.norm.orEmpty()
            val prevIsWord = out.lastOrNull() is StreamToken.Word

            // Bảo vệ cụm tên món có chứa số ở giữa như "chè ba màu", "thịt ba chỉ"
            if (prevIsWord && "${w.norm} $nextNorm" in protectedBigrams) {
                out.add(StreamToken.Word(w.original, w.norm))
                i++
                continue
            }
            if ("${w.norm} $nextNorm" in PROTECTED_NUMBER_BIGRAMS) {
                out.add(StreamToken.Word(w.original, w.norm))
                i++
                continue
            }

            // 1. Số dạng chữ số: "1", "5", "1.5", "1,5"
            val numericVal = w.norm.replace(',', '.').toDoubleOrNull()
            if (numericVal != null && numericVal >= 0.0) {
                // Kiểm tra kiểu nói "1 ký rưỡi" -> xử lý "rưỡi" ở sau, hoặc "1 rưỡi" -> 1.5
                if (nextNorm == "ruoi") {
                    out.add(StreamToken.Num(numericVal + 0.5, "${w.original} ${words[i + 1].original}"))
                    i += 2
                } else {
                    out.add(StreamToken.Num(numericVal, w.original))
                    i++
                }
                continue
            }

            // 2. "nửa" (0.5) hoặc "nửa chục" (5) — phân biệt rõ với "nữa" (thêm/lặp lại)
            if (w.norm == "nua" && isHalfWord(w.original)) {
                if (nextNorm == "chuc") {
                    out.add(StreamToken.Num(5.0, "${w.original} ${words[i + 1].original}"))
                    i += 2
                    continue
                } else if (nextNorm in ALL_UNITS) {
                    out.add(StreamToken.Num(0.5, w.original))
                    i++
                    continue
                }
            }

            // 3. "chục" đứng đầu ("chục gói mì" = 10)
            if (w.norm == "chuc") {
                out.add(StreamToken.Num(10.0, w.original))
                i++
                continue
            }

            // 4. "mười [một..chín/lăm/tư]" (10..19)
            if (w.norm == "muoi") {
                val u = UNIT_AFTER_TENS[nextNorm]
                if (u != null && u in 1..9) {
                    out.add(StreamToken.Num((10 + u).toDouble(), "${w.original} ${words[i + 1].original}"))
                    i += 2
                } else {
                    out.add(StreamToken.Num(10.0, w.original))
                    i++
                }
                continue
            }

            // 5. Các từ số cơ bản 1..9 (kể cả ghép hàng chục: "hai mươi lăm", "ba chục", "hai lăm")
            val base = BASE_DIGITS[w.norm]
            if (base != null && base in 1..9) {
                if (nextNorm == "chuc") {
                    out.add(StreamToken.Num((base * 10).toDouble(), "${w.original} ${words[i + 1].original}"))
                    i += 2
                    continue
                }
                if (nextNorm == "muoi") {
                    val thirdNorm = words.getOrNull(i + 2)?.norm.orEmpty()
                    val u = UNIT_AFTER_TENS[thirdNorm]
                    if (u != null && u in 1..9 && base >= 2) {
                        out.add(
                            StreamToken.Num(
                                (base * 10 + u).toDouble(),
                                "${w.original} ${words[i + 1].original} ${words[i + 2].original}"
                            )
                        )
                        i += 3
                    } else {
                        out.add(StreamToken.Num((base * 10).toDouble(), "${w.original} ${words[i + 1].original}"))
                        i += 2
                    }
                    continue
                }
                // Dạng rút gọn "hai mốt" (21), "hai tư" (24), "hai lăm" (25)
                if (base >= 2 && nextNorm in setOf("mot", "tu", "lam")) {
                    val u = UNIT_AFTER_TENS[nextNorm] ?: 0
                    val afterPair = words.getOrNull(i + 2)?.norm.orEmpty()
                    if (nextNorm in setOf("tu", "lam") || afterPair in ALL_UNITS) {
                        out.add(StreamToken.Num((base * 10 + u).toDouble(), "${w.original} ${words[i + 1].original}"))
                        i += 2
                        continue
                    }
                }
                if (nextNorm == "ruoi") {
                    out.add(StreamToken.Num(base + 0.5, "${w.original} ${words[i + 1].original}"))
                    i += 2
                    continue
                }
                out.add(StreamToken.Num(base.toDouble(), w.original))
                i++
                continue
            }

            out.add(StreamToken.Word(w.original, w.norm))
            i++
        }
        return out
    }

    /**
     * Tách chuỗi StreamToken thành từng mệnh đề món hàng (ParsedClause).
     * Xử lý chính xác trường hợp:
     *  - "năm gói mì 1 bịch xà bông 1 kg"
     *    -> Clause 1: qty=5, classifier="gói", name="mì"
     *    -> Clause 2: qty=1, classifier="bịch", name="xà bông", spec="1 kg"
     */
    private fun segmentClauses(tokens: List<StreamToken>, catalog: List<D_FOOD_MON>): List<ParsedClause> {
        val clauses = mutableListOf<ParsedClause>()

        var currentQty: Double? = null
        var hasLeadingQty = false
        var currentClassifierNorm = ""
        var currentClassifierOrig = ""
        val currentName = mutableListOf<RawWord>()
        var currentSpecNorm = ""
        var currentSpecOrig = ""
        var currentIsRemove = false

        fun flushCurrent() {
            val cleanedName = trimFillerWords(currentName)
            if (cleanedName.isNotEmpty()) {
                val explicitQty = hasLeadingQty || currentQty != null
                val intQty = (currentQty ?: 1.0).roundToInt().coerceAtLeast(1)
                clauses.add(
                    ParsedClause(
                        quantity = intQty,
                        hasExplicitQuantity = explicitQty,
                        classifierNorm = currentClassifierNorm,
                        classifierOrig = currentClassifierOrig,
                        nameWords = cleanedName,
                        specNorm = currentSpecNorm,
                        specOrig = currentSpecOrig,
                        isRemove = currentIsRemove
                    )
                )
            }
            currentQty = null
            hasLeadingQty = false
            currentClassifierNorm = ""
            currentClassifierOrig = ""
            currentName.clear()
            currentSpecNorm = ""
            currentSpecOrig = ""
            currentIsRemove = false
        }

        var i = 0
        while (i < tokens.size) {
            val tok = tokens[i]
            when (tok) {
                is StreamToken.Word -> {
                    // Từ nối phân cách rõ 2 món hoặc đầu câu ("với", "và", "thêm", "rồi", "nữa")
                    if (tok.norm in CONJUNCTION_WORDS) {
                        if (currentName.isNotEmpty()) {
                            flushCurrent()
                        }
                        i++
                        continue
                    }

                    // Lệnh giảm / bỏ món ("bỏ 1 gói mì", "xóa xà bông") — bắt buộc kiểm tra dấu với "bỏ"/"bớt"
                    val origLow = tok.original.lowercase()
                    val isRemoveTrigger = origLow in REMOVE_TRIGGER_WORDS_ACCENTED ||
                        (tok.norm in REMOVE_TRIGGER_WORDS_UNAMBIGUOUS && origLow !in setOf("bò", "bơ", "bột"))
                    if (isRemoveTrigger && currentName.isEmpty() && currentQty == null) {
                        currentIsRemove = true
                        i++
                        continue
                    }

                    // Bỏ từ đệm đầu câu khi chưa vào tên món ("cho", "lấy", "bán", "kêu"...)
                    if (currentName.isEmpty() && currentQty == null && tok.norm in LEADING_FILLER_WORDS) {
                        i++
                        continue
                    }

                    // Lượng từ đứng ngay sau số lượng ("1 [ly] cà phê") HOẶC đứng đầu không kèm số ("ly cà phê", "thêm ly cà phê nữa")
                    val canTakeClassifier = currentName.isEmpty() && currentClassifierNorm.isEmpty() && (
                        (hasLeadingQty && tok.norm in ALL_UNITS) ||
                            (!hasLeadingQty && tok.norm in STANDALONE_LEADING_CLASSIFIERS)
                        )
                    if (canTakeClassifier) {
                        // Chỉ nhận làm lượng từ nếu phía sau vẫn còn từ tên món (VD: "1 ly cà phê" / "ly cà phê")
                        val nextTok = tokens.getOrNull(i + 1)
                        if (nextTok is StreamToken.Word && nextTok.norm !in CONJUNCTION_WORDS && nextTok.norm !in TRAILING_FILLER_WORDS) {
                            currentClassifierNorm = tok.norm
                            currentClassifierOrig = tok.original
                            // Nếu có "rưỡi" ngay sau đơn vị: "1 ký rưỡi đường" -> cộng 0.5
                            if (nextTok.norm == "ruoi") {
                                currentQty = (currentQty ?: 1.0) + 0.5
                                i += 2
                                continue
                            }
                            i++
                            continue
                        }
                    }

                    currentName.add(RawWord(tok.original, tok.norm))
                    i++
                }

                is StreamToken.Num -> {
                    if (currentName.isEmpty()) {
                        // Số lượng đứng đầu mệnh đề
                        currentQty = tok.value
                        hasLeadingQty = true
                        i++
                        continue
                    }

                    // Đã có tên món phía trước (VD: đang ở sau "mì" hoặc sau "xà bông") và gặp 1 con số mới!
                    val nextTok = tokens.getOrNull(i + 1)
                    val nextIsMeasureUnit = nextTok is StreamToken.Word && nextTok.norm in MEASURE_UNITS
                    val nextIsAnyUnit = nextTok is StreamToken.Word && nextTok.norm in ALL_UNITS

                    if (nextIsMeasureUnit) {
                        val unitWord = nextTok as StreamToken.Word
                        val afterUnitIdx = i + 2
                        val hasProductNounRightAfterUnit = hasImmediateProductNoun(tokens, afterUnitIdx)

                        if (hasLeadingQty && !hasProductNounRightAfterUnit) {
                            // ĐÚNG MẪU: "1 bịch xà bông [1 kg]" -> Đã có SL "1 bịch" ở đầu và sau "1 kg" KHÔNG có tên món mới
                            // => "1 kg" là quy cách/trọng lượng của "xà bông"!
                            currentSpecNorm = "${formatSpecNumber(tok.value)} ${unitWord.norm}"
                            currentSpecOrig = "${tok.rawText} ${unitWord.original}"
                            i += 2
                            flushCurrent()
                            continue
                        }

                        if (!hasLeadingQty && !hasProductNounRightAfterUnit) {
                            // Mẫu không có số đầu: "xà bông 1 kg" hoặc "gạo thơm 5 kg"
                            // Kiểm tra xem cửa hàng có đúng sản phẩm đóng gói sẵn tên "... 1kg" không; nếu không có thì hiểu là SL = 1 hoặc 5
                            val candidateSpecNorm = "${formatSpecNumber(tok.value)} ${unitWord.norm}"
                            if (catalogHasExplicitSpecVariant(currentName, candidateSpecNorm, catalog) ||
                                (unitWord.norm in setOf("ml", "g", "gam", "gram", "gr") && tok.value >= 50.0)
                            ) {
                                currentQty = 1.0
                                currentSpecNorm = candidateSpecNorm
                                currentSpecOrig = "${tok.rawText} ${unitWord.original}"
                            } else {
                                currentQty = tok.value
                                currentClassifierNorm = unitWord.norm
                                currentClassifierOrig = unitWord.original
                            }
                            i += 2
                            flushCurrent()
                            continue
                        }
                    }

                    // Kiểm tra kiểu đọc số lượng ở cuối tên món (Postfix):
                    // VD: "cà phê sữa 2 ly" (cuối câu) hoặc "cà phê sữa 2 ly trà đào 3 ly"
                    if (!hasLeadingQty && nextIsAnyUnit) {
                        val unitWord = nextTok as StreamToken.Word
                        val afterUnitIdx = i + 2
                        val hasNounAfter = hasImmediateProductNoun(tokens, afterUnitIdx)
                        val followingNounHasOwnNumber = hasNounAfter && followingNounGroupHasOwnNumber(tokens, afterUnitIdx)

                        if (!hasNounAfter || followingNounHasOwnNumber) {
                            currentQty = tok.value
                            currentClassifierNorm = unitWord.norm
                            currentClassifierOrig = unitWord.original
                            i += 2
                            flushCurrent()
                            continue
                        }
                    }

                    // Còn nếu chỉ có số đứng cuối cùng câu không kèm tên món mới: VD "cà phê sữa 2"
                    if (!hasLeadingQty && i == tokens.lastIndex) {
                        currentQty = tok.value
                        i++
                        flushCurrent()
                        continue
                    }

                    // Mặc định: Con số này mở đầu cho món tiếp theo (VD: "năm gói mì [1] bịch xà bông...")
                    flushCurrent()
                    currentQty = tok.value
                    hasLeadingQty = true
                    i++
                }
            }
        }

        flushCurrent()
        return clauses
    }

    private fun trimFillerWords(words: List<RawWord>): List<RawWord> {
        var start = 0
        var end = words.size
        while (start < end && words[start].norm in (LEADING_FILLER_WORDS + CONJUNCTION_WORDS)) {
            start++
        }
        while (end > start && words[end - 1].norm in (TRAILING_FILLER_WORDS + CONJUNCTION_WORDS)) {
            end--
        }
        return if (start >= end) emptyList() else words.subList(start, end).toList()
    }

    /**
     * Kiểm tra ngay tại [idx] có bắt đầu bằng danh từ tên món mới không
     * (không phải hết câu, không phải số lượng mới, không phải từ nối).
     */
    private fun hasImmediateProductNoun(tokens: List<StreamToken>, idx: Int): Boolean {
        val t = tokens.getOrNull(idx) ?: return false
        if (t !is StreamToken.Word) return false
        if (t.norm in CONJUNCTION_WORDS || t.norm in TRAILING_FILLER_WORDS) return false
        return true
    }

    /**
     * Dùng để phân biệt "cà phê sữa 2 ly trà đào 3 ly" (mỗi cụm danh từ đều có số lượng riêng ở sau)
     * với "cà phê sữa 2 ly trà đào" ("2 ly" thuộc về "trà đào").
     */
    private fun followingNounGroupHasOwnNumber(tokens: List<StreamToken>, startIdx: Int): Boolean {
        var j = startIdx
        var sawWord = false
        while (j < tokens.size) {
            when (val t = tokens[j]) {
                is StreamToken.Word -> {
                    if (t.norm in CONJUNCTION_WORDS) return false
                    sawWord = true
                }
                is StreamToken.Num -> return sawWord
            }
            j++
        }
        return false
    }

    private fun formatSpecNumber(v: Double): String {
        val asInt = v.toInt()
        return if (v == asInt.toDouble()) asInt.toString() else v.toString()
    }

    private fun canonicalizeUnitForSpec(unitNorm: String): List<String> = when (unitNorm) {
        "kg", "ky", "ki", "kilo", "kilogram" -> listOf("kg", "ky", "ki")
        "g", "gam", "gram", "gr" -> listOf("g", "gr", "gam", "gram")
        "lit", "l" -> listOf("l", "lit")
        "ml" -> listOf("ml")
        else -> listOf(unitNorm)
    }

    private fun catalogHasExplicitSpecVariant(
        nameWords: List<RawWord>,
        specNorm: String,
        catalog: List<D_FOOD_MON>
    ): Boolean {
        val parts = specNorm.split(" ")
        if (parts.size < 2) return false
        val numStr = parts[0]
        val unitVariants = canonicalizeUnitForSpec(parts[1])
        val coreTokens = nameWords.map { it.norm }

        return catalog.any { mon ->
            val monNorm = mon.tenFood.removeVietnameseAccents().lowercase()
            val monCompact = monNorm.replace(" ", "")
            val hasCore = coreTokens.all { monNorm.contains(it) }
            val hasSpec = unitVariants.any { u -> monCompact.contains("$numStr$u") }
            hasCore && hasSpec
        }
    }

    /**
     * Tách bỏ lượng từ đứng đầu/cuối (nếu có) và phần quy cách cuối (<số> <đơn vị đo>) để so sánh nguyên chuỗi tên món chính xác.
     * VD:
     *  - "Cà phê"           -> core = ["ca", "phe"], spec = null
     *  - "Cà phê sữa"       -> core = ["ca", "phe", "sua"], spec = null
     *  - "Ly cà phê sữa"    -> core = ["ca", "phe", "sua"], spec = null
     *  - "Xà bông 1kg"      -> core = ["xa", "bong"], spec = ("1", "kg")
     */
    private fun stripLeadingClassifier(tokens: List<String>): List<String> {
        return if (tokens.size >= 2 && tokens[0] in STANDALONE_LEADING_CLASSIFIERS) {
            tokens.drop(1)
        } else {
            tokens
        }
    }

    private fun extractTrailingSpec(tokens: List<String>): Pair<List<String>, Pair<String, String>?> {
        if (tokens.size >= 3) {
            val numTok = tokens[tokens.size - 2]
            val unitTok = tokens[tokens.size - 1]
            val numVal = numTok.replace(',', '.').toDoubleOrNull()
            if (numVal != null && unitTok in MEASURE_UNITS) {
                return tokens.dropLast(2) to (formatSpecNumber(numVal) to unitTok)
            }
        }
        return tokens to null
    }

    // =========================================================================
    // TỪ ĐIỂN SỬA LỖI JSON, MÃ HÓA ÂM VỊ TIẾNG VIỆT & SO KHỚP 4 TẦNG ƯU TIÊN KHO MÓN
    // =========================================================================

    /**
     * Thay thế các cụm từ hay bị bộ STT nghe sai theo `voice_dictionary.json` (ưu tiên cụm dài trước, khớp ranh giới từ).
     * Hỗ trợ khớp cả có dấu lẫn không dấu (VD: "Đào Cam Xã" / "đào cam xả" / "dao cam xa" -> "trà đào cam sả").
     */
    private fun applyDictionaryPhraseCorrections(text: String, dict: VoiceDictionaryConfig): String {
        if (dict.phraseCorrections.isEmpty()) return text
        val entries = dict.phraseCorrections.entries
            .filter { it.key.isNotBlank() && it.value.isNotBlank() }
            .sortedWith(
                compareByDescending<Map.Entry<String, String>> { it.key.count { ch -> ch == ' ' } }
                    .thenByDescending { it.key.length }
            )
        if (entries.isEmpty()) return text

        var workingWords = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (workingWords.isEmpty()) return text

        for ((wrongRaw, rightRaw) in entries) {
            val wrongTokensAccented = wrongRaw.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
            val wrongTokensNorm = wrongTokensAccented.map { it.removeVietnameseAccents() }
            val span = wrongTokensAccented.size
            if (span == 0 || workingWords.size < span) continue

            val rebuilt = mutableListOf<String>()
            var idx = 0
            while (idx < workingWords.size) {
                if (idx + span <= workingWords.size) {
                    var matchAccented = true
                    var matchUnaccented = true
                    for (k in 0 until span) {
                        val candidateClean = workingWords[idx + k]
                            .trim('.', ',', '!', '?', ':', ';', '"', '\'', '(', ')')
                            .lowercase()
                        if (candidateClean != wrongTokensAccented[k]) {
                            matchAccented = false
                        }
                        if (candidateClean.removeVietnameseAccents() != wrongTokensNorm[k]) {
                            matchUnaccented = false
                        }
                    }
                    // Với cụm từ >= 2 âm tiết cho phép khớp cả không dấu; với từ đơn 1 âm tiết yêu cầu khớp đúng dấu để tránh sửa nhầm từ khác
                    val hit = matchAccented || (span >= 2 && matchUnaccented)
                    if (hit) {
                        val trailingPunct = workingWords[idx + span - 1].takeLastWhile { it in setOf(',', ';', '.') }
                        val replacementTokens = rightRaw.split(Regex("\\s+")).filter { it.isNotEmpty() }
                        replacementTokens.forEachIndexed { rIdx, rTok ->
                            if (rIdx == replacementTokens.lastIndex && trailingPunct.isNotEmpty()) {
                                rebuilt.add(rTok + trailingPunct)
                            } else {
                                rebuilt.add(rTok)
                            }
                        }
                        idx += span
                        continue
                    }
                }
                rebuilt.add(workingWords[idx])
                idx++
            }
            workingWords = rebuilt
        }
        return workingWords.joinToString(" ")
    }

    /**
     * Mã hóa âm vị chuẩn Tiếng Việt cho 1 âm tiết không dấu:
     *  - Quy đồng các phụ âm đầu hay bị STT & phương ngữ Bắc/Trung/Nam phát âm gần nhau:
     *    `x <-> s` ("xã"/"xả" == "sả", "sỉu" == "xỉu", "xữa" == "sữa"),
     *    `tr <-> ch` ("chà" == "trà", "chân trâu" == "trân châu"),
     *    `gi / r <-> d` ("giừa" == "dừa", "dao má" == "rau má"),
     *    `k <-> c`, `ngh <-> ng`, `gh <-> g`, `y <-> i`.
     */
    internal fun toVietnamesePhonetic(normToken: String): String {
        val s = normToken.trim().lowercase()
        if (s.isEmpty()) return ""
        if (s.any { it.isDigit() }) return s

        var t = when {
            s.startsWith("ngh") -> "ng" + s.substring(3)
            s.startsWith("gh") -> "g" + s.substring(2)
            s.startsWith("tr") -> "ch" + s.substring(2)
            s.startsWith("gi") && s.length > 2 -> "d" + s.substring(2)
            s == "gi" -> "di"
            s.startsWith("qu") -> "cw" + s.substring(2)
            s.startsWith("x") -> "s" + s.substring(1)
            s.startsWith("r") -> "d" + s.substring(1)
            s.startsWith("k") && !s.startsWith("kh") -> "c" + s.substring(1)
            else -> s
        }
        t = t.replace('y', 'i')
        return t
    }

    /**
     * Mã âm vị mở rộng vần cuối phương ngữ Nam / Trung (`-n <-> -ng`, `-t <-> -c`).
     */
    private fun toRegionalCodaPhonetic(normToken: String): String {
        val p = toVietnamesePhonetic(normToken)
        if (p.length < 3 || p.any { it.isDigit() }) return p
        return when {
            p.endsWith("ng") && !p.endsWith("ong") && !p.endsWith("ung") -> p.dropLast(2) + "n"
            p.endsWith("c") && !p.endsWith("oc") && !p.endsWith("uc") -> p.dropLast(1) + "t"
            else -> p
        }
    }

    private fun levenshteinDistance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = minOf(
                    curr[j - 1] + 1,
                    prev[j] + 1,
                    prev[j - 1] + cost
                )
            }
            for (j in 0..b.length) prev[j] = curr[j]
        }
        return prev[b.length]
    }

    /**
     * Điểm tương đồng giữa 2 âm tiết/từ (`0.0` .. `1.0`).
     */
    private fun tokenSimilarity(qNorm: String, mNorm: String): Double {
        if (qNorm == mNorm) return 1.0
        if (qNorm.isEmpty() || mNorm.isEmpty()) return 0.0
        // Không khớp mờ trên các số quy cách khác nhau ("1" vs "2")
        if (qNorm.all { it.isDigit() } || mNorm.all { it.isDigit() }) return 0.0

        val qPh = toVietnamesePhonetic(qNorm)
        val mPh = toVietnamesePhonetic(mNorm)
        if (qPh == mPh) return 0.97

        val qReg = toRegionalCodaPhonetic(qNorm)
        val mReg = toRegionalCodaPhonetic(mNorm)
        if (qReg == mReg) return 0.92

        val maxLen = maxOf(qNorm.length, mNorm.length)
        if (maxLen >= 4) {
            val dist = minOf(levenshteinDistance(qNorm, mNorm), levenshteinDistance(qPh, mPh))
            if (dist == 1) return if (maxLen >= 6) 0.91 else 0.86
            if (dist == 2 && maxLen >= 7) return 0.84
        }
        return 0.0
    }

    private fun buildCatalogPhoneticDocFreq(catalog: List<D_FOOD_MON>): Map<String, Int> {
        val freq = HashMap<String, Int>()
        for (mon in catalog) {
            val uniquePhonetics = tokenizeWords(mon.tenFood)
                .map { toVietnamesePhonetic(it.norm) }
                .filter { it.isNotEmpty() }
                .toSet()
            for (p in uniquePhonetics) {
                freq[p] = (freq[p] ?: 0) + 1
            }
        }
        return freq
    }

    private data class SubPhraseAlignment(
        val avgSimilarity: Double,
        val matchedMonIndices: Set<Int>
    )

    /**
     * Căn chỉnh dãy từ người dùng nói (`queryTokens`) vào dãy từ tên món trong kho (`monTokens`) theo đúng thứ tự.
     * Trả về null nếu có bất kỳ từ nào người dùng đã nói mà KHÔNG xuất hiện (hoặc tương đồng < 0.85) trong món đó.
     */
    private fun alignQueryToMonTokens(queryTokens: List<String>, monTokens: List<String>): SubPhraseAlignment? {
        if (queryTokens.isEmpty() || queryTokens.size > monTokens.size) return null

        // 1. Thử khớp theo đúng thứ tự xuất hiện (Order-preserving subsequence)
        var mCursor = 0
        var sumSim = 0.0
        val usedIndices = LinkedHashSet<Int>()
        var allOrderedMatched = true

        for (qTok in queryTokens) {
            var bestIdx = -1
            var bestSim = 0.0
            for (j in mCursor until monTokens.size) {
                val sim = tokenSimilarity(qTok, monTokens[j])
                if (sim >= 0.85 && sim > bestSim) {
                    bestSim = sim
                    bestIdx = j
                    if (sim >= 0.99) break
                }
            }
            if (bestIdx < 0) {
                allOrderedMatched = false
                break
            }
            usedIndices.add(bestIdx)
            sumSim += bestSim
            mCursor = bestIdx + 1
        }

        if (allOrderedMatched) {
            return SubPhraseAlignment(
                avgSimilarity = sumSim / queryTokens.size.toDouble(),
                matchedMonIndices = usedIndices
            )
        }

        // 2. Cho phép đảo vị trí nhẹ khi cùng số từ >= 2 (VD: "cam sả trà đào") với ngưỡng khắt khe >= 0.92
        if (queryTokens.size >= 2) {
            val greedyUsed = LinkedHashSet<Int>()
            var greedySum = 0.0
            for (qTok in queryTokens) {
                var bestIdx = -1
                var bestSim = 0.0
                for (j in monTokens.indices) {
                    if (j in greedyUsed) continue
                    val sim = tokenSimilarity(qTok, monTokens[j])
                    if (sim >= 0.92 && sim > bestSim) {
                        bestSim = sim
                        bestIdx = j
                    }
                }
                if (bestIdx < 0) return null
                greedyUsed.add(bestIdx)
                greedySum += bestSim
            }
            return SubPhraseAlignment(
                avgSimilarity = (greedySum / queryTokens.size.toDouble()) - 0.03,
                matchedMonIndices = greedyUsed
            )
        }

        return null
    }

    /**
     * Chấm điểm khớp mệnh đề gọi món với danh mục thực đơn / hàng hóa của cửa hàng theo 4 tầng ưu tiên:
     *  - Tầng 1 (95..112đ): Khớp nguyên chuỗi tuyệt đối hoặc qua từ đồng nghĩa chuẩn.
     *  - Tầng 2 (87..97đ) : Khớp nguyên chuỗi theo Mã âm vị Tiếng Việt (`s/x`, `tr/ch`, `d/gi/r`) & sai số <= 1 ký tự.
     *  - Tầng 3 (78..90đ) : Khớp cụm từ đặc trưng duy nhất trong kho khi người nói lược bỏ từ nhóm món đầu/cuối
     *                       (VD: nói "Đào Cam Xã" -> khớp thẳng "Trà đào cam sả" vì không có món thứ 2 nào trùng "đào cam sả").
     *  - Tầng 4 (Chốt chống nhầm món anh em): Nếu điểm khớp thuộc nhóm Tầng 3 (< 93đ), bắt buộc món hạng 1 phải hơn món hạng 2
     *                       tối thiểu >= 10 điểm (tránh đoán bừa khi nói "cà phê" mà quán có cả "Cà phê đen" và "Cà phê sữa").
     */
    private fun matchClauseToCatalog(
        clause: ParsedClause,
        catalog: List<D_FOOD_MON>,
        dict: VoiceDictionaryConfig,
        phoneticDocFreq: Map<String, Int>
    ): D_FOOD_MON? {
        if (catalog.isEmpty() || clause.nameWords.isEmpty()) return null

        val coreTokens = clause.nameWords.map { it.norm }.filter { it.isNotEmpty() }
        if (coreTokens.isEmpty()) return null
        val coreJoined = coreTokens.joinToString(" ")

        // Tập tiền tố nhóm món được phép lược bỏ khi phần đặc trưng còn lại là duy nhất trong kho
        val optionalPrefixPhonetics: Set<String> = rememberOptionalPrefixPhonetics(dict)

        // Bảng từ đồng nghĩa vùng miền
        val synonymPhrases: List<List<String>> = buildList {
            if (coreJoined.contains("xa bong")) {
                add(coreJoined.replace("xa bong", "bot giat").split(" ").filter { it.isNotEmpty() })
                add(coreJoined.replace("xa bong", "xa phong").split(" ").filter { it.isNotEmpty() })
            } else if (coreJoined.contains("bot giat")) {
                add(coreJoined.replace("bot giat", "xa bong").split(" ").filter { it.isNotEmpty() })
            }
            if (coreJoined.contains("nuoc suoi")) {
                add(coreJoined.replace("nuoc suoi", "nuoc suoi tinh khiet").split(" ").filter { it.isNotEmpty() })
            }
        }

        val candidateQueries: List<Pair<List<String>, Boolean>> = buildList {
            add(coreTokens to false)
            synonymPhrases.forEach { add(it to true) }
        }

        val specParts = clause.specNorm.split(" ").filter { it.isNotEmpty() }
        val specNum = specParts.getOrNull(0).orEmpty()
        val specUnitVariants = if (specParts.size >= 2) canonicalizeUnitForSpec(specParts[1]) else emptyList()
        val hasSpokenSpec = specNum.isNotEmpty() && specUnitVariants.isNotEmpty()

        data class ScoredCandidate(
            val mon: D_FOOD_MON,
            val canonicalNameKey: String,
            val score: Int
        )

        val scoredList = mutableListOf<ScoredCandidate>()

        for (mon in catalog) {
            val monTokens = tokenizeWords(mon.tenFood).map { it.norm }
            if (monTokens.isEmpty()) continue
            val monJoined = monTokens.joinToString(" ")
            val monCompact = monJoined.replace(" ", "")
            val dvtNorm = mon.dviTinh.removeVietnameseAccents().lowercase().trim()

            val monWithoutLeadingUnit = stripLeadingClassifier(monTokens)
            val (monBaseTokens, monTrailingSpec) = extractTrailingSpec(monWithoutLeadingUnit)
            val monWithoutLeadingJoined = monWithoutLeadingUnit.joinToString(" ")
            val monBaseJoined = monBaseTokens.joinToString(" ")

            var monBestScore = Int.MIN_VALUE

            for ((queryTokens, usedSynonym) in candidateQueries) {
                val queryJoined = queryTokens.joinToString(" ")
                val queryWithSuffixClassifier = if (clause.classifierNorm.isNotEmpty()) "$queryJoined ${clause.classifierNorm}" else ""
                val queryWithPrefixClassifier = if (clause.classifierNorm.isNotEmpty()) "${clause.classifierNorm} $queryJoined" else ""

                // Chặn nhầm "mì" sang "bánh mì" khi không nói "bánh"
                if ("mi" in queryTokens && "banh" !in queryTokens && monJoined.contains("banh mi")) {
                    continue
                }

                var score = Int.MIN_VALUE

                if (hasSpokenSpec) {
                    val specMatches = specUnitVariants.any { u -> monCompact.contains("$specNum$u") }
                    if (specMatches) {
                        val coreExact = (monBaseJoined == queryJoined) ||
                            (clause.classifierNorm.isNotEmpty() && (monBaseJoined == queryWithSuffixClassifier || monBaseJoined == queryWithPrefixClassifier))
                        if (coreExact) {
                            score = if (usedSynonym) 98 else 108
                        } else if (queryTokens.size == monBaseTokens.size) {
                            val align = alignQueryToMonTokens(queryTokens, monBaseTokens)
                            if (align != null && align.avgSimilarity >= 0.90) {
                                score = (76 + align.avgSimilarity * 18.0).roundToInt()
                            }
                        }
                    }
                } else {
                    // ---------------------------------------------------------
                    // TẦNG 1: KHỚP NGUYÊN CHUỖI TUYỆT ĐỐI (95..108đ)
                    // ---------------------------------------------------------
                    when {
                        monJoined == queryJoined -> {
                            score = if (usedSynonym) 95 else 105
                        }
                        clause.classifierNorm.isNotEmpty() &&
                            (monJoined == queryWithSuffixClassifier || monJoined == queryWithPrefixClassifier) -> {
                            score = if (usedSynonym) 98 else 108
                        }
                        monWithoutLeadingJoined == queryJoined -> {
                            score = if (usedSynonym) 92 else 100
                        }
                        monTrailingSpec != null && monBaseJoined == queryJoined -> {
                            score = if (usedSynonym) 84 else 88
                        }
                    }

                    // ---------------------------------------------------------
                    // TẦNG 2: KHỚP NGUYÊN CHUỖI ÂM VỊ / FUZZY CÙNG ĐỘ DÀI (88..96đ)
                    // VD: "trà đào cam xã" == "Trà đào cam sả", "bạc sỉu đá" == "Bạc xỉu đá"
                    // ---------------------------------------------------------
                    if (score == Int.MIN_VALUE) {
                        val sameLenTargets = listOf(monTokens, monWithoutLeadingUnit, monBaseTokens).distinct()
                        for (target in sameLenTargets) {
                            if (target.size == queryTokens.size) {
                                val align = alignQueryToMonTokens(queryTokens, target)
                                if (align != null && align.avgSimilarity >= 0.89) {
                                    val candidateScore = (74.0 + align.avgSimilarity * 21.0).roundToInt() - (if (usedSynonym) 2 else 0)
                                    if (candidateScore > score) score = candidateScore
                                }
                            }
                        }
                    }

                    // ---------------------------------------------------------
                    // TẦNG 3: KHỚP CỤM ĐẶC TRƯNG KHI LƯỢC BỎ TỪ NHÓM MÓN (78..90đ)
                    // VD: "Đào Cam Xã" -> "Trà đào cam sả", "Muối kem béo" -> "Cà phê muối kem béo"
                    // ---------------------------------------------------------
                    if (score == Int.MIN_VALUE && queryTokens.size < monBaseTokens.size) {
                        val align = alignQueryToMonTokens(queryTokens, monBaseTokens)
                        if (align != null && align.avgSimilarity >= 0.90) {
                            val skippedTokens = monBaseTokens.filterIndexed { idx, _ -> idx !in align.matchedMonIndices }
                            val allSkippedAreOptionalCategory = skippedTokens.all { tok ->
                                toVietnamesePhonetic(tok) in optionalPrefixPhonetics || tok in ALL_UNITS
                            }
                            val queryPhonetics = queryTokens.map { toVietnamesePhonetic(it) }
                            val minDocFreqInQuery = queryPhonetics.minOfOrNull { phoneticDocFreq[it] ?: Int.MAX_VALUE } ?: Int.MAX_VALUE
                            val coverage = queryTokens.size.toDouble() / monBaseTokens.size.toDouble()

                            val isDistinctiveEnough = when {
                                // Cụm >= 2 từ: các từ bị lược bỏ đều là từ nhóm chung ("trà", "bánh", "nước"...) HOẶC độ phủ >= 60% kèm từ đặc trưng (docFreq <= 2)
                                queryTokens.size >= 2 -> allSkippedAreOptionalCategory || (coverage >= 0.60 && minDocFreqInQuery <= 2)
                                // Từ đơn 1 âm tiết/từ mượn đặc trưng (VD: "tiramisu", "croissant", "1 ly matcha"):
                                // Bắt buộc từ đó chỉ xuất hiện ở DUY NHẤT 1 món trong toàn bộ quán (docFreq == 1) và không phải từ nhóm chung
                                else -> {
                                    val singleTok = queryTokens[0]
                                    val singlePh = queryPhonetics[0]
                                    minDocFreqInQuery == 1 &&
                                        singlePh !in optionalPrefixPhonetics &&
                                        singleTok !in ALL_UNITS &&
                                        (singleTok.length >= 5 || clause.classifierNorm.isNotEmpty())
                                }
                            }

                            if (isDistinctiveEnough) {
                                val rawSubScore = 71.0 + (align.avgSimilarity * 12.0) + (coverage * 6.0) +
                                    (if (minDocFreqInQuery == 1) 2.0 else 0.0) -
                                    (if (usedSynonym) 2.0 else 0.0)
                                score = rawSubScore.roundToInt().coerceAtMost(90)
                            }
                        }
                    }
                }

                if (score == Int.MIN_VALUE) continue

                if (clause.classifierNorm.isNotEmpty() && (clause.classifierNorm in monTokens || dvtNorm == clause.classifierNorm)) {
                    score += 4
                }
                if (mon.favourite == 1) {
                    score += 2
                }

                if (score > monBestScore) {
                    monBestScore = score
                }
            }

            if (monBestScore >= dict.fuzzyMatchThreshold) {
                scoredList.add(
                    ScoredCandidate(
                        mon = mon,
                        canonicalNameKey = monBaseJoined,
                        score = monBestScore
                    )
                )
            }
        }

        if (scoredList.isEmpty()) return null
        scoredList.sortByDescending { it.score }

        val top1 = scoredList[0]
        // Khớp nguyên chuỗi (Tầng 1 & Tầng 2 điểm cao >= 93): nhận ngay
        if (top1.score >= 93) {
            return top1.mon
        }

        // Tầng 3 (Khớp cụm rút gọn / gần giống): kiểm tra chống nhập nhằng giữa 2 món anh em khác tên trong quán
        val secondDistinct = scoredList.firstOrNull { it.canonicalNameKey != top1.canonicalNameKey }
        if (secondDistinct != null && (top1.score - secondDistinct.score) < 10) {
            return null
        }
        return top1.mon
    }

    private fun rememberOptionalPrefixPhonetics(dict: VoiceDictionaryConfig): Set<String> {
        val out = HashSet<String>()
        for (phrase in dict.optionalCategoryPrefixes) {
            tokenizeWords(phrase).forEach { w ->
                val p = toVietnamesePhonetic(w.norm)
                if (p.isNotEmpty()) out.add(p)
            }
        }
        return out
    }

    /**
     * Phát hiện cả câu dài là lời trò chuyện / trao đổi bên lề (không khớp tên món trong kho và chứa cụm hội thoại hoặc quá dài).
     */
    private fun isWholeSentenceConversationalChatter(
        sentence: String,
        catalog: List<D_FOOD_MON>,
        dict: VoiceDictionaryConfig
    ): Boolean {
        val lowAccented = normalizeWhitespace(sentence.lowercase())
        val lowNorm = normalizeWhitespace(lowAccented.removeVietnameseAccents())

        val hasIgnorePhrase = dict.conversationIgnorePhrases.any { ig ->
            val igLow = normalizeWhitespace(ig.lowercase())
            val igNorm = normalizeWhitespace(igLow.removeVietnameseAccents())
            (igLow.isNotEmpty() && lowAccented.contains(igLow)) ||
                (igNorm.length >= 4 && lowNorm.contains(igNorm))
        }
        if (!hasIgnorePhrase) return false

        // Đảm bảo không chặn nhầm nếu câu nói có chứa rõ ràng tên một món trong kho kèm lượng từ
        val words = tokenizeWords(sentence)
        val hasUnitWord = words.any { it.norm in ALL_UNITS }
        if (hasUnitWord && catalog.any { mon ->
                val mNorm = normalizeWhitespace(mon.tenFood.removeVietnameseAccents().lowercase())
                mNorm.length >= 4 && lowNorm.contains(mNorm)
            }
        ) {
            return false
        }
        return true
    }

    /**
     * Kiểm tra xem mệnh đề vừa thu âm có nằm trong danh sách `rejectedPhrases` (nhóm từ nhận diện sai người dùng đã đánh dấu chặn) hay không.
     * Vẫn bảo vệ an toàn nếu quán chủ động tạo món thật có giá > 0 trùng đúng tên đó.
     */
    private fun isClauseInRejectedDictionary(
        clause: ParsedClause,
        catalog: List<D_FOOD_MON>,
        dict: VoiceDictionaryConfig
    ): Boolean {
        if (dict.rejectedPhrases.isEmpty()) return false
        val origPhrase = normalizeWhitespace(clause.nameWords.joinToString(" ") { it.original.lowercase() })
        val normPhrase = normalizeWhitespace(clause.nameWords.joinToString(" ") { it.norm })
        if (origPhrase.isEmpty()) return false

        // Nếu trong Thực đơn có món thật (giá > 0) trùng khớp chính xác 100% tên này thì không chặn
        val isExplicitPricedDish = catalog.any { mon ->
            (mon.donGia > 0L || mon.isGiaDong) &&
                normalizeWhitespace(mon.tenFood.lowercase()) == origPhrase
        }
        if (isExplicitPricedDish) return false

        val spanWords = clause.nameWords.size
        return dict.rejectedPhrases.any { rej ->
            val rLow = normalizeWhitespace(rej.lowercase())
            if (rLow.isEmpty()) return@any false
            if (rLow == origPhrase) return@any true
            // Với cụm từ sai >= 2 âm tiết (VD: "đục nhau"), chặn luôn cả các biến thể khác dấu ("đục nhâu", "duc nhau")
            if (spanWords >= 2) {
                val rNorm = normalizeWhitespace(rLow.removeVietnameseAccents())
                rNorm == normPhrase
            } else {
                false
            }
        }
    }

    /**
     * Cổng kiểm duyệt nghiêm ngặt trước khi cho phép biến một cụm từ KHÔNG khớp kho món thành món mới (`0 đ`):
     *  1) Nếu bật `onlyMatchExistingCatalog` -> Chặn 100% (chỉ bán món có sẵn trong Thực đơn).
     *  2) Nếu chứa từ nhiễu / cụm từ trò chuyện xã giao -> Chặn 100%.
     *  3) Nếu câu quá dài (> `maxWordsForNewDish`, mặc định > 5 từ) như thu nhầm tiếng khách nói chuyện -> Chặn 100%.
     *  4) Nếu chỉ có 1 từ trôi nổi (< `minWordsForNewDish`) mà không có [Số lượng + Đơn vị tính] rõ ràng (như "5 gói mì") -> Chặn 100%.
     */
    private fun shouldAcceptUnmatchedAsNewDish(
        clause: ParsedClause,
        dict: VoiceDictionaryConfig
    ): Boolean {
        if (dict.onlyMatchExistingCatalog) return false
        if (clause.cleanNewDishName.isBlank()) return false

        val origPhraseLow = normalizeWhitespace(clause.nameWords.joinToString(" ") { it.original.lowercase() })
        val normPhrase = normalizeWhitespace(clause.nameWords.joinToString(" ") { it.norm })
        if (normPhrase.isEmpty() || normPhrase.length <= 1) return false

        if (normPhrase in CONVERSATIONAL_NOISE) return false

        val noiseSingleNorms = dict.noiseSingleWords.map { it.removeVietnameseAccents().lowercase() }.toSet()
        if (clause.nameWords.size == 1 && (origPhraseLow in dict.noiseSingleWords || normPhrase in noiseSingleNorms)) {
            return false
        }

        val containsIgnorePhrase = dict.conversationIgnorePhrases.any { ig ->
            val igLow = normalizeWhitespace(ig.lowercase())
            val igNorm = normalizeWhitespace(igLow.removeVietnameseAccents())
            (igLow.isNotEmpty() && origPhraseLow.contains(igLow)) ||
                (igNorm.length >= 4 && normPhrase.contains(igNorm))
        }
        if (containsIgnorePhrase) return false

        if (dict.filterNoiseAndChatter) {
            val wordCount = clause.nameWords.size
            // Chặn câu quá nhiều từ (lời trò chuyện xung quanh quầy thu ngân)
            if (wordCount > dict.maxWordsForNewDish) {
                return false
            }
            // Chặn từ đơn 1 âm tiết trôi nổi do ồn (chỉ cho qua khi người bán đọc rõ "5 gói mì", "2 ký đường" có cả Số lượng + Đơn vị)
            if (wordCount < dict.minWordsForNewDish) {
                val hasClearOrderStructure = clause.hasExplicitQuantity &&
                    (clause.classifierNorm.isNotEmpty() || clause.specNorm.isNotEmpty())
                if (!hasClearOrderStructure) {
                    return false
                }
            }
        }

        return true
    }

    // =========================================================================
    // ĐỀ XUẤT MÓN PHÁT ÂM GẦN ĐÚNG (ONSET - VẦN - CODA TIẾNG VIỆT) & TRÍCH XUẤT TỪ KHÓA HỌC
    // =========================================================================

    /**
     * Làm sạch cụm từ thu âm (bỏ số đếm đầu câu, lượng từ "ly/phần/cái" và từ đệm "cho/lấy/nha/nhé")
     * để ghi vào từ điển `phraseCorrections` gọn chuẩn nhất (VD: "cho 1 phần thầy tự chiền nha" -> "thầy tự chiền").
     */
    fun extractCleanTrainingPhrase(rawSpoken: String): String {
        val rawWords = tokenizeWords(rawSpoken)
        if (rawWords.isEmpty()) return ""
        val trimmedFillers = trimFillerWords(rawWords).toMutableList()
        while (trimmedFillers.isNotEmpty()) {
            val first = trimmedFillers.first()
            val isNum = first.norm.replace(',', '.').toDoubleOrNull() != null ||
                first.norm in BASE_DIGITS ||
                first.norm in setOf("muoi", "chuc")
            if (isNum) {
                trimmedFillers.removeAt(0)
                if (trimmedFillers.size >= 2 && trimmedFillers.first().norm in ALL_UNITS) {
                    trimmedFillers.removeAt(0)
                }
            } else if (trimmedFillers.size >= 2 && first.norm in STANDALONE_LEADING_CLASSIFIERS) {
                trimmedFillers.removeAt(0)
                break
            } else {
                break
            }
        }
        return normalizeWhitespace(trimmedFillers.joinToString(" ") { it.original.lowercase() })
    }

    private data class AcousticSyllable(
        val raw: String,
        val onset: String,
        val onsetGroup: Int,
        val mainVowel: Char,
        val rhymeCore: String,
        val coda: String,
        val codaGroup: Int
    )

    private val VIET_DIGRAPH_ONSETS = listOf(
        "ngh", "ng", "nh", "ch", "tr", "th", "ph", "kh", "gh", "gi", "qu"
    )
    private val VIET_CODAS = listOf(
        "ng", "nh", "ch", "m", "n", "p", "t", "c"
    )

    private fun classifyOnsetGroup(onset: String): Int = when (onset) {
        "" -> 0
        "s", "x", "th", "ph", "kh", "h" -> 1 // Âm xát / bật hơi (rất dễ lẫn qua mic khi ồn: thầy ~ khoai)
        "t", "c", "k", "qu", "p", "ch", "tr" -> 2 // Âm tắc vô thanh
        "b", "d", "gi", "r", "v", "g", "gh" -> 3 // Âm hữu thanh
        "m", "n", "nh", "ng", "ngh" -> 4 // Âm mũi
        "l" -> 5
        else -> 6
    }

    private fun classifyCodaGroup(coda: String): Int = when (coda) {
        "" -> 0 // Âm tiết mở / bán nguyên âm cuối (-i/-y/-o/-u)
        "m", "n", "nh", "ng" -> 1 // Âm mũi cuối (chiền ~ chiên ~ chiêng)
        "p", "t", "c", "ch" -> 2 // Âm tắc cuối (rất đẹp ~ nước ép)
        else -> 3
    }

    private fun decomposeSyllable(normWord: String): AcousticSyllable {
        val s = normWord.trim().lowercase().replace('y', 'i')
        if (s.isEmpty()) {
            return AcousticSyllable("", "", 0, ' ', "", "", 0)
        }

        var onset = ""
        for (dg in VIET_DIGRAPH_ONSETS) {
            if (s.startsWith(dg) && s.length > dg.length) {
                onset = dg
                break
            }
        }
        if (onset.isEmpty() && s.first() !in setOf('a', 'e', 'i', 'o', 'u')) {
            onset = s.first().toString()
        }
        val canonOnset = when (onset) {
            "ngh" -> "ng"
            "gh" -> "g"
            "k" -> "c"
            "x" -> "s"
            "tr" -> "ch"
            "gi", "r" -> "d"
            else -> onset
        }

        val restAfterOnset = s.substring(onset.length)
        var coda = ""
        for (cd in VIET_CODAS) {
            if (restAfterOnset.length > cd.length && restAfterOnset.endsWith(cd)) {
                coda = cd
                break
            }
        }

        val rawNucleus = if (coda.isNotEmpty()) {
            restAfterOnset.dropLast(coda.length)
        } else {
            restAfterOnset
        }
        // Rút gọn âm đệm o/u đầu vần (VD: "khoai" -> vần cốt lõi "ai" trùng với "thầy" -> "ai"; "huong" -> "uong")
        val rhymeCore = when {
            rawNucleus.startsWith("oa") && rawNucleus.length >= 3 -> rawNucleus.substring(1) // oai -> ai, oan -> an
            rawNucleus.startsWith("oe") && rawNucleus.length >= 2 -> rawNucleus.substring(1)
            rawNucleus == "au" -> "ao"
            else -> rawNucleus
        }
        val mainVowel = rhymeCore.firstOrNull { it in setOf('a', 'e', 'i', 'o', 'u') } ?: 'a'

        return AcousticSyllable(
            raw = s,
            onset = canonOnset,
            onsetGroup = classifyOnsetGroup(canonOnset),
            mainVowel = mainVowel,
            rhymeCore = rhymeCore,
            coda = coda,
            codaGroup = classifyCodaGroup(coda)
        )
    }

    private fun acousticSyllableSimilarity(a: AcousticSyllable, b: AcousticSyllable): Double {
        if (a.raw.isEmpty() || b.raw.isEmpty()) return 0.0
        if (a.raw == b.raw || (a.onset == b.onset && a.rhymeCore == b.rhymeCore && a.coda == b.coda)) {
            return 1.0
        }

        val onsetSim = when {
            a.onset == b.onset -> 1.0
            a.onsetGroup == b.onsetGroup && a.onsetGroup != 0 -> 0.52
            (a.onset.isEmpty() || b.onset.isEmpty()) -> 0.35 // VD: "đẹp" vs "ép"
            else -> 0.10
        }

        val nucleusSim = when {
            a.rhymeCore == b.rhymeCore && a.rhymeCore.isNotEmpty() -> 1.0
            a.rhymeCore.length >= 2 && b.rhymeCore.length >= 2 && a.rhymeCore.takeLast(2) == b.rhymeCore.takeLast(2) -> 0.86
            a.mainVowel == b.mainVowel -> 0.62
            else -> 0.12
        }

        val codaSim = when {
            a.coda == b.coda -> 1.0
            a.codaGroup == b.codaGroup -> 0.76
            else -> 0.08
        }

        // Vần + âm cuối chiếm 74% cảm nhận âm thanh khi STT nghe nhầm câu tiếng Việt
        var score = 0.26 * onsetSim + 0.46 * nucleusSim + 0.28 * codaSim
        if (a.rhymeCore == b.rhymeCore && a.coda == b.coda && a.rhymeCore.isNotEmpty()) {
            score = (score + 0.12).coerceAtMost(0.96) // Đồng vần hoàn toàn (VD: "đẹp" ~ "ép", "chiền" ~ "chiên")
        }
        return score
    }

    /**
     * Đề xuất danh sách các món có sẵn trong Thực đơn có phát âm / nhịp âm tiết gần đúng nhất
     * với cụm từ bị nhận diện lệch ngữ nghĩa (VD: "Thầy tự chiền" -> gợi ý #1 "Khoai tây chiên"; "Rất đẹp" -> gợi ý "Nước ép").
     */
    fun suggestPhoneticCandidates(
        spokenPhrase: String,
        catalog: List<D_FOOD_MON>,
        excludeFoodId: Long = 0L,
        limit: Int = 8
    ): List<VoiceSuggestedDishCandidate> {
        val cleanSpoken = extractCleanTrainingPhrase(spokenPhrase).ifBlank { spokenPhrase.trim() }
        val qTokens = tokenizeWords(cleanSpoken).map { it.norm }.filter { it.isNotEmpty() }
        if (qTokens.isEmpty() || catalog.isEmpty()) return emptyList()

        val qSyllables = qTokens.map { decomposeSyllable(it) }
        val qLast = qSyllables.last()

        // Chỉ đề xuất các món thực tế trong menu (đã có giá > 0 hoặc là món Giá động chủ động), loại bỏ các món rác 0đ khác
        val realCatalog = catalog.filter { mon ->
            mon.idFood != excludeFoodId && (mon.donGia > 0L || mon.isGiaDong)
        }
        if (realCatalog.isEmpty()) return emptyList()

        data class ScoredMon(val mon: D_FOOD_MON, val score: Double)

        val scored = realCatalog.mapNotNull { mon ->
            val mTokens = stripLeadingClassifier(tokenizeWords(mon.tenFood).map { it.norm }).filter { it.isNotEmpty() }
            if (mTokens.isEmpty()) return@mapNotNull null
            val mSyllables = mTokens.map { decomposeSyllable(it) }

            // Quy hoạch động căn chỉnh dãy âm tiết (Needleman-Wunsch) giữa cụm nghe sai và tên món thật
            val n = qSyllables.size
            val m = mSyllables.size
            val gapPenalty = -0.16
            val dp = Array(n + 1) { DoubleArray(m + 1) }
            for (i in 1..n) dp[i][0] = i * gapPenalty
            for (j in 1..m) dp[0][j] = j * gapPenalty

            var bestPairSim = 0.0
            for (i in 1..n) {
                for (j in 1..m) {
                    val sim = acousticSyllableSimilarity(qSyllables[i - 1], mSyllables[j - 1])
                    if (sim > bestPairSim) bestPairSim = sim
                    dp[i][j] = maxOf(
                        dp[i - 1][j - 1] + sim,
                        dp[i - 1][j] + gapPenalty,
                        dp[i][j - 1] + gapPenalty
                    )
                }
            }

            val normDenom = maxOf(n, m).toDouble().coerceAtLeast(1.0)
            val alignedAvg = (dp[n][m] / normDenom).coerceIn(0.0, 1.0)

            // Điểm thưởng nhịp số âm tiết trùng khớp (VD: 3 chữ "Thầy tự chiền" == 3 chữ "Khoai tây chiên")
            val lenDiff = kotlin.math.abs(n - m)
            val rhythmBonus = when (lenDiff) {
                0 -> 0.14
                1 -> 0.06
                else -> 0.0
            }

            // Điểm thưởng âm tiết cuối câu (âm tiết nhấn mạnh rõ nhất khi gọi món)
            val finalSim = acousticSyllableSimilarity(qLast, mSyllables.last())
            val finalBonus = if (finalSim >= 0.78) 0.12 * finalSim else 0.0

            val favBonus = if (mon.favourite == 1) 0.02 else 0.0
            val total = (alignedAvg * 0.76 + bestPairSim * 0.12 + rhythmBonus + finalBonus + favBonus)
                .coerceIn(0.0, 0.99)

            if (total >= 0.28) ScoredMon(mon, total) else null
        }.sortedByDescending { it.score }

        val results = scored.take(limit).map {
            VoiceSuggestedDishCandidate(
                mon = it.mon,
                similarityPercent = (it.score * 100.0).roundToInt().coerceIn(30, 99)
            )
        }
        if (results.isNotEmpty()) return results

        // Dự phòng: luôn hiển thị top món bán chạy nếu câu bị nhiễu quá nặng để người bán vẫn chạm gán 1 chạm được ngay
        return realCatalog
            .sortedByDescending { it.favourite }
            .take(limit)
            .map { VoiceSuggestedDishCandidate(mon = it, similarityPercent = 30) }
    }

    private fun normalizeWhitespace(s: String): String =
        s.trim().replace(Regex("\\s+"), " ")
}
