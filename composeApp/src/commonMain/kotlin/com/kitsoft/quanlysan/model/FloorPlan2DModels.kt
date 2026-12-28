package com.kitsoft.quanlysan.model

import kotlinx.datetime.Clock
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Hình dáng bàn / sân hiển thị trên Sơ đồ mặt bằng 2D tự do (tọa độ chuẩn hóa 1000 x 680).
 */
enum class FloorTableShape(
    val code: String,
    val label: String,
    val defaultW: Float,
    val defaultH: Float
) {
    SQUARE("SQUARE", "Vuông", 96f, 88f),
    RECT("RECT", "Chữ nhật", 132f, 82f),
    ROUND("ROUND", "Tròn", 96f, 96f),
    BIDA("BIDA", "Bàn Bida", 150f, 88f),
    COURT("COURT", "Sân", 170f, 96f);

    companion object {
        fun fromCode(code: String): FloorTableShape =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: SQUARE

        fun defaultForTable(san: SanModel): FloorTableShape {
            val lowerName = san.tenBan.lowercase()
            return when {
                lowerName.contains("bida") || lowerName.contains("billiard") || lowerName.contains("pool") -> BIDA
                san.loaiSan == LoaiSan.CAU_LONG || san.loaiSan == LoaiSan.PICKLEBALL ||
                    san.loaiSan == LoaiSan.TENNIS || san.loaiSan == LoaiSan.BONG_DA -> COURT
                san.loaiSan == LoaiSan.BIDA -> BIDA
                san.soCho >= 6 -> RECT
                san.soCho in 1..2 -> ROUND
                else -> SQUARE
            }
        }
    }
}

/**
 * Vật trang trí / hạ tầng mặt bằng kéo thả tự do (đồ họa vector phẳng đơn giản, nhẹ máy).
 */
enum class FloorDecorType(
    val code: String,
    val shortLabel: String,
    val icon: String,
    val defaultW: Float,
    val defaultH: Float,
    val isStretchableLinear: Boolean = false,
    val isOverlayNonBlocking: Boolean = false,
    val canOverlapSameType: Boolean = false
) {
    TREE("TREE", "Cây", "🌳", 64f, 64f),
    PLANTER_ROW("PLANTER_ROW", "Dải cây", "🌿", 240f, 52f, isStretchableLinear = true, canOverlapSameType = true),
    FENCE("FENCE", "Hàng rào", "🚧", 280f, 20f, isStretchableLinear = true, canOverlapSameType = true),
    WALL("WALL", "Vách tường", "🧱", 280f, 18f, isStretchableLinear = true, canOverlapSameType = true),
    WALKWAY("WALKWAY", "Lối đi", "🛤️", 320f, 52f, isStretchableLinear = true, canOverlapSameType = true),
    DOOR("DOOR", "Cửa", "🚪", 84f, 34f, isOverlayNonBlocking = false),
    COUNTER("COUNTER", "Quầy", "🧾", 160f, 60f, isStretchableLinear = true),
    UMBRELLA("UMBRELLA", "Dù che", "⛱️", 82f, 82f, isOverlayNonBlocking = true),
    POND("POND", "Tiểu cảnh", "💧", 120f, 76f),
    LABEL("LABEL", "Nhãn", "🏷️", 120f, 34f, isOverlayNonBlocking = true);

    companion object {
        fun fromCode(code: String): FloorDecorType =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: TREE
    }
}

@Serializable
data class FloorPlanTablePos(
    val idBan: Long,
    val x: Float = 60f,
    val y: Float = 60f,
    val w: Float = 96f,
    val h: Float = 88f,
    val rotationDeg: Int = 0,
    val shape: String = FloorTableShape.SQUARE.code
) {
    val resolvedShape: FloorTableShape get() = FloorTableShape.fromCode(shape)
}

/**
 * Mẫu icon cây cảnh đồng bộ 100% giữa nút chọn trên thanh công cụ, Cây đơn (`TREE`) và Dải n cây (`PLANTER_ROW`).
 */
enum class FloorTreeStyle(
    val code: String,
    val label: String
) {
    CANOPY("CANOPY", "Cây tán tròn"),
    PINE("PINE", "Cây tùng / thông"),
    PALM("PALM", "Cây dừa / cọ"),
    POTTED("POTTED", "Chậu cây cảnh"),
    BAMBOO("BAMBOO", "Khóm trúc xanh"),
    BUSH("BUSH", "Bụi cây cảnh"),
    BLOSSOM("BLOSSOM", "Cây hoa đào");

    companion object {
        fun fromCode(code: String): FloorTreeStyle =
            entries.firstOrNull { it.code.equals(code.trim(), ignoreCase = true) } ?: CANOPY
    }
}

