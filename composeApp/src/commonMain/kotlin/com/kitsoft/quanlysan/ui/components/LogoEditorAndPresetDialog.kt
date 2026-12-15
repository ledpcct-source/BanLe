package com.kitsoft.quanlysan.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kitsoft.quanlysan.data.local.LocalImagePlatform
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.ui.design.LocalWindowSizeInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class PresetLogoId(val title: String) {
    COFFEE("Ly cà phê"),
    MILK_TEA("Trà sữa"),
    VEGGIE("Rau củ sạch"),
    FASHION("Quần áo"),
    NOODLE("Quán ăn / Phở"),
    GROCERY("Tạp hóa"),
    BAKERY("Bánh ngọt"),
    HARDWARE("Điện nước"),
    TECH("Điện thoại"),
    PHARMACY("Nhà thuốc")
}

enum class PresetFrameStyle(val label: String) {
    ROUNDED_SQUARE("Khung vuông"),
    CIRCLE("Khung tròn"),
    MINIMAL("Không viền")
}

private data class PresetColorOption(val name: String, val color: Color)

private val presetColors = listOf(
    PresetColorOption("Đen in nhiệt", Color(0xFF111827)),
    PresetColorOption("Nâu Cafe", Color(0xFF6D3B1A)),
    PresetColorOption("Xanh Rau củ", Color(0xFF15803D)),
    PresetColorOption("Xanh Navy", Color(0xFF1E3A8A)),
    PresetColorOption("Đỏ Đậm", Color(0xFFBE123C))
)

/**
 * Hộp thoại chọn nhanh Mẫu Logo Ngành hàng hoặc Tải ảnh -> Xoay & Cắt hình vuông (1:1 đề xuất) cho Hóa đơn.
 */
