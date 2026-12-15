package com.kitsoft.quanlysan.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.data.SanRepository
import com.kitsoft.quanlysan.data.SessionManager
import com.kitsoft.quanlysan.model.D_FOOD_HDON_CTIET
import com.kitsoft.quanlysan.model.D_FOOD_MON
import com.kitsoft.quanlysan.model.SanModel
import com.kitsoft.quanlysan.model.StaffPermission
import com.kitsoft.quanlysan.model.TinhTrangSan
import com.kitsoft.quanlysan.model.formatSo
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.theme.ThemePreferences
import com.kitsoft.quanlysan.ui.components.DialogHuyMon
import com.kitsoft.quanlysan.ui.components.DialogSuaGiaMon
import com.kitsoft.quanlysan.ui.components.DialogThemMonDichVu
import com.kitsoft.quanlysan.ui.components.formatMoney
import com.kitsoft.quanlysan.ui.design.*
import com.kitsoft.quanlysan.utils.KitLog
import com.kitsoft.quanlysan.utils.containsVietnamese
import com.kitsoft.quanlysan.utils.removeVietnameseAccents
import com.kitsoft.quanlysan.voice.PosVoiceOrderParser
import com.kitsoft.quanlysan.voice.VoiceMatchedOrderItem
import com.kitsoft.quanlysan.voice.VoiceOrderPlatform
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MenuQuickSelectScreen(
    repository: SanRepository,
    targetSan: SanModel? = null,
    onShowFlash: (title: String, sub: String) -> Unit = { _, _ -> },
    onDismiss: (() -> Unit)? = null,
    onOrderConfirmed: ((idBan: Long, items: Map<Long, Int>) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val windowInfo = LocalWindowSizeInfo.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val menuList by repository.menuList.collectAsState()
    val sanList by repository.sanList.collectAsState()

    val isDesktopSplit = !windowInfo.isPhone && windowInfo.widthDp >= 740.dp

    // Số cột lưới món thích ứng theo thiết bị (Gập ngoài tối đa 2 cột, Điện thoại 2-3 cột, Máy tính 3-4 cột)
    var columnCount by remember(windowInfo.isPhone, windowInfo.isFoldableCover) {
        val saved = AppConfig.quickSelectColumnCount
        mutableStateOf(
            when {
                windowInfo.isFoldableCover -> saved.coerceIn(1, 2)
                windowInfo.isPhone -> saved.coerceIn(2, 3)
                else -> saved.coerceIn(2, 4)
            }
        )
    }

    var selectedSanId by remember(targetSan?.idBan) {
        mutableStateOf(
            targetSan?.idBan
                ?: sanList.firstOrNull { it.tinhTrang == TinhTrangSan.DANG_THUE }?.idBan
                ?: sanList.firstOrNull()?.idBan
                ?: 0L
        )
    }
    LaunchedEffect(sanList, targetSan?.idBan) {
        if (targetSan != null) {
            selectedSanId = targetSan.idBan
        } else if (selectedSanId <= 0L || sanList.none { it.idBan == selectedSanId }) {
            selectedSanId = sanList.firstOrNull { it.tinhTrang == TinhTrangSan.DANG_THUE }?.idBan
                ?: sanList.firstOrNull()?.idBan
                ?: 0L
        }
    }
    val selectedSan = remember(selectedSanId, targetSan, sanList) {
        sanList.firstOrNull { it.idBan == selectedSanId } ?: targetSan
    }

    var showSanDropdown by remember { mutableStateOf(false) }
    var showDialogThemMon by remember { mutableStateOf(false) }

    // Dùng MutableStateFlow để cập nhật giỏ hàng nguyên tử (atomic) — không bao giờ bị ghi đè khi xen kẽ giọng nói & chọn thủ công
    val selectedQuantitiesFlow = remember { MutableStateFlow<Map<Long, Int>>(emptyMap()) }
    val selectedQuantities by selectedQuantitiesFlow.collectAsState()
    var initialQuantities by remember { mutableStateOf<Map<Long, Int>>(emptyMap()) }
    val customPricesFlow = remember { MutableStateFlow<Map<Long, Long>>(emptyMap()) }
    val customPrices by customPricesFlow.collectAsState()
    var initialPrices by remember { mutableStateOf<Map<Long, Long>>(emptyMap()) }
    var editingPriceMon by remember { mutableStateOf<D_FOOD_MON?>(null) }
    var cancellingSavedItem by remember { mutableStateOf<D_FOOD_HDON_CTIET?>(null) }
    var cancellingDefaultQty by remember { mutableStateOf(1.0) }
    var isCancellingSaved by remember { mutableStateOf(false) }
    var serverChiTietMon by remember { mutableStateOf<List<D_FOOD_HDON_CTIET>>(emptyList()) }
    var daChotTinhTien by remember(selectedSan?.idBan) { mutableStateOf(selectedSan?.daChotTinhTien == 1) }
    var isLoadingChiTiet by remember { mutableStateOf(false) }
    var highlightZeroPriceRows by remember { mutableStateOf(false) }
    var showCloseEmptyInvoiceDialog by remember { mutableStateOf(false) }

    val useVoiceInput = ThemePreferences.enableVoiceOrderInput
    val canManageCatalog = SessionManager.hasPermission(StaffPermission.QUAN_LY_DANH_MUC)
    val voiceState by VoiceOrderPlatform.stateFlow.collectAsState()
    var voiceStatusBanner by remember { mutableStateOf("") }
    var lastVoiceOrderedMonId by remember { mutableStateOf<Long?>(null) }
    val voiceMutex = remember { Mutex() }

    DisposableEffect(Unit) {
        onDispose {
            VoiceOrderPlatform.stopContinuousListening()
        }
    }

    LaunchedEffect(useVoiceInput) {
        if (!useVoiceInput && voiceState.isListening) {
            VoiceOrderPlatform.stopContinuousListening()
        }
    }

    LaunchedEffect(selectedSan?.idBan) {
        val san = selectedSan ?: return@LaunchedEffect
        val idBan = san.idBan
        daChotTinhTien = san.daChotTinhTien == 1

        val localOrders = repository.currentOrders.value[idBan] ?: emptyList()
        if (localOrders.isNotEmpty()) {
            val localMap = localOrders.filter { !it.isKhuyenMaiLine }.mapNotNull { item ->
                val fid = if (item.idFood > 0) item.idFood else item.idHdct
                if (fid > 0) fid to item.soLuongInt else null
            }.toMap()
            val localPriceMap = localOrders.filter { !it.isKhuyenMaiLine }.mapNotNull { item ->
                val fid = if (item.idFood > 0) item.idFood else item.idHdct
                if (fid > 0) fid to item.donGia else null
            }.toMap()
            selectedQuantitiesFlow.value = localMap
            initialQuantities = localMap
            customPricesFlow.value = localPriceMap
            initialPrices = localPriceMap
            serverChiTietMon = localOrders
        } else {
            selectedQuantitiesFlow.value = emptyMap()
            initialQuantities = emptyMap()
            customPricesFlow.value = emptyMap()
            initialPrices = emptyMap()
            serverChiTietMon = emptyList()
        }

        if (idBan > 0 && (san.idHdonHienTai > 0 || san.tinhTrang == TinhTrangSan.DANG_THUE)) {
            isLoadingChiTiet = true
            try {
                val res = repository.getChiTietSan(idBan)
                res.onSuccess { data ->
                    daChotTinhTien = data.daChotTinhTien == 1
                    if (data.chiTietMon.isNotEmpty() || localOrders.isEmpty()) {
                        serverChiTietMon = data.chiTietMon
                        val serverMap = data.chiTietMon.filter { !it.isKhuyenMaiLine }.mapNotNull { item ->
                            val fid = if (item.idFood > 0) item.idFood else item.idHdct
                            if (fid > 0) fid to item.soLuongInt else null
                        }.toMap()
                        val serverPriceMap = data.chiTietMon.filter { !it.isKhuyenMaiLine }.mapNotNull { item ->
                            val fid = if (item.idFood > 0) item.idFood else item.idHdct
                            if (fid > 0) fid to item.donGia else null
                        }.toMap()
                        selectedQuantitiesFlow.value = serverMap
                        initialQuantities = serverMap
                        customPricesFlow.value = serverPriceMap
                        initialPrices = serverPriceMap
                    }
                }
            } catch (e: Exception) {
                KitLog.e("MenuQuickSelectScreen", "Lỗi nạp chi tiết món bàn $idBan", e)
            } finally {
                isLoadingChiTiet = false
            }
        }
    }

    var searchKey by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("TAT_CA") }

    val filteredMenu = remember(menuList, searchKey, selectedCategory) {
        menuList
            .filter { item ->
                val matchSearch = searchKey.isBlank() ||
                    item.tenFood.containsVietnamese(searchKey) ||
                    item.loai.containsVietnamese(searchKey) ||
                    item.dviTinh.containsVietnamese(searchKey) ||
                    item.tagNhom.containsVietnamese(searchKey) ||
                    item.maFood.equals(searchKey.trim(), ignoreCase = true) ||
                    (item.maVach.isNotBlank() && item.maVach.contains(searchKey.trim()))
                val matchCategory = when (selectedCategory) {
                    "TAT_CA" -> true
                    "FAVOURITE" -> item.favourite == 1
                    "DO_UONG" -> item.loai.containsVietnamese("uong") || item.loai.containsVietnamese("nuoc") || item.tagNhom.containsVietnamese("CAFE")
                    "DO_AN" -> item.loai.containsVietnamese("an") || item.loai.containsVietnamese("mi") || item.loai.containsVietnamese("banh")
                    "DUNG_CU" -> item.loai.containsVietnamese("dung cu") || item.loai.containsVietnamese("thue") || item.loai.containsVietnamese("cau") || item.loai.containsVietnamese("bong")
                    else -> item.loai.equals(selectedCategory, ignoreCase = true)
                }
                matchSearch && matchCategory
            }
            .sortedWith(
                compareByDescending<D_FOOD_MON> { it.favourite }
                    .thenBy { it.tenFood }
            )
    }

    val menuById = remember(menuList) { menuList.associateBy { it.idFood } }
    LaunchedEffect(selectedQuantities, customPrices, menuById) {
        if (selectedQuantities.keys.none { fid -> (customPrices[fid] ?: menuById[fid]?.donGia ?: 0L) <= 0L }) {
            highlightZeroPriceRows = false
        }
    }
    val serverItemByFood = remember(serverChiTietMon) {
        serverChiTietMon.filter { !it.isKhuyenMaiLine }.associateBy { if (it.idFood > 0L) it.idFood else it.idHdct }
    }
    val totalCount = remember(selectedQuantities) { selectedQuantities.values.sum() }
    val totalMoney = remember(selectedQuantities, menuById, customPrices) {
        selectedQuantities.entries.sumOf { (idFood, qty) ->
            (customPrices[idFood] ?: menuById[idFood]?.donGia ?: 0L) * qty
        }
    }
    val isModified = selectedQuantities != initialQuantities || customPrices != initialPrices
    val hasExistingOrders = initialQuantities.isNotEmpty()

    fun updateQuantity(idFood: Long, delta: Int, autoPromptZeroPrice: Boolean = false) {
        if (autoPromptZeroPrice) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
        val liveMenuById = repository.menuList.value.associateBy { it.idFood }.ifEmpty { menuById }
        val current = selectedQuantitiesFlow.value[idFood] ?: 0
        val initQty = initialQuantities[idFood] ?: 0
        val next = (current + delta).coerceAtLeast(0)

        if (delta > 0) {
            if (!SessionManager.hasPermission(StaffPermission.MO_BAN_GOI_MON)) {
                onShowFlash("KHÔNG ĐỦ QUYỀN", "Tài khoản của bạn không được cấp quyền thêm món/hàng!")
                return
            }
            val checkDirectStock = com.kitsoft.quanlysan.config.OperatingMode.demTon &&
                (AppConfig.isShopMode || !com.kitsoft.quanlysan.config.OperatingMode.dinhLuong)
            if (checkDirectStock) {
                val mon = liveMenuById[idFood]
                val chanBan = com.kitsoft.quanlysan.config.OperatingMode.chanBanHetHang
                if (mon != null && mon.coQuanLyTon) {
                    if (mon.slTon <= 0.0) {
                        if (chanBan) {
                            onShowFlash("HẾT HÀNG • KHÓA BÁN", "Mặt hàng '${mon.tenFood}' đã hết hàng trong kho, không cho phép bán!")
                            return
                        } else if (current == 0) {
                            onShowFlash("⚠️ HẾT HÀNG TRONG KHO", "'${mon.tenFood}' đang hết tồn, vẫn cho bán (nhớ nhập thêm hàng)")
                        }
                    } else if (next.toDouble() > mon.slTon + 1e-6) {
                        if (chanBan) {
                            onShowFlash("VƯỢT QUÁ TỒN KHO", "Kho chỉ còn ${formatSo(mon.slTon)} ${mon.dviTinh} '${mon.tenFood}'!")
                            return
                        } else {
                            onShowFlash("⚠️ VƯỢT TỒN KHO", "Kho chỉ còn ${formatSo(mon.slTon)} ${mon.dviTinh}, vẫn cho bán")
                        }
                    }
                }
            }
        } else if (delta < 0 && next < initQty) {
            if (!SessionManager.hasPermission(StaffPermission.GIAM_XOA_MON)) {
                onShowFlash("KHÔNG ĐỦ QUYỀN", "Tài khoản của bạn không được phép giảm hoặc xóa món đã gọi!")
                return
            }
            // Nếu bàn/đơn ĐÃ TÍNH TIỀN: giảm số lượng món đã chốt tính là Hủy món (bắt buộc nhập lý do)
            if (daChotTinhTien) {
                val savedCt = serverItemByFood[idFood]
                if (savedCt != null && savedCt.idHdct > 0L) {
                    cancellingDefaultQty = 1.0
                    cancellingSavedItem = savedCt
                    return
                }
            }
        }

        var removedZero = false
        selectedQuantitiesFlow.update { curMap ->
            val liveCur = curMap[idFood] ?: 0
            val liveNext = (liveCur + delta).coerceAtLeast(0)
            curMap.toMutableMap().apply {
                if (liveNext > 0) {
                    put(idFood, liveNext)
                } else {
                    remove(idFood)
                    removedZero = true
                }
            }
        }
        if (removedZero) {
            customPricesFlow.update { cur -> if (idFood in cur) cur - idFood else cur }
        } else if (autoPromptZeroPrice && delta > 0) {
            val mon = liveMenuById[idFood]
            val effectiveGia = customPricesFlow.value[idFood] ?: mon?.donGia ?: 0L
            if (mon != null && effectiveGia <= 0L) {
                editingPriceMon = mon
            }
        }
    }

    /** Quét mã vạch (Camera hoặc súng quét USB) -> tự cộng 1 mặt hàng vào đơn */
    fun addByBarcode(code: String): Boolean {
        val c = code.trim()
        if (c.isBlank()) return false
        val mon = menuList.firstOrNull { (it.maVach.isNotBlank() && it.maVach == c) || (it.maFood.isNotBlank() && it.maFood.equals(c, ignoreCase = true)) }
            ?: return false
        updateQuantity(mon.idFood, 1)
        onShowFlash("ĐÃ QUÉT MÃ", "+1 ${mon.dviTinh} ${mon.tenFood}")
        return true
    }

    // Súng quét USB gõ nguyên mã vạch vào ô tìm kiếm -> tự thêm hàng & xóa ô tìm (chỉ hoạt động khi bật Mã vạch)
    LaunchedEffect(searchKey, com.kitsoft.quanlysan.config.OperatingMode.maVach) {
        if (!com.kitsoft.quanlysan.config.OperatingMode.maVach) return@LaunchedEffect
        val k = searchKey.trim()
        if (k.length >= 6 && k.all { it.isLetterOrDigit() } && menuList.any { it.maVach == k }) {
            if (addByBarcode(k)) searchKey = ""
        }
    }

    val onScanBarcode: () -> Unit = {
        com.kitsoft.quanlysan.data.lan.LanHostPlatform.startBarcodeScan(
            onResult = { code ->
                if (!addByBarcode(code)) {
                    searchKey = code
                    onShowFlash("KHÔNG TÌM THẤY MÃ", "Chưa có mặt hàng mang mã $code")
                }
            },
            onError = { msg -> onShowFlash("QUÉT MÃ VẠCH", msg) }
        )
    }

    fun handleVoiceUtterance(rawText: String) {
        val clean = rawText.trim()
        if (clean.isBlank()) return
        scope.launch {
            voiceMutex.withLock {
                val latestMenu = repository.menuList.value.ifEmpty { menuList }
                val parsed = PosVoiceOrderParser.parse(clean, latestMenu)

                if (parsed.isClearCartCommand && !daChotTinhTien) {
                    selectedQuantitiesFlow.value = emptyMap()
                    customPricesFlow.value = emptyMap()
                    lastVoiceOrderedMonId = null
                    voiceStatusBanner = "🗑️ Đã làm trống danh sách món chọn"
                    return@withLock
                }

                val effectiveMatched = buildList {
                    addAll(parsed.matchedItems)
                    if (parsed.repeatLastQuantity > 0) {
                        val lastMon = lastVoiceOrderedMonId?.let { id -> latestMenu.firstOrNull { it.idFood == id } }
                        if (lastMon != null) {
                            add(
                                VoiceMatchedOrderItem(
                                    mon = lastMon,
                                    quantity = parsed.repeatLastQuantity,
                                    isRemove = false,
                                    rawSpokenPhrase = clean
                                )
                            )
                        }
                    }
                }

                val summaries = mutableListOf<String>()
                for (item in effectiveMatched) {
                    val mon = item.mon
                    if (item.isRemove) {
                        val curr = selectedQuantitiesFlow.value[mon.idFood] ?: 0
                        if (curr > 0) {
                            updateQuantity(mon.idFood, -item.quantity.coerceAtMost(curr))
                            summaries += "-${item.quantity.coerceAtMost(curr)} ${mon.tenFood}"
                        }
                    } else {
                        val prevQty = selectedQuantitiesFlow.value[mon.idFood] ?: 0
                        updateQuantity(mon.idFood, item.quantity)
                        val newQty = selectedQuantitiesFlow.value[mon.idFood] ?: (prevQty + item.quantity)
                        lastVoiceOrderedMonId = mon.idFood
                        summaries += if (newQty > item.quantity) "+${item.quantity} ${mon.tenFood} → $newQty" else "+${item.quantity} ${mon.tenFood}"
                    }
                }

                val unmatchedToCreate = parsed.unmatchedPhrases.filter { !it.isRemove && it.rawPhrase.isNotBlank() }
                if (unmatchedToCreate.isNotEmpty() && canManageCatalog) {
                    val defaultUnit = if (AppConfig.isShopMode) "Cái" else "Phần"
                    val defaultCategory = if (AppConfig.isShopMode) "Hàng hóa bán lẻ" else "Món / Dịch vụ"
                    for (u in unmatchedToCreate) {
                        val cleanName = u.rawPhrase.trim().replaceFirstChar { ch ->
                            if (ch.isLowerCase()) ch.titlecase() else ch.toString()
                        }
                        if (cleanName.isBlank()) continue
                        val targetNorm = cleanName.removeVietnameseAccents().lowercase().trim()
                        val targetCanonical = PosVoiceOrderParser.canonicalItemKey(cleanName)
                        val qty = u.suggestedQuantity.coerceIn(1, 999)

                        val curCatalog = repository.menuList.value
                        var targetMon = curCatalog.firstOrNull {
                            it.tenFood.removeVietnameseAccents().lowercase().trim() == targetNorm
                        } ?: if (targetCanonical.isNotBlank()) {
                            curCatalog.firstOrNull { PosVoiceOrderParser.canonicalItemKey(it.tenFood) == targetCanonical }
                        } else null

                        if (targetMon == null) {
                            // Món tạo mới từ giọng nói mặc định giá cố định 0đ (giaDong = false) -> đặt giá 1 lần dùng lâu dài
                            val res = repository.themMonDichVu(
                                tenFood = cleanName,
                                dviTinh = u.suggestedUnit.ifBlank { defaultUnit },
                                donGia = 0L,
                                loai = defaultCategory,
                                ghiChu = "Tạo tự động từ giọng nói",
                                quanLyTon = 0,
                                giaDong = false
                            )
                            if (res.isSuccess) {
                                val refreshed = repository.menuList.value
                                targetMon = refreshed.firstOrNull {
                                    it.tenFood.removeVietnameseAccents().lowercase().trim() == targetNorm
                                } ?: refreshed.maxByOrNull { it.idFood }
                            }
                        }

                        if (targetMon != null) {
                            val prevQty = selectedQuantitiesFlow.value[targetMon.idFood] ?: 0
                            updateQuantity(targetMon.idFood, qty)
                            val newQty = selectedQuantitiesFlow.value[targetMon.idFood] ?: (prevQty + qty)
                            lastVoiceOrderedMonId = targetMon.idFood
                            summaries += if (newQty > qty) "+$qty ${targetMon.tenFood} → $newQty" else "✨ +$qty ${targetMon.tenFood}"
                        }
                    }
                }

                if (summaries.isNotEmpty()) {
                    val text = summaries.joinToString(", ")
                    voiceStatusBanner = "✅ $text"
                    onShowFlash("🎙️ ĐÃ GỌI MÓN", text)
                } else {
                    voiceStatusBanner = "💬 Nghe: \"$clean\""
                }
            }
        }
    }

    val latestVoiceHandler by rememberUpdatedState(newValue = { spoken: String -> handleVoiceUtterance(spoken) })

    val onToggleVoice: () -> Unit = {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        if (useVoiceInput) {
            if (voiceState.isListening) {
                VoiceOrderPlatform.stopContinuousListening()
            } else if (VoiceOrderPlatform.isSupported) {
                voiceStatusBanner = ""
                VoiceOrderPlatform.startContinuousListening { utterance ->
                    latestVoiceHandler(utterance)
                }
            } else {
                onShowFlash("MICRO GIỌNG NÓI", "Thu âm giọng nói liên tục hỗ trợ trên iPhone, iPad, Android & Desktop!")
            }
        }
    }

    fun refreshAllData() {
        scope.launch {
            isLoadingChiTiet = true
            try {
                repository.refreshData()
                val san = selectedSan
                if (san != null && san.idBan > 0 && (san.idHdonHienTai > 0 || san.tinhTrang == TinhTrangSan.DANG_THUE)) {
                    val res = repository.getChiTietSan(san.idBan)
                    res.onSuccess { data ->
                        daChotTinhTien = data.daChotTinhTien == 1
                        serverChiTietMon = data.chiTietMon
                        val serverMap = data.chiTietMon.filter { !it.isKhuyenMaiLine }.mapNotNull { item ->
                            val fid = if (item.idFood > 0) item.idFood else item.idHdct
                            if (fid > 0) fid to item.soLuongInt else null
                        }.toMap()
                        val serverPriceMap = data.chiTietMon.filter { !it.isKhuyenMaiLine }.mapNotNull { item ->
                            val fid = if (item.idFood > 0) item.idFood else item.idHdct
                            if (fid > 0) fid to item.donGia else null
                        }.toMap()
                        selectedQuantitiesFlow.value = serverMap
                        initialQuantities = serverMap
                        customPricesFlow.value = serverPriceMap
                        initialPrices = serverPriceMap
                        onShowFlash("ĐÃ LÀM MỚI", "Cập nhật ${data.chiTietMon.size} món của ${san.tenBan}!")
                    }
                } else {
                    onShowFlash("ĐÃ LÀM MỚI", "Đã cập nhật danh mục thực đơn!")
                }
            } finally {
                isLoadingChiTiet = false
            }
        }
    }

    fun submitOrder() {
        val san = selectedSan
        if (san == null) {
            onShowFlash("CHƯA CHỌN BÀN", "Vui lòng chọn ${ThemePreferences.tenDonViThuong} để ghi nhận món!")
            return
        }
        if (totalCount == 0 && initialQuantities.isEmpty()) {
            onShowFlash("CHƯA CHỌN MÓN", "Vui lòng chạm vào món để thêm số lượng!")
            return
        }
        scope.launch {
            try {
                val snapshotQty = selectedQuantitiesFlow.value
                val snapshotPrices = customPricesFlow.value
                val res = repository.capNhatChiTietMon(
                    idBan = san.idBan,
                    selectedQuantities = snapshotQty,
                    initialQuantities = initialQuantities,
                    serverChiTietMon = serverChiTietMon,
                    menuList = repository.menuList.value.ifEmpty { menuList },
                    customPrices = snapshotPrices
                )
                res.onSuccess { changeCount ->
                    if (changeCount > 0) {
                        onShowFlash("GHI MÓN THÀNH CÔNG", "Đã cập nhật $changeCount thay đổi vào ${san.tenBan}!")
                    } else {
                        onShowFlash("GIỮ NGUYÊN MÓN", "Danh sách món của ${san.tenBan} không thay đổi!")
                    }
                    onOrderConfirmed?.invoke(san.idBan, snapshotQty)
                    selectedQuantitiesFlow.value = emptyMap()
                    customPricesFlow.value = emptyMap()
                    onDismiss?.invoke()
                }.onFailure { err ->
                    onShowFlash("LỖI GHI MÓN", err.message ?: "Không thể cập nhật món")
                }
            } catch (e: Exception) {
                onShowFlash("LỖI GHI MÓN", e.message ?: "Không thể cập nhật món")
            }
        }
    }

    // ==================== GHI MÓN & TÍNH TIỀN (giữ bước Tính tiền cho khách kiểm đơn ở mọi chế độ) ====================
    val canChotTinhTienNhanh = (SessionManager.hasPermission(StaffPermission.TINH_TIEN) ||
        SessionManager.hasPermission(StaffPermission.THU_TIEN)) &&
        (!daChotTinhTien || isModified)
    var isSubmittingTinhTien by remember { mutableStateOf(false) }

    fun submitAndChotTinhTien() {
        val san = selectedSan
        if (san == null) {
            onShowFlash("CHƯA CHỌN BÀN", "Vui lòng chọn ${ThemePreferences.tenDonViThuong} để tính tiền!")
            return
        }
        if (totalCount == 0) {
            showCloseEmptyInvoiceDialog = true
            return
        }
        val zeroPriceCount = selectedQuantitiesFlow.value.keys.count { fid ->
            (customPricesFlow.value[fid] ?: menuById[fid]?.donGia ?: 0L) <= 0L
        }
        if (zeroPriceCount > 0) {
            highlightZeroPriceRows = true
            onShowFlash("⚠ MÓN CHƯA CÓ GIÁ", "Có $zeroPriceCount món chưa có đơn giá (đã tô đỏ)! Vui lòng nhập giá trước khi Tính tiền.")
            return
        }
        if (isSubmittingTinhTien) return
        isSubmittingTinhTien = true
        scope.launch {
            try {
                val snapshotQty = selectedQuantitiesFlow.value
                val snapshotPrices = customPricesFlow.value
                val saveRes = repository.capNhatChiTietMon(
                    idBan = san.idBan,
                    selectedQuantities = snapshotQty,
                    initialQuantities = initialQuantities,
                    serverChiTietMon = serverChiTietMon,
                    menuList = repository.menuList.value.ifEmpty { menuList },
                    customPrices = snapshotPrices
                )
                if (saveRes.isFailure) {
                    onShowFlash("LỖI GHI MÓN", saveRes.exceptionOrNull()?.message ?: "Không thể ghi món!")
                    return@launch
                }
                val chotRes = repository.chotTinhTien(san.idBan)
                chotRes.onSuccess {
                    daChotTinhTien = true
                    onShowFlash(
                        "🧾 ĐÃ CHỐT TÍNH TIỀN",
                        "${san.tenBan}: ${formatMoney(totalMoney)} • Khách kiểm đơn xong bấm Thu tiền (nếu sai/dư món bấm Hủy)"
                    )
                    onOrderConfirmed?.invoke(san.idBan, snapshotQty)
                    selectedQuantitiesFlow.value = emptyMap()
                    customPricesFlow.value = emptyMap()
                    onDismiss?.invoke()
                }.onFailure { err ->
                    onShowFlash("LỖI TÍNH TIỀN", err.message ?: "Không thể chốt Tính tiền!")
                }
            } catch (e: Exception) {
                onShowFlash("LỖI TÍNH TIỀN", e.message ?: "Không thể chốt Tính tiền!")
            } finally {
                isSubmittingTinhTien = false
            }
        }
    }

    if (isLoadingChiTiet) {
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)
        ) {
            PosCard {
                Column(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(34.dp))
                    Text("Đang đồng bộ hóa đơn...", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(
                        text = "Đang tải chi tiết món của ${selectedSan?.tenBan ?: ThemePreferences.tenDonViThuong}...",
                        fontSize = 12.sp,
                        color = PosColors.TextMuted,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // 1. HEADER GRADIENT NAVY CHUẨN BANLE POS
        AppHeader(
            title = if (selectedSan != null) "Gọi món • ${selectedSan!!.tenBan}" else "Chọn món nhanh",
            subtitle = selectedSan?.let {
                val guest = it.khachDangThue.ifBlank { "Khách tại bàn" }
                if (isDesktopSplit) guest else "$guest • $totalCount phần • ${formatMoney(totalMoney)}"
            } ?: "${filteredMenu.size} món sẵn sàng",
            onBack = onDismiss,
            leadingEmoji = if (onDismiss == null) "🥤" else null,
            actions = {
                if (targetSan == null) {
                    Surface(
                        onClick = { showSanDropdown = !showSanDropdown },
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                        modifier = Modifier.padding(end = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = selectedSan?.tenBan ?: "Chọn ${ThemePreferences.tenDonVi}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                // Chọn nhanh 2C / 3C / 4C (ẩn trên màn hình gập ngoài siêu hẹp để tiêu đề không bị ép)
                if (!windowInfo.isFoldableCover) {
                    val colOptions = if (windowInfo.isPhone) listOf(2, 3) else listOf(2, 3, 4)
                    colOptions.forEach { cols ->
                        val sel = columnCount == cols
                        Surface(
                            onClick = {
                                columnCount = cols
                                AppConfig.quickSelectColumnCount = cols
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            border = BorderStroke(
                                1.dp,
                                if (sel) MaterialTheme.colorScheme.primary.copy(alpha = 0.38f) else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier.padding(end = 4.dp)
                        ) {
                            Text(
                                text = "${cols}C",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (sel) MaterialTheme.colorScheme.primary else PosColors.TextSecondary,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                HeaderIconButton(
                    icon = Icons.Default.AddCircleOutline,
                    contentDescription = "Thêm món mới",
                    onClick = { showDialogThemMon = true }
                )
                HeaderIconButton(
                    icon = Icons.Default.Refresh,
                    contentDescription = "Làm mới",
                    onClick = { refreshAllData() }
                )
            }
        )

        if (showSanDropdown && targetSan == null) {
            PosCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                val sanPickerGridState = rememberLazyGridState()
                LazyVerticalGrid(
                    state = sanPickerGridState,
                    columns = GridCells.Fixed(if (windowInfo.isPhone) 3 else 5),
                    modifier = Modifier
                        .heightIn(max = 170.dp)
                        .padding(8.dp)
                        .smartphoneVerticalDrag(sanPickerGridState),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(sanList) { san ->
                        val isSel = san.idBan == selectedSan?.idBan
                        val active = san.tinhTrang == TinhTrangSan.DANG_THUE
                        Surface(
                            onClick = {
                                selectedSanId = san.idBan
                                showSanDropdown = false
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = when {
                                isSel -> MaterialTheme.colorScheme.primary
                                active -> PosColors.EmeraldBg
                                else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                            }
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 6.dp, horizontal = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = san.tenBan,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSel) Color.White else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                                Text(
                                    text = if (active) "Đang mở" else "Trống",
                                    fontSize = 10.sp,
                                    color = if (isSel) Color.White.copy(alpha = 0.85f) else PosColors.TextMuted
                                )
                            }
                        }
                    }
                }
            }
        }

        // Thanh trạng thái Micro thu âm gọi món (chỉ hiện khi đang nghe hoặc có kết quả giọng nói)
        if (useVoiceInput && (voiceState.isListening || voiceStatusBanner.isNotBlank() || !voiceState.errorMessage.isNullOrBlank())) {
            Surface(
                color = if (voiceState.isListening) PosColors.RoseBg else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, if (voiceState.isListening) PosColors.Rose.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (voiceState.isListening) Icons.Default.GraphicEq else Icons.Default.Mic,
                        contentDescription = null,
                        tint = if (voiceState.isListening) PosColors.Rose else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = when {
                            !voiceState.errorMessage.isNullOrBlank() -> "⚠️ ${voiceState.errorMessage}"
                            voiceState.partialTranscript.isNotBlank() -> "🗣️ \"${voiceState.partialTranscript}...\""
                            voiceStatusBanner.isNotBlank() -> voiceStatusBanner
                            else -> "Đang nghe — đọc tên món & số lượng..."
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (voiceState.isListening) PosColors.Rose else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (voiceState.isListening) {
                        Surface(
                            onClick = { VoiceOrderPlatform.stopContinuousListening() },
                            shape = RoundedCornerShape(8.dp),
                            color = PosColors.Rose
                        ) {
                            Text(
                                text = "Dừng",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    } else {
                        IconButton(
                            onClick = { voiceStatusBanner = "" },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Ẩn", modifier = Modifier.size(15.dp))
                        }
                    }
                }
            }
        }

        // 2. NỘI DUNG THÍCH ỨNG: MÁY TÍNH CHIA 2 CỘT (MÓN TRÁI | GIỎ MÓN PHẢI), ĐIỆN THOẠI 1 CỘT + THANH ĐÁY
        if (isDesktopSplit) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Cột Trái: Tìm kiếm + Lọc nhóm + Lưới món
                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SearchAndCategoryBar(
                        searchKey = searchKey,
                        onSearchChange = { searchKey = it },
                        selectedCategory = selectedCategory,
                        onSelectCategory = { selectedCategory = it },
                        onScanBarcode = onScanBarcode,
                        isVoiceListening = voiceState.isListening,
                        onToggleVoice = if (useVoiceInput) onToggleVoice else null
                    )

                    DishGridArea(
                        filteredMenu = filteredMenu,
                        selectedQuantities = selectedQuantities,
                        customPrices = customPrices,
                        savedFoodIds = if (daChotTinhTien) serverItemByFood.keys else emptySet(),
                        columnCount = columnCount,
                        searchKey = searchKey,
                        onUpdateQuantity = { id, d -> updateQuantity(id, d, autoPromptZeroPrice = d > 0) },
                        onEditPrice = { mon -> editingPriceMon = mon },
                        onCancelSaved = { idFood ->
                            serverItemByFood[idFood]?.let {
                                cancellingDefaultQty = it.soLuong
                                cancellingSavedItem = it
                            }
                        },
                        onCreateDish = { showDialogThemMon = true },
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    )
                }

                // Cột Phải: Phiếu gọi món trực tiếp của Bàn (không lặp lại tên bàn/khách đã hiện trên Header)
                PosCard(modifier = Modifier.width(if (windowInfo.widthDp < 920.dp) 276.dp else 356.dp).fillMaxHeight()) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("🧾 Món đã chọn ($totalCount)", style = PosText.sectionTitle)
                            if (!daChotTinhTien && (totalCount > 0 || isModified)) {
                                TextButton(
                                    onClick = {
                                        selectedQuantitiesFlow.value = emptyMap()
                                        customPricesFlow.value = emptyMap()
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text("Xóa hết", fontSize = 12.sp, color = PosColors.Rose, fontWeight = FontWeight.Bold)
                                }
                            } else if (daChotTinhTien) {
                                StatusPill(text = "ĐÃ TÍNH TIỀN", color = PosColors.Orange, filled = true)
                            }
                        }

                        HorizontalDivider()

                        if (selectedQuantities.isEmpty()) {
                            Box(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Chạm vào thẻ món bên trái\nđể thêm vào ${selectedSan?.tenBan ?: "bàn"}",
                                    fontSize = 13.sp,
                                    color = PosColors.TextMuted,
                                    textAlign = TextAlign.Center
                                )
                            }
                        } else {
                            val quickCartListState = rememberLazyListState()
                            LazyColumn(
                                state = quickCartListState,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .smartphoneVerticalDrag(quickCartListState),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val cartEntries = selectedQuantities.entries.toList()
                                items(cartEntries, key = { it.key }) { (idFood, qty) ->
                                    val mon = menuById[idFood]
                                    val tenMon = mon?.tenFood ?: "Món #$idFood"
                                    val gia = customPrices[idFood] ?: mon?.donGia ?: 0L
                                    val isDynamicPrice = mon?.isGiaDong == true
                                    val isFixedZeroPrice = mon != null && !mon.isGiaDong && gia == 0L
                                    val canEditRowPrice = (isDynamicPrice || isFixedZeroPrice) && mon != null
                                    val isMissingPriceRow = highlightZeroPriceRows && gia <= 0L
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isMissingPriceRow) PosColors.Rose.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                        border = if (isMissingPriceRow) BorderStroke(1.5.dp, PosColors.Rose) else null,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .then(if (canEditRowPrice && mon != null) Modifier.clickable { editingPriceMon = mon } else Modifier)
                                            ) {
                                                // QUY TẮC 1: Tên món trong giỏ rõ ràng
                                                EntityNameText(text = tenMon, compact = true, maxLines = 2)
                                                if (isFixedZeroPrice && mon != null) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                        modifier = Modifier.padding(top = 3.dp)
                                                    ) {
                                                        Text("0 đ", fontSize = 11.5.sp, color = PosColors.TextMuted, maxLines = 1, softWrap = false)
                                                        Surface(
                                                            onClick = { editingPriceMon = mon },
                                                            shape = RoundedCornerShape(6.dp),
                                                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                                                        ) {
                                                            Row(
                                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                            ) {
                                                                Icon(Icons.Default.Edit, contentDescription = "Sửa giá", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(11.dp))
                                                                Text("Sửa giá", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, maxLines = 1, softWrap = false)
                                                            }
                                                        }
                                                    }
                                                } else if (isDynamicPrice && mon != null) {
                                                    Surface(
                                                        onClick = { editingPriceMon = mon },
                                                        shape = RoundedCornerShape(6.dp),
                                                        color = PosColors.Amber.copy(alpha = 0.14f),
                                                        border = BorderStroke(1.dp, PosColors.Amber.copy(alpha = 0.45f)),
                                                        modifier = Modifier.padding(top = 3.dp)
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Default.Edit,
                                                                contentDescription = "Đổi giá",
                                                                tint = PosColors.Amber,
                                                                modifier = Modifier.size(11.dp)
                                                            )
                                                            Text(
                                                                text = if (gia > 0L) "${formatMoney(gia)} × $qty = ${formatMoney(gia * qty)}" else "Nhập giá bán",
                                                                fontSize = 11.5.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                color = PosColors.Amber
                                                            )
                                                        }
                                                    }
                                                } else {
                                                    Text(
                                                        text = "${formatMoney(gia)} × $qty = ${formatMoney(gia * qty)}",
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = PosColors.EmeraldDark
                                                    )
                                                }
                                            }
                                            QuantityStepper(
                                                qty = qty,
                                                compact = true,
                                                onMinus = { updateQuantity(idFood, -1) },
                                                onPlus = { updateQuantity(idFood, +1) }
                                            )
                                            val savedCt = serverItemByFood[idFood]
                                            if (daChotTinhTien && savedCt != null && savedCt.idHdct > 0L && SessionManager.hasPermission(StaffPermission.GIAM_XOA_MON)) {
                                                IconButton(
                                                    onClick = {
                                                        cancellingDefaultQty = savedCt.soLuong
                                                        cancellingSavedItem = savedCt
                                                    },
                                                    modifier = Modifier.size(28.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Close,
                                                        contentDescription = "Hủy món đã gọi",
                                                        tint = PosColors.Rose,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider()

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Tạm tính món:", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = PosColors.TextSecondary)
                            Text(
                                text = formatMoney(totalMoney),
                                style = PosText.moneyLarge,
                                color = PosColors.Rose
                            )
                        }

                        Button(
                            onClick = { submitOrder() },
                            enabled = totalCount > 0 || isModified,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(19.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (hasExistingOrders) {
                                    "CẬP NHẬT ${selectedSan?.tenBan?.uppercase() ?: ""}"
                                } else {
                                    "GHI MÓN VÀO ${selectedSan?.tenBan?.uppercase() ?: "BÀN"}"
                                },
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 14.sp
                            )
                        }
                        if (canChotTinhTienNhanh) {
                            Button(
                                onClick = { submitAndChotTinhTien() },
                                enabled = !isSubmittingTinhTien,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = PosColors.Orange),
                                modifier = Modifier.fillMaxWidth().height(50.dp)
                            ) {
                                Text(
                                    text = if (isSubmittingTinhTien) "ĐANG CHỐT BILL..." else "🧾 GHI & TÍNH TIỀN • ${formatMoney(totalMoney)}",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.5.sp
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // ĐIỆN THOẠI / MÀN HÌNH DỌC: LƯỚI MÓN RỘNG + THANH XÁC NHẬN DƯỚI CÙNG CHUẨN SÁT ĐÁY
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SearchAndCategoryBar(
                    searchKey = searchKey,
                    onSearchChange = { searchKey = it },
                    selectedCategory = selectedCategory,
                    onSelectCategory = { selectedCategory = it },
                    onScanBarcode = onScanBarcode,
                    isVoiceListening = voiceState.isListening,
                    onToggleVoice = if (useVoiceInput) onToggleVoice else null
                )

                DishGridArea(
                    filteredMenu = filteredMenu,
                    selectedQuantities = selectedQuantities,
                    customPrices = customPrices,
                    savedFoodIds = if (daChotTinhTien) serverItemByFood.keys else emptySet(),
                    columnCount = columnCount,
                    searchKey = searchKey,
                    onUpdateQuantity = { id, d -> updateQuantity(id, d) },
                    onEditPrice = { mon -> editingPriceMon = mon },
                    onCancelSaved = { idFood ->
                        serverItemByFood[idFood]?.let {
                            cancellingDefaultQty = it.soLuong
                            cancellingSavedItem = it
                        }
                    },
                    onCreateDish = { showDialogThemMon = true },
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
            }

            Surface(
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 0.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                val stackBottomButtons = windowInfo.isNarrowPhone && canChotTinhTienNhanh
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = if (windowInfo.isFoldableCover) 9.dp else 12.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (totalCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.size(if (windowInfo.isFoldableCover) 32.dp else 36.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "$totalCount",
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (totalCount > 0) Color.White else PosColors.TextMuted
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (totalCount > 0) formatMoney(totalMoney) else "Chưa chọn món",
                                    fontSize = if (windowInfo.isFoldableCover) 14.5.sp else 16.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (totalCount > 0) PosColors.Rose else PosColors.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = selectedSan?.tenBan ?: "Chọn bàn",
                                    fontSize = 11.sp,
                                    color = PosColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (!daChotTinhTien && (totalCount > 0 || isModified)) {
                                IconButton(
                                    onClick = {
                                        selectedQuantitiesFlow.value = emptyMap()
                                        customPricesFlow.value = emptyMap()
                                    },
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Xóa chọn", tint = PosColors.Rose)
                                }
                            }

                            if (!stackBottomButtons) {
                                Button(
                                    onClick = { submitOrder() },
                                    enabled = totalCount > 0 || isModified,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = if (canChotTinhTienNhanh) ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary)
                                        else ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                    border = if (canChotTinhTienNhanh) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                                    contentPadding = PaddingValues(horizontal = if (windowInfo.isFoldableCover) 10.dp else 14.dp),
                                    modifier = Modifier.height(46.dp)
                                ) {
                                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(17.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = if (canChotTinhTienNhanh) "GHI MÓN" else if (hasExistingOrders) "CẬP NHẬT" else "GHI MÓN",
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                if (canChotTinhTienNhanh) {
                                    Button(
                                        onClick = { submitAndChotTinhTien() },
                                        enabled = !isSubmittingTinhTien,
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.Orange),
                                        contentPadding = PaddingValues(horizontal = 12.dp),
                                        modifier = Modifier.height(46.dp)
                                    ) {
                                        Text("🧾 TÍNH TIỀN", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp, maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        }
                    }

                    if (stackBottomButtons) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { submitOrder() },
                                enabled = totalCount > 0 || isModified,
                                shape = RoundedCornerShape(11.dp),
                                border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1f).height(44.dp)
                            ) {
                                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (hasExistingOrders) "CẬP NHẬT" else "GHI MÓN",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 12.5.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Button(
                                onClick = { submitAndChotTinhTien() },
                                enabled = !isSubmittingTinhTien,
                                shape = RoundedCornerShape(11.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = PosColors.Orange),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1f).height(44.dp)
                            ) {
                                Text(
                                    text = "🧾 TÍNH TIỀN",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 12.5.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCloseEmptyInvoiceDialog && selectedSan != null) {
        val targetSan = selectedSan
        AlertDialog(
            onDismissRequest = { showCloseEmptyInvoiceDialog = false },
            title = { Text("Đóng hóa đơn (Chưa có món)?", fontWeight = FontWeight.ExtraBold) },
            text = {
                Text(
                    "Hóa đơn của '${targetSan.tenBan}' hiện chưa có món nào. Bạn muốn đóng hóa đơn này (trả bàn trống, KHÔNG đưa vào doanh thu)?",
                    fontSize = 13.5.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCloseEmptyInvoiceDialog = false
                        isSubmittingTinhTien = true
                        scope.launch {
                            try {
                                val res = repository.huyMoSan(targetSan.idBan)
                                if (res.isSuccess) {
                                    selectedQuantitiesFlow.value = emptyMap()
                                    customPricesFlow.value = emptyMap()
                                    onShowFlash("ĐÃ ĐÓNG HÓA ĐƠN", "Đã đóng '${targetSan.tenBan}' (không đưa vào doanh thu).")
                                    onDismiss?.invoke()
                                } else {
                                    onShowFlash("KHÔNG THỂ ĐÓNG", res.exceptionOrNull()?.message ?: "Có lỗi xảy ra!")
                                }
                            } finally {
                                isSubmittingTinhTien = false
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.Rose)
                ) {
                    Text("Đóng (không tính DT)", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showCloseEmptyInvoiceDialog = false }) {
                    Text("Quay lại", maxLines = 1, softWrap = false)
                }
            }
        )
    }

    if (showDialogThemMon) {
        DialogThemMonDichVu(
            repository = repository,
            onDismissRequest = { showDialogThemMon = false },
            onMonCreated = { tenMon ->
                onShowFlash("ĐÃ THÊM MÓN MỚI", "Món '$tenMon' đã được tạo thành công!")
                // Chỉ làm mới danh mục thực đơn — KHÔNG ghi đè lại các món đã chọn (bằng giọng nói/thủ công) trên đơn hiện tại
                scope.launch { repository.refreshMenu() }
            }
        )
    }

    if (editingPriceMon != null) {
        val target = editingPriceMon!!
        val qty = selectedQuantitiesFlow.value[target.idFood] ?: 1
        val currentGia = customPricesFlow.value[target.idFood] ?: target.donGia
        val isSettingFixedPrice = !target.isGiaDong
        DialogSuaGiaMon(
            tenFood = target.tenFood,
            dviTinh = target.dviTinh,
            soLuong = qty.toDouble(),
            currentDonGia = currentGia,
            defaultDonGia = target.donGia,
            isFixedCatalogPrice = isSettingFixedPrice,
            onDismiss = { editingPriceMon = null },
            onConfirm = { newGia ->
                editingPriceMon = null
                if (newGia > 0L && canManageCatalog) {
                    customPricesFlow.update { it + (target.idFood to newGia) }
                    scope.launch {
                        repository.suaMonDichVu(
                            idFood = target.idFood,
                            maFood = target.maFood,
                            tenFood = target.tenFood,
                            dviTinh = target.dviTinh,
                            donGia = newGia,
                            loai = target.loai,
                            ghiChu = target.ghiChu,
                            khungGio = target.khungGio == 1,
                            giaVon = target.giaVon,
                            slToiThieu = target.slToiThieu,
                            tenNcc = target.tenNcc,
                            quanLyTon = target.quanLyTon,
                            giaDong = target.isGiaDong,
                            hinhAnh = target.hinhAnh
                        ).onSuccess {
                            customPricesFlow.update { it - target.idFood }
                            onShowFlash(
                                if (isSettingFixedPrice) "ĐÃ CẬP NHẬT GIÁ MÓN" else "ĐÃ CẬP NHẬT GIÁ",
                                "${target.tenFood}: ${formatMoney(newGia)}"
                            )
                        }
                    }
                } else {
                    customPricesFlow.update { it + (target.idFood to newGia) }
                }
            }
        )
    }

    if (cancellingSavedItem != null) {
        val targetCt = cancellingSavedItem!!
        val sanId = selectedSan?.idBan ?: 0L
        DialogHuyMon(
            tenFood = targetCt.tenFood,
            dviTinh = targetCt.dviTinh,
            soLuong = targetCt.soLuong,
            thanhTien = targetCt.thanhTien,
            defaultCancelQty = cancellingDefaultQty,
            isSubmitting = isCancellingSaved,
            onDismiss = { cancellingSavedItem = null },
            onConfirm = { lyDo, soLuongHuy ->
                isCancellingSaved = true
                scope.launch {
                    val res = repository.huyMon(
                        idHdCt = targetCt.idHdct,
                        idHdon = if (targetCt.idHdon > 0L) targetCt.idHdon else (selectedSan?.idHdonHienTai ?: 0L),
                        idBan = sanId,
                        idFood = targetCt.idFood,
                        lyDoHuy = lyDo,
                        soLuongHuy = soLuongHuy,
                        tenFood = targetCt.tenFood,
                        dviTinh = targetCt.dviTinh,
                        donGia = targetCt.donGia,
                        soLuong = targetCt.soLuong,
                        tenBan = selectedSan?.tenBan.orEmpty()
                    )
                    isCancellingSaved = false
                    res.onSuccess {
                        cancellingSavedItem = null
                        onShowFlash("ĐÃ HỦY MÓN", "Đã hủy '${targetCt.tenFood}' (Lý do: $lyDo) và lưu vào Thống kê Hủy món!")
                        refreshAllData()
                    }.onFailure { err ->
                        cancellingSavedItem = null
                        onShowFlash("KHÔNG THỂ HỦY", err.message ?: "Lỗi hủy món!")
                    }
                }
            }
        )
    }
}

@Composable
private fun SearchAndCategoryBar(
    searchKey: String,
    onSearchChange: (String) -> Unit,
    selectedCategory: String,
    onSelectCategory: (String) -> Unit,
    onScanBarcode: (() -> Unit)? = null,
    isVoiceListening: Boolean = false,
    onToggleVoice: (() -> Unit)? = null
) {
    val windowInfo = LocalWindowSizeInfo.current
    val categories = remember {
        listOf(
            "TAT_CA" to "Tất cả",
            "FAVOURITE" to "⭐ Bán chạy",
            "DO_UONG" to "🥤 Đồ uống",
            "DO_AN" to "🍜 Đồ ăn",
            "DUNG_CU" to "🏸 Dịch vụ"
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val useMaVach = com.kitsoft.quanlysan.config.OperatingMode.maVach
            val useGiongNoi = com.kitsoft.quanlysan.config.OperatingMode.giongNoi
            PosSearchField(
                value = searchKey,
                onValueChange = onSearchChange,
                placeholder = if (useMaVach) "Tìm tên hàng / quét mã vạch..." else "Tìm nhanh tên món (không dấu)...",
                modifier = Modifier.weight(1f)
            )
            if (onScanBarcode != null && useMaVach) {
                FilledTonalIconButton(onClick = onScanBarcode, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.Default.QrCodeScanner, contentDescription = "Quét mã vạch")
                }
            }
            if (onToggleVoice != null && useGiongNoi) {
                Surface(
                    onClick = onToggleVoice,
                    shape = RoundedCornerShape(10.dp),
                    color = if (isVoiceListening) PosColors.Rose else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    border = BorderStroke(
                        1.dp,
                        if (isVoiceListening) PosColors.Rose else MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                    ),
                    modifier = Modifier.height(44.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = if (windowInfo.isFoldableCover) 9.dp else 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (isVoiceListening) Icons.Default.GraphicEq else Icons.Default.Mic,
                            contentDescription = "Micro gọi món",
                            tint = if (isVoiceListening) Color.White else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        if (!windowInfo.isFoldableCover) {
                            Text(
                                text = if (isVoiceListening) "Nghe" else "Micro",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isVoiceListening) Color.White else MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
        val catRowState = rememberLazyListState()
        LazyRow(
            state = catRowState,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.smartphoneHorizontalDrag(catRowState)
        ) {
            items(categories) { (code, label) ->
                FilterPill(
                    label = label,
                    selected = selectedCategory == code,
                    onClick = { onSelectCategory(code) }
                )
            }
        }
    }
}

@Composable
private fun DishGridArea(
    filteredMenu: List<D_FOOD_MON>,
    selectedQuantities: Map<Long, Int>,
    customPrices: Map<Long, Long>,
    savedFoodIds: Set<Long>,
    columnCount: Int,
    searchKey: String,
    onUpdateQuantity: (Long, Int) -> Unit,
    onEditPrice: (D_FOOD_MON) -> Unit,
    onCancelSaved: (Long) -> Unit,
    onCreateDish: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (filteredMenu.isEmpty()) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            EmptyStateView(
                title = if (searchKey.isBlank()) "Thực đơn đang trống" else "Không tìm thấy \"$searchKey\"",
                subtitle = "Bạn có thể tạo nhanh món mới ngay tại đây để bán hàng.",
                emoji = "🍽️",
                actionLabel = "+ Tạo món mới",
                onActionClick = onCreateDish
            )
        }
    } else {
        val dishGridState = rememberLazyGridState()
        LazyVerticalGrid(
            state = dishGridState,
            columns = GridCells.Fixed(columnCount),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 8.dp),
            modifier = modifier.smartphoneVerticalDrag(dishGridState)
        ) {
            items(filteredMenu, key = { it.idFood }) { item ->
                val qty = selectedQuantities[item.idFood] ?: 0
                val isSelected = qty > 0
                val effectiveGia = customPrices[item.idFood] ?: item.donGia
                val isCompact = columnCount >= 3
                val isShop = com.kitsoft.quanlysan.config.OperatingMode.demTon &&
                    (AppConfig.isShopMode || !com.kitsoft.quanlysan.config.OperatingMode.dinhLuong)
                val chanBan = com.kitsoft.quanlysan.config.OperatingMode.chanBanHetHang
                val isOutOfStock = isShop && item.hetHangShop
                val isMaxStock = isShop && chanBan && item.coQuanLyTon && qty.toDouble() >= item.slTon
                val cardInteraction = remember { MutableInteractionSource() }
                val isCardHovered by cardInteraction.collectIsHoveredAsState()

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = when {
                        isOutOfStock -> PosColors.RoseBg.copy(alpha = 0.35f)
                        isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
                        isCardHovered -> MaterialTheme.colorScheme.primary.copy(alpha = 0.06f)
                        else -> MaterialTheme.colorScheme.surface
                    },
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = when {
                            isOutOfStock -> PosColors.Rose.copy(alpha = 0.50f)
                            isSelected -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.outlineVariant
                        }
                    ),
                    shadowElevation = 0.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .hoverable(cardInteraction)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (item.hinhAnh.isNotBlank()) {
                                com.kitsoft.quanlysan.ui.components.PosEntityThumbnail(
                                    imagePath = item.hinhAnh,
                                    fallbackEmoji = item.icon,
                                    size = if (isCompact) 32.dp else 36.dp,
                                    cornerRadius = 9.dp,
                                    fallbackFontSize = if (isCompact) 16.sp else 18.sp
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(if (isCompact) 32.dp else 36.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(item.icon, fontSize = if (isCompact) 16.sp else 18.sp)
                                }
                            }

                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = formatMoney(effectiveGia),
                                    fontSize = if (isCompact) 12.5.sp else 13.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (isOutOfStock) PosColors.TextMuted else PosColors.EmeraldDark
                                )
                                if (item.dviTinh.isNotBlank()) {
                                    Text(
                                        text = "/ ${item.dviTinh}",
                                        fontSize = 10.5.sp,
                                        color = PosColors.TextMuted
                                    )
                                }
                            }
                        }

                        // QUY TẮC 1: TÊN MÓN TO, ĐẬM, NỔI BẬT TRÊN THẺ GỌI MÓN
                        EntityNameText(
                            text = if (item.favourite == 1) "⭐ ${item.tenFood}" else item.tenFood,
                            compact = isCompact,
                            maxLines = 2,
                            color = if (isOutOfStock) PosColors.TextMuted else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = if (isCompact) 38.dp else 44.dp)
                        )

                        if (isShop) {
                            StatusPill(
                                text = when {
                                    !item.coQuanLyTon -> "Dịch vụ"
                                    isOutOfStock -> if (chanBan) "⛔ HẾT HÀNG (Khóa bán)" else "⚠️ Hết tồn (vẫn bán)"
                                    item.sapHetShop -> "⚠️ Còn ${formatSo(item.slTon)} ${item.dviTinh}"
                                    else -> "Còn ${formatSo(item.slTon)} ${item.dviTinh}"
                                },
                                color = when {
                                    !item.coQuanLyTon -> PosColors.Blue
                                    isOutOfStock -> PosColors.Rose
                                    item.sapHetShop -> PosColors.Amber
                                    else -> PosColors.Emerald
                                },
                                filled = isOutOfStock
                            )
                        }

                        // Hiện nút Đổi giá khi món giá động đã chọn, hoặc nút Sửa giá cố định khi món mới tạo (0đ) chưa có giá
                        val showFixedZeroEdit = !item.isGiaDong && effectiveGia == 0L && isSelected && SessionManager.hasPermission(StaffPermission.QUAN_LY_DANH_MUC)
                        if ((item.isGiaDong && isSelected) || showFixedZeroEdit) {
                            val accent = if (showFixedZeroEdit) MaterialTheme.colorScheme.primary else PosColors.Amber
                            Surface(
                                onClick = { onEditPrice(item) },
                                shape = RoundedCornerShape(7.dp),
                                color = accent.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, accent.copy(alpha = 0.50f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = "Sửa giá",
                                        tint = accent,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = when {
                                            showFixedZeroEdit -> "Sửa giá"
                                            effectiveGia > 0L -> "Đổi giá (${formatMoney(effectiveGia)})"
                                            else -> "Bấm nhập giá"
                                        },
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = accent,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        QuantityStepper(
                            qty = qty,
                            compact = columnCount >= 4,
                            plusDisabled = (isOutOfStock && chanBan) || isMaxStock,
                            onMinus = { onUpdateQuantity(item.idFood, -1) },
                            onPlus = { onUpdateQuantity(item.idFood, +1) },
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (isSelected && item.idFood in savedFoodIds && SessionManager.hasPermission(StaffPermission.GIAM_XOA_MON)) {
                            Surface(
                                onClick = { onCancelSaved(item.idFood) },
                                shape = RoundedCornerShape(7.dp),
                                color = PosColors.RoseBg,
                                border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Hủy món đã gọi",
                                        tint = PosColors.Rose,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(Modifier.width(3.dp))
                                    Text(
                                        text = "Hủy món",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = PosColors.Rose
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

@Composable
private fun QuantityStepper(
    qty: Int,
    compact: Boolean,
    plusDisabled: Boolean = false,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    modifier: Modifier = Modifier
) {
    val btnSize = if (compact) 28.dp else 34.dp
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(
                if (qty > 0) MaterialTheme.colorScheme.surface
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            )
            .padding(2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Surface(
            shape = RoundedCornerShape(7.dp),
            color = if (qty > 0) PosColors.RoseBg else Color.Transparent,
            modifier = Modifier
                .size(btnSize)
                .clickable(enabled = qty > 0) { onMinus() }
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Remove,
                    contentDescription = "Giảm",
                    tint = if (qty > 0) PosColors.Rose else PosColors.TextMuted.copy(alpha = 0.4f),
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Text(
            text = "$qty",
            fontSize = if (compact) 14.sp else 16.sp,
            fontWeight = FontWeight.ExtraBold,
            color = if (qty > 0) MaterialTheme.colorScheme.primary else PosColors.TextMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp)
        )

        Surface(
            shape = RoundedCornerShape(7.dp),
            color = if (plusDisabled) PosColors.Slate.copy(alpha = 0.35f) else MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .size(btnSize)
                .clickable { onPlus() }
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (plusDisabled) Icons.Default.Block else Icons.Default.Add,
                    contentDescription = "Tăng",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
fun MenuQuickSelectSreen(
    repository: SanRepository,
    targetSan: SanModel? = null,
    onShowFlash: (title: String, sub: String) -> Unit = { _, _ -> },
    onDismiss: (() -> Unit)? = null,
    onOrderConfirmed: ((idBan: Long, items: Map<Long, Int>) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    MenuQuickSelectScreen(
        repository = repository,
        targetSan = targetSan,
        onShowFlash = onShowFlash,
        onDismiss = onDismiss,
        onOrderConfirmed = onOrderConfirmed,
        modifier = modifier
    )
}
