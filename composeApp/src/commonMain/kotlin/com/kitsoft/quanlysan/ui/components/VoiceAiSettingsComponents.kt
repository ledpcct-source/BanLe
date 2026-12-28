package com.kitsoft.quanlysan.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kitsoft.quanlysan.model.D_FOOD_MON
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.ui.design.FilterPill
import com.kitsoft.quanlysan.ui.design.LocalWindowSizeInfo
import com.kitsoft.quanlysan.ui.design.PosSearchField
import com.kitsoft.quanlysan.ui.design.StatusPill
import com.kitsoft.quanlysan.utils.containsVietnamese
import com.kitsoft.quanlysan.voice.OfflineVoiceAiStatus
import com.kitsoft.quanlysan.voice.PosVoiceOrderParser
import com.kitsoft.quanlysan.voice.VoiceDictionaryManager
import com.kitsoft.quanlysan.voice.VoiceOrderPlatform
import com.kitsoft.quanlysan.voice.VoicePlatformBridge

@Composable
fun VoiceAiSettingsSubPanel(
    catalog: List<D_FOOD_MON> = emptyList(),
    onShowFlash: (title: String, sub: String) -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(Unit) {
        VoiceDictionaryManager.ensureInitializedAndHotReload()
    }

    val dictConfig by VoiceDictionaryManager.configFlow.collectAsState()
    val offlineAiState by VoicePlatformBridge.offlineAiStateFlow.collectAsState()
    var showDictDialog by remember { mutableStateOf(false) }
    var showTrainingStudio by remember { mutableStateOf(false) }
    val devRepoPath = remember { VoicePlatformBridge.getDevRepoDictionaryFilePath() }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1. Công tắc: Chỉ nhận diện món đã có sẵn trong Thực đơn (chặn tạo món 0đ khi ồn)
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.24f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Inventory2,
                    contentDescription = null,
                    tint = if (dictConfig.onlyMatchExistingCatalog) PosColors.Emerald else PosColors.Slate,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Chỉ nhận món có sẵn trong Thực đơn",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = dictConfig.onlyMatchExistingCatalog,
                    onCheckedChange = { checked ->
                        VoiceDictionaryManager.saveConfig(dictConfig.copy(onlyMatchExistingCatalog = checked))
                        onShowFlash(
                            if (checked) "CHỈ KHỚP KHO MÓN" else "CHO PHÉP TẠO MÓN MỚI",
                            if (checked) "Bỏ qua mọi cụm từ không có trong Thực đơn quán" else "Tự thêm món mới khi đọc rõ số lượng & đơn vị"
                        )
                    }
                )
            }
        }

        // 2. Công tắc: Lọc tạp âm 1 từ & loại bỏ câu trò chuyện dài
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.24f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.GraphicEq,
                    contentDescription = null,
                    tint = if (dictConfig.filterNoiseAndChatter) PosColors.Blue else PosColors.Slate,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Lọc từ nhiễu đơn lẻ & câu trò chuyện (> ${dictConfig.maxWordsForNewDish} từ)",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = dictConfig.filterNoiseAndChatter,
                    onCheckedChange = { checked ->
                        VoiceDictionaryManager.saveConfig(dictConfig.copy(filterNoiseAndChatter = checked))
                        onShowFlash(
                            if (checked) "ĐÃ BẬT LỌC TIẾNG ỒN" else "ĐÃ TẮT LỌC TIẾNG ỒN",
                            if (checked) "Tự động loại bỏ từ đơn trôi nổi & câu nói chuyện dài" else "Giữ nguyên văn câu thu âm"
                        )
                    }
                )
            }
        }

        // 3. Từ điển sửa lỗi giọng nói JSON + Phòng Huấn Luyện Giọng Nói Trực Tiếp
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.24f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = null,
                    tint = PosColors.Indigo,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Từ điển & Huấn luyện giọng nói (${dictConfig.phraseCorrections.size} mẫu)",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!devRepoPath.isNullOrBlank()) {
                        Text(
                            text = "Dev Mode: Tự động lưu vào composeResources/files/voice_dictionary.json",
                            fontSize = 11.sp,
                            color = PosColors.Emerald,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (VoiceOrderPlatform.isSupported) {
                    Button(
                        onClick = {
                            VoiceDictionaryManager.ensureInitializedAndHotReload()
                            showTrainingStudio = true
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Huấn luyện", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }
                if (VoicePlatformBridge.supportsExternalJsonFile) {
                    OutlinedButton(
                        onClick = {
                            val ok = VoicePlatformBridge.openExternalDictionaryInEditor()
                            if (ok) {
                                onShowFlash("ĐÃ MỞ FILE JSON", VoicePlatformBridge.getExternalDictionaryFilePath())
                            } else {
                                showDictDialog = true
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text("Mở JSON", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }
                Button(
                    onClick = {
                        VoiceDictionaryManager.ensureInitializedAndHotReload()
                        showDictDialog = true
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.Indigo),
                    modifier = Modifier.height(32.dp)
                ) {
                    Text("Từ điển", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            }
        }

        // 4. Gói AI Giọng nói Tiếng Việt Offline (sherpa-onnx Zipformer-Vi + Silero VAD, Apache-2.0) trên Desktop
        if (VoicePlatformBridge.supportsOfflineAiEngine) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = PosColors.EmeraldBg.copy(alpha = 0.35f),
                border = BorderStroke(1.dp, PosColors.Emerald.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = null,
                            tint = PosColors.Emerald,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "AI Giọng nói Offline (Zipformer-Vi • Apache-2.0)",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )

                        when (offlineAiState.status) {
                            OfflineVoiceAiStatus.READY -> {
                                StatusPill(
                                    text = if (offlineAiState.preferOfflineEngine) "Đang bật (${offlineAiState.installedSizeMb} MB)" else "Đã tải",
                                    color = if (offlineAiState.preferOfflineEngine) PosColors.Emerald else PosColors.Slate,
                                    filled = offlineAiState.preferOfflineEngine
                                )
                            }

                            OfflineVoiceAiStatus.DOWNLOADING -> {
                                StatusPill(
                                    text = "${offlineAiState.progressPercent}%",
                                    color = PosColors.Blue,
                                    filled = true
                                )
                            }

                            else -> {
                                Button(
                                    onClick = { VoicePlatformBridge.downloadAndInstallOfflineAiModel() },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                                    modifier = Modifier.height(32.dp)
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Tải AI (~34 MB)", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }

                    when (offlineAiState.status) {
                        OfflineVoiceAiStatus.DOWNLOADING -> {
                            LinearProgressIndicator(
                                progress = { (offlineAiState.progressPercent / 100f).coerceIn(0f, 1f) },
                                color = PosColors.Emerald,
                                modifier = Modifier.fillMaxWidth().height(6.dp)
                            )
                            Text(
                                text = offlineAiState.statusMessage,
                                fontSize = 11.5.sp,
                                color = PosColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        OfflineVoiceAiStatus.READY -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Thu âm Offline trực tiếp (lọc ồn VAD & ưu tiên Thực đơn)",
                                    fontSize = 12.sp,
                                    color = PosColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = {
                                        VoicePlatformBridge.deleteOfflineAiModel()
                                        onShowFlash("ĐÃ XÓA GÓI AI OFFLINE", "Đã chuyển về chế độ Micro trình duyệt gọn góc phải")
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.height(30.dp)
                                ) {
                                    Text("Xóa gói", fontSize = 11.5.sp, color = PosColors.Rose, maxLines = 1, softWrap = false)
                                }
                                Switch(
                                    checked = offlineAiState.preferOfflineEngine,
                                    onCheckedChange = { enabled ->
                                        VoicePlatformBridge.setPreferOfflineAiEngine(enabled)
                                        onShowFlash(
                                            if (enabled) "DÙNG AI GIỌNG NÓI OFFLINE" else "DÙNG MICRO TRÌNH DUYỆT",
                                            if (enabled) "Nhận diện 100% Offline không cần cửa sổ trình duyệt" else "Sử dụng hộp Micro nhỏ góc dưới bên phải"
                                        )
                                    }
                                )
                            }
                        }

                        OfflineVoiceAiStatus.ERROR -> {
                            Text(
                                text = offlineAiState.errorMessage ?: "Tải gói AI chưa hoàn tất, vui lòng thử lại.",
                                fontSize = 11.5.sp,
                                color = PosColors.Rose,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        else -> {}
                    }
                }
            }
        }
    }

    if (showDictDialog) {
        VoiceDictionaryEditorDialog(
            onDismiss = { showDictDialog = false },
            onOpenTrainingStudio = {
                showDictDialog = false
                showTrainingStudio = true
            },
            onShowFlash = onShowFlash
        )
    }

    if (showTrainingStudio) {
        VoiceTrainingStudioDialog(
            catalog = catalog,
            onDismiss = { showTrainingStudio = false },
            onShowFlash = onShowFlash
        )
    }
}

/**
 * Phòng Huấn Luyện Giọng Nói Trực Tiếp Theo Thực Đơn:
 *  - Người dùng chọn món bất kỳ trong Thực đơn, bật Micro và đọc thử tên món 1 - 3 lần theo đúng giọng thực tế.
 *  - Bất cứ khi nào bộ nhận diện nghe ra biến thể lệch chữ/lệch nghĩa (VD: đọc "Khoai tây chiên" mà máy nghe ra "thầy tự chiền"),
 *    hệ thống TỰ ĐỘNG bắt cặp `"thầy tự chiền" -> "Khoai tây chiên"` lưu vào `voice_dictionary.json`.
 *  - Khi chạy Desktop ở chế độ Dev (`run-desktop.bat`), dữ liệu huấn luyện ghi thẳng vào
 *    `composeApp/src/commonMain/composeResources/files/voice_dictionary.json` để đóng gói thành tri thức sẵn có cho mọi bản build sau!
 */
@Composable
fun VoiceTrainingStudioDialog(
    catalog: List<D_FOOD_MON>,
    onDismiss: () -> Unit,
    onShowFlash: (title: String, sub: String) -> Unit
) {
    val windowInfo = LocalWindowSizeInfo.current
    val maxDialogHeight = (windowInfo.heightDp * 0.94f).coerceAtLeast(380.dp)
    val dictConfig by VoiceDictionaryManager.configFlow.collectAsState()
    val voiceState by VoiceOrderPlatform.stateFlow.collectAsState()
    val devRepoPath = remember { VoicePlatformBridge.getDevRepoDictionaryFilePath() }

    val realDishes = remember(catalog) {
        catalog.filter { it.donGia > 0L || it.isGiaDong }
    }

    var searchQuery by remember { mutableStateOf("") }
    var selectedDishId by remember(realDishes) {
        mutableStateOf(realDishes.firstOrNull()?.idFood ?: 0L)
    }
    var customTargetName by remember { mutableStateOf("") }
    var sessionLogs by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) } // (spokenKey, targetDish)

    val selectedDish = remember(realDishes, selectedDishId) {
        realDishes.firstOrNull { it.idFood == selectedDishId }
    }
    val activeTargetName = remember(selectedDish, customTargetName) {
        selectedDish?.tenFood ?: customTargetName.trim()
    }
    val latestTargetName by rememberUpdatedState(activeTargetName)

    DisposableEffect(Unit) {
        onDispose {
            if (VoiceOrderPlatform.stateFlow.value.isListening) {
                VoiceOrderPlatform.stopContinuousListening()
            }
        }
    }

    val filteredDishes = remember(realDishes, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) realDishes
        else realDishes.filter { it.tenFood.containsVietnamese(q) }
    }

    val activeAliases = remember(dictConfig.phraseCorrections, activeTargetName) {
        VoiceDictionaryManager.getLearnedAliasesForDish(activeTargetName)
    }

    fun moveDishStep(delta: Int) {
        if (realDishes.isEmpty()) return
        val currIdx = realDishes.indexOfFirst { it.idFood == selectedDishId }.coerceAtLeast(0)
        val nextIdx = (currIdx + delta + realDishes.size) % realDishes.size
        selectedDishId = realDishes[nextIdx].idFood
    }

    fun toggleStudioMic() {
        if (voiceState.isListening) {
            VoiceOrderPlatform.stopContinuousListening()
        } else {
            VoicePlatformBridge.updateCatalogHotwordsHint(realDishes)
            VoiceOrderPlatform.startContinuousListening { spoken ->
                val target = latestTargetName.trim()
                if (target.isEmpty()) return@startContinuousListening
                val cleanKey = PosVoiceOrderParser.extractCleanTrainingPhrase(spoken)
                if (cleanKey.isEmpty()) return@startContinuousListening

                if (cleanKey.equals(target, ignoreCase = true)) {
                    sessionLogs = (listOf("✅ Chuẩn 100%: \"$cleanKey\"" to target) + sessionLogs).take(8)
                } else {
                    val res = VoiceDictionaryManager.upsertPhraseCorrection(cleanKey, target)
                    if (res != null) {
                        sessionLogs = (listOf(res.learnedKey to res.targetName) + sessionLogs).take(8)
                    }
                }
            }
        }
    }

    Dialog(
        onDismissRequest = {
            if (voiceState.isListening) VoiceOrderPlatform.stopContinuousListening()
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .widthIn(max = com.kitsoft.quanlysan.ui.design.PosDialogSize.WIDE.desktopMaxWidth)
                .fillMaxWidth(if (windowInfo.isPhone) 0.96f else 0.92f)
                .heightIn(max = maxDialogHeight),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "🎯 Phòng Huấn luyện Giọng nói theo Menu",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            if (voiceState.isListening) VoiceOrderPlatform.stopContinuousListening()
                            onDismiss()
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Đóng")
                    }
                }

                if (!devRepoPath.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = PosColors.EmeraldBg.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, PosColors.Emerald.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "💾 Dev Desktop: Mọi mẫu bạn tập đọc được ghi thẳng vào composeResources/files/voice_dictionary.json để đóng gói sẵn cho bản build sau!",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PosColors.EmeraldDark,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }

                // Khung món đang tập đọc & nút Micro thu mẫu trực tiếp
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = PosColors.BlueBg.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, if (voiceState.isListening) PosColors.Rose else PosColors.Blue.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (realDishes.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { moveDishStep(-1) },
                                    contentPadding = PaddingValues(horizontal = 8.dp),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.height(34.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Món trước", modifier = Modifier.size(18.dp))
                                }

                                Column(
                                    modifier = Modifier.weight(1f),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = activeTargetName.ifBlank { "Chọn 1 món bên dưới" },
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = PosColors.Blue,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Đã học ${activeAliases.size} biến thể phát âm • Hãy đọc thử 1–3 lần bằng giọng tự nhiên",
                                        fontSize = 11.5.sp,
                                        color = PosColors.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                OutlinedButton(
                                    onClick = { moveDishStep(+1) },
                                    contentPadding = PaddingValues(horizontal = 8.dp),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.height(34.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Món tiếp", modifier = Modifier.size(18.dp))
                                }
                            }
                        } else {
                            OutlinedTextField(
                                value = customTargetName,
                                onValueChange = { customTargetName = it },
                                label = { Text("Nhập tên món chuẩn muốn tập đọc (VD: Khoai tây chiên)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = { toggleStudioMic() },
                                enabled = activeTargetName.isNotBlank(),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (voiceState.isListening) PosColors.Rose else PosColors.Emerald
                                ),
                                modifier = Modifier.height(40.dp)
                            ) {
                                Icon(
                                    imageVector = if (voiceState.isListening) Icons.Default.Close else Icons.Default.Mic,
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (voiceState.isListening) "Dừng thu mẫu" else "Bấm Micro & Đọc tên món",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }

                            Text(
                                text = when {
                                    voiceState.partialTranscript.isNotBlank() -> "🎙️ ${voiceState.partialTranscript}"
                                    voiceState.isListening -> "Đang nghe... hãy đọc \"$activeTargetName\""
                                    else -> "Bấm nút xanh rồi đọc tên món như lúc bán hàng"
                                },
                                fontSize = 12.sp,
                                color = if (voiceState.isListening) PosColors.Rose else PosColors.TextSecondary,
                                fontWeight = if (voiceState.isListening) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        // Các biến thể đã học của món đang chọn
                        if (activeAliases.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Biến thể đã nhớ:",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PosColors.EmeraldDark,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                activeAliases.forEach { alias ->
                                    Surface(
                                        shape = RoundedCornerShape(7.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, PosColors.Emerald.copy(alpha = 0.45f)),
                                        modifier = Modifier.clickable {
                                            VoiceDictionaryManager.removePhraseCorrection(alias)
                                        }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "\"$alias\"",
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                            Icon(
                                                imageVector = Icons.Default.Clear,
                                                contentDescription = "Xóa biến thể",
                                                tint = PosColors.Rose,
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Nhật ký các mẫu vừa thu được trong phiên tập
                        if (sessionLogs.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                sessionLogs.forEach { (learnedKey, target) ->
                                    val isExactLog = learnedKey.startsWith("✅")
                                    Surface(
                                        shape = RoundedCornerShape(7.dp),
                                        color = PosColors.EmeraldBg,
                                        border = BorderStroke(1.dp, PosColors.Emerald.copy(alpha = 0.4f))
                                    ) {
                                        Text(
                                            text = if (isExactLog) learnedKey else "🧠 \"$learnedKey\" ➔ $target",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = PosColors.EmeraldDark,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Danh sách chọn món nhanh trong Thực đơn (Bảng gọn + Thanh tìm kiếm cùng hàng)
                if (realDishes.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PosSearchField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = "Tìm món trong Thực đơn để tập đọc...",
                            modifier = Modifier.weight(1f)
                        )
                        if (VoicePlatformBridge.supportsExternalJsonFile) {
                            OutlinedButton(
                                onClick = {
                                    VoicePlatformBridge.openExternalDictionaryInEditor()
                                    onShowFlash("ĐÃ MỞ FILE JSON", VoicePlatformBridge.getExternalDictionaryFilePath())
                                },
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                modifier = Modifier.height(38.dp)
                            ) {
                                Text("Xem file JSON", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Tên món trong Thực đơn", fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                Text("Mẫu đã học", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 220.dp)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                filteredDishes.forEachIndexed { idx, mon ->
                                    val isSelected = mon.idFood == selectedDishId
                                    val aliasCount = remember(dictConfig.phraseCorrections, mon.tenFood) {
                                        VoiceDictionaryManager.getLearnedAliasesForDish(mon.tenFood).size
                                    }
                                    val rowBg = when {
                                        isSelected -> PosColors.BlueBg.copy(alpha = 0.7f)
                                        idx % 2 == 1 -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.16f)
                                        else -> Color.Transparent
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(rowBg)
                                            .clickable { selectedDishId = mon.idFood }
                                            .padding(horizontal = 12.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = mon.tenFood,
                                            fontSize = 12.5.sp,
                                            fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium,
                                            color = if (isSelected) PosColors.Blue else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        StatusPill(
                                            text = if (aliasCount > 0) "$aliasCount biến thể" else "Chưa tập",
                                            color = if (aliasCount > 0) PosColors.Emerald else PosColors.Slate,
                                            filled = aliasCount > 0
                                        )
                                    }
                                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceDictionaryEditorDialog(
    onDismiss: () -> Unit,
    onOpenTrainingStudio: () -> Unit,
    onShowFlash: (title: String, sub: String) -> Unit
) {
    val windowInfo = LocalWindowSizeInfo.current
    val maxDialogHeight = (windowInfo.heightDp * 0.94f).coerceAtLeast(360.dp)
    val dictConfig by VoiceDictionaryManager.configFlow.collectAsState()

    var activeTab by remember { mutableStateOf(0) } // 0: Cặp từ sửa lỗi, 1: Nhóm từ nhận diện sai, 2: Mã JSON trực tiếp
    var searchQuery by remember { mutableStateOf("") }
    var wrongInput by remember { mutableStateOf("") }
    var correctInput by remember { mutableStateOf("") }
    var rejectedInput by remember { mutableStateOf("") }
    var rawJsonText by remember(activeTab) { mutableStateOf(VoiceDictionaryManager.exportPrettyJson()) }
    var jsonError by remember { mutableStateOf<String?>(null) }

    val entries = remember(dictConfig.phraseCorrections, searchQuery) {
        val q = searchQuery.trim().lowercase()
        dictConfig.phraseCorrections.entries
            .filter { q.isEmpty() || it.key.lowercase().contains(q) || it.value.lowercase().contains(q) }
            .toList()
    }
    val rejectedEntries = remember(dictConfig.rejectedPhrases, searchQuery) {
        val q = searchQuery.trim().lowercase()
        dictConfig.rejectedPhrases.filter { q.isEmpty() || it.lowercase().contains(q) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .widthIn(max = com.kitsoft.quanlysan.ui.design.PosDialogSize.WIDE.desktopMaxWidth)
                .fillMaxWidth(if (windowInfo.isPhone) 0.96f else 0.90f)
                .heightIn(max = maxDialogHeight),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "📖 Từ điển sửa lỗi giọng nói",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Đóng")
                    }
                }

                // Chuyển chế độ xem: Cặp từ <-> Mã JSON <-> Mở Phòng Huấn Luyện
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterPill(
                        label = "Cặp sửa lỗi (${dictConfig.phraseCorrections.size})",
                        selected = activeTab == 0,
                        onClick = { activeTab = 0 }
                    )
                    FilterPill(
                        label = "Từ sai bị chặn (${dictConfig.rejectedPhrases.size})",
                        selected = activeTab == 1,
                        onClick = { activeTab = 1 }
                    )
                    FilterPill(
                        label = "Mã JSON",
                        selected = activeTab == 2,
                        onClick = {
                            rawJsonText = VoiceDictionaryManager.exportPrettyJson()
                            jsonError = null
                            activeTab = 2
                        }
                    )
                    Spacer(Modifier.weight(1f))
                    if (VoiceOrderPlatform.isSupported) {
                        Button(
                            onClick = onOpenTrainingStudio,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                            modifier = Modifier.height(32.dp)
                        ) {
                            Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Tập đọc Menu", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                    }
                }

                if (activeTab == 0) {
                    // Khung thêm nhanh cặp từ sai -> đúng
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (windowInfo.isCompactScreen) {
                                OutlinedTextField(
                                    value = wrongInput,
                                    onValueChange = { wrongInput = it },
                                    label = { Text("Từ hay nghe sai (VD: thầy tự chiền)", maxLines = 1) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = correctInput,
                                    onValueChange = { correctInput = it },
                                    label = { Text("Tên món chuẩn (VD: Khoai tây chiên)", maxLines = 1) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    onClick = {
                                        if (wrongInput.isNotBlank() && correctInput.isNotBlank()) {
                                            val res = VoiceDictionaryManager.upsertPhraseCorrection(wrongInput, correctInput)
                                            wrongInput = ""
                                            correctInput = ""
                                            onShowFlash(
                                                if (res?.syncedToDevRepoJson == true) "ĐÃ LƯU VÀO JSON DỰ ÁN" else "ĐÃ LƯU TỪ ĐIỂN",
                                                "Áp dụng ngay cho câu đọc tiếp theo"
                                            )
                                        }
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("+ Thêm cặp sửa lỗi", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedTextField(
                                        value = wrongInput,
                                        onValueChange = { wrongInput = it },
                                        label = { Text("Từ nghe sai (VD: thầy tự chiền)", fontSize = 12.sp, maxLines = 1) },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = correctInput,
                                        onValueChange = { correctInput = it },
                                        label = { Text("Từ chuẩn (VD: Khoai tây chiên)", fontSize = 12.sp, maxLines = 1) },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Button(
                                        onClick = {
                                            if (wrongInput.isNotBlank() && correctInput.isNotBlank()) {
                                                val res = VoiceDictionaryManager.upsertPhraseCorrection(wrongInput, correctInput)
                                                wrongInput = ""
                                                correctInput = ""
                                                onShowFlash(
                                                    if (res?.syncedToDevRepoJson == true) "ĐÃ LƯU VÀO JSON DỰ ÁN" else "ĐÃ LƯU TỪ ĐIỂN",
                                                    "Áp dụng ngay cho câu đọc tiếp theo"
                                                )
                                            }
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.padding(top = 6.dp).height(46.dp)
                                    ) {
                                        Text("+ Lưu", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        }
                    }

                    // Thanh tìm kiếm đặt cùng hàng với các nút thao tác chính (Quy tắc 4 AGENTS.md)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PosSearchField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = "Tìm từ sai hoặc từ chuẩn...",
                            modifier = Modifier.weight(1f)
                        )
                        if (VoicePlatformBridge.supportsExternalJsonFile) {
                            OutlinedButton(
                                onClick = { VoicePlatformBridge.openExternalDictionaryInEditor() },
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                modifier = Modifier.height(38.dp)
                            ) {
                                Text("Mở file", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                VoiceDictionaryManager.resetToDefault()
                                onShowFlash("ĐÃ KHÔI PHỤC", "Đã đặt lại bộ từ điển giọng nói mặc định")
                            },
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            modifier = Modifier.height(38.dp)
                        ) {
                            Text("Mặc định", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                    }

                    // Bảng dữ liệu gọn gàng hiển thị các cặp từ (Quy tắc 4 AGENTS.md)
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Cụm từ hay nghe sai", fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                Text("Đổi thành cụm chuẩn", fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                Spacer(Modifier.width(34.dp))
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 260.dp)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                entries.forEachIndexed { index, entry ->
                                    val rowBg = if (index % 2 == 1) {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.16f)
                                    } else {
                                        Color.Transparent
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(rowBg)
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = entry.key,
                                            fontSize = 12.5.sp,
                                            color = PosColors.Rose,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = entry.value,
                                            fontSize = 12.5.sp,
                                            color = PosColors.Emerald,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(
                                            onClick = { VoiceDictionaryManager.removePhraseCorrection(entry.key) },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.DeleteOutline,
                                                contentDescription = "Xóa",
                                                tint = PosColors.TextSecondary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                }
                            }
                        }
                    }
                } else if (activeTab == 1) {
                    // Tab 1: Quản lý danh sách cụm từ nhận diện sai (rejectedPhrases)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = rejectedInput,
                            onValueChange = { rejectedInput = it },
                            label = { Text("Thêm cụm từ nhận diện sai cần chặn (VD: đục nhau)", fontSize = 12.sp, maxLines = 1) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                if (rejectedInput.isNotBlank()) {
                                    val res = VoiceDictionaryManager.addRejectedPhrase(rejectedInput)
                                    rejectedInput = ""
                                    onShowFlash(
                                        if (res?.syncedToDevRepoJson == true) "ĐÃ CHẶN VÀO JSON DỰ ÁN" else "ĐÃ THÊM TỪ BỊ CHẶN",
                                        "Sẽ bỏ qua hoàn toàn cụm này khi thu âm"
                                    )
                                }
                            },
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = PosColors.Rose),
                            modifier = Modifier.padding(top = 6.dp).height(46.dp)
                        ) {
                            Text("+ Chặn", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PosSearchField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = "Tìm cụm từ đang bị chặn...",
                            modifier = Modifier.weight(1f)
                        )
                        if (VoicePlatformBridge.supportsExternalJsonFile) {
                            OutlinedButton(
                                onClick = { VoicePlatformBridge.openExternalDictionaryInEditor() },
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                modifier = Modifier.height(38.dp)
                            ) {
                                Text("Mở file", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Cụm từ nhận diện sai (tự động bỏ qua khi thu âm)", fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                Spacer(Modifier.width(34.dp))
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            if (rejectedEntries.isEmpty()) {
                                Text(
                                    text = "Chưa có cụm từ nào trong danh sách chặn.",
                                    fontSize = 12.sp,
                                    color = PosColors.TextSecondary,
                                    modifier = Modifier.padding(14.dp)
                                )
                            } else {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 260.dp)
                                        .verticalScroll(rememberScrollState())
                                ) {
                                    rejectedEntries.forEachIndexed { idx, phrase ->
                                        val rowBg = if (idx % 2 == 1) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.16f) else Color.Transparent
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(rowBg)
                                                .padding(horizontal = 12.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = phrase,
                                                fontSize = 12.5.sp,
                                                color = PosColors.Rose,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(
                                                onClick = { VoiceDictionaryManager.removeRejectedPhrase(phrase) },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.DeleteOutline,
                                                    contentDescription = "Bỏ chặn",
                                                    tint = PosColors.TextSecondary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // Tab 2: Sửa trực tiếp JSON (bao gồm rejectedPhrases, noiseSingleWords, conversationIgnorePhrases...)
                    OutlinedTextField(
                        value = rawJsonText,
                        onValueChange = {
                            rawJsonText = it
                            jsonError = null
                        },
                        textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(310.dp)
                    )

                    if (!jsonError.isNullOrBlank()) {
                        Text(
                            text = "⚠️ Lỗi cú pháp JSON: $jsonError",
                            fontSize = 12.sp,
                            color = PosColors.Rose,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                VoiceDictionaryManager.resetToDefault()
                                rawJsonText = VoiceDictionaryManager.exportPrettyJson()
                                jsonError = null
                            },
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("Khôi phục mặc định", maxLines = 1, softWrap = false)
                        }
                        Button(
                            onClick = {
                                VoiceDictionaryManager.saveFromRawJson(rawJsonText)
                                    .onSuccess {
                                        onShowFlash("ĐÃ LƯU JSON", "Đã cập nhật cấu hình từ điển & bộ lọc giọng nói")
                                        onDismiss()
                                    }
                                    .onFailure { err ->
                                        jsonError = err.message ?: "Định dạng JSON không hợp lệ"
                                    }
                            },
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald)
                        ) {
                            Text("Lưu cấu hình JSON", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    }
}
