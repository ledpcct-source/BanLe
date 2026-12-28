package com.kitsoft.quanlysan.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.BusinessModel
import com.kitsoft.quanlysan.config.BusinessPresetJson
import com.kitsoft.quanlysan.config.BusinessPresetLoader
import com.kitsoft.quanlysan.config.CheDoVanHanh
import com.kitsoft.quanlysan.config.OperatingMode
import com.kitsoft.quanlysan.config.ShopPreferences
import com.kitsoft.quanlysan.data.KhoRepository
import com.kitsoft.quanlysan.data.lan.PosChangeBus
import com.kitsoft.quanlysan.data.local.LocalSqliteService
import com.kitsoft.quanlysan.printer.InvoicePaperFormat
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.theme.ThemePreferences
import com.kitsoft.quanlysan.ui.design.LocalWindowSizeInfo
import kotlinx.coroutines.launch

/**
 * Hộp thoại đề xuất tải Danh sách Món / Dịch vụ, Giá mẫu & Bàn/Đơn mẫu từ Firebase theo Loại hình kinh doanh
 * ngay khi chủ cửa hàng đăng nhập lần đầu tiên (tuân thủ AGENTS.md & chính sách App Store / Google Play).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FirstLoginSampleOnboardingDialog(
    accountSlotId: String,
    assignedBusinessCode: String,
    assignedBusinessTitle: String,
    allowedLicenseModels: List<String>,
    onFinished: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val windowInfo = LocalWindowSizeInfo.current
    val maxDialogH = (windowInfo.heightDp * 0.95f).coerceAtLeast(340.dp)

    val lockedLicenseCode = remember(allowedLicenseModels, assignedBusinessCode) {
        val fromLic = allowedLicenseModels.firstOrNull { it.isNotBlank() && !it.equals("ALL", ignoreCase = true) }
        (fromLic ?: assignedBusinessCode.takeIf { it.isNotBlank() && !it.equals("ALL", ignoreCase = true) })
            ?.trim()
            ?.uppercase()
            .orEmpty()
    }
    val canChooseAnyIndustry = remember(allowedLicenseModels) {
        allowedLicenseModels.isEmpty() || allowedLicenseModels.any { it.equals("ALL", ignoreCase = true) }
    }

    var isLoadingCatalog by remember { mutableStateOf(true) }
    var catalogList by remember { mutableStateOf<List<BusinessPresetJson>>(emptyList()) }
    var selectedCode by remember {
        mutableStateOf(lockedLicenseCode.ifBlank { AppConfig.businessModel.name })
    }
    var activePreset by remember { mutableStateOf<BusinessPresetJson?>(null) }
    var loadSampleChecked by remember { mutableStateOf(true) }
    var selectedPaperFormat by remember { mutableStateOf(ShopPreferences.invoicePaperFormat) }
    var isApplying by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(lockedLicenseCode) {
        isLoadingCatalog = true
        val fetchedList = BusinessPresetLoader.fetchCloudCatalogList(forceNetwork = true)
        catalogList = fetchedList
        val targetCode = when {
            lockedLicenseCode.isNotBlank() -> lockedLicenseCode
            fetchedList.any { it.maMoHinh.equals(selectedCode, ignoreCase = true) } -> selectedCode
            fetchedList.isNotEmpty() -> fetchedList.first().maMoHinh
            else -> BusinessModel.CAFE_QUAN_AN.name
        }
        selectedCode = targetCode
        val preset = fetchedList.firstOrNull { it.maMoHinh.equals(targetCode, ignoreCase = true) }
            ?: BusinessPresetLoader.fetchPresetByCode(targetCode, preferCloud = true)
        activePreset = preset
        if (preset != null && preset.khoGiayGoiY.isNotBlank()) {
            selectedPaperFormat = InvoicePaperFormat.fromCode(preset.khoGiayGoiY)
        }
        isLoadingCatalog = false
    }

    fun selectIndustryCode(code: String) {
        selectedCode = code
        val cached = catalogList.firstOrNull { it.maMoHinh.equals(code, ignoreCase = true) }
        if (cached != null) {
            activePreset = cached
            if (cached.khoGiayGoiY.isNotBlank()) {
                selectedPaperFormat = InvoicePaperFormat.fromCode(cached.khoGiayGoiY)
            }
        } else {
            scope.launch {
                val loaded = BusinessPresetLoader.fetchPresetByCode(code, preferCloud = true)
                if (loaded != null) {
                    activePreset = loaded
                    if (loaded.khoGiayGoiY.isNotBlank()) {
                        selectedPaperFormat = InvoicePaperFormat.fromCode(loaded.khoGiayGoiY)
                    }
                }
            }
        }
    }

    fun applyAndEnter(shouldLoadSample: Boolean) {
        if (isApplying) return
        isApplying = true
        errorMsg = null
        scope.launch {
            runCatching {
                val resolvedPreset = activePreset
                    ?: BusinessPresetLoader.fetchPresetByCode(selectedCode, preferCloud = true)
                    ?: BusinessPresetJson(
                        maMoHinh = selectedCode.ifBlank { BusinessModel.CAFE_QUAN_AN.name },
                        tenMoHinh = assignedBusinessTitle.ifBlank { BusinessModel.CAFE_QUAN_AN.title }
                    )
                val engineModel = resolvedPreset.resolveEngineBusinessModel()

                AppConfig.updateBusinessModel(engineModel)
                ThemePreferences.saveLayoutAndUnit(
                    ThemePreferences.gridColumns,
                    resolvedPreset.resolvedUnitTitle(),
                    resolvedPreset.resolvedUnitLower()
                )
                if (!OperatingMode.LOCK_PUBLIC_SINGLE_INVOICE_MODE && resolvedPreset.cheDoMacDinh.isNotBlank()) {
                    OperatingMode.applyPreset(CheDoVanHanh.fromCode(resolvedPreset.cheDoMacDinh))
                }
                ShopPreferences.saveInvoicePaperFormat(selectedPaperFormat, markChosenOnce = true)

                LocalSqliteService.applyCloudOrCustomBusinessPreset(
                    preset = resolvedPreset,
                    loadSampleItems = shouldLoadSample,
                    resetUnusedSampleBeforeLoad = true
                ).getOrThrow()

                runCatching { KhoRepository.refreshAll() }
                PosChangeBus.bump(PosChangeBus.SCOPE_CONFIG, remote = false)
                BusinessPresetLoader.markSampleOnboardingCompleted(accountSlotId)
            }.onSuccess {
                isApplying = false
                onFinished()
            }.onFailure { err ->
                isApplying = false
                errorMsg = err.message ?: "Không thể áp dụng dữ liệu mẫu!"
            }
        }
    }

    Dialog(
        onDismissRequest = {
            if (!isApplying) {
                BusinessPresetLoader.markSampleOnboardingCompleted(accountSlotId)
                onFinished()
            }
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .widthIn(max = com.kitsoft.quanlysan.ui.design.PosDialogSize.STANDARD.desktopMaxWidth)
                .fillMaxWidth(0.94f)
                .heightIn(max = maxDialogH),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(if (windowInfo.isFoldableCover) 14.dp else 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Thiết lập dữ liệu lần đầu",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )

                if (isLoadingCatalog) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                        Text("Đang kiểm tra danh mục mẫu trên đám mây...", fontSize = 13.sp, color = PosColors.TextSecondary)
                    }
                } else {
                    val preset = activePreset
                    val displayIcon = preset?.resolvedIcon() ?: "🏪"
                    val displayTitle = preset?.resolvedTitle()?.ifBlank { assignedBusinessTitle }
                        ?: assignedBusinessTitle.ifBlank { AppConfig.businessModel.title }
                    val sampleMenuCount = preset?.danhSachMon?.size ?: 0
                    val sampleTableCount = preset?.danhSachBan?.size ?: 0
                    val unitLower = preset?.resolvedUnitLower() ?: "bàn"

                    // 1. Loại hình kinh doanh
                    if (!canChooseAnyIndustry && lockedLicenseCode.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(displayIcon, fontSize = 24.sp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = displayTitle,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "$sampleMenuCount món & giá mẫu • $sampleTableCount $unitLower mẫu",
                                        fontSize = 12.sp,
                                        color = PosColors.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "Chọn loại hình kinh doanh",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            catalogList.forEach { cat ->
                                val isSel = cat.maMoHinh.equals(selectedCode, ignoreCase = true)
                                Surface(
                                    onClick = { selectIndustryCode(cat.maMoHinh) },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                    )
                                ) {
                                    Text(
                                        text = "${cat.resolvedIcon()} ${cat.resolvedTitle()}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isSel) Color.White else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)
                                    )
                                }
                            }
                        }
                    }

                    // 2. Đề xuất tải danh sách Món / Dịch vụ & Giá mẫu
                    Text(
                        text = "Danh sách món & dịch vụ mẫu",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Surface(
                        onClick = { loadSampleChecked = true },
                        shape = RoundedCornerShape(12.dp),
                        color = if (loadSampleChecked) PosColors.Emerald.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            width = if (loadSampleChecked) 1.5.dp else 1.dp,
                            color = if (loadSampleChecked) PosColors.Emerald else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (loadSampleChecked) Icons.Default.CheckCircle else Icons.Default.CloudDownload,
                                    contentDescription = null,
                                    tint = if (loadSampleChecked) PosColors.Emerald else PosColors.TextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "Tải danh sách mẫu ($sampleMenuCount món • $sampleTableCount $unitLower)",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (loadSampleChecked) PosColors.Emerald else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            val previewItems = remember(preset) {
                                preset?.danhSachMon?.take(5).orEmpty()
                            }
                            if (previewItems.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    previewItems.forEach { m ->
                                        val pricePart = if (m.donGia > 0L) " • ${formatSampleMoney(m.donGia)}đ" else ""
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                                        ) {
                                            Text(
                                                text = "${m.tenFood}$pricePart",
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                    if (sampleMenuCount > previewItems.size) {
                                        Text(
                                            text = "+${sampleMenuCount - previewItems.size} món...",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = PosColors.TextSecondary,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(vertical = 3.dp, horizontal = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Surface(
                        onClick = { loadSampleChecked = false },
                        shape = RoundedCornerShape(12.dp),
                        color = if (!loadSampleChecked) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            width = if (!loadSampleChecked) 1.5.dp else 1.dp,
                            color = if (!loadSampleChecked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (!loadSampleChecked) Icons.Default.CheckCircle else Icons.Default.Edit,
                                contentDescription = null,
                                tint = if (!loadSampleChecked) MaterialTheme.colorScheme.primary else PosColors.TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Tự nhập thực đơn từ đầu (Không tải mẫu)",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (!loadSampleChecked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // 3. Khổ giấy máy in hóa đơn
                    Text(
                        text = "Khổ giấy in hóa đơn",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        listOf(
                            InvoicePaperFormat.POS_80,
                            InvoicePaperFormat.POS_58,
                            InvoicePaperFormat.A4,
                            InvoicePaperFormat.A5
                        ).forEach { fmt ->
                            val isSel = selectedPaperFormat == fmt
                            Surface(
                                onClick = { selectedPaperFormat = fmt },
                                shape = RoundedCornerShape(9.dp),
                                color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                border = BorderStroke(
                                    1.dp,
                                    if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 7.dp, horizontal = 4.dp)) {
                                    Text(
                                        text = fmt.shortLabel,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isSel) Color.White else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                if (errorMsg != null) {
                    Text(
                        text = errorMsg!!,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            if (!isApplying) {
                                BusinessPresetLoader.markSampleOnboardingCompleted(accountSlotId)
                                onFinished()
                            }
                        },
                        enabled = !isApplying,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Để sau", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                    Button(
                        onClick = { applyAndEnter(loadSampleChecked) },
                        enabled = !isApplying && !isLoadingCatalog,
                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = if (isApplying) "Đang thiết lập..." else "Hoàn tất & Vào bán hàng",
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

private fun formatSampleMoney(value: Long): String {
    val raw = value.coerceAtLeast(0L).toString()
    val sb = StringBuilder()
    var count = 0
    for (i in raw.length - 1 downTo 0) {
        sb.append(raw[i])
        count++
        if (count == 3 && i > 0) {
            sb.append(',')
            count = 0
        }
    }
    return sb.reverse().toString()
}