@Serializable
data class FloorPlanDecorItem(
    val id: String,
    val type: String = FloorDecorType.TREE.code,
    val label: String = "",
    val x: Float = 40f,
    val y: Float = 40f,
    val w: Float = 64f,
    val h: Float = 64f,
    val rotationDeg: Int = 0,
    val style: String = ""
) {
    val resolvedType: FloorDecorType get() = FloorDecorType.fromCode(type)
    val resolvedTreeStyle: FloorTreeStyle get() = FloorTreeStyle.fromCode(style)

    companion object {
        fun create(
            type: FloorDecorType,
            customLabel: String = "",
            x: Float = 420f,
            y: Float = 260f,
            style: String = ""
        ): FloorPlanDecorItem {
            val uid = Clock.System.now().toEpochMilliseconds()
            val rnd = (100..999).random()
            return FloorPlanDecorItem(
                id = "D:${uid}_$rnd",
                type = type.code,
                label = customLabel.trim().ifBlank { type.shortLabel },
                x = x,
                y = y,
                w = type.defaultW,
                h = type.defaultH,
                rotationDeg = 0,
                style = style
            )
        }
    }
}

data class FloorRect(
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float
) {
    val right: Float get() = x + w
    val bottom: Float get() = y + h

    fun overlaps(other: FloorRect, gap: Float = 0f): Boolean {
        return x < other.right + gap &&
            right + gap > other.x &&
            y < other.bottom + gap &&
            bottom + gap > other.y
    }
}

/**
 * Bộ tính toán chống chồng đè (AABB + tìm vị trí trống gần nhất theo vòng xoắn)
 * giúp bàn, cây xanh, hàng rào, vách tường, quầy và lối đi luôn tách bạch rõ ràng.
 */
object FloorPlanCollision {
    const val TABLE_GAP = 8f
    const val DECOR_GAP = 2f

    fun maxWidthFor(type: FloorDecorType, canvasW: Float): Float =
        if (type.isStretchableLinear) canvasW else 420f

    fun maxHeightFor(type: FloorDecorType, canvasH: Float): Float =
        if (type.isStretchableLinear) canvasH else 320f

    fun minWidthFor(type: FloorDecorType): Float = when (type) {
        FloorDecorType.FENCE, FloorDecorType.WALL -> 16f
        FloorDecorType.WALKWAY -> 36f
        FloorDecorType.PLANTER_ROW -> 28f
        else -> 32f
    }

    fun minHeightFor(type: FloorDecorType): Float = when (type) {
        FloorDecorType.FENCE, FloorDecorType.WALL -> 16f
        FloorDecorType.WALKWAY -> 36f
        FloorDecorType.PLANTER_ROW -> 28f
        else -> 24f
    }

    /** Danh sách vùng chắn không được phép chồng lấp lên 1 bàn. */
    fun obstaclesForTable(plan: ZoneFloorPlan2D, excludeTableId: Long): List<FloorRect> {
        val out = mutableListOf<FloorRect>()
        plan.tables.forEach { t ->
            if (t.idBan != excludeTableId) out.add(FloorRect(t.x, t.y, t.w, t.h))
        }
        plan.decors.forEach { d ->
            val t = d.resolvedType
            // Dù che & nhãn chữ có thể đặt đè lên bàn; lối đi, cây, hàng rào, vách, quầy, cửa, tiểu cảnh phải tránh va vào bàn
            if (!t.isOverlayNonBlocking) {
                out.add(FloorRect(d.x, d.y, d.w, d.h))
            }
        }
        return out
    }

