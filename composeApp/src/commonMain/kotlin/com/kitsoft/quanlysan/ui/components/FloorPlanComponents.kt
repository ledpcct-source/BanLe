package com.kitsoft.quanlysan.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kitsoft.quanlysan.model.SanModel
import com.kitsoft.quanlysan.model.TinhTrangSan
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.ui.design.StatusPill
import com.kitsoft.quanlysan.utils.KitStorage
import com.kitsoft.quanlysan.utils.containsVietnamese
import kotlinx.datetime.Clock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class HallwayType(
    val code: String,
    val defaultLabel: String,
    val icon: String,
    val hint: String,
    val accentHex: Long,
    val patternText: String
) {
    HANH_LANG_NGANG(
        code = "HANH_LANG_NGANG",
        defaultLabel = "Hành lang",
        icon = "🛤️",
        hint = "Lối đi ngang giữa các dãy bàn",
        accentHex = 0xFF64748B,
        patternText = "◀  — — — —  ▶"
    ),
    LOI_DI_DOC(
        code = "LOI_DI_DOC",
        defaultLabel = "Lối đi dọc",
        icon = "🛣️",
        hint = "Hành lang đi lại theo chiều dọc",
        accentHex = 0xFF475569,
        patternText = "▲   ⋮   ⋮   ▼"
    ),
    QUAY_THU_NGAN(
        code = "QUAY_THU_NGAN",
        defaultLabel = "Quầy thu ngân",
        icon = "🧾",
        hint = "Khu vực quầy order & tính tiền",
        accentHex = 0xFF0284C7,
        patternText = "☕  POS / QUẦY  💵"
    ),
    CUA_RA_VAO(
        code = "CUA_RA_VAO",
        defaultLabel = "Cửa ra vào",
        icon = "🚪",
        hint = "Lối khách ra vào quán / khu vực",
        accentHex = 0xFF059669,
        patternText = "⬇  LỐI VÀO / RA  ⬆"
    ),
    VACH_NGAN(
        code = "VACH_NGAN",
        defaultLabel = "Vách ngăn / Cây xanh",
        icon = "🌿",
        hint = "Tường ngăn, cột, vách kính hoặc tiểu cảnh",
        accentHex = 0xFF16A34A,
        patternText = "━━━  ✦  ━━━"
    ),
    TUY_CHINH(
        code = "TUY_CHINH",
        defaultLabel = "Khu vực mốc",
        icon = "🏷️",
        hint = "Tự đặt tên (Sân khấu, Cầu thang, Bếp...)",
        accentHex = 0xFF7C3AED,
        patternText = "•  •  •  •  •"
    );

    companion object {
        fun fromCode(code: String): HallwayType =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: HANH_LANG_NGANG
    }
}

@Serializable
data class FloorPlanSlot(
    val slotKey: String,
    val isHallway: Boolean = false,
    val idBan: Long = 0L,
    val hallwayType: String = HallwayType.HANH_LANG_NGANG.code,
    val label: String = ""
) {
    val resolvedHallwayType: HallwayType get() = HallwayType.fromCode(hallwayType)
    val displayLabel: String get() = label.ifBlank { resolvedHallwayType.defaultLabel }

    companion object {
        fun forTable(idBan: Long): FloorPlanSlot = FloorPlanSlot(
            slotKey = "T:$idBan",
            isHallway = false,
            idBan = idBan
        )

        fun forHallway(type: HallwayType, customLabel: String = ""): FloorPlanSlot {
            val uid = Clock.System.now().toEpochMilliseconds()
            val rand = (100..999).random()
            return FloorPlanSlot(
                slotKey = "H:${uid}_$rand",
                isHallway = true,
                idBan = 0L,
                hallwayType = type.code,
                label = customLabel.trim().ifBlank { type.defaultLabel }
            )
        }
    }
}

object FloorPlanStorage {
    private const val PREFIX = "FLOOR_PLAN_SLOTS_V1_"
    private const val KEY_SELECTED_ZONE = "FLOOR_PLAN_SELECTED_ZONE_V1"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun normalizeZoneKey(zone: String): String {
        val trimmed = zone.trim().ifBlank { "TAT_CA" }
        val sb = StringBuilder()
        for (ch in trimmed) {
            if (ch.isLetterOrDigit() || ch == '_' || ch == '-') sb.append(ch)
            else sb.append('_')
        }
        return sb.toString().take(64)
    }

    fun getLastSelectedZone(): String = KitStorage.getString(KEY_SELECTED_ZONE, "TAT_CA").ifBlank { "TAT_CA" }

    fun saveLastSelectedZone(zone: String) {
        KitStorage.putString(KEY_SELECTED_ZONE, zone.ifBlank { "TAT_CA" })
    }

    fun loadRawSlots(zone: String): List<FloorPlanSlot> {
        val raw = KitStorage.getString(PREFIX + normalizeZoneKey(zone), "")
        if (raw.isBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<FloorPlanSlot>>(raw) }.getOrDefault(emptyList())
    }

