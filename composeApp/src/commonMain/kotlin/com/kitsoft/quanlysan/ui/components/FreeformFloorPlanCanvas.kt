package com.kitsoft.quanlysan.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.kitsoft.quanlysan.model.*
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.theme.TableStatusColorScheme
import com.kitsoft.quanlysan.theme.ThemePreferences
import com.kitsoft.quanlysan.ui.design.smartphoneHorizontalScroll
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private enum class ResizeEdge { RIGHT, LEFT, BOTTOM, TOP }

/**
 * Sơ đồ mặt bằng 2D tự do (tọa độ chuẩn hóa 1000 x 680) có:
 * - Tự động tính toán chống chồng đè (bàn <-> bàn, bàn <-> vật cản/lối đi, vật cản <-> vật cản)
 * - Kéo trực tiếp 4 tay nắm cạnh (← → ↑ ↓) để kéo dài lối đi, hàng rào, vách tường, dải cây suốt mặt bằng
 * - Nút kéo dài 1 chạm (`↔ Dài ngang` / `↕ Dài dọc`) tự dừng sát vật cản gần nhất
 * - Hỗ trợ chạm mở bàn bình thường ở chế độ bán hàng & zoom/cuộn trên điện thoại
 */
@Composable
fun FreeformFloorPlanCanvas(
    tables: List<SanModel>,
    plan: ZoneFloorPlan2D,
    isDesignMode: Boolean,
    onPlanChange: (ZoneFloorPlan2D) -> Unit,
    onTableClick: (SanModel) -> Unit,
    onTableEdit: ((SanModel) -> Unit)? = null,
    onShowFlash: (title: String, sub: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = ThemePreferences.isDarkMode
    val colorScheme = ThemePreferences.effectiveTableColorScheme
    val tableMap = remember(tables) { tables.associateBy { it.idBan } }

    var snapToGrid by remember { mutableStateOf(true) }
    var zoomFactor by remember { mutableStateOf(1f) }
    var selectedTableId by remember { mutableStateOf<Long?>(null) }
    var selectedDecorId by remember { mutableStateOf<String?>(null) }
    var editingDecorLabelItem by remember { mutableStateOf<FloorPlanDecorItem?>(null) }
    var showAddLabelDialog by remember { mutableStateOf(false) }

    val latestPlan by rememberUpdatedState(plan)

    LaunchedEffect(isDesignMode) {
        if (!isDesignMode) {
            selectedTableId = null
            selectedDecorId = null
        }
    }

    val selectedTablePos = remember(selectedTableId, plan.tables) {
        selectedTableId?.let { id -> plan.tables.firstOrNull { it.idBan == id } }
    }
    val selectedDecor = remember(selectedDecorId, plan.decors) {
        selectedDecorId?.let { id -> plan.decors.firstOrNull { it.id == id } }
    }

    fun applyTableRectSafe(
        idBan: Long,
        desiredX: Float,
        desiredY: Float,
        desiredW: Float,
        desiredH: Float,
        isResizeAction: Boolean,
        newShape: String? = null,
        newRotation: Int? = null
    ) {
        val current = latestPlan
        val orig = current.tables.firstOrNull { it.idBan == idBan } ?: return
        val obstacles = FloorPlanCollision.obstaclesForTable(current, excludeTableId = idBan)

        val resolved: FloorRect = if (isResizeAction) {
            FloorPlanCollision.clampResizeRect(
                original = FloorRect(orig.x, orig.y, orig.w, orig.h),
                candidate = FloorRect(desiredX, desiredY, desiredW, desiredH),
                minW = 58f,
                minH = 52f,
                maxW = 320f,
                maxH = 240f,
                canvasW = current.canvasW,
                canvasH = current.canvasH,
                obstacles = obstacles,
                gap = FloorPlanCollision.TABLE_GAP
            )
        } else {
            val cw = desiredW.coerceIn(58f, 320f)
            val ch = desiredH.coerceIn(52f, 240f)
            val freePos = FloorPlanCollision.findNearestFreePosition(
                desiredX = desiredX,
                desiredY = desiredY,
                w = cw,
                h = ch,
                canvasW = current.canvasW,
                canvasH = current.canvasH,
                obstacles = obstacles,
                gap = FloorPlanCollision.TABLE_GAP,
                snapEnabled = snapToGrid
            )
            if (freePos == null) {
                onShowFlash("CHẬT CHỖ", "Không tìm thấy khoảng trống phù hợp để đặt bàn!")
                return
            }
            FloorRect(freePos.first, freePos.second, cw, ch)
        }

        val updated = current.tables.map { pos ->
            if (pos.idBan == idBan) {
                pos.copy(
                    x = resolved.x,
                    y = resolved.y,
                    w = resolved.w,
                    h = resolved.h,
                    shape = newShape ?: pos.shape,
                    rotationDeg = newRotation ?: pos.rotationDeg
                )
            } else pos
        }
        onPlanChange(current.copy(tables = updated))
    }

    fun applyDecorRectSafe(
        id: String,
        desiredX: Float,
        desiredY: Float,
        desiredW: Float,
        desiredH: Float,
        isResizeAction: Boolean,
        newRotation: Int? = null,
        newLabel: String? = null
    ) {
        val current = latestPlan
        val orig = current.decors.firstOrNull { it.id == id } ?: return
        val dtype = orig.resolvedType
        val minW = FloorPlanCollision.minWidthFor(dtype)
        val minH = FloorPlanCollision.minHeightFor(dtype)
        val maxW = FloorPlanCollision.maxWidthFor(dtype, current.canvasW)
        val maxH = FloorPlanCollision.maxHeightFor(dtype, current.canvasH)
        val obstacles = FloorPlanCollision.obstaclesForDecor(current, dtype, excludeDecorId = id)

        val resolved: FloorRect = if (isResizeAction) {
            if (dtype.isOverlayNonBlocking) {
                val cw = desiredW.coerceIn(minW, maxW)
                val ch = desiredH.coerceIn(minH, maxH)
                FloorRect(
                    x = desiredX.coerceIn(0f, (current.canvasW - cw).coerceAtLeast(0f)),
                    y = desiredY.coerceIn(0f, (current.canvasH - ch).coerceAtLeast(0f)),
                    w = cw,
                    h = ch
                )
            } else {
                FloorPlanCollision.clampResizeRect(
                    original = FloorRect(orig.x, orig.y, orig.w, orig.h),
                    candidate = FloorRect(desiredX, desiredY, desiredW, desiredH),
                    minW = minW,
                    minH = minH,
                    maxW = maxW,
                    maxH = maxH,
                    canvasW = current.canvasW,
                    canvasH = current.canvasH,
                    obstacles = obstacles,
                    gap = FloorPlanCollision.DECOR_GAP
                )
            }
        } else {
            val cw = desiredW.coerceIn(minW, maxW)
            val ch = desiredH.coerceIn(minH, maxH)
            if (dtype.isOverlayNonBlocking) {
                FloorRect(
                    x = ZoneFloorPlan2D.snap(desiredX, snapToGrid).coerceIn(0f, (current.canvasW - cw).coerceAtLeast(0f)),
                    y = ZoneFloorPlan2D.snap(desiredY, snapToGrid).coerceIn(0f, (current.canvasH - ch).coerceAtLeast(0f)),
                    w = cw,
                    h = ch
                )
            } else {
                val freePos = FloorPlanCollision.findNearestFreePosition(
                    desiredX = desiredX,
                    desiredY = desiredY,
                    w = cw,
                    h = ch,
                    canvasW = current.canvasW,
                    canvasH = current.canvasH,
                    obstacles = obstacles,
                    gap = FloorPlanCollision.DECOR_GAP,
                    snapEnabled = snapToGrid
                )
                if (freePos == null) {
                    onShowFlash("CHẬT CHỖ", "Không còn vị trí trống để đặt '${orig.label.ifBlank { dtype.shortLabel }}'!")
                    return
                }
                FloorRect(freePos.first, freePos.second, cw, ch)
            }
        }

        val updated = current.decors.map { d ->
            if (d.id == id) {
                d.copy(
                    x = resolved.x,
                    y = resolved.y,
                    w = resolved.w,
                    h = resolved.h,
                    rotationDeg = newRotation ?: d.rotationDeg,
                    label = newLabel ?: d.label
                )
            } else d
        }
        onPlanChange(current.copy(decors = updated))
    }

    /** Kéo dài 1 chạm theo trục ngang hoặc dọc — tự dừng sát vật cản gần nhất hoặc hết khung. */
    fun stretchLinearDecor(decor: FloorPlanDecorItem, horizontal: Boolean) {
        val current = latestPlan
        val dtype = decor.resolvedType
        val obstacles = FloorPlanCollision.obstaclesForDecor(current, dtype, excludeDecorId = decor.id)
        val gap = FloorPlanCollision.DECOR_GAP

        if (horizontal) {
            val thickness = minOf(decor.h, if (dtype == FloorDecorType.WALKWAY) 60f else 48f)
                .coerceAtLeast(FloorPlanCollision.minHeightFor(dtype))
            val cy = decor.y.coerceIn(0f, (current.canvasH - thickness).coerceAtLeast(0f))
            // Tìm biên trái gần nhất & biên phải gần nhất trong dải Y [cy, cy + thickness]
            var leftBound = 0f
            var rightBound = current.canvasW
            obstacles.forEach { ob ->
                val yOverlap = cy < ob.bottom + gap && cy + thickness + gap > ob.y
                if (yOverlap) {
                    if (ob.right <= decor.x + 2f && ob.right + gap > leftBound) leftBound = ob.right + gap
                    if (ob.x >= decor.x + decor.w - 2f && ob.x - gap < rightBound) rightBound = ob.x - gap
                }
            }
            val newW = (rightBound - leftBound).coerceAtLeast(FloorPlanCollision.minWidthFor(dtype))
            applyDecorRectSafe(decor.id, leftBound, cy, newW, thickness, isResizeAction = true, newRotation = 0)
        } else {
            val thickness = minOf(decor.w, if (dtype == FloorDecorType.WALKWAY) 60f else 48f)
                .coerceAtLeast(FloorPlanCollision.minWidthFor(dtype))
            val cx = decor.x.coerceIn(0f, (current.canvasW - thickness).coerceAtLeast(0f))
            var topBound = 0f
            var bottomBound = current.canvasH
            obstacles.forEach { ob ->
                val xOverlap = cx < ob.right + gap && cx + thickness + gap > ob.x
                if (xOverlap) {
                    if (ob.bottom <= decor.y + 2f && ob.bottom + gap > topBound) topBound = ob.bottom + gap
                    if (ob.y >= decor.y + decor.h - 2f && ob.y - gap < bottomBound) bottomBound = ob.y - gap
                }
            }
            val newH = (bottomBound - topBound).coerceAtLeast(FloorPlanCollision.minHeightFor(dtype))
            applyDecorRectSafe(decor.id, cx, topBound, thickness, newH, isResizeAction = true, newRotation = 90)
        }
    }

    fun addDecor(type: FloorDecorType, label: String = "") {
        val current = latestPlan
        val rawItem = FloorPlanDecorItem.create(type, label)
        val cx = (current.canvasW - rawItem.w) / 2f + ((current.decors.size % 4) * 20f)
        val cy = (current.canvasH - rawItem.h) / 2f + ((current.decors.size % 3) * 20f)

        val resolved = if (type.isOverlayNonBlocking) {
            ZoneFloorPlan2D.snap(cx, snapToGrid).coerceIn(0f, (current.canvasW - rawItem.w).coerceAtLeast(0f)) to
                ZoneFloorPlan2D.snap(cy, snapToGrid).coerceIn(0f, (current.canvasH - rawItem.h).coerceAtLeast(0f))
        } else {
            val obstacles = FloorPlanCollision.obstaclesForDecor(current, type, excludeDecorId = rawItem.id)
            FloorPlanCollision.findNearestFreePosition(
                desiredX = cx,
                desiredY = cy,
                w = rawItem.w,
                h = rawItem.h,
                canvasW = current.canvasW,
                canvasH = current.canvasH,
                obstacles = obstacles,
                gap = FloorPlanCollision.DECOR_GAP,
                snapEnabled = snapToGrid
            )
        }

        if (resolved == null) {
            onShowFlash("HẾT CHỖ TRỐNG", "Mặt bằng đã kín chỗ để thêm '${type.shortLabel}'. Hãy thu gọn hoặc dời bớt bàn.")
            return
        }
        val placed = rawItem.copy(x = resolved.first, y = resolved.second)
        onPlanChange(current.copy(decors = current.decors + placed))
        selectedDecorId = placed.id
        selectedTableId = null
    }

    val canvasBg = if (isDark) Color(0xFF1A2027) else Color(0xFFF5F3EC)
    val gridLineColor = if (isDark) Color.White.copy(alpha = 0.06f) else Color(0xFF78716C).copy(alpha = 0.14f)
    val borderCol = if (isDesignMode) PosColors.Blue.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outlineVariant

    Column(modifier = modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // 1. Thanh công cụ gọn trên đầu mặt bằng
        if (isDesignMode) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = PosColors.BlueBg,
                border = BorderStroke(1.dp, PosColors.Blue.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll().padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FloorDecorType.entries.forEach { dType ->
                        Surface(
                            onClick = {
                                if (dType == FloorDecorType.LABEL) showAddLabelDialog = true
                                else addDecor(dType)
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, PosColors.Blue.copy(alpha = 0.35f)),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(dType.icon, fontSize = 12.sp)
                                Text(
                                    text = "+ ${dType.shortLabel}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PosColors.Blue,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    VerticalDivider(modifier = Modifier.height(18.dp))

                    Surface(
                        onClick = { snapToGrid = !snapToGrid },
                        shape = RoundedCornerShape(8.dp),
                        color = if (snapToGrid) PosColors.Emerald else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, if (snapToGrid) PosColors.Emerald else MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.height(30.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Default.GridView, contentDescription = null, tint = if (snapToGrid) Color.White else PosColors.TextSecondary, modifier = Modifier.size(14.dp))
                            Text(
                                text = "Bắt lưới",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (snapToGrid) Color.White else PosColors.TextSecondary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    Surface(
                        onClick = {
                            onPlanChange(FloorPlanCollision.separateAllOverlaps(latestPlan, snapToGrid))
                            onShowFlash("ĐÃ TÁCH ĐÈ", "Đã tự động tách các bàn và vật cản không đè lên nhau.")
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, PosColors.Emerald.copy(alpha = 0.45f)),
                        modifier = Modifier.height(30.dp)
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Tách chồng đè", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PosColors.EmeraldDark, maxLines = 1, softWrap = false)
                        }
                    }

                    Surface(
                        onClick = {
                            onPlanChange(ZoneFloorPlan2D.mergeWithTables(plan.zoneKey, tables, plan, forceAutoArrange = true))
                            onShowFlash("ĐÃ XẾP GỌN", "Đã xếp lại bàn gọn gàng quanh cây xanh, hàng rào và lối đi.")
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.height(30.dp)
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Xếp gọn", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, softWrap = false)
                        }
                    }

                    if (plan.decors.isNotEmpty()) {
                        Surface(
                            onClick = {
                                onPlanChange(plan.copy(decors = emptyList()))
                                selectedDecorId = null
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = PosColors.RoseBg,
                            border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.4f)),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Row(modifier = Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("Xóa cảnh (${plan.decors.size})", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PosColors.Rose, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f).smartphoneHorizontalScroll(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val emptyCol = ThemePreferences.tableStatusColor(isDangThue = false, daChotTinhTien = 0, isDatTruoc = false)
                    val busyCol = ThemePreferences.tableStatusColor(isDangThue = true, daChotTinhTien = 0, isDatTruoc = false)
                    val pendingCol = ThemePreferences.tableStatusColor(isDangThue = true, daChotTinhTien = 1, isDatTruoc = false)
                    val bookCol = ThemePreferences.tableStatusColor(isDangThue = false, daChotTinhTien = 0, isDatTruoc = true)
                    LegendDot("Trống", emptyCol)
                    LegendDot("Có khách", busyCol)
                    LegendDot("Chờ thu", pendingCol)
                    LegendDot("Đặt trước", bookCol)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    SmallZoomButton("−") { zoomFactor = (zoomFactor - 0.15f).coerceAtLeast(0.75f) }
                    Text(
                        text = "${(zoomFactor * 100).roundToInt()}%",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = PosColors.TextSecondary,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.clickable { zoomFactor = 1f }.padding(horizontal = 3.dp)
                    )
                    SmallZoomButton("+") { zoomFactor = (zoomFactor + 0.15f).coerceAtMost(2.0f) }
                }
            }
        }

        // 2. Thanh chỉnh nhanh phần tử đang chọn (bổ sung nút kéo dài 1 chạm cho lối đi, hàng rào, vách, dải cây)
        if (isDesignMode && selectedTablePos != null) {
            val selSan = tableMap[selectedTablePos.idBan]
            Surface(
                shape = RoundedCornerShape(9.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, PosColors.Blue.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll().padding(horizontal = 8.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = selSan?.tenBan ?: "Bàn",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = PosColors.Blue,
                        maxLines = 1,
                        softWrap = false
                    )
                    if (selSan != null && onTableEdit != null) {
                        MiniActionChip("Sửa info", PosColors.Blue) { onTableEdit(selSan) }
                    }
                    VerticalDivider(modifier = Modifier.height(16.dp))
                    FloorTableShape.entries.forEach { sh ->
                        val active = selectedTablePos.resolvedShape == sh
                        MiniActionChip(
                            label = sh.label,
                            color = if (active) PosColors.Emerald else PosColors.Slate,
                            filled = active
                        ) {
                            applyTableRectSafe(
                                idBan = selectedTablePos.idBan,
                                desiredX = selectedTablePos.x,
                                desiredY = selectedTablePos.y,
                                desiredW = sh.defaultW,
                                desiredH = sh.defaultH,
                                isResizeAction = false,
                                newShape = sh.code
                            )
                        }
                    }
                    VerticalDivider(modifier = Modifier.height(16.dp))
                    MiniActionChip("Xoay 90°", PosColors.Blue) {
                        applyTableRectSafe(
                            idBan = selectedTablePos.idBan,
                            desiredX = selectedTablePos.x,
                            desiredY = selectedTablePos.y,
                            desiredW = selectedTablePos.h,
                            desiredH = selectedTablePos.w,
                            isResizeAction = false,
                            newRotation = (selectedTablePos.rotationDeg + 90) % 180
                        )
                    }
                    MiniActionChip("W−", PosColors.Slate) {
                        applyTableRectSafe(selectedTablePos.idBan, selectedTablePos.x, selectedTablePos.y, selectedTablePos.w - 16f, selectedTablePos.h, true)
                    }
                    MiniActionChip("W+", PosColors.Slate) {
                        applyTableRectSafe(selectedTablePos.idBan, selectedTablePos.x, selectedTablePos.y, selectedTablePos.w + 16f, selectedTablePos.h, true)
                    }
                    MiniActionChip("H−", PosColors.Slate) {
                        applyTableRectSafe(selectedTablePos.idBan, selectedTablePos.x, selectedTablePos.y, selectedTablePos.w, selectedTablePos.h - 16f, true)
                    }
                    MiniActionChip("H+", PosColors.Slate) {
                        applyTableRectSafe(selectedTablePos.idBan, selectedTablePos.x, selectedTablePos.y, selectedTablePos.w, selectedTablePos.h + 16f, true)
                    }
                }
            }
        } else if (isDesignMode && selectedDecor != null) {
            val dType = selectedDecor.resolvedType
            Surface(
                shape = RoundedCornerShape(9.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, PosColors.Emerald.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll().padding(horizontal = 8.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${dType.icon} ${selectedDecor.label.ifBlank { dType.shortLabel }}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = PosColors.EmeraldDark,
                        maxLines = 1,
                        softWrap = false
                    )
                    Text(
                        text = "Kéo chấm xanh để co giãn",
                        fontSize = 10.5.sp,
                        color = PosColors.TextMuted,
                        maxLines = 1,
                        softWrap = false
                    )
                    if (dType.isStretchableLinear) {
                        VerticalDivider(modifier = Modifier.height(16.dp))
                        MiniActionChip("↔ Dài ngang", PosColors.Blue) { stretchLinearDecor(selectedDecor, horizontal = true) }
                        MiniActionChip("↕ Dài dọc", PosColors.Blue) { stretchLinearDecor(selectedDecor, horizontal = false) }
                    }
                    VerticalDivider(modifier = Modifier.height(16.dp))
                    MiniActionChip("Đổi nhãn", PosColors.Blue) { editingDecorLabelItem = selectedDecor }
                    MiniActionChip("Xoay 90°", PosColors.Blue) {
                        applyDecorRectSafe(
                            selectedDecor.id,
                            selectedDecor.x,
                            selectedDecor.y,
                            selectedDecor.h,
                            selectedDecor.w,
                            isResizeAction = false,
                            newRotation = (selectedDecor.rotationDeg + 90) % 180
                        )
                    }
                    MiniActionChip("Nhân bản", PosColors.Emerald) {
                        val current = latestPlan
                        val copy = FloorPlanDecorItem.create(
                            dType,
                            selectedDecor.label,
                            x = selectedDecor.x + 24f,
                            y = selectedDecor.y + 24f
                        ).copy(w = selectedDecor.w, h = selectedDecor.h, rotationDeg = selectedDecor.rotationDeg)
                        val obs = FloorPlanCollision.obstaclesForDecor(current, dType, excludeDecorId = copy.id)
                        val free = if (dType.isOverlayNonBlocking) {
                            copy.x.coerceIn(0f, (current.canvasW - copy.w).coerceAtLeast(0f)) to
                                copy.y.coerceIn(0f, (current.canvasH - copy.h).coerceAtLeast(0f))
                        } else {
                            FloorPlanCollision.findNearestFreePosition(
                                copy.x, copy.y, copy.w, copy.h, current.canvasW, current.canvasH,
                                obstacles = obs, gap = FloorPlanCollision.DECOR_GAP, snapEnabled = snapToGrid
                            )
                        }
                        if (free != null) {
                            val placed = copy.copy(x = free.first, y = free.second)
                            onPlanChange(current.copy(decors = current.decors + placed))
                            selectedDecorId = placed.id
                        } else {
                            onShowFlash("CHẬT CHỖ", "Không tìm thấy chỗ trống để nhân bản!")
                        }
                    }
                    MiniActionChip("Xóa", PosColors.Rose, filled = true) {
                        onPlanChange(plan.copy(decors = plan.decors.filterNot { it.id == selectedDecor.id }))
                        selectedDecorId = null
                    }
                }
            }
        }

        // 3. Khung Canvas mặt bằng 2D có cuộn ngang/dọc & tay kéo cạnh co giãn trực tiếp
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .border(BorderStroke(if (isDesignMode) 1.5.dp else 1.dp, borderCol), RoundedCornerShape(12.dp))
                .background(canvasBg)
        ) {
            val density = LocalDensity.current
            val baseScale = if (maxWidth > 0.dp && maxHeight > 0.dp) {
                val fitW = (maxWidth.value / plan.canvasW)
                val fitH = (maxHeight.value / plan.canvasH)
                maxOf(minOf(fitW, fitH), 0.72f)
            } else 1f
            val effectiveScale = (baseScale * zoomFactor).coerceIn(0.65f, 2.2f)
            val boardWidthDp = (plan.canvasW * effectiveScale).dp
            val boardHeightDp = (plan.canvasH * effectiveScale).dp
            val scalePxPerUnit = with(density) { effectiveScale.dp.toPx() }

            val hScroll = rememberScrollState()
            val vScroll = rememberScrollState()

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .horizontalScroll(hScroll, enabled = !isDesignMode || zoomFactor > 1.05f)
                    .verticalScroll(vScroll, enabled = !isDesignMode || zoomFactor > 1.05f),
                contentAlignment = Alignment.TopCenter
            ) {
                Box(
                    modifier = Modifier
                        .size(width = boardWidthDp, height = boardHeightDp)
                        .pointerInput(isDesignMode) {
                            if (isDesignMode) {
                                detectTapGestures(onTap = {
                                    selectedTableId = null
                                    selectedDecorId = null
                                })
                            }
                        }
                ) {
                    // Nền lưới mặt bằng nhẹ nhàng khi Sửa sơ đồ
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        if (isDesignMode) {
                            val step = ZoneFloorPlan2D.SNAP_GRID * scalePxPerUnit
                            var gx = step
                            while (gx < size.width) {
                                drawLine(gridLineColor, Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 1f)
                                gx += step
                            }
                            var gy = step
                            while (gy < size.height) {
                                drawLine(gridLineColor, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1f)
                                gy += step
                            }
                        }
                    }

                    // Lớp 1: Vật trang trí / lối đi / cây xanh / hàng rào
                    plan.decors.forEach { decor ->
                        key(decor.id) {
                            val dType = decor.resolvedType
                            var previewRect by remember(decor.id) { mutableStateOf<FloorRect?>(null) }
                            var isCollidingNow by remember(decor.id) { mutableStateOf(false) }
                            val isSelected = isDesignMode && selectedDecorId == decor.id
                            val activeRect = previewRect ?: FloorRect(decor.x, decor.y, decor.w, decor.h)

                            val pxX = (activeRect.x * scalePxPerUnit).roundToInt()
                            val pxY = (activeRect.y * scalePxPerUnit).roundToInt()
                            val itemW = (activeRect.w * effectiveScale).dp
                            val itemH = (activeRect.h * effectiveScale).dp

                            val obstacles by rememberUpdatedState(
                                FloorPlanCollision.obstaclesForDecor(latestPlan, dType, decor.id)
                            )

                            Box(
                                modifier = Modifier
                                    .offset { IntOffset(pxX, pxY) }
                                    .size(width = itemW, height = itemH)
                                    .zIndex(if (isSelected) 22f else 1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .then(
                                            if (isDesignMode) {
                                                Modifier
                                                    .pointerInput(decor.id, isDesignMode) {
                                                        detectTapGestures(onTap = {
                                                            selectedDecorId = decor.id
                                                            selectedTableId = null
                                                        })
                                                    }
                                                    .pointerInput(decor.id, isDesignMode, snapToGrid, scalePxPerUnit) {
                                                        var startRect = FloorRect(decor.x, decor.y, decor.w, decor.h)
                                                        var accDelta = Offset.Zero
                                                        detectDragGestures(
                                                            onDragStart = {
                                                                selectedDecorId = decor.id
                                                                selectedTableId = null
                                                                val latestD = latestPlan.decors.firstOrNull { it.id == decor.id } ?: decor
                                                                startRect = FloorRect(latestD.x, latestD.y, latestD.w, latestD.h)
                                                                accDelta = Offset.Zero
                                                            },
                                                            onDrag = { change, amount ->
                                                                change.consume()
                                                                accDelta += amount
                                                                val nx = (startRect.x + accDelta.x / scalePxPerUnit).coerceIn(0f, (latestPlan.canvasW - startRect.w).coerceAtLeast(0f))
                                                                val ny = (startRect.y + accDelta.y / scalePxPerUnit).coerceIn(0f, (latestPlan.canvasH - startRect.h).coerceAtLeast(0f))
                                                                val trial = FloorRect(nx, ny, startRect.w, startRect.h)
                                                                previewRect = trial
                                                                isCollidingNow = !dType.isOverlayNonBlocking && FloorPlanCollision.hasCollision(trial, obstacles, FloorPlanCollision.DECOR_GAP)
                                                            },
                                                            onDragEnd = {
                                                                val final = previewRect ?: startRect
                                                                previewRect = null
                                                                isCollidingNow = false
                                                                applyDecorRectSafe(decor.id, final.x, final.y, final.w, final.h, isResizeAction = false)
                                                            },
                                                            onDragCancel = {
                                                                previewRect = null
                                                                isCollidingNow = false
                                                            }
                                                        )
                                                    }
                                            } else Modifier
                                        )
                                ) {
                                    DecorShapeNode(
                                        decor = decor,
                                        isSelected = isSelected,
                                        isColliding = isCollidingNow,
                                        isDark = isDark
                                    )
                                }

                                // Tay nắm kéo dài / co giãn trực tiếp ở 4 cạnh khi đang chọn
                                if (isSelected) {
                                    val minW = FloorPlanCollision.minWidthFor(dType)
                                    val minH = FloorPlanCollision.minHeightFor(dType)
                                    val maxW = FloorPlanCollision.maxWidthFor(dType, plan.canvasW)
                                    val maxH = FloorPlanCollision.maxHeightFor(dType, plan.canvasH)

                                    fun commitResizeEdge(edge: ResizeEdge, dxUnits: Float, dyUnits: Float, startR: FloorRect): FloorRect {
                                        val raw = when (edge) {
                                            ResizeEdge.RIGHT -> FloorRect(startR.x, startR.y, ZoneFloorPlan2D.snap(startR.w + dxUnits, snapToGrid), startR.h)
                                            ResizeEdge.LEFT -> {
                                                val newX = ZoneFloorPlan2D.snap(startR.x + dxUnits, snapToGrid)
                                                val newW = startR.right - newX
                                                FloorRect(newX, startR.y, newW, startR.h)
                                            }
                                            ResizeEdge.BOTTOM -> FloorRect(startR.x, startR.y, startR.w, ZoneFloorPlan2D.snap(startR.h + dyUnits, snapToGrid))
                                            ResizeEdge.TOP -> {
                                                val newY = ZoneFloorPlan2D.snap(startR.y + dyUnits, snapToGrid)
                                                val newH = startR.bottom - newY
                                                FloorRect(startR.x, newY, startR.w, newH)
                                            }
                                        }
                                        return if (dType.isOverlayNonBlocking) {
                                            val cw = raw.w.coerceIn(minW, maxW)
                                            val ch = raw.h.coerceIn(minH, maxH)
                                            FloorRect(
                                                raw.x.coerceIn(0f, (latestPlan.canvasW - cw).coerceAtLeast(0f)),
                                                raw.y.coerceIn(0f, (latestPlan.canvasH - ch).coerceAtLeast(0f)),
                                                cw, ch
                                            )
                                        } else {
                                            FloorPlanCollision.clampResizeRect(
                                                original = startR,
                                                candidate = raw,
                                                minW = minW,
                                                minH = minH,
                                                maxW = maxW,
                                                maxH = maxH,
                                                canvasW = latestPlan.canvasW,
                                                canvasH = latestPlan.canvasH,
                                                obstacles = obstacles,
                                                gap = FloorPlanCollision.DECOR_GAP
                                            )
                                        }
                                    }

                                    ResizeEdgeHandle(
                                        alignment = Alignment.CenterEnd,
                                        color = PosColors.Blue,
                                        keySeed = "${decor.id}_R_$snapToGrid",
                                        scalePxPerUnit = scalePxPerUnit,
                                        onStart = {
                                            val d = latestPlan.decors.firstOrNull { it.id == decor.id } ?: decor
                                            FloorRect(d.x, d.y, d.w, d.h)
                                        },
                                        onUpdate = { s, dx, dy ->
                                            val next = commitResizeEdge(ResizeEdge.RIGHT, dx, dy, s)
                                            previewRect = next
                                        },
                                        onFinish = {
                                            val f = previewRect
                                            previewRect = null
                                            if (f != null) applyDecorRectSafe(decor.id, f.x, f.y, f.w, f.h, isResizeAction = true)
                                        }
                                    )
                                    ResizeEdgeHandle(
                                        alignment = Alignment.CenterStart,
                                        color = PosColors.Blue,
                                        keySeed = "${decor.id}_L_$snapToGrid",
                                        scalePxPerUnit = scalePxPerUnit,
                                        onStart = {
                                            val d = latestPlan.decors.firstOrNull { it.id == decor.id } ?: decor
                                            FloorRect(d.x, d.y, d.w, d.h)
                                        },
                                        onUpdate = { s, dx, dy -> previewRect = commitResizeEdge(ResizeEdge.LEFT, dx, dy, s) },
                                        onFinish = {
                                            val f = previewRect
                                            previewRect = null
                                            if (f != null) applyDecorRectSafe(decor.id, f.x, f.y, f.w, f.h, isResizeAction = true)
                                        }
                                    )
                                    ResizeEdgeHandle(
                                        alignment = Alignment.BottomCenter,
                                        color = PosColors.Blue,
                                        keySeed = "${decor.id}_B_$snapToGrid",
                                        scalePxPerUnit = scalePxPerUnit,
                                        onStart = {
                                            val d = latestPlan.decors.firstOrNull { it.id == decor.id } ?: decor
                                            FloorRect(d.x, d.y, d.w, d.h)
                                        },
                                        onUpdate = { s, dx, dy -> previewRect = commitResizeEdge(ResizeEdge.BOTTOM, dx, dy, s) },
                                        onFinish = {
                                            val f = previewRect
                                            previewRect = null
                                            if (f != null) applyDecorRectSafe(decor.id, f.x, f.y, f.w, f.h, isResizeAction = true)
                                        }
                                    )
                                    ResizeEdgeHandle(
                                        alignment = Alignment.TopCenter,
                                        color = PosColors.Blue,
                                        keySeed = "${decor.id}_T_$snapToGrid",
                                        scalePxPerUnit = scalePxPerUnit,
                                        onStart = {
                                            val d = latestPlan.decors.firstOrNull { it.id == decor.id } ?: decor
                                            FloorRect(d.x, d.y, d.w, d.h)
                                        },
                                        onUpdate = { s, dx, dy -> previewRect = commitResizeEdge(ResizeEdge.TOP, dx, dy, s) },
                                        onFinish = {
                                            val f = previewRect
                                            previewRect = null
                                            if (f != null) applyDecorRectSafe(decor.id, f.x, f.y, f.w, f.h, isResizeAction = true)
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // Lớp 2: Bàn / Sân
                    plan.tables.forEach { tPos ->
                        val san = tableMap[tPos.idBan] ?: return@forEach
                        key(tPos.idBan) {
                            var previewRect by remember(tPos.idBan) { mutableStateOf<FloorRect?>(null) }
                            var isCollidingNow by remember(tPos.idBan) { mutableStateOf(false) }
                            val isSelected = isDesignMode && selectedTableId == tPos.idBan
                            val activeRect = previewRect ?: FloorRect(tPos.x, tPos.y, tPos.w, tPos.h)

                            val pxX = (activeRect.x * scalePxPerUnit).roundToInt()
                            val pxY = (activeRect.y * scalePxPerUnit).roundToInt()
                            val itemW = (activeRect.w * effectiveScale).dp
                            val itemH = (activeRect.h * effectiveScale).dp

                            val obstacles by rememberUpdatedState(
                                FloorPlanCollision.obstaclesForTable(latestPlan, tPos.idBan)
                            )

                            Box(
                                modifier = Modifier
                                    .offset { IntOffset(pxX, pxY) }
                                    .size(width = itemW, height = itemH)
                                    .zIndex(if (isSelected) 32f else 10f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .pointerInput(tPos.idBan, isDesignMode, san) {
                                            detectTapGestures(
                                                onTap = {
                                                    if (isDesignMode) {
                                                        selectedTableId = tPos.idBan
                                                        selectedDecorId = null
                                                    } else {
                                                        onTableClick(san)
                                                    }
                                                },
                                                onLongPress = {
                                                    if (isDesignMode) {
                                                        selectedTableId = tPos.idBan
                                                        selectedDecorId = null
                                                    } else {
                                                        onTableEdit?.invoke(san)
                                                    }
                                                }
                                            )
                                        }
                                        .then(
                                            if (isDesignMode) {
                                                Modifier.pointerInput(tPos.idBan, isDesignMode, snapToGrid, scalePxPerUnit) {
                                                    var startRect = FloorRect(tPos.x, tPos.y, tPos.w, tPos.h)
                                                    var accDelta = Offset.Zero
                                                    detectDragGestures(
                                                        onDragStart = {
                                                            selectedTableId = tPos.idBan
                                                            selectedDecorId = null
                                                            val latestT = latestPlan.tables.firstOrNull { it.idBan == tPos.idBan } ?: tPos
                                                            startRect = FloorRect(latestT.x, latestT.y, latestT.w, latestT.h)
                                                            accDelta = Offset.Zero
                                                        },
                                                        onDrag = { change, amount ->
                                                            change.consume()
                                                            accDelta += amount
                                                            val nx = (startRect.x + accDelta.x / scalePxPerUnit).coerceIn(0f, (latestPlan.canvasW - startRect.w).coerceAtLeast(0f))
                                                            val ny = (startRect.y + accDelta.y / scalePxPerUnit).coerceIn(0f, (latestPlan.canvasH - startRect.h).coerceAtLeast(0f))
                                                            val trial = FloorRect(nx, ny, startRect.w, startRect.h)
                                                            previewRect = trial
                                                            isCollidingNow = FloorPlanCollision.hasCollision(trial, obstacles, FloorPlanCollision.TABLE_GAP)
                                                        },
                                                        onDragEnd = {
                                                            val final = previewRect ?: startRect
                                                            previewRect = null
                                                            isCollidingNow = false
                                                            applyTableRectSafe(tPos.idBan, final.x, final.y, final.w, final.h, isResizeAction = false)
                                                        },
                                                        onDragCancel = {
                                                            previewRect = null
                                                            isCollidingNow = false
                                                        }
                                                    )
                                                }
                                            } else Modifier
                                        )
                                ) {
                                    TableShapeNode(
                                        san = san,
                                        shape = tPos.resolvedShape,
                                        boxWidthDp = itemW.value,
                                        boxHeightDp = itemH.value,
                                        colorScheme = colorScheme,
                                        isSelected = isSelected,
                                        isColliding = isCollidingNow,
                                        isDark = isDark
                                    )
                                }

                                // Tay nắm góc phải dưới để co giãn bàn trực tiếp (tự chặn chồng đè)
                                if (isSelected) {
                                    ResizeEdgeHandle(
                                        alignment = Alignment.BottomEnd,
                                        color = PosColors.Blue,
                                        keySeed = "T_${tPos.idBan}_SE_$snapToGrid",
                                        scalePxPerUnit = scalePxPerUnit,
                                        onStart = {
                                            val cur = latestPlan.tables.firstOrNull { it.idBan == tPos.idBan } ?: tPos
                                            FloorRect(cur.x, cur.y, cur.w, cur.h)
                                        },
                                        onUpdate = { s, dx, dy ->
                                            val raw = FloorRect(
                                                s.x, s.y,
                                                ZoneFloorPlan2D.snap(s.w + dx, snapToGrid),
                                                ZoneFloorPlan2D.snap(s.h + dy, snapToGrid)
                                            )
                                            previewRect = FloorPlanCollision.clampResizeRect(
                                                original = s,
                                                candidate = raw,
                                                minW = 58f,
                                                minH = 52f,
                                                maxW = 320f,
                                                maxH = 240f,
                                                canvasW = latestPlan.canvasW,
                                                canvasH = latestPlan.canvasH,
                                                obstacles = obstacles,
                                                gap = FloorPlanCollision.TABLE_GAP
                                            )
                                        },
                                        onFinish = {
                                            val f = previewRect
                                            previewRect = null
                                            if (f != null) applyTableRectSafe(tPos.idBan, f.x, f.y, f.w, f.h, isResizeAction = true)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddLabelDialog || editingDecorLabelItem != null) {
        val editing = editingDecorLabelItem
        var txt by remember(editing?.id) { mutableStateOf(editing?.label.orEmpty()) }
        AlertDialog(
            onDismissRequest = {
                showAddLabelDialog = false
                editingDecorLabelItem = null
            },
            title = { Text(if (editing == null) "Thêm nhãn khu vực" else "Đổi nhãn vật trang trí", fontWeight = FontWeight.Bold, fontSize = 15.sp) },
            text = {
                OutlinedTextField(
                    value = txt,
                    onValueChange = { txt = it },
                    label = { Text("Nội dung nhãn") },
                    placeholder = { Text("VD: Sân vườn, Giếng trời, Bếp...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val clean = txt.trim()
                    if (editing == null) {
                        if (clean.isNotEmpty()) addDecor(FloorDecorType.LABEL, clean)
                    } else {
                        applyDecorRectSafe(
                            editing.id, editing.x, editing.y, editing.w, editing.h,
                            isResizeAction = true,
                            newLabel = clean.ifBlank { editing.resolvedType.shortLabel }
                        )
                    }
                    showAddLabelDialog = false
                    editingDecorLabelItem = null
                }) { Text("Lưu", maxLines = 1, softWrap = false) }
            },
            dismissButton = {
                TextButton(onClick = {
                    showAddLabelDialog = false
                    editingDecorLabelItem = null
                }) { Text("Hủy", maxLines = 1, softWrap = false) }
            }
        )
    }
}

@Composable
private fun BoxScope.ResizeEdgeHandle(
    alignment: Alignment,
    color: Color,
    keySeed: String,
    scalePxPerUnit: Float,
    onStart: () -> FloorRect,
    onUpdate: (startRect: FloorRect, dxUnits: Float, dyUnits: Float) -> Unit,
    onFinish: () -> Unit
) {
    val latestOnStart by rememberUpdatedState(onStart)
    val latestOnUpdate by rememberUpdatedState(onUpdate)
    val latestOnFinish by rememberUpdatedState(onFinish)

    Box(
        modifier = Modifier
            .align(alignment)
            .size(18.dp)
            .clip(CircleShape)
            .background(Color.White)
            .border(BorderStroke(2.dp, color), CircleShape)
            .pointerInput(keySeed, scalePxPerUnit) {
                var startRect = FloorRect(0f, 0f, 40f, 40f)
                var totalDelta = Offset.Zero
                detectDragGestures(
                    onDragStart = {
                        startRect = latestOnStart()
                        totalDelta = Offset.Zero
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        totalDelta += amount
                        latestOnUpdate(startRect, totalDelta.x / scalePxPerUnit, totalDelta.y / scalePxPerUnit)
                    },
                    onDragEnd = { latestOnFinish() },
                    onDragCancel = { latestOnFinish() }
                )
            }
    )
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(color))
        Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = PosColors.TextSecondary, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun SmallZoomButton(text: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.size(24.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(text, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun MiniActionChip(label: String, color: Color, filled: Boolean = false, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(7.dp),
        color = if (filled) color else color.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.4f)),
        modifier = Modifier.height(26.dp)
    ) {
        Box(modifier = Modifier.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (filled) Color.White else color,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun TableShapeNode(
    san: SanModel,
    shape: FloorTableShape,
    boxWidthDp: Float,
    boxHeightDp: Float,
    colorScheme: TableStatusColorScheme,
    isSelected: Boolean,
    isColliding: Boolean,
    isDark: Boolean
) {
    val isDangThue = san.tinhTrang == TinhTrangSan.DANG_THUE
    val isDatTruoc = san.tinhTrang == TinhTrangSan.DAT_TRUOC
    val baseColor = ThemePreferences.tableStatusColor(isDangThue, san.daChotTinhTien, isDatTruoc)
    val fillAlpha = when {
        colorScheme == TableStatusColorScheme.VIVID && isDangThue -> 0.18f
        colorScheme == TableStatusColorScheme.VIVID -> 0.13f
        isDangThue -> 0.16f
        isDatTruoc -> 0.15f
        else -> 0.08f
    }
    val tableFill = if (isDark) baseColor.copy(alpha = fillAlpha + 0.10f) else Color.White.copy(alpha = 0.94f)
    val surfaceTint = if (isColliding) PosColors.Rose.copy(alpha = 0.25f) else baseColor.copy(alpha = fillAlpha)
    val strokeCol = when {
        isColliding -> PosColors.Rose
        isSelected -> PosColors.Blue
        else -> baseColor
    }
    val chairCol = baseColor.copy(alpha = if (isDark) 0.58f else 0.42f)

    val cornerTimeText = when {
        isDangThue -> compactMapDuration(san.thoiGianDaChoi).ifBlank { san.tgBatDau }
        isDatTruoc -> san.tgBatDau
        else -> ""
    }

    val isVertical = boxHeightDp > boxWidthDp * 1.05f
    val padHDp = when (shape) {
        FloorTableShape.ROUND -> (boxWidthDp * 0.18f).coerceIn(6f, 20f)
        FloorTableShape.RECT -> if (isVertical) (boxWidthDp * 0.17f).coerceIn(6f, 16f) else (boxWidthDp * 0.09f).coerceIn(5f, 10f)
        FloorTableShape.SQUARE -> (boxWidthDp * 0.13f).coerceIn(6f, 12f)
        FloorTableShape.BIDA, FloorTableShape.COURT -> 5f
    }
    val padVDp = when (shape) {
        FloorTableShape.ROUND -> (boxHeightDp * 0.18f).coerceIn(6f, 20f)
        FloorTableShape.RECT -> if (isVertical) (boxHeightDp * 0.08f).coerceIn(5f, 10f) else (boxHeightDp * 0.16f).coerceIn(6f, 16f)
        FloorTableShape.SQUARE -> (boxHeightDp * 0.13f).coerceIn(6f, 12f)
        FloorTableShape.BIDA, FloorTableShape.COURT -> 5f
    }
    val innerW = (boxWidthDp - padHDp * 2f).coerceAtLeast(24f)
    val innerH = (boxHeightDp - padVDp * 2f).coerceAtLeast(22f)
    val nameText = san.tenBan.trim()
    val hasSecondaryLines = (cornerTimeText.isNotBlank() && innerH >= 38f) || (isDangThue && san.tongTienTamTinh > 0L && innerH >= 34f)
    val maxLinesAllowed = when {
        isVertical && innerH >= 58f -> 3
        innerH >= 40f -> 2
        else -> 1
    }
    val longestWordLen = nameText.split(Regex("""\s+""")).maxOfOrNull { it.length } ?: nameText.length
    // Tự động tính cỡ chữ để tên bàn dài vẫn hiển thị trọn vẹn kể cả khi xoay dọc hoặc thu nhỏ
    val computedNameSp = remember(nameText, innerW, innerH, maxLinesAllowed, hasSecondaryLines) {
        val avgCharWidthRatio = 0.57f
        val reservedH = if (hasSecondaryLines) (innerH * 0.34f).coerceAtMost(24f) else 0f
        val availH = (innerH - reservedH).coerceAtLeast(12f)
        val candidates = listOf(12f, 11f, 10f, 9.2f, 8.4f, 7.6f, 6.8f)
        candidates.firstOrNull { sp ->
            val charW = sp * avgCharWidthRatio
            val charsPerLine = (innerW / charW).coerceAtLeast(1f)
            val fitsLongestWord = longestWordLen <= charsPerLine + 0.3f
            val estLines = if (nameText.length <= charsPerLine) 1 else ((nameText.length / charsPerLine) + 0.7f).toInt()
            val fitsHeight = (estLines.coerceAtMost(maxLinesAllowed) * sp * 1.15f) <= availH + 2f
            fitsLongestWord && estLines <= maxLinesAllowed && fitsHeight
        } ?: 6.8f
    }
    val metaFontSp = (computedNameSp - 1.5f).coerceIn(6.5f, 9f)
    val showTimeLine = cornerTimeText.isNotBlank() && innerH >= 36f
    val showAmountLine = isDangThue && san.tongTienTamTinh > 0L && innerH >= 32f

    Box(modifier = Modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val vert = h > w * 1.05f
            when (shape) {
                FloorTableShape.ROUND -> {
                    val r = (minOf(w, h) * 0.36f)
                    val cx = w / 2f
                    val cy = h / 2f
                    val chairR = r * 0.24f
                    val dist = r + chairR * 0.72f
                    listOf(0.0, PI / 2, PI, 3 * PI / 2).forEach { ang ->
                        drawCircle(
                            chairCol,
                            radius = chairR,
                            center = Offset(cx + (cos(ang) * dist).toFloat(), cy + (sin(ang) * dist).toFloat())
                        )
                    }
                    drawCircle(tableFill, radius = r, center = Offset(cx, cy))
                    drawCircle(surfaceTint, radius = r, center = Offset(cx, cy))
                    drawCircle(strokeCol, radius = r, center = Offset(cx, cy), style = Stroke(width = if (isSelected || isColliding) 3.5f else 2.2f))
                }
                FloorTableShape.SQUARE, FloorTableShape.RECT -> {
                    val padX = if (shape == FloorTableShape.RECT && vert) w * 0.16f else if (shape == FloorTableShape.RECT) w * 0.08f else w * 0.12f
                    val padY = if (shape == FloorTableShape.RECT && vert) h * 0.08f else if (shape == FloorTableShape.RECT) h * 0.15f else h * 0.13f
                    val bw = w - padX * 2f
                    val bh = h - padY * 2f
                    val cr = CornerRadius(10f, 10f)
                    if (shape == FloorTableShape.RECT && vert) {
                        // Bàn chữ nhật xoay dọc: 3 ghế ở hai cạnh dài Trái & Phải
                        val chH = bh * 0.18f
                        val chW = padX * 0.62f
                        for (i in 0 until 3) {
                            val frac = (i + 1f) / 4f
                            val cy = padY + bh * frac - chH / 2f
                            drawRoundRect(chairCol, Offset(2f, cy), Size(chW, chH), CornerRadius(5f, 5f))
                            drawRoundRect(chairCol, Offset(w - chW - 2f, cy), Size(chW, chH), CornerRadius(5f, 5f))
                        }
                    } else {
                        val chairsPerSide = if (shape == FloorTableShape.RECT) 3 else 1
                        val cw = if (shape == FloorTableShape.RECT) bw * 0.18f else bw * 0.34f
                        val ch = padY * 0.62f
                        for (i in 0 until chairsPerSide) {
                            val frac = (i + 1f) / (chairsPerSide + 1f)
                            val cx = padX + bw * frac - cw / 2f
                            drawRoundRect(chairCol, Offset(cx, 2f), Size(cw, ch), CornerRadius(5f, 5f))
                            drawRoundRect(chairCol, Offset(cx, h - ch - 2f), Size(cw, ch), CornerRadius(5f, 5f))
                        }
                        if (shape == FloorTableShape.SQUARE) {
                            val sw = padX * 0.62f
                            val sh = bh * 0.42f
                            drawRoundRect(chairCol, Offset(2f, padY + (bh - sh) / 2f), Size(sw, sh), CornerRadius(5f, 5f))
                            drawRoundRect(chairCol, Offset(w - sw - 2f, padY + (bh - sh) / 2f), Size(sw, sh), CornerRadius(5f, 5f))
                        }
                    }
                    drawRoundRect(tableFill, Offset(padX, padY), Size(bw, bh), cr)
                    drawRoundRect(surfaceTint, Offset(padX, padY), Size(bw, bh), cr)
                    drawRoundRect(strokeCol, Offset(padX, padY), Size(bw, bh), cr, style = Stroke(width = if (isSelected || isColliding) 3.5f else 2.2f))
                }
                FloorTableShape.BIDA -> {
                    // Đồng bộ 100% màu nền theo trạng thái thực tế của bàn (Trống: Trắng/Xám như Sân Cầu Lông; Đang mở: Xanh Emerald; Chờ thu: Cam; Đặt trước: Vàng cam)
                    // Tuyệt đối không tô màu nỉ xanh lá khi bàn đang TRỐNG để tránh nhìn nhầm là bàn đã mở!
                    val railCol = when {
                        isColliding -> PosColors.Rose
                        isDangThue && san.daChotTinhTien == 0 -> Color(0xFF713F12)
                        else -> baseColor.copy(alpha = if (isDark) 0.48f else 0.36f)
                    }
                    val pocketCol = if (isDangThue || isDatTruoc) {
                        Color(0xFF1F2937)
                    } else {
                        baseColor.copy(alpha = if (isDark) 0.72f else 0.58f)
                    }
                    drawRoundRect(tableFill, Offset.Zero, size, CornerRadius(12f, 12f))
                    drawRoundRect(railCol, Offset.Zero, size, CornerRadius(12f, 12f))
                    drawRoundRect(tableFill, Offset(5f, 5f), Size(w - 10f, h - 10f), CornerRadius(8f, 8f))
                    drawRoundRect(surfaceTint, Offset(5f, 5f), Size(w - 10f, h - 10f), CornerRadius(8f, 8f))
                    val pr = (minOf(w, h) * 0.065f).coerceIn(3f, 6f)
                    val pockets = if (vert) {
                        listOf(
                            Offset(6f, 6f), Offset(w - 6f, 6f),
                            Offset(5f, h / 2f), Offset(w - 5f, h / 2f),
                            Offset(6f, h - 6f), Offset(w - 6f, h - 6f)
                        )
                    } else {
                        listOf(
                            Offset(6f, 6f), Offset(w / 2f, 5f), Offset(w - 6f, 6f),
                            Offset(6f, h - 6f), Offset(w / 2f, h - 5f), Offset(w - 6f, h - 6f)
                        )
                    }
                    pockets.forEach { drawCircle(pocketCol, pr, it) }
                    drawRoundRect(strokeCol, Offset(1.5f, 1.5f), Size(w - 3f, h - 3f), CornerRadius(12f, 12f), style = Stroke(width = if (isSelected || isColliding) 4f else 2.2f))
                }
                FloorTableShape.COURT -> {
                    drawRoundRect(tableFill, Offset.Zero, size, CornerRadius(8f, 8f))
                    drawRoundRect(surfaceTint, Offset.Zero, size, CornerRadius(8f, 8f))
                    val lineCol = baseColor.copy(alpha = 0.45f)
                    drawRect(lineCol, Offset(8f, 8f), Size(w - 16f, h - 16f), style = Stroke(1.5f))
                    if (vert) {
                        drawLine(lineCol, Offset(8f, h / 2f), Offset(w - 8f, h / 2f), strokeWidth = 1.5f)
                    } else {
                        drawLine(lineCol, Offset(w / 2f, 8f), Offset(w / 2f, h - 8f), strokeWidth = 1.5f)
                    }
                    drawRoundRect(strokeCol, Offset.Zero, size, CornerRadius(8f, 8f), style = Stroke(width = if (isSelected || isColliding) 3.5f else 2.2f))
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = padHDp.dp, vertical = padVDp.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (showTimeLine) {
                Text(
                    text = if (isDatTruoc) "📅$cornerTimeText" else "⏱$cornerTimeText",
                    fontSize = metaFontSp.sp,
                    lineHeight = (metaFontSp * 1.1f).sp,
                    fontWeight = FontWeight.Bold,
                    color = baseColor,
                    maxLines = 1,
                    softWrap = false
                )
            }
            Text(
                text = nameText,
                fontSize = computedNameSp.sp,
                lineHeight = (computedNameSp * 1.12f).sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (isDark) Color.White else Color(0xFF0F172A),
                textAlign = TextAlign.Center,
                maxLines = maxLinesAllowed,
                overflow = TextOverflow.Ellipsis
            )
            if (showAmountLine) {
                Text(
                    text = compactMoneyShort(san.tongTienTamTinh),
                    fontSize = metaFontSp.sp,
                    lineHeight = (metaFontSp * 1.1f).sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = baseColor,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun DecorShapeNode(
    decor: FloorPlanDecorItem,
    isSelected: Boolean,
    isColliding: Boolean,
    isDark: Boolean
) {
    val type = decor.resolvedType
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawDecorGraphic(type, isSelected, isColliding, isDark)
        }
        when (type) {
            FloorDecorType.COUNTER -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.padding(horizontal = 6.dp)
                ) {
                    Text(type.icon, fontSize = 11.sp)
                    Text(
                        text = decor.label.ifBlank { type.shortLabel },
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (isColliding) PosColors.Rose else Color(0xFF0369A1),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            FloorDecorType.DOOR -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.padding(horizontal = 4.dp)
                ) {
                    Text(type.icon, fontSize = 10.sp)
                    Text(
                        text = decor.label.ifBlank { "Cửa" },
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (isColliding) PosColors.Rose else Color(0xFF047857),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            FloorDecorType.LABEL -> {
                Text(
                    text = decor.label.ifBlank { type.shortLabel },
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isDark) Color.White.copy(alpha = 0.9f) else Color(0xFF1E293B),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            }
            FloorDecorType.WALKWAY -> {
                // Chỉ hiện nhãn nhỏ gọn khi người dùng đặt nhãn riêng khác mặc định "Lối đi"
                val customLbl = decor.label.trim()
                if (customLbl.isNotEmpty() && !customLbl.equals(type.shortLabel, ignoreCase = true)) {
                    Surface(
                        shape = RoundedCornerShape(5.dp),
                        color = (if (isDark) Color(0xFF1E293B) else Color.White).copy(alpha = 0.78f)
                    ) {
                        Text(
                            text = customLbl,
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isColliding) PosColors.Rose else Color(0xFF475569),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }
            }
            else -> Unit
        }
    }
}

private fun DrawScope.drawDecorGraphic(type: FloorDecorType, isSelected: Boolean, isColliding: Boolean, isDark: Boolean) {
    val w = size.width
    val h = size.height
    val selStroke = Stroke(width = 2.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f))

    when (type) {
        FloorDecorType.TREE -> {
            val r = minOf(w, h) * 0.40f
            val cx = w / 2f
            val cy = h / 2f
            // Đổ bóng nhẹ + vòng chậu đất nung mảnh bên ngoài
            drawCircle(Color(0xFF0F172A).copy(alpha = 0.14f), r * 1.12f, Offset(cx + 2.5f, cy + 3.5f))
            drawCircle(Color(0xFFB45309).copy(alpha = 0.55f), r * 1.06f, Offset(cx, cy), style = Stroke(2.2f))
            // Các tán lá hình cánh hoa scalloped như icon cây xanh
            val lobeR = r * 0.48f
            val lobeDist = r * 0.44f
            for (i in 0 until 6) {
                val ang = i * PI / 3.0
                val lx = cx + (cos(ang) * lobeDist).toFloat()
                val ly = cy + (sin(ang) * lobeDist).toFloat()
                drawCircle(if (i % 2 == 0) Color(0xFF15803D) else Color(0xFF16A34A), lobeR, Offset(lx, ly))
            }
            drawCircle(Color(0xFF22C55E), r * 0.56f, Offset(cx - r * 0.08f, cy - r * 0.08f))
            drawCircle(Color(0xFF86EFAC).copy(alpha = 0.85f), r * 0.28f, Offset(cx - r * 0.16f, cy - r * 0.16f))
            drawCircle(Color(0xFF78350F), r * 0.14f, Offset(cx, cy))
        }
        FloorDecorType.PLANTER_ROW -> {
            val isVert = h >= w
            // Chậu gỗ/gạch dài viền nâu đất + nền rêu xanh + các bụi cây xanh xen kẽ hoa nhỏ
            drawRoundRect(Color(0xFF0F172A).copy(alpha = 0.10f), Offset(2f, 2f), Size(w, h), CornerRadius(10f, 10f))
            drawRoundRect(Color(0xFFB45309), Offset.Zero, size, CornerRadius(10f, 10f))
            drawRoundRect(Color(0xFFDCFCE7), Offset(3.5f, 3.5f), Size((w - 7f).coerceAtLeast(4f), (h - 7f).coerceAtLeast(4f)), CornerRadius(7f, 7f))
            val minor = minOf(w, h).coerceAtLeast(18f)
            val major = maxOf(w, h)
            val steps = ((major / (minor * 0.85f)).roundToInt()).coerceAtLeast(2)
            for (i in 0 until steps) {
                val frac = (i + 0.5f) / steps
                val cx = if (isVert) w / 2f else w * frac
                val cy = if (isVert) h * frac else h / 2f
                val br = (minor * 0.36f).coerceAtLeast(6f)
                drawCircle(if (i % 2 == 0) Color(0xFF15803D) else Color(0xFF16A34A), br, Offset(cx, cy))
                drawCircle(Color(0xFF4ADE80).copy(alpha = 0.78f), br * 0.55f, Offset(cx - br * 0.16f, cy - br * 0.16f))
                if (i % 2 == 1) {
                    drawCircle(Color(0xFFFEF08A), br * 0.20f, Offset(cx + br * 0.25f, cy - br * 0.20f))
                } else if (i % 3 == 0) {
                    drawCircle(Color(0xFFFDA4AF), br * 0.18f, Offset(cx - br * 0.22f, cy + br * 0.24f))
                }
            }
        }
        FloorDecorType.FENCE -> {
            val isVert = h > w
            val railCol = Color(0xFF78350F)
            val picketCol = Color(0xFFD97706)
            val capCol = Color(0xFFFDE68A)
            if (isVert) {
                drawRoundRect(Color(0xFF92400E).copy(alpha = 0.18f), Offset.Zero, size, CornerRadius(4f, 4f))
                drawLine(railCol, Offset(w * 0.28f, 0f), Offset(w * 0.28f, h), strokeWidth = 3f)
                drawLine(railCol, Offset(w * 0.72f, 0f), Offset(w * 0.72f, h), strokeWidth = 3f)
                var y = 3f
                while (y < h - 3f) {
                    drawRoundRect(picketCol, Offset(2f, y), Size(w - 4f, 7f), CornerRadius(2f, 2f))
                    drawRect(capCol, Offset(4f, y + 1.5f), Size((w - 8f).coerceAtLeast(2f), 2f))
                    y += 16f
                }
            } else {
                drawRoundRect(Color(0xFF92400E).copy(alpha = 0.18f), Offset.Zero, size, CornerRadius(4f, 4f))
                drawLine(railCol, Offset(0f, h * 0.28f), Offset(w, h * 0.28f), strokeWidth = 3f)
                drawLine(railCol, Offset(0f, h * 0.72f), Offset(w, h * 0.72f), strokeWidth = 3f)
                var x = 3f
                while (x < w - 3f) {
                    drawRoundRect(picketCol, Offset(x, 2f), Size(7f, h - 4f), CornerRadius(2f, 2f))
                    drawRect(capCol, Offset(x + 1.5f, 4f), Size(2f, (h - 8f).coerceAtLeast(2f)))
                    x += 16f
                }
            }
        }
        FloorDecorType.WALL -> {
            // Họa tiết tường gạch (giống icon 🧱) với mạch vữa xen kẽ rõ nét
            val mortarCol = if (isDark) Color(0xFF1E293B) else Color(0xFFE2E8F0)
            val brickA = if (isDark) Color(0xFF9A3412) else Color(0xFFB45309)
            val brickB = if (isDark) Color(0xFF7C2D12) else Color(0xFF9A3412)
            drawRoundRect(mortarCol, Offset.Zero, size, CornerRadius(3f, 3f))
            val isVert = h > w * 1.15f
            if (isVert) {
                val colW = (w - 3f) / 2f
                val brickH = 16f
                var row = 0
                var y = 1.5f
                while (y < h - 2f) {
                    val bh = minOf(brickH - 2f, h - y - 1.5f)
                    if (row % 2 == 0) {
                        drawRect(brickA, Offset(1.5f, y), Size(colW - 1f, bh))
                        drawRect(brickB, Offset(colW + 2.5f, y), Size(colW - 1f, bh))
                    } else {
                        drawRect(brickB, Offset(1.5f, y), Size((w - 3f) * 0.65f, bh))
                        drawRect(brickA, Offset((w - 3f) * 0.65f + 3f, y), Size(((w - 3f) * 0.35f - 1.5f).coerceAtLeast(2f), bh))
                    }
                    y += brickH
                    row++
                }
            } else {
                val rowH = ((h - 3f) / 2f).coerceAtLeast(5f)
                val brickW = 22f
                var row = 0
                while (row < 2) {
                    val y = 1.5f + row * (rowH + 1f)
                    var x = if (row == 1) -brickW * 0.5f else 1.5f
                    var colIdx = 0
                    while (x < w - 2f) {
                        val drawX = x.coerceAtLeast(1.5f)
                        val drawW = (x + brickW - 2f).coerceAtMost(w - 1.5f) - drawX
                        if (drawW > 2f) {
                            drawRect(if ((row + colIdx) % 2 == 0) brickA else brickB, Offset(drawX, y), Size(drawW, (rowH - 1f).coerceAtLeast(3f)))
                        }
                        x += brickW
                        colIdx++
                    }
                    row++
                }
            }
            drawRoundRect(Color(0xFF451A03).copy(alpha = 0.65f), Offset.Zero, size, CornerRadius(3f, 3f), style = Stroke(1.4f))
        }
        FloorDecorType.WALKWAY -> {
            // Lối đi lát đá phiến xen kẽ + mũi tên chỉ hướng dọc lối đi
            val baseCol = if (isDark) Color(0xFF334155) else Color(0xFFE5E0D5)
            val stoneCol = if (isDark) Color(0xFF475569) else Color(0xFFD6D0C2)
            val borderLine = Color(0xFF78716C).copy(alpha = 0.5f)
            val arrowCol = if (isDark) Color(0xFFCBD5E1).copy(alpha = 0.6f) else Color(0xFF57534E).copy(alpha = 0.55f)
            drawRoundRect(baseCol, Offset.Zero, size, CornerRadius(8f, 8f))
            val isHoriz = w >= h
            if (isHoriz) {
                var sx = 8f
                var idx = 0
                while (sx < w - 14f) {
                    val tw = minOf(24f, w - sx - 6f)
                    val ty = if (idx % 2 == 0) 5f else h * 0.5f + 1.5f
                    val th = (h * 0.5f - 6.5f).coerceAtLeast(6f)
                    drawRoundRect(stoneCol, Offset(sx, ty), Size(tw, th), CornerRadius(4f, 4f))
                    sx += 28f
                    idx++
                }
                // Mũi tên dẫn hướng nhỏ dọc giữa lối đi
                var ax = 22f
                while (ax < w - 20f) {
                    val p = Path().apply {
                        moveTo(ax - 4f, h / 2f - 5f)
                        lineTo(ax + 2f, h / 2f)
                        lineTo(ax - 4f, h / 2f + 5f)
                    }
                    drawPath(p, arrowCol, style = Stroke(width = 1.6f))
                    ax += 44f
                }
            } else {
                var sy = 8f
                var idx = 0
                while (sy < h - 14f) {
                    val th = minOf(24f, h - sy - 6f)
                    val tx = if (idx % 2 == 0) 5f else w * 0.5f + 1.5f
                    val tw = (w * 0.5f - 6.5f).coerceAtLeast(6f)
                    drawRoundRect(stoneCol, Offset(tx, sy), Size(tw, th), CornerRadius(4f, 4f))
                    sy += 28f
                    idx++
                }
                var ay = 22f
                while (ay < h - 20f) {
                    val p = Path().apply {
                        moveTo(w / 2f - 5f, ay - 4f)
                        lineTo(w / 2f, ay + 2f)
                        lineTo(w / 2f + 5f, ay - 4f)
                    }
                    drawPath(p, arrowCol, style = Stroke(width = 1.6f))
                    ay += 44f
                }
            }
            drawRoundRect(borderLine, Offset.Zero, size, CornerRadius(8f, 8f), style = Stroke(1.3f))
        }
        FloorDecorType.DOOR -> {
            // Cửa mở kèm cung quét cánh cửa chuẩn bản vẽ kiến trúc
            drawRoundRect(Color(0xFF10B981).copy(alpha = 0.16f), Offset.Zero, size, CornerRadius(6f, 6f))
            drawRoundRect(Color(0xFF059669), Offset.Zero, size, CornerRadius(6f, 6f), style = Stroke(2f))
            val swingR = minOf(w, h) * 0.72f
            drawArc(
                color = Color(0xFF047857).copy(alpha = 0.55f),
                startAngle = 0f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(3f, 2f),
                size = Size(swingR, swingR),
                style = Stroke(width = 1.4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 4f), 0f))
            )
            drawLine(Color(0xFF065F46), Offset(3f, 2f), Offset(3f + swingR * 0.5f, 2f), strokeWidth = 2.6f)
        }
        FloorDecorType.COUNTER -> {
            // Quầy thu ngân + dải viền gỗ & màn hình POS nhỏ
            drawRoundRect(Color(0xFF0284C7).copy(alpha = 0.16f), Offset.Zero, size, CornerRadius(9f, 9f))
            drawRoundRect(Color(0xFF0284C7), Offset.Zero, size, CornerRadius(9f, 9f), style = Stroke(2.2f))
            drawRoundRect(Color(0xFF0369A1).copy(alpha = 0.28f), Offset(4f, h - 8f), Size((w - 8f).coerceAtLeast(8f), 4f), CornerRadius(2f, 2f))
        }
        FloorDecorType.UMBRELLA -> {
            val r = minOf(w, h) * 0.44f
            val cx = w / 2f
            val cy = h / 2f
            // Tán dù bát giác xen kẽ màu kem và cam đất như icon dù che ngoài trời
            for (i in 0 until 8) {
                val a0 = i * PI / 4.0
                val a1 = (i + 1) * PI / 4.0
                val wedge = Path().apply {
                    moveTo(cx, cy)
                    lineTo(cx + (cos(a0) * r).toFloat(), cy + (sin(a0) * r).toFloat())
                    lineTo(cx + (cos(a1) * r).toFloat(), cy + (sin(a1) * r).toFloat())
                    close()
                }
                drawPath(wedge, if (i % 2 == 0) Color(0xFFF59E0B).copy(alpha = 0.45f) else Color(0xFFFEF3C7).copy(alpha = 0.65f))
                drawPath(wedge, Color(0xFFD97706).copy(alpha = 0.6f), style = Stroke(1.1f))
            }
            drawCircle(Color(0xFF92400E), 4f, Offset(cx, cy))
        }
        FloorDecorType.POND -> {
            // Tiểu cảnh hồ nước có viền đá, sóng nước, lá sen & nụ hoa hồng
            drawOval(Color(0xFF94A3B8).copy(alpha = 0.55f), Offset.Zero, size, style = Stroke(4f))
            drawOval(Color(0xFF38BDF8).copy(alpha = 0.38f), Offset(2f, 2f), Size((w - 4f).coerceAtLeast(6f), (h - 4f).coerceAtLeast(6f)))
            drawOval(Color(0xFFE0F2FE).copy(alpha = 0.75f), Offset(w * 0.2f, h * 0.22f), Size(w * 0.6f, h * 0.56f), style = Stroke(1.3f))
            val padR = (minOf(w, h) * 0.14f).coerceIn(5f, 12f)
            drawCircle(Color(0xFF16A34A), padR, Offset(w * 0.34f, h * 0.46f))
            drawCircle(Color(0xFF22C55E), padR * 0.8f, Offset(w * 0.66f, h * 0.58f))
            drawCircle(Color(0xFFF472B6), padR * 0.38f, Offset(w * 0.34f, h * 0.46f))
        }
        FloorDecorType.LABEL -> {
            drawRoundRect(
                if (isDark) Color(0xFF334155).copy(alpha = 0.68f) else Color.White.copy(alpha = 0.84f),
                Offset.Zero,
                size,
                CornerRadius(8f, 8f)
            )
            drawRoundRect(Color(0xFF94A3B8).copy(alpha = 0.48f), Offset.Zero, size, CornerRadius(8f, 8f), style = Stroke(1f))
        }
    }

    if (isColliding) {
        drawRoundRect(PosColors.Rose.copy(alpha = 0.22f), Offset.Zero, size, CornerRadius(8f, 8f))
        drawRoundRect(PosColors.Rose, Offset(-1f, -1f), Size(w + 2f, h + 2f), CornerRadius(8f, 8f), style = Stroke(2.5f))
    } else if (isSelected) {
        drawRoundRect(PosColors.Blue, Offset(-2f, -2f), Size(w + 4f, h + 4f), CornerRadius(8f, 8f), style = selStroke)
    }
}

private fun compactMapDuration(raw: String): String {
    val s = raw.trim()
    if (s.isEmpty()) return ""
    return s.replace(" phút", "p", ignoreCase = true)
        .replace(" giờ ", "h", ignoreCase = true)
        .let { cleaned ->
            when {
                cleaned.startsWith("0h ") -> "${cleaned.removePrefix("0h ").trim().removeSuffix("m").trimStart('0').ifEmpty { "0" }}p"
                else -> cleaned
            }
        }
}

private fun compactMoneyShort(amount: Long): String = when {
    amount >= 1_000_000L -> "${(amount / 100_000L) / 10.0}tr".replace(".0tr", "tr")
    amount >= 1_000L -> "${amount / 1_000L}k"
    else -> "${amount}đ"
}
