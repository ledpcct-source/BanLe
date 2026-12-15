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
 *  - Chống tách nhầm các tên món có chứa từ trùng số đếm trong danh mục quán (VD: "Mì 3 Miền", "Bánh mì ba tê", "Thịt ba chỉ", "7 Up").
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
    // (Loại trừ "bo" để không nhầm chữ "bò" trong "bò húc / bò kho / bò né")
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
        "anh", "chi", "em", "minh", "khach", "mot_chut", "xin", "tiep", "con", "lai", "vo", "vao"
    )

    private val TRAILING_FILLER_WORDS = setOf(
        "nha", "nhe", "a", "oi", "di", "luon", "dum", "gium", "nua", "them", "tiep", "ha", "hen", "nhi", "nghen", "nhen"
    )

    private val REMOVE_TRIGGER_WORDS = setOf(
        "bo", "xoa", "huy", "tru", "giam", "bot"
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
        "ba te", "ba chi", "ba roi", "ba mien", "ba co", "ba khia", "ba ba",
        "bay mau", "bay up", "7 up", "7up",
        "tu quy", "bon mua", "hai lua", "muoi gio", "mot nang", "chin tang", "tam xoan"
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
        val trimmed = transcript.trim()
        if (trimmed.isEmpty()) return VoiceOrderParseResult(rawTranscript = transcript)

        val wholeNorm = normalizeWhitespace(trimmed.removeVietnameseAccents().lowercase())
        if (wholeNorm in setOf("xoa het", "xoa gio hang", "lam moi don", "huy don nhap", "xoa don")) {
            return VoiceOrderParseResult(rawTranscript = trimmed, isClearCartCommand = true)
        }
        if (wholeNorm in setOf("tinh tien", "chot tinh tien", "thanh toan", "thu tien")) {
            return VoiceOrderParseResult(rawTranscript = trimmed, isCheckoutCommand = true)
        }

        // Xây dựng tập bigram có chứa số/từ số nằm thực sự trong tên món của cửa hàng (VD: "ba mien", "24 vi", "3 mien")
        val catalogBigrams = buildCatalogProtectedBigrams(catalog)

        // Tách câu theo dấu phẩy / chấm phẩy / xuống dòng trước (nếu bộ STT có chèn dấu câu)
        val majorParts = trimmed
            .split(Regex("[,;\\n]+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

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
            val bestMon = matchClauseToCatalog(clause, catalog)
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
            } else {
                val normPhrase = normalizeWhitespace(clause.nameWords.joinToString(" ") { it.norm })
                val isNoiseOnly = clause.classifierNorm.isEmpty() && clause.specNorm.isEmpty() &&
                    (normPhrase in CONVERSATIONAL_NOISE || normPhrase.length <= 1)
                if (!isNoiseOnly && clause.cleanNewDishName.isNotBlank()) {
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
        // Phân biệt "nửa" (0.5) với "nữa" (thêm/lặp lại)
        return low == "nửa" || low == "nua"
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
                    // Chỉ giữ khi w1 nằm sau 1 danh từ món (VD: "mi ba mien", "banh mi ba te")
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
            // Tách số dính liền chữ phía sau: "1kg" -> "1 kg", "500ml" -> "500 ml", trừ "7up"
            .replace(Regex("(\\d+(?:[.,]\\d+)?)([a-zA-ZÀ-ỹ]+)")) { m ->
                val numPart = m.groupValues[1]
                val wordPart = m.groupValues[2]
                if (numPart == "7" && wordPart.equals("up", ignoreCase = true)) {
                    "7up"
                } else {
                    "$numPart $wordPart"
                }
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
     * nhưng giữ nguyên không gom nếu từ đó nằm trong cụm tên món cố định (VD: "mì ba miền", "bánh mì ba tê").
     */
    private fun collapseNumbers(words: List<RawWord>, protectedBigrams: Set<String>): List<StreamToken> {
        val out = mutableListOf<StreamToken>()
        var i = 0
        while (i < words.size) {
            val w = words[i]
            val nextNorm = words.getOrNull(i + 1)?.norm.orEmpty()
            val prevIsWord = out.lastOrNull() is StreamToken.Word

            // Bảo vệ cụm tên món có chứa số ở giữa như "mì ba miền", "thịt ba chỉ", "7 up"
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
            if (w.norm == "7up") {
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
                val intQty = (currentQty ?: 1.0).roundToInt().coerceAtLeast(1)
                clauses.add(
                    ParsedClause(
                        quantity = intQty,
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

                    // Lệnh giảm / bỏ món ("bỏ 1 gói mì", "xóa xà bông")
                    if (tok.norm in REMOVE_TRIGGER_WORDS && currentName.isEmpty() && currentQty == null) {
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
                            if (catalogHasExplicitSpecVariant(currentName, candidateSpecNorm, catalog)) {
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

    /**
     * Chấm điểm khớp mệnh đề gọi món với danh mục thực đơn / hàng hóa của cửa hàng.
     * QUY TẮC NGUYÊN CHUỖI:
     *  - Kiểm tra khớp TOÀN BỘ chuỗi tên món (không cho phép khớp một phần kiểu "cà phê sữa" -> "cà phê"
     *    hoặc "cà phê" -> "cà phê sữa đá").
     *  - Nếu món có từ phân biệt chưa tồn tại trong danh mục (VD: "cà phê sữa" khi quán chỉ có "cà phê"),
     *    trả về null để phần mềm tự động tạo món mới "Cà phê sữa".
     */
    private fun matchClauseToCatalog(clause: ParsedClause, catalog: List<D_FOOD_MON>): D_FOOD_MON? {
        if (catalog.isEmpty() || clause.nameWords.isEmpty()) return null

        val coreTokens = clause.nameWords.map { it.norm }.filter { it.isNotEmpty() }
        if (coreTokens.isEmpty()) return null
        val coreJoined = coreTokens.joinToString(" ")

        // Bảng từ đồng nghĩa vùng miền (vẫn yêu cầu khớp nguyên chuỗi sau khi thay đồng nghĩa)
        val synonymPhrases: List<List<String>> = buildList {
            if (coreJoined.contains("xa bong")) {
                add(coreJoined.replace("xa bong", "bot giat").split(" ").filter { it.isNotEmpty() })
                add(coreJoined.replace("xa bong", "xa phong").split(" ").filter { it.isNotEmpty() })
            } else if (coreJoined.contains("bot giat")) {
                add(coreJoined.replace("bot giat", "xa bong").split(" ").filter { it.isNotEmpty() })
            }
            if (coreJoined.contains("bo huc")) {
                add(coreJoined.replace("bo huc", "redbull").split(" ").filter { it.isNotEmpty() })
                add(coreJoined.replace("bo huc", "red bull").split(" ").filter { it.isNotEmpty() })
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

        var bestMon: D_FOOD_MON? = null
        var bestScore = Int.MIN_VALUE

        for (mon in catalog) {
            val monTokens = tokenizeWords(mon.tenFood).map { it.norm }
            if (monTokens.isEmpty()) continue
            val monJoined = monTokens.joinToString(" ")
            val monCompact = monJoined.replace(" ", "")
            val dvtNorm = mon.dviTinh.removeVietnameseAccents().lowercase().trim()

            // Tách lượng từ đầu (VD: "Ly cà phê sữa" -> "cà phê sữa") và quy cách cuối (VD: "Xà bông 1kg" -> "xà bông" + 1kg)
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
                    // Người dùng nói rõ quy cách (VD: "1 bịch xà bông 1 kg"):
                    // Món trong danh mục BẮT BUỘC khớp nguyên chuỗi tên cốt lõi VÀ khớp đúng quy cách "1 kg"
                    val specMatches = specUnitVariants.any { u -> monCompact.contains("$specNum$u") }
                    val coreExact = (monBaseJoined == queryJoined) ||
                        (clause.classifierNorm.isNotEmpty() && (monBaseJoined == queryWithSuffixClassifier || monBaseJoined == queryWithPrefixClassifier))
                    if (coreExact && specMatches) {
                        score = if (usedSynonym) 98 else 108
                    }
                } else {
                    // Không có quy cách đo lường đi kèm: kiểm tra NGUYÊN CHUỖI tên món
                    when {
                        // 1. Khớp tuyệt đối 100% nguyên chuỗi (VD: "cà phê sữa" == "Cà phê sữa")
                        monJoined == queryJoined -> {
                            score = if (usedSynonym) 95 else 105
                        }
                        // 2. Khớp tuyệt đối kèm lượng từ (VD: nói "5 gói mì" == "Mì gói", hoặc nói "1 ly cà phê sữa" == "Ly cà phê sữa")
                        clause.classifierNorm.isNotEmpty() &&
                            (monJoined == queryWithSuffixClassifier || monJoined == queryWithPrefixClassifier) -> {
                            score = if (usedSynonym) 98 else 108
                        }
                        // 3. Khớp tuyệt đối sau khi bỏ lượng từ đầu tên món (VD: danh mục lưu "Ly cà phê sữa", nói "1 cà phê sữa")
                        monWithoutLeadingJoined == queryJoined -> {
                            score = if (usedSynonym) 92 else 100
                        }
                        // 4. Khớp nguyên chuỗi khi tên món trong danh mục có kèm lượng từ ở cuối trùng ĐVT (VD: "Mì gói" khi nói "mì gói" đã khớp #1,
                        //    hoặc "Cà phê ly" khi nói "1 ly cà phê" đã khớp #2). Không cho khớp khác từ phân biệt như "Cà phê" <-> "Cà phê sữa"!
                        monTrailingSpec != null && monBaseJoined == queryJoined -> {
                            // Chỉ khớp tên có quy cách (VD: danh mục có "Xà bông 1kg", nói "1 bịch xà bông") với điểm thấp hơn exact match
                            score = if (usedSynonym) 80 else 86
                        }
                    }
                }

                if (score == Int.MIN_VALUE) continue

                // Điểm thưởng nếu lượng từ khớp với đơn vị tính
                if (clause.classifierNorm.isNotEmpty() && (clause.classifierNorm in monTokens || dvtNorm == clause.classifierNorm)) {
                    score += 6
                }
                // Ưu tiên nhẹ món Bán chạy khi trùng hoàn toàn tên
                if (mon.favourite == 1) {
                    score += 2
                }

                if (score > monBestScore) {
                    monBestScore = score
                }
            }

            if (monBestScore > bestScore) {
                bestScore = monBestScore
                bestMon = mon
            }
        }

        return if (bestScore >= 80) bestMon else null
    }

    private fun normalizeWhitespace(s: String): String =
        s.trim().replace(Regex("\\s+"), " ")
}