    /** Danh sách vùng chắn không được phép chồng lấp lên 1 vật trang trí. */
    fun obstaclesForDecor(plan: ZoneFloorPlan2D, targetType: FloorDecorType, excludeDecorId: String): List<FloorRect> {
        if (targetType.isOverlayNonBlocking) return emptyList()
        val out = mutableListOf<FloorRect>()
        // Vật cản đặc & lối đi không được đặt đè lên bàn
        plan.tables.forEach { t ->
            out.add(FloorRect(t.x, t.y, t.w, t.h))
        }
        plan.decors.forEach { d ->
            if (d.id == excludeDecorId) return@forEach
            val dt = d.resolvedType
            if (dt.isOverlayNonBlocking) return@forEach
            // Cho phép các đoạn Lối đi / Hàng rào / Vách tường / Dải cây nối góc hình chữ L hoặc chữ T liền mạch
            if (targetType.canOverlapSameType && dt == targetType) return@forEach
            // Cho phép Cửa đặt đè lên Vách tường / Hàng rào để tạo lối mở thực tế
            if ((targetType == FloorDecorType.DOOR && (dt == FloorDecorType.WALL || dt == FloorDecorType.FENCE)) ||
                (dt == FloorDecorType.DOOR && (targetType == FloorDecorType.WALL || targetType == FloorDecorType.FENCE))
            ) {
                return@forEach
            }
            // Cho phép Cửa nối trực tiếp đầu Lối đi
            if ((targetType == FloorDecorType.DOOR && dt == FloorDecorType.WALKWAY) ||
                (dt == FloorDecorType.DOOR && targetType == FloorDecorType.WALKWAY)
            ) {
                return@forEach
            }
            out.add(FloorRect(d.x, d.y, d.w, d.h))
        }
        return out
    }

    fun hasCollision(rect: FloorRect, obstacles: List<FloorRect>, gap: Float): Boolean {
        return obstacles.any { rect.overlaps(it, gap) }
    }

    /**
     * Tìm tọa độ trống gần `(desiredX, desiredY)` nhất bên trong khung `canvasW x canvasH`.
     * Trả về `null` nếu không còn khoảng trống nào đủ lớn (rất hiếm).
     */
    fun findNearestFreePosition(
        desiredX: Float,
        desiredY: Float,
        w: Float,
        h: Float,
        canvasW: Float,
        canvasH: Float,
        obstacles: List<FloorRect>,
        gap: Float,
        snapEnabled: Boolean
    ): Pair<Float, Float>? {
        val maxX = (canvasW - w).coerceAtLeast(0f)
        val maxY = (canvasH - h).coerceAtLeast(0f)
        val baseX = ZoneFloorPlan2D.snap(desiredX, snapEnabled).coerceIn(0f, maxX)
        val baseY = ZoneFloorPlan2D.snap(desiredY, snapEnabled).coerceIn(0f, maxY)
        if (!hasCollision(FloorRect(baseX, baseY, w, h), obstacles, gap)) {
            return baseX to baseY
        }

        val step = if (snapEnabled) ZoneFloorPlan2D.SNAP_GRID else 12f
        val maxRing = ((maxOf(canvasW, canvasH) / step).roundToInt()).coerceIn(6, 52)
        for (ring in 1..maxRing) {
            var bestCandidate: Pair<Float, Float>? = null
            var bestDistSq = Float.MAX_VALUE
            for (dx in -ring..ring) {
                for (dy in -ring..ring) {
                    if (abs(dx) != ring && abs(dy) != ring) continue
                    val cx = (baseX + dx * step).coerceIn(0f, maxX)
                    val cy = (baseY + dy * step).coerceIn(0f, maxY)
                    if (!hasCollision(FloorRect(cx, cy, w, h), obstacles, gap)) {
                        val distSq = (cx - baseX) * (cx - baseX) + (cy - baseY) * (cy - baseY)
                        if (distSq < bestDistSq) {
                            bestDistSq = distSq
                            bestCandidate = cx to cy
                        }
                    }
                }
            }
            if (bestCandidate != null) return bestCandidate
        }

        // Quét mịn bước 10f dự phòng nếu lưới 20f không tìm thấy khe vừa khít
        var y = 0f
        while (y <= maxY) {
            var x = 0f
            while (x <= maxX) {
                if (!hasCollision(FloorRect(x, y, w, h), obstacles, 0f)) {
                    return x to y
                }
                x += 20f
            }
            y += 20f
        }
        return null
    }