    fun saveSlots(zone: String, slots: List<FloorPlanSlot>) {
        val encoded = runCatching { json.encodeToString(slots) }.getOrDefault("[]")
        KitStorage.putString(PREFIX + normalizeZoneKey(zone), encoded)
    }

    fun clearHallways(zone: String, tables: List<SanModel>): List<FloorPlanSlot> {
        val clean = tables.map { FloorPlanSlot.forTable(it.idBan) }
        saveSlots(zone, clean)
        return clean
    }

    fun countHallways(zone: String): Int = loadRawSlots(zone).count { it.isHallway }

    /**
     * Kết hợp bố cục đã lưu (bàn + hành lang) với danh sách bàn hiện tại của khu vực.
     * Bàn mới thêm sẽ tự động nối vào cuối; bàn đã xóa sẽ tự loại bỏ.
     */
    fun mergeWithTables(zone: String, tables: List<SanModel>, includeHallways: Boolean): List<FloorPlanSlot> {
        val tableMap = tables.associateBy { it.idBan }
        val saved = loadRawSlots(zone)
        if (saved.isEmpty()) {
            return tables.map { FloorPlanSlot.forTable(it.idBan) }
        }
        val result = mutableListOf<FloorPlanSlot>()
        val seenTableIds = mutableSetOf<Long>()
        for (slot in saved) {
            if (slot.isHallway) {
                if (includeHallways) result.add(slot)
            } else if (slot.idBan in tableMap && slot.idBan !in seenTableIds) {
                result.add(slot)
                seenTableIds.add(slot.idBan)
            }
        }
        for (t in tables) {
            if (t.idBan !in seenTableIds) {
                result.add(FloorPlanSlot.forTable(t.idBan))
                seenTableIds.add(t.idBan)
            }
        }
        return result
    }
}

/**
 * Khối Hành lang / Lối đi / Quầy / Vách ngăn trong "Sơ đồ bàn"
 * Có chiều cao BẰNG CHÍNH XÁC CourtCard nhờ dùng chung floorPlanCardHeight().
 */