@Composable
fun LogoEditorAndPresetDialog(
    currentLogoPath: String,
    storeNamePreview: String,
    onDismiss: () -> Unit,
    onLogoSaved: (String) -> Unit,
    onLogoRemoved: (() -> Unit)? = null
) {
    val windowInfo = LocalWindowSizeInfo.current
    val maxDialogHeight = (windowInfo.heightDp * 0.95f).coerceAtLeast(360.dp)
    val scope = rememberCoroutineScope()

    // 0: Chọn mẫu nhanh | 1: Tải ảnh, Xoay & Cắt vuông
    var activeTab by remember { mutableStateOf(if (currentLogoPath.isNotBlank()) 1 else 0) }
    var isSaving by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    // Trạng thái Tab Mẫu Icon Nhanh
    var selectedPreset by remember { mutableStateOf(PresetLogoId.COFFEE) }
    var selectedFrame by remember { mutableStateOf(PresetFrameStyle.ROUNDED_SQUARE) }
    var selectedColorIdx by remember { mutableStateOf(0) }
    val activePresetColor = presetColors[selectedColorIdx].color

    // Trạng thái Tab Cắt & Xoay Ảnh
    var loadedBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var isLoadingImage by remember { mutableStateOf(false) }
    var rotationQuarterTurns by remember { mutableStateOf(0) } // 0, 1 (90°), 2 (180°), 3 (270°)
    var flipHorizontal by remember { mutableStateOf(false) }
    var squareCropMode by remember { mutableStateOf(true) } // true = 1:1 (Đề xuất), false = 3:2 ngang
    var zoom by remember { mutableStateOf(1f) }
    // panX, panY theo tỷ lệ [-1f..+1f] của phần dư ảnh ngoài khung cắt
    var normPanX by remember { mutableStateOf(0f) }
    var normPanY by remember { mutableStateOf(0f) }
    var viewportSizePx by remember { mutableStateOf(IntSize.Zero) }

    fun resetTransform() {
        rotationQuarterTurns = 0
        flipHorizontal = false
        zoom = 1f
        normPanX = 0f
        normPanY = 0f
    }

    LaunchedEffect(currentLogoPath) {
        if (currentLogoPath.isNotBlank() && loadedBitmap == null) {
            isLoadingImage = true
            val bmp = withContext(Dispatchers.Default) {
                LocalImagePlatform.loadPreviewBitmapForEdit(currentLogoPath, maxDimension = 1280)
            }
            if (bmp != null) {
                loadedBitmap = bmp
            }
            isLoadingImage = false
        }
    }

    fun triggerPickFile() {
        errorMsg = null
        LocalImagePlatform.pickImageFileDialog("Chọn hình ảnh Logo cửa hàng") { picked ->
            if (picked.isNullOrBlank()) return@pickImageFileDialog
            scope.launch {
                isLoadingImage = true
                val bmp = withContext(Dispatchers.Default) {
                    LocalImagePlatform.loadPreviewBitmapForEdit(picked, maxDimension = 1280)
                }
                isLoadingImage = false
                if (bmp != null) {
                    loadedBitmap = bmp
                    resetTransform()
                    squareCropMode = true
                    activeTab = 1
                } else {
                    errorMsg = "Không đọc được tệp ảnh đã chọn! Vui lòng chọn ảnh PNG hoặc JPG."
                }
            }
        }
    }

    fun savePresetLogoNow() {
        if (isSaving) return
        isSaving = true
        errorMsg = null
        val presetSnap = selectedPreset
        val frameSnap = selectedFrame
        val colorSnap = activePresetColor
        scope.launch {
            val res = withContext(Dispatchers.Default) {
                val outSize = 512
                val outBmp = ImageBitmap(outSize, outSize)
                val canvas = androidx.compose.ui.graphics.Canvas(outBmp)
                val drawScope = CanvasDrawScope()
                drawScope.draw(
                    density = Density(1f),
                    layoutDirection = LayoutDirection.Ltr,
                    canvas = canvas,
                    size = Size(outSize.toFloat(), outSize.toFloat())
                ) {
                    drawRect(Color.White)
                    drawPresetVectorLogo(
                        preset = presetSnap,
                        frameStyle = frameSnap,
                        tint = colorSnap
                    )
                }
                val pixels = IntArray(outSize * outSize)
                outBmp.readPixels(pixels)
                LocalImagePlatform.saveArgbPixelsAsPng(pixels, outSize, outSize, prefix = "logo_preset")
            }
            isSaving = false
            res.onSuccess { path ->
                onLogoSaved(path)
            }.onFailure { err ->
                errorMsg = err.message ?: "Không thể lưu mẫu Logo!"
            }
        }
    }

    fun saveCroppedLogoNow() {
        val src = loadedBitmap
        if (src == null) {
            errorMsg = "Vui lòng chọn 1 tấm ảnh trước khi lưu!"
            return
        }
        if (isSaving) return
        isSaving = true
        errorMsg = null
        val rotSnap = rotationQuarterTurns
        val flipSnap = flipHorizontal
        val squareSnap = squareCropMode
        val zoomSnap = zoom
        val panXSnap = normPanX
        val panYSnap = normPanY
        scope.launch {
            val res = withContext(Dispatchers.Default) {
                val outW = if (squareSnap) 512 else 600
                val outH = if (squareSnap) 512 else 400
                val outBmp = ImageBitmap(outW, outH)
                val canvas = androidx.compose.ui.graphics.Canvas(outBmp)
                val drawScope = CanvasDrawScope()
                drawScope.draw(
                    density = Density(1f),
                    layoutDirection = LayoutDirection.Ltr,
                    canvas = canvas,
                    size = Size(outW.toFloat(), outH.toFloat())
                ) {
                    drawRect(Color.White)
                    drawCroppedTransformedBitmap(
                        src = src,
                        quarterTurns = rotSnap,
                        flipH = flipSnap,
                        zoom = zoomSnap,
                        normPanX = panXSnap,
                        normPanY = panYSnap,
                        destRect = Rect(0f, 0f, size.width, size.height)
                    )
                }
                val pixels = IntArray(outW * outH)
                outBmp.readPixels(pixels)
                LocalImagePlatform.saveArgbPixelsAsPng(pixels, outW, outH, prefix = "shop_logo")
            }
            isSaving = false
            res.onSuccess { path ->
                onLogoSaved(path)
            }.onFailure { err ->
                errorMsg = err.message ?: "Không thể lưu ảnh Logo đã cắt!"
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .systemBarsPadding()
                .imePadding()
                .widthIn(max = 620.dp)
                .fillMaxWidth(0.95f)
                .heightIn(max = maxDialogHeight),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header gọn gàng
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.primary)
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Thiết kế & Cắt Logo Hóa Đơn",
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (currentLogoPath.isNotBlank() && onLogoRemoved != null) {
                            Surface(
                                onClick = {
                                    if (!isSaving) {
                                        onLogoRemoved()
                                        onDismiss()
                                    }
                                },
                                shape = RoundedCornerShape(8.dp),
                                color = Color.White.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = "Gỡ Logo",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                )
                            }
                        }
                        IconButton(onClick = { if (!isSaving) onDismiss() }, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Đóng", tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                // Thanh chuyển Tab: Mẫu Icon Nhanh <-> Tải ảnh Xoay & Cắt Vuông
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LogoModeTabChip(
                        label = "🎨 Mẫu Icon Nhanh",
                        selected = activeTab == 0,
                        onClick = {
                            activeTab = 0
                            errorMsg = null
                        },
                        modifier = Modifier.weight(1f)
                    )
                    LogoModeTabChip(
                        label = "✂️ Tải Ảnh • Xoay & Cắt",
                        selected = activeTab == 1,
                        onClick = {
                            activeTab = 1
                            errorMsg = null
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (activeTab == 0) {
                        // =====================================================
                        // TAB 1: KHO MẪU ICON NGÀNH HÀNG CHỌN NHANH
                        // =====================================================
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xFFF8FAFC),
                            border = BorderStroke(1.dp, Color(0xFFCBD5E1)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(68.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.White)
                                        .border(1.dp, Color(0xFFE2E8F0), RoundedCornerShape(8.dp))
                                        .padding(4.dp)
                                ) {
                                    Canvas(modifier = Modifier.fillMaxSize()) {
                                        drawPresetVectorLogo(
                                            preset = selectedPreset,
                                            frameStyle = selectedFrame,
                                            tint = activePresetColor
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = storeNamePreview.ifBlank { "TÊN CỬA HÀNG CỦA BẠN" },
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color(0xFF0F172A),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Xem trước trên tiêu đề Hóa đơn (Vuông 1:1 sắc nét khi in)",
                                        fontSize = 11.5.sp,
                                        color = PosColors.TextMuted,
                                        maxLines = 2
                                    )
                                }
                            }
                        }

                        Text("1. Chọn biểu tượng ngành hàng:", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        val cols = if (windowInfo.widthDp < 420.dp) 3 else 5
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            PresetLogoId.entries.chunked(cols).forEach { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    rowItems.forEach { item ->
                                        val isSelected = selectedPreset == item
                                        Surface(
                                            onClick = { selectedPreset = item },
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surface,
                                            border = BorderStroke(
                                                if (isSelected) 1.8.dp else 1.dp,
                                                if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                            ),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                Canvas(modifier = Modifier.size(34.dp)) {
                                                    drawPresetVectorLogo(
                                                        preset = item,
                                                        frameStyle = PresetFrameStyle.MINIMAL,
                                                        tint = if (isSelected) activePresetColor else Color(0xFF334155)
                                                    )
                                                }
                                                Text(
                                                    text = item.title,
                                                    fontSize = 10.5.sp,
                                                    fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium,
                                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                    repeat(cols - rowItems.size) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }

                        Text("2. Kiểu khung & Màu nét:", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PresetFrameStyle.entries.forEach { st ->
                                val sel = selectedFrame == st
                                Surface(
                                    onClick = { selectedFrame = st },
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                    border = BorderStroke(1.dp, if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Text(
                                        text = st.label,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                        color = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            presetColors.forEachIndexed { idx, opt ->
                                val sel = selectedColorIdx == idx
                                Surface(
                                    onClick = { selectedColorIdx = idx },
                                    shape = RoundedCornerShape(20.dp),
                                    color = if (sel) opt.color.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(if (sel) 1.6.dp else 1.dp, if (sel) opt.color else MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(13.dp)
                                                .clip(CircleShape)
                                                .background(opt.color)
                                        )
                                        Text(
                                            text = opt.name,
                                            fontSize = 11.sp,
                                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                                            color = opt.color,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        // =====================================================
                        // TAB 2: TẢI ẢNH TỪ MÁY + XOAY 90° & CẮT HÌNH VUÔNG 1:1
                        // =====================================================
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = { triggerPickFile() },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f).height(40.dp)
                            ) {
                                Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (loadedBitmap == null) "Chọn ảnh từ thiết bị" else "Chọn ảnh khác",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }

                            // Chuyển nhanh tỷ lệ cắt: Vuông 1:1 (Đề xuất) vs Ngang 3:2
                            Surface(
                                onClick = { squareCropMode = true },
                                shape = RoundedCornerShape(10.dp),
                                color = if (squareCropMode) PosColors.Emerald.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                border = BorderStroke(1.2.dp, if (squareCropMode) PosColors.Emerald else MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.height(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                                    Text(
                                        text = "⬛ Vuông 1:1 (Đề xuất)",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (squareCropMode) PosColors.EmeraldDark else PosColors.TextSecondary,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }

                            Surface(
                                onClick = { squareCropMode = false },
                                shape = RoundedCornerShape(10.dp),
                                color = if (!squareCropMode) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                border = BorderStroke(1.dp, if (!squareCropMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.height(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 9.dp)) {
                                    Text(
                                        text = "▭ Ngang",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (!squareCropMode) MaterialTheme.colorScheme.primary else PosColors.TextSecondary,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }

                        val bmp = loadedBitmap
                        if (isLoadingImage) {
                            Box(
                                modifier = Modifier.fillMaxWidth().height(230.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator()
                            }
                        } else if (bmp == null) {
                            Surface(
                                onClick = { triggerPickFile() },
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth().height(210.dp)
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize().padding(16.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Crop,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(38.dp)
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = "Bấm để tải ảnh Logo lên xoay & cắt hình vuông",
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Hỗ trợ PNG, JPG, WEBP • Đề xuất cắt khung vuông 1:1 để Logo cân đối nhất",
                                        fontSize = 11.5.sp,
                                        color = PosColors.TextMuted
                                    )
                                }
                            }
                        } else {
                            // Bàn cắt & xoay trực quan (Kéo thả dịch chuyển ảnh trong khung vuông 1:1)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(if (windowInfo.heightDp < 640.dp) 215.dp else 255.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFF0F172A))
                                    .clipToBounds()
                                    .onSizeChanged { viewportSizePx = it }
                                    .pointerInput(bmp, rotationQuarterTurns, flipHorizontal, zoom, squareCropMode) {
                                        detectDragGestures { change, dragAmount ->
                                            change.consume()
                                            val boxSide = min(viewportSizePx.width, viewportSizePx.height).coerceAtLeast(120).toFloat() * 0.78f
                                            val sensitivity = 2.2f / (boxSide * zoom.coerceAtLeast(1f))
                                            normPanX = (normPanX - dragAmount.x * sensitivity).coerceIn(-1f, 1f)
                                            normPanY = (normPanY - dragAmount.y * sensitivity).coerceIn(-1f, 1f)
                                        }
                                    }
                            ) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val pad = 18.dp.toPx()
                                    val availW = (size.width - pad * 2).coerceAtLeast(80f)
                                    val availH = (size.height - pad * 2).coerceAtLeast(80f)
                                    val targetAspect = if (squareCropMode) 1f else 1.5f
                                    val cropW: Float
                                    val cropH: Float
                                    if (availW / availH > targetAspect) {
                                        cropH = availH
                                        cropW = cropH * targetAspect
                                    } else {
                                        cropW = availW
                                        cropH = cropW / targetAspect
                                    }
                                    val cropLeft = (size.width - cropW) / 2f
                                    val cropTop = (size.height - cropH) / 2f
                                    val cropRect = Rect(cropLeft, cropTop, cropLeft + cropW, cropTop + cropH)

                                    // Nền trắng trong vùng khung cắt
                                    drawRect(
                                        color = Color.White,
                                        topLeft = cropRect.topLeft,
                                        size = cropRect.size
                                    )

                                    // Vẽ ảnh đã biến đổi (xoay, lật, zoom, pan) giới hạn trong khung cắt
                                    drawCroppedTransformedBitmap(
                                        src = bmp,
                                        quarterTurns = rotationQuarterTurns,
                                        flipH = flipHorizontal,
                                        zoom = zoom,
                                        normPanX = normPanX,
                                        normPanY = normPanY,
                                        destRect = cropRect
                                    )

                                    // Vẽ lưới 3x3 căn bố cục Logo
                                    val thirdW = cropW / 3f
                                    val thirdH = cropH / 3f
                                    val gridColor = Color.White.copy(alpha = 0.55f)
                                    val gridShadow = Color.Black.copy(alpha = 0.28f)
                                    for (i in 1..2) {
                                        val x = cropLeft + thirdW * i
                                        val y = cropTop + thirdH * i
                                        drawLine(gridShadow, Offset(x, cropTop), Offset(x, cropTop + cropH), strokeWidth = 2f)
                                        drawLine(gridColor, Offset(x, cropTop), Offset(x, cropTop + cropH), strokeWidth = 1f)
                                        drawLine(gridShadow, Offset(cropLeft, y), Offset(cropLeft + cropW, y), strokeWidth = 2f)
                                        drawLine(gridColor, Offset(cropLeft, y), Offset(cropLeft + cropW, y), strokeWidth = 1f)
                                    }

                                    // Viền khung cắt nổi bật + 4 góc chữ L
                                    drawRect(
                                        color = Color.White,
                                        topLeft = cropRect.topLeft,
                                        size = cropRect.size,
                                        style = Stroke(width = 2.dp.toPx())
                                    )
                                    val handleLen = 16.dp.toPx()
                                    val handleStroke = 3.5.dp.toPx()
                                    val accentHandle = Color(0xFF10B981)
                                    // Top-Left
                                    drawLine(accentHandle, Offset(cropLeft, cropTop), Offset(cropLeft + handleLen, cropTop), handleStroke)
                                    drawLine(accentHandle, Offset(cropLeft, cropTop), Offset(cropLeft, cropTop + handleLen), handleStroke)
                                    // Top-Right
                                    drawLine(accentHandle, Offset(cropRect.right - handleLen, cropTop), Offset(cropRect.right, cropTop), handleStroke)
                                    drawLine(accentHandle, Offset(cropRect.right, cropTop), Offset(cropRect.right, cropTop + handleLen), handleStroke)
                                    // Bottom-Left
                                    drawLine(accentHandle, Offset(cropLeft, cropRect.bottom), Offset(cropLeft + handleLen, cropRect.bottom), handleStroke)
                                    drawLine(accentHandle, Offset(cropLeft, cropRect.bottom - handleLen), Offset(cropLeft, cropRect.bottom), handleStroke)
                                    // Bottom-Right
                                    drawLine(accentHandle, Offset(cropRect.right - handleLen, cropRect.bottom), Offset(cropRect.right, cropRect.bottom), handleStroke)
                                    drawLine(accentHandle, Offset(cropRect.right, cropRect.bottom - handleLen), Offset(cropRect.right, cropRect.bottom), handleStroke)
                                }

                                Text(
                                    text = "Kéo ảnh để căn tâm",
                                    fontSize = 10.5.sp,
                                    color = Color.White.copy(alpha = 0.85f),
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(bottom = 4.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color.Black.copy(alpha = 0.55f))
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }

                            // Thanh nút Xoay trái / Xoay phải / Lật ngang / Đặt lại
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                SmallTransformButton(
                                    icon = Icons.Default.RotateLeft,
                                    label = "Xoay trái",
                                    onClick = { rotationQuarterTurns = (rotationQuarterTurns + 3) % 4 }
                                )
                                SmallTransformButton(
                                    icon = Icons.Default.RotateRight,
                                    label = "Xoay phải",
                                    onClick = { rotationQuarterTurns = (rotationQuarterTurns + 1) % 4 }
                                )
                                SmallTransformButton(
                                    icon = Icons.Default.Flip,
                                    label = "Lật ngang",
                                    active = flipHorizontal,
                                    onClick = { flipHorizontal = !flipHorizontal }
                                )
                                SmallTransformButton(
                                    icon = Icons.Default.Refresh,
                                    label = "Đặt lại",
                                    onClick = { resetTransform() }
                                )
                            }

                            // Thanh trượt Phóng to / Thu nhỏ
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.ZoomIn, contentDescription = null, tint = PosColors.TextSecondary, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "Thu phóng (${(zoom * 100).roundToInt()}%)",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                Slider(
                                    value = zoom,
                                    onValueChange = { zoom = it },
                                    valueRange = 0.8f..3.5f,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    errorMsg?.let { err ->
                        Text(
                            text = err,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = PosColors.Rose
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                // Chân hộp thoại
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { if (!isSaving) onDismiss() },
                        enabled = !isSaving,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(44.dp)
                    ) {
                        Text("Đóng", maxLines = 1, softWrap = false)
                    }
                    Button(
                        onClick = {
                            if (activeTab == 0) savePresetLogoNow() else saveCroppedLogoNow()
                        },
                        enabled = !isSaving && (activeTab == 0 || loadedBitmap != null),
                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1.45f).height(44.dp)
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = if (activeTab == 0) "Dùng mẫu Logo này" else "Lưu Logo đã cắt",
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LogoModeTabChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.height(38.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
            Text(
                text = label,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SmallTransformButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

/**
 * Vẽ ảnh đã xoay (0°/90°/180°/270°), lật ngang, zoom và dịch tâm (pan) khớp chính xác vào `destRect`.
 */
private fun DrawScope.drawCroppedTransformedBitmap(
    src: ImageBitmap,
    quarterTurns: Int,
    flipH: Boolean,
    zoom: Float,
    normPanX: Float,
    normPanY: Float,
    destRect: Rect
) {
    val rot = ((quarterTurns % 4) + 4) % 4
    val rotW = if (rot % 2 == 1) src.height.toFloat() else src.width.toFloat()
    val rotH = if (rot % 2 == 1) src.width.toFloat() else src.height.toFloat()
    if (rotW <= 0f || rotH <= 0f) return

    // Scale cơ sở dạng Center-Crop để phủ kín khung cắt vuông khi zoom >= 1f (hoặc thu gọn nếu zoom < 1f)
    val baseCoverScale = max(destRect.width / rotW, destRect.height / rotH)
    val finalScale = baseCoverScale * zoom.coerceIn(0.5f, 5f)
    val scaledW = rotW * finalScale
    val scaledH = rotH * finalScale

    val maxOffsetX = max(0f, (scaledW - destRect.width) / 2f)
    val maxOffsetY = max(0f, (scaledH - destRect.height) / 2f)
    val offsetX = -normPanX.coerceIn(-1f, 1f) * maxOffsetX
    val offsetY = -normPanY.coerceIn(-1f, 1f) * maxOffsetY

    val centerX = destRect.center.x + offsetX
    val centerY = destRect.center.y + offsetY

    clipRect(destRect.left, destRect.top, destRect.right, destRect.bottom) {
        withTransform({
            translate(left = centerX, top = centerY)
            if (flipH) {
                scale(scaleX = -1f, scaleY = 1f, pivot = Offset.Zero)
            }
            rotate(degrees = rot * 90f, pivot = Offset.Zero)
            scale(scaleX = finalScale, scaleY = finalScale, pivot = Offset.Zero)
        }) {
            drawImage(
                image = src,
                topLeft = Offset(-src.width / 2f, -src.height / 2f)
            )
        }
    }
}

/**
 * Bộ 10 biểu tượng Vector chuyên biệt cho các ngành bán lẻ & dịch vụ — nét dày rõ ràng,
 * in sắc nét trên cả giấy A4/PDF lẫn máy in nhiệt trắng đen K58.
 */
private fun DrawScope.drawPresetVectorLogo(
    preset: PresetLogoId,
    frameStyle: PresetFrameStyle,
    tint: Color
) {
    val s = min(size.width, size.height)
    val strokeBase = s * 0.068f
    val strokeThin = s * 0.048f

    when (frameStyle) {
        PresetFrameStyle.ROUNDED_SQUARE -> {
            val inset = s * 0.06f
            drawRoundRect(
                color = tint.copy(alpha = 0.07f),
                topLeft = Offset(inset, inset),
                size = Size(s - inset * 2, s - inset * 2),
                cornerRadius = CornerRadius(s * 0.18f, s * 0.18f)
            )
            drawRoundRect(
                color = tint,
                topLeft = Offset(inset, inset),
                size = Size(s - inset * 2, s - inset * 2),
                cornerRadius = CornerRadius(s * 0.18f, s * 0.18f),
                style = Stroke(width = s * 0.052f)
            )
        }
        PresetFrameStyle.CIRCLE -> {
            val r = s * 0.44f
            drawCircle(color = tint.copy(alpha = 0.07f), radius = r, center = center)
            drawCircle(color = tint, radius = r, center = center, style = Stroke(width = s * 0.052f))
        }
        PresetFrameStyle.MINIMAL -> Unit
    }

    val strokeRound = Stroke(width = strokeBase, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val strokeSub = Stroke(width = strokeThin, cap = StrokeCap.Round, join = StrokeJoin.Round)

    when (preset) {
        PresetLogoId.COFFEE -> {
            // Thân tách cà phê + quai cầm + đĩa lót + 2 làn khói
            val cupPath = Path().apply {
                moveTo(s * 0.26f, s * 0.44f)
                lineTo(s * 0.66f, s * 0.44f)
                lineTo(s * 0.62f, s * 0.66f)
                cubicTo(s * 0.60f, s * 0.75f, s * 0.32f, s * 0.75f, s * 0.30f, s * 0.66f)
                close()
            }
            drawPath(cupPath, color = tint, style = strokeRound)
            val handle = Path().apply {
                moveTo(s * 0.66f, s * 0.48f)
                cubicTo(s * 0.79f, s * 0.48f, s * 0.78f, s * 0.64f, s * 0.63f, s * 0.63f)
            }
            drawPath(handle, color = tint, style = strokeSub)
            drawLine(tint, Offset(s * 0.22f, s * 0.78f), Offset(s * 0.72f, s * 0.78f), strokeWidth = strokeBase, cap = StrokeCap.Round)
            // Khói bốc lên
            for (x in listOf(0.40f, 0.53f)) {
                val steam = Path().apply {
                    moveTo(s * x, s * 0.36f)
                    cubicTo(s * (x - 0.04f), s * 0.30f, s * (x + 0.05f), s * 0.26f, s * x, s * 0.20f)
                }
                drawPath(steam, color = tint, style = strokeSub)
            }
        }

        PresetLogoId.MILK_TEA -> {
            // Ly trà sữa nắp vòm + ống hút + hạt trân châu
            val cup = Path().apply {
                moveTo(s * 0.30f, s * 0.40f)
                lineTo(s * 0.70f, s * 0.40f)
                lineTo(s * 0.64f, s * 0.79f)
                lineTo(s * 0.36f, s * 0.79f)
                close()
            }
            drawPath(cup, color = tint, style = strokeRound)
            drawLine(tint, Offset(s * 0.26f, s * 0.40f), Offset(s * 0.74f, s * 0.40f), strokeWidth = strokeBase, cap = StrokeCap.Round)
            drawLine(tint, Offset(s * 0.55f, s * 0.19f), Offset(s * 0.48f, s * 0.54f), strokeWidth = strokeSub.width, cap = StrokeCap.Round)
            for (pt in listOf(Offset(0.43f, 0.70f), Offset(0.51f, 0.72f), Offset(0.57f, 0.68f))) {
                drawCircle(color = tint, radius = s * 0.036f, center = Offset(s * pt.x, s * pt.y))
            }
        }

        PresetLogoId.VEGGIE -> {
            // Cặp lá rau củ tươi sạch + gân lá
            val leafMain = Path().apply {
                moveTo(s * 0.26f, s * 0.74f)
                cubicTo(s * 0.24f, s * 0.40f, s * 0.48f, s * 0.22f, s * 0.76f, s * 0.24f)
                cubicTo(s * 0.76f, s * 0.54f, s * 0.58f, s * 0.75f, s * 0.26f, s * 0.74f)
                close()
            }
            drawPath(leafMain, color = tint, style = strokeRound)
            val vein = Path().apply {
                moveTo(s * 0.24f, s * 0.76f)
                cubicTo(s * 0.40f, s * 0.60f, s * 0.52f, s * 0.46f, s * 0.65f, s * 0.34f)
            }
            drawPath(vein, color = tint, style = strokeSub)
            drawLine(tint, Offset(s * 0.45f, s * 0.55f), Offset(s * 0.43f, s * 0.42f), strokeWidth = strokeThin, cap = StrokeCap.Round)
            drawLine(tint, Offset(s * 0.52f, s * 0.48f), Offset(s * 0.63f, s * 0.50f), strokeWidth = strokeThin, cap = StrokeCap.Round)
        }

        PresetLogoId.FASHION -> {
            // Áo thun / Thời trang
            val shirt = Path().apply {
                moveTo(s * 0.36f, s * 0.24f)
                cubicTo(s * 0.42f, s * 0.33f, s * 0.58f, s * 0.33f, s * 0.64f, s * 0.24f)
                lineTo(s * 0.80f, s * 0.35f)
                lineTo(s * 0.71f, s * 0.48f)
                lineTo(s * 0.63f, s * 0.43f)
                lineTo(s * 0.63f, s * 0.77f)
                lineTo(s * 0.37f, s * 0.77f)
                lineTo(s * 0.37f, s * 0.43f)
                lineTo(s * 0.29f, s * 0.48f)
                lineTo(s * 0.20f, s * 0.35f)
                close()
            }
            drawPath(shirt, color = tint, style = strokeRound)
        }

        PresetLogoId.NOODLE -> {
            // Tô phở / bún + đôi đũa
            val bowl = Path().apply {
                moveTo(s * 0.22f, s * 0.48f)
                lineTo(s * 0.78f, s * 0.48f)
                cubicTo(s * 0.76f, s * 0.72f, s * 0.62f, s * 0.77f, s * 0.50f, s * 0.77f)
                cubicTo(s * 0.38f, s * 0.77f, s * 0.24f, s * 0.72f, s * 0.22f, s * 0.48f)
                close()
            }
            drawPath(bowl, color = tint, style = strokeRound)
            drawLine(tint, Offset(s * 0.32f, s * 0.25f), Offset(s * 0.74f, s * 0.34f), strokeWidth = strokeThin, cap = StrokeCap.Round)
            drawLine(tint, Offset(s * 0.32f, s * 0.34f), Offset(s * 0.74f, s * 0.27f), strokeWidth = strokeThin, cap = StrokeCap.Round)
            drawLine(tint, Offset(s * 0.38f, s * 0.81f), Offset(s * 0.62f, s * 0.81f), strokeWidth = strokeBase, cap = StrokeCap.Round)
        }

        PresetLogoId.GROCERY -> {
            // Giỏ mua hàng tạp hóa
            val basket = Path().apply {
                moveTo(s * 0.23f, s * 0.44f)
                lineTo(s * 0.77f, s * 0.44f)
                lineTo(s * 0.69f, s * 0.76f)
                lineTo(s * 0.31f, s * 0.76f)
                close()
            }
            drawPath(basket, color = tint, style = strokeRound)
            drawLine(tint, Offset(s * 0.35f, s * 0.44f), Offset(s * 0.45f, s * 0.25f), strokeWidth = strokeSub.width, cap = StrokeCap.Round)
            drawLine(tint, Offset(s * 0.65f, s * 0.44f), Offset(s * 0.55f, s * 0.25f), strokeWidth = strokeSub.width, cap = StrokeCap.Round)
            drawLine(tint, Offset(s * 0.42f, s * 0.54f), Offset(s * 0.44f, s * 0.67f), strokeWidth = strokeThin, cap = StrokeCap.Round)
            drawLine(tint, Offset(s * 0.58f, s * 0.54f), Offset(s * 0.56f, s * 0.67f), strokeWidth = strokeThin, cap = StrokeCap.Round)
        }

        PresetLogoId.BAKERY -> {
            // Bánh kem / Tiệm bánh ngọt
            drawRoundRect(
                color = tint,
                topLeft = Offset(s * 0.24f, s * 0.50f),
                size = Size(s * 0.52f, s * 0.27f),
                cornerRadius = CornerRadius(s * 0.06f, s * 0.06f),
                style = strokeRound
            )
            val icing = Path().apply {
                moveTo(s * 0.25f, s * 0.58f)
                cubicTo(s * 0.34f, s * 0.66f, s * 0.42f, s * 0.52f, s * 0.50f, s * 0.60f)
                cubicTo(s * 0.58f, s * 0.66f, s * 0.66f, s * 0.52f, s * 0.75f, s * 0.59f)
            }
            drawPath(icing, color = tint, style = strokeSub)
            drawLine(tint, Offset(s * 0.50f, s * 0.50f), Offset(s * 0.50f, s * 0.34f), strokeWidth = strokeSub.width, cap = StrokeCap.Round)
            drawCircle(color = tint, radius = s * 0.045f, center = Offset(s * 0.50f, s * 0.25f))
        }

        PresetLogoId.HARDWARE -> {
            // Cờ lê & Tia điện (Điện nước / Vật tư)
            drawCircle(color = tint, radius = s * 0.14f, center = Offset(s * 0.38f, s * 0.38f), style = strokeRound)
            drawLine(tint, Offset(s * 0.48f, s * 0.48f), Offset(s * 0.74f, s * 0.74f), strokeWidth = strokeBase * 1.25f, cap = StrokeCap.Round)
            val bolt = Path().apply {
                moveTo(s * 0.67f, s * 0.22f)
                lineTo(s * 0.56f, s * 0.40f)
                lineTo(s * 0.68f, s * 0.40f)
                lineTo(s * 0.58f, s * 0.57f)
            }
            drawPath(bolt, color = tint, style = strokeSub)
        }

        PresetLogoId.TECH -> {
            // Điện thoại thông minh
            drawRoundRect(
                color = tint,
                topLeft = Offset(s * 0.32f, s * 0.20f),
                size = Size(s * 0.36f, s * 0.60f),
                cornerRadius = CornerRadius(s * 0.07f, s * 0.07f),
                style = strokeRound
            )
            drawLine(tint, Offset(s * 0.44f, s * 0.27f), Offset(s * 0.56f, s * 0.27f), strokeWidth = strokeThin, cap = StrokeCap.Round)
            drawCircle(color = tint, radius = s * 0.032f, center = Offset(s * 0.50f, s * 0.71f))
        }

        PresetLogoId.PHARMACY -> {
            // Dấu cộng Nhà thuốc / Chăm sóc sức khỏe
            val cross = Path().apply {
                moveTo(s * 0.41f, s * 0.23f)
                lineTo(s * 0.59f, s * 0.23f)
                lineTo(s * 0.59f, s * 0.41f)
                lineTo(s * 0.77f, s * 0.41f)
                lineTo(s * 0.77f, s * 0.59f)
                lineTo(s * 0.59f, s * 0.59f)
                lineTo(s * 0.59f, s * 0.77f)
                lineTo(s * 0.41f, s * 0.77f)
                lineTo(s * 0.41f, s * 0.59f)
                lineTo(s * 0.23f, s * 0.59f)
                lineTo(s * 0.23f, s * 0.41f)
                lineTo(s * 0.41f, s * 0.41f)
                close()
            }
            drawPath(cross, color = tint, style = strokeRound)
        }
    }
}