    /**
     * Giới hạn hình chữ nhật khi kéo cạnh / góc thay đổi kích thước để không đè vào vật khác.
     */
    fun clampResizeRect(
        original: FloorRect,
        candidate: FloorRect,
        minW: Float,
        minH: Float,
        maxW: Float,
        maxH: Float,
        canvasW: Float,
        canvasH: Float,
        obstacles: List<FloorRect>,
        gap: Float
    ): FloorRect {
        val cw = candidate.w.coerceIn(minW, maxW.coerceAtMost(canvasW))
        val ch = candidate.h.coerceIn(minH, maxH.coerceAtMost(canvasH))
        val cx = candidate.x.coerceIn(0f, (canvasW - cw).coerceAtLeast(0f))
        val cy = candidate.y.coerceIn(0f, (canvasH - ch).coerceAtLeast(0f))
        val clamped = FloorRect(cx, cy, cw, ch)
        if (!hasCollision(clamped, obstacles, gap)) return clamped

        // Nhị phân tìm kích thước lớn nhất giữa `original` và `clamped` không bị va chạm
        var lo = 0f
        var hi = 1f
        var best = original
        repeat(10) {
            val mid = (lo + hi) * 0.5f
            val tx = original.x + (clamped.x - original.x) * mid
            val ty = original.y + (clamped.y - original.y) * mid
            val tw = original.w + (clamped.w - original.w) * mid
            val th = original.h + (clamped.h - original.h) * mid
            val trial = FloorRect(tx, ty, tw, th)
            if (!hasCollision(trial, obstacles, gap)) {
                best = trial
                lo = mid
            } else {
                hi = mid
            }
        }
        return best
    }

    /**
     * Sắp xếp tách toàn bộ các bàn & vật cản đặc đang chồng đè (nút "Tách chồng đè").
     */
    fun separateAllOverlaps(plan: ZoneFloorPlan2D, snapEnabled: Boolean): ZoneFloorPlan2D {
        val placedObstacles = mutableListOf<FloorRect>()
        // Vật cản đặc & lối đi đặt trước, ưu tiên giữ đúng vị trí nếu không đè nhau
        val placedDecors = mutableListOf<FloorPlanDecorItem>()
        for (d in plan.decors) {
            val t = d.resolvedType
            if (t.isOverlayNonBlocking) {
                placedDecors.add(d)
                continue
            }
            val blockList = placedDecors
                .filter { other ->
                    val ot = other.resolvedType
                    !ot.isOverlayNonBlocking &&
                        !(t.canOverlapSameType && ot == t) &&
                        !(t == FloorDecorType.DOOR && (ot == FloorDecorType.WALL || ot == FloorDecorType.FENCE || ot == FloorDecorType.WALKWAY)) &&
                        !(ot == FloorDecorType.DOOR && (t == FloorDecorType.WALL || t == FloorDecorType.FENCE || t == FloorDecorType.WALKWAY))
                }
                .map { FloorRect(it.x, it.y, it.w, it.h) }

            val pos = findNearestFreePosition(
                d.x, d.y, d.w, d.h, plan.canvasW, plan.canvasH,
                obstacles = blockList,
                gap = DECOR_GAP,
                snapEnabled = snapEnabled
            )
            val resolved = if (pos != null) d.copy(x = pos.first, y = pos.second) else d
            placedDecors.add(resolved)
            placedObstacles.add(FloorRect(resolved.x, resolved.y, resolved.w, resolved.h))
        }

        val placedTables = mutableListOf<FloorPlanTablePos>()
        for (tb in plan.tables) {
            val obstacles = placedObstacles + placedTables.map { FloorRect(it.x, it.y, it.w, it.h) }
            val pos = findNearestFreePosition(
                tb.x, tb.y, tb.w, tb.h, plan.canvasW, plan.canvasH,
                obstacles = obstacles,
                gap = TABLE_GAP,
                snapEnabled = snapEnabled
            )
            placedTables.add(if (pos != null) tb.copy(x = pos.first, y = pos.second) else tb)
        }

        return plan.copy(tables = placedTables, decors = placedDecors)
    }
}