@Composable
fun HallwayCard(
    slot: FloorPlanSlot,
    isCompact: Boolean = false,
    isDesignMode: Boolean = false,
    isDragging: Boolean = false,
    positionNumber: Int = 0,
    onDelete: (() -> Unit)? = null,
    onMovePrev: (() -> Unit)? = null,
    onMoveNext: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val cardHeight = floorPlanCardHeight(isCompact)
    val type = slot.resolvedHallwayType
    val accent = Color(type.accentHex)
    val borderColor = when {
        isDragging -> MaterialTheme.colorScheme.primary
        isDesignMode -> PosColors.Blue
        else -> accent.copy(alpha = 0.5f)
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(cardHeight)
            .drawBehind {
                val strokeWidth = if (isDragging) 3.dp.toPx() else if (isDesignMode) 2.dp.toPx() else 1.5.dp.toPx()
                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                drawRoundRect(
                    color = borderColor,
                    cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                    style = Stroke(width = strokeWidth, pathEffect = dashEffect)
                )
            },
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = if (isDragging) 0.16f else if (isDesignMode) 0.11f else 0.07f),
        shadowElevation = if (isDragging) 10.dp else 0.dp
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(if (isCompact) 7.dp else 9.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (isDesignMode) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(
                        text = "☰ #$positionNumber",
                        color = PosColors.Blue,
                        filled = true,
                        fontSize = 9.5f
                    )
                    if (onDelete != null) {
                        Surface(
                            onClick = onDelete,
                            shape = CircleShape,
                            color = PosColors.Rose.copy(alpha = 0.15f),
                            border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.4f))
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Xóa khối hành lang",
                                tint = PosColors.Rose,
                                modifier = Modifier.padding(3.dp).size(13.dp)
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                if (!isDesignMode) {
                    Box(
                        modifier = Modifier
                            .size(if (isCompact) 28.dp else 30.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = type.icon,
                            fontSize = if (isCompact) 14.sp else 16.sp
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                }

                Text(
                    text = if (isDesignMode) "${type.icon} ${slot.displayLabel.uppercase()}" else slot.displayLabel.uppercase(),
                    fontSize = if (isCompact || isDesignMode) 11.sp else 12.sp,
                    lineHeight = 13.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = accent,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                if (!isDesignMode) {
                    Text(
                        text = type.patternText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accent.copy(alpha = 0.72f),
                        maxLines = 1
                    )
                }
            }

            if (isDesignMode) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onMovePrev != null) {
                        Surface(
                            onClick = onMovePrev,
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, PosColors.Blue.copy(alpha = 0.35f))
                        ) {
                            Icon(
                                imageVector = Icons.Default.ChevronLeft,
                                contentDescription = "Dịch trái",
                                tint = PosColors.Blue,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp).size(15.dp)
                            )
                        }
                    }
                    Text(
                        text = "Kéo thả vị trí",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = PosColors.Blue.copy(alpha = 0.85f)
                    )
                    if (onMoveNext != null) {
                        Surface(
                            onClick = onMoveNext,
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, PosColors.Blue.copy(alpha = 0.35f))
                        ) {
                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = "Dịch phải",
                                tint = PosColors.Blue,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp).size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

data class ZoneSummaryItem(
    val zoneKey: String,
    val displayName: String,
    val totalCount: Int,
    val activeCount: Int,
    val emptyCount: Int,
    val bookingCount: Int,
    val hallwayCount: Int
)

/**
 * Hộp thoại chọn Khu vực dành cho quán có nhiều tầng / nhiều khu vực (cả trăm bàn)
 */
@Composable
fun ZonePickerDialog(
    zones: List<ZoneSummaryItem>,
    selectedZone: String,
    unitLower: String,
    onSelectZone: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var search by remember { mutableStateOf("") }
    val filtered = remember(zones, search) {
        if (search.isBlank()) zones
        else zones.filter { it.displayName.containsVietnamese(search) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .systemBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 16.dp)
                .widthIn(max = com.kitsoft.quanlysan.ui.design.PosDialogSize.STANDARD.desktopMaxWidth)
                .heightIn(max = 620.dp),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.primary)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.Map, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                        Column {
                            Text(
                                text = "Chọn khu vực hiển thị",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White
                            )
                            Text(
                                text = "Lọc nhanh để chỉ hiện $unitLower thuộc khu vực cần quản lý",
                                fontSize = 11.5.sp,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Đóng", tint = Color.White)
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (zones.size > 5) {
                        OutlinedTextField(
                            value = search,
                            onValueChange = { search = it },
                            placeholder = { Text("Tìm tên khu vực, tầng, phòng...", fontSize = 13.sp) },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            trailingIcon = if (search.isNotBlank()) {
                                {
                                    IconButton(onClick = { search = "" }) {
                                        Icon(Icons.Default.Clear, contentDescription = "Xóa", modifier = Modifier.size(16.dp))
                                    }
                                }
                            } else null,
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        items(filtered, key = { it.zoneKey }) { item ->
                            val isSelected = item.zoneKey == selectedZone
                            Surface(
                                onClick = {
                                    onSelectZone(item.zoneKey)
                                    onDismiss()
                                },
                                shape = RoundedCornerShape(14.dp),
                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                border = BorderStroke(
                                    width = if (isSelected) 1.8.dp else 1.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(
                                            text = if (item.zoneKey == "TAT_CA") "🗺️" else "📍",
                                            fontSize = 18.sp
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = item.displayName,
                                                fontSize = 14.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = buildString {
                                                    append("${item.totalCount} $unitLower")
                                                    if (item.activeCount > 0) append(" • 🟢 ${item.activeCount} đang mở")
                                                    append(" • ⚪ ${item.emptyCount} trống")
                                                    if (item.hallwayCount > 0) append(" • 🧱 ${item.hallwayCount} hành lang")
                                                },
                                                fontSize = 11.5.sp,
                                                color = PosColors.TextSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = "Đang chọn",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Hộp thoại thêm khối hành lang / mốc sơ đồ tùy chỉnh
 */
@Composable
fun AddCustomHallwayDialog(
    onAdd: (HallwayType, String) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedType by remember { mutableStateOf(HallwayType.HANH_LANG_NGANG) }
    var customLabel by remember { mutableStateOf("") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .systemBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 16.dp)
                .widthIn(max = com.kitsoft.quanlysan.ui.design.PosDialogSize.COMPACT.desktopMaxWidth),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "🧱 Thêm khối hành lang / mốc sơ đồ",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Đóng")
                    }
                }

                Text(
                    text = "Chọn loại khối muốn chèn vào sơ đồ bàn (sau đó kéo thả tới vị trí mong muốn):",
                    fontSize = 12.sp,
                    color = PosColors.TextSecondary
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HallwayType.entries.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            pair.forEach { t ->
                                val chosen = selectedType == t
                                val accent = Color(t.accentHex)
                                Surface(
                                    onClick = { selectedType = t },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (chosen) accent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                    border = BorderStroke(if (chosen) 1.6.dp else 1.dp, if (chosen) accent else MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(t.icon, fontSize = 16.sp)
                                        Text(
                                            text = t.defaultLabel,
                                            fontSize = 12.sp,
                                            fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium,
                                            color = if (chosen) accent else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = customLabel,
                    onValueChange = { customLabel = it },
                    label = { Text("Tên hiển thị (để trống lấy tên mặc định)") },
                    placeholder = { Text("VD: Hành lang tầng 1, Quầy bar, Cầu thang, WC...") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Hủy")
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            onAdd(selectedType, customLabel.trim())
                            onDismiss()
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.Blue)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Chèn vào sơ đồ", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