@Serializable
data class ZoneFloorPlan2D(
    val zoneKey: String = "TAT_CA",
    val canvasW: Float = DEFAULT_CANVAS_W,
    val canvasH: Float = DEFAULT_CANVAS_H,
    val tables: List<FloorPlanTablePos> = emptyList(),
    val decors: List<FloorPlanDecorItem> = emptyList(),
    val updatedAt: Long = 0L
) {
    companion object {
        const val DEFAULT_CANVAS_W = 1000f
        const val DEFAULT_CANVAS_H = 680f
        const val SNAP_GRID = 20f

        fun snap(value: Float, enabled: Boolean): Float {
            if (!enabled) return value
            val steps = kotlin.math.round(value / SNAP_GRID)
            return steps * SNAP_GRID
        }

        /**
         * Kết hợp vị trí đã lưu với danh sách bàn hiện có trong khu vực:
         * bàn đã có tọa độ giữ nguyên, bàn mới tự tìm khoảng trống KHÔNG đè lên bàn hoặc vật cản/lối đi khác.
         */
        fun mergeWithTables(
            zoneKey: String,
            currentTables: List<SanModel>,
            saved: ZoneFloorPlan2D?,
            forceAutoArrange: Boolean = false,
            targetCanvasW: Float? = null,
            targetCanvasH: Float? = null
        ): ZoneFloorPlan2D {
            val canvasW = maxOf(
                targetCanvasW ?: 0f,
                saved?.canvasW?.takeIf { it >= 600f } ?: DEFAULT_CANVAS_W
            )
            val canvasH = maxOf(
                targetCanvasH ?: 0f,
                saved?.canvasH?.takeIf { it >= 400f } ?: DEFAULT_CANVAS_H
            )
            val decors = saved?.decors ?: emptyList()
            val existingById = if (forceAutoArrange) emptyMap() else (saved?.tables?.associateBy { it.idBan } ?: emptyMap())

            val resultTables = mutableListOf<FloorPlanTablePos>()
            val decorObstacles = decors
                .filter { !it.resolvedType.isOverlayNonBlocking }
                .map { FloorRect(it.x, it.y, it.w, it.h) }

            val marginX = 32f
            val marginY = 32f
            val gapX = 24f
            val gapY = 26f
            val maxFitCols = (((canvasW - marginX * 2 + gapX) / (154f + gapX)).toInt()).coerceIn(3, 10)
            val autoCols = when {
                currentTables.isEmpty() -> 1
                currentTables.size <= maxFitCols -> currentTables.size
                else -> maxFitCols
            }
            val cellW = ((canvasW - marginX * 2 - gapX * (autoCols - 1)) / autoCols).coerceIn(92f, 190f)

            var cursorX = marginX
            var cursorY = marginY
            var rowMaxH = 0f
            var colInRow = 0

            // Nạp trước các bàn đã có tọa độ hợp lệ
            if (!forceAutoArrange) {
                for (san in currentTables) {
                    val prev = existingById[san.idBan] ?: continue
                    val cw = prev.w.coerceIn(58f, 320f)
                    val ch = prev.h.coerceIn(52f, 240f)
                    resultTables.add(
                        prev.copy(
                            w = cw,
                            h = ch,
                            x = prev.x.coerceIn(0f, (canvasW - cw).coerceAtLeast(0f)),
                            y = prev.y.coerceIn(0f, (canvasH - ch).coerceAtLeast(0f))
                        )
                    )
                }
            }

            // Đặt các bàn mới (hoặc tất cả khi Xếp gọn) vào vị trí trống không chồng đè
            for (san in currentTables) {
                if (!forceAutoArrange && san.idBan in existingById) continue
                val defShape = FloorTableShape.defaultForTable(san)
                val w = defShape.defaultW.coerceAtMost(cellW)
                val h = defShape.defaultH
                if (colInRow >= autoCols || cursorX + w > canvasW - marginX) {
                    cursorX = marginX
                    cursorY += (if (rowMaxH > 0f) rowMaxH else h) + gapY
                    rowMaxH = 0f
                    colInRow = 0
                }
                if (cursorY + h > canvasH - 20f) cursorY = marginY

                val allObstacles = decorObstacles + resultTables.map { FloorRect(it.x, it.y, it.w, it.h) }
                val freePos = FloorPlanCollision.findNearestFreePosition(
                    desiredX = cursorX,
                    desiredY = cursorY,
                    w = w,
                    h = h,
                    canvasW = canvasW,
                    canvasH = canvasH,
                    obstacles = allObstacles,
                    gap = FloorPlanCollision.TABLE_GAP,
                    snapEnabled = true
                )
                val rx = freePos?.first ?: snap(cursorX, true).coerceIn(0f, (canvasW - w).coerceAtLeast(0f))
                val ry = freePos?.second ?: snap(cursorY, true).coerceIn(0f, (canvasH - h).coerceAtLeast(0f))

                resultTables.add(
                    FloorPlanTablePos(
                        idBan = san.idBan,
                        x = rx,
                        y = ry,
                        w = w,
                        h = h,
                        rotationDeg = 0,
                        shape = defShape.code
                    )
                )
                cursorX = rx + w + gapX
                if (h > rowMaxH) rowMaxH = h
                colInRow++
            }

            return ZoneFloorPlan2D(
                zoneKey = zoneKey.ifBlank { "TAT_CA" },
                canvasW = canvasW,
                canvasH = canvasH,
                tables = resultTables,
                decors = decors,
                updatedAt = saved?.updatedAt ?: 0L
            )
        }
    }
}
