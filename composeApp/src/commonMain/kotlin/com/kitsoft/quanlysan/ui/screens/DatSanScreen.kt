package com.kitsoft.quanlysan.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kitsoft.quanlysan.data.SanRepository
import com.kitsoft.quanlysan.model.SanModel
import com.kitsoft.quanlysan.model.TinhTrangSan
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.theme.ThemePreferences
import com.kitsoft.quanlysan.ui.components.BottomSheetMoSan
import com.kitsoft.quanlysan.ui.components.formatMoney
import com.kitsoft.quanlysan.ui.design.*
import com.kitsoft.quanlysan.utils.containsVietnamese
import kotlinx.coroutines.launch

@Composable
fun DatSanScreen(
    repository: SanRepository,
    onShowFlash: (title: String, sub: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val windowInfo = LocalWindowSizeInfo.current
    val datSanList by repository.datSanList.collectAsState()
    val sanList by repository.sanList.collectAsState()
    val menuList by repository.menuList.collectAsState()

    val scope = rememberCoroutineScope()
    var searchQuery by remember { mutableStateOf("") }
    var showPickSanSheet by remember { mutableStateOf(false) }
    var sanForQuickBook by remember { mutableStateOf<SanModel?>(null) }
    var processingBookingId by remember { mutableStateOf<Long?>(null) }

    val unitTitle = ThemePreferences.tenDonVi
    val unitLower = ThemePreferences.tenDonViThuong

    val filteredBookings = remember(datSanList, searchQuery) {
        datSanList.filter { item ->
            searchQuery.isBlank() ||
                item.tenBan.containsVietnamese(searchQuery) ||
                item.tenKhach.containsVietnamese(searchQuery) ||
                item.sdt.containsVietnamese(searchQuery)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = windowInfo.screenPadding, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Thanh tìm kiếm + Nút tạo lịch nhanh
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PosSearchField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = "Tìm tên $unitLower, tên khách đặt hoặc SĐT...",
                modifier = Modifier.weight(1f)
            )

            Button(
                onClick = { showPickSanSheet = true },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                modifier = Modifier.height(38.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (windowInfo.isPhone) "Đặt mới" else "Đặt $unitLower",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (filteredBookings.isEmpty()) {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                EmptyStateView(
                    title = if (searchQuery.isBlank()) "Chưa có lịch đặt $unitLower hôm nay" else "Không tìm thấy \"$searchQuery\"",
                    subtitle = "Khách gọi điện đặt trước sẽ hiển thị tại đây để nhân viên chủ động giữ $unitLower.",
                    emoji = "📅",
                    actionLabel = "+ Nhận khách mở $unitLower",
                    onActionClick = { showPickSanSheet = true }
                )
            }
        } else {
            val cols = when {
                windowInfo.isPhone -> 1
                windowInfo.widthDp >= 1200.dp -> 3
                else -> 2
            }
            val bookingGridState = rememberLazyGridState()

            LazyVerticalGrid(
                state = bookingGridState,
                columns = GridCells.Fixed(cols),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 8.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .smartphoneVerticalDrag(bookingGridState)
            ) {
                items(filteredBookings, key = { it.idHdon }) { item ->
                    PosCard(borderWidth = 0.dp, elevation = 3.5.dp) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                EntityAvatar(
                                    name = item.tenBan,
                                    seed = item.idBan,
                                    size = 44.dp,
                                    gradient = listOf(Color(0xFFF59E0B), Color(0xFFB45309)),
                                    shapeRadius = 12.dp
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    // QUY TẮC 1: Tên Bàn / Sân & Tên Khách nổi bật
                                    EntityNameText(text = item.tenBan, maxLines = 1)
                                    Text(
                                        text = "👤 ${item.tenKhach}${if (item.sdt.isNotBlank()) " • ${item.sdt}" else ""}",
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                StatusPill(
                                    text = "⏰ ${item.gioBatDau} - ${item.gioKetThuc}",
                                    color = PosColors.Amber,
                                    filled = true,
                                    fontSize = 11f
                                )
                            }

                            if (item.tienCoc > 0 || item.ghiChu.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        if (item.tienCoc > 0) {
                                            Text(
                                                text = "💰 Đã cọc: ${formatMoney(item.tienCoc)}",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = PosColors.EmeraldDark
                                            )
                                        }
                                        if (item.ghiChu.isNotBlank()) {
                                            Text(
                                                text = "📝 ${item.ghiChu}",
                                                fontSize = 12.sp,
                                                color = PosColors.TextSecondary
                                            )
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val isBusy = processingBookingId == item.idHdon
                                OutlinedButton(
                                    enabled = !isBusy,
                                    onClick = {
                                        processingBookingId = item.idHdon
                                        scope.launch {
                                            val res = repository.huyLichDatSan(item.idHdon)
                                            processingBookingId = null
                                            res.onSuccess {
                                                onShowFlash("ĐÃ HỦY LỊCH", "Đã hủy lịch đặt của ${item.tenKhach}")
                                            }.onFailure { err ->
                                                onShowFlash("LỖI HỦY LỊCH", err.message ?: "Không thể hủy lịch đặt!")
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.45f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.Rose),
                                    modifier = Modifier.weight(0.85f).height(38.dp)
                                ) {
                                    Text(if (isBusy) "Đang xử lý..." else "Hủy lịch", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                }

                                Button(
                                    enabled = !isBusy,
                                    onClick = {
                                        processingBookingId = item.idHdon
                                        scope.launch {
                                            val res = repository.moSanSync(item.idBan, item.tenKhach, item.sdt, item.gioBatDau)
                                            processingBookingId = null
                                            res.onSuccess {
                                                val cocNote = if (item.tienCoc > 0L) " (Lưu ý: tiền cọc ${formatMoney(item.tienCoc)})" else ""
                                                onShowFlash("NHẬN ${unitTitle.uppercase()} THÀNH CÔNG", "Khách ${item.tenKhach} đã vào ${item.tenBan}$cocNote")
                                            }.onFailure { err ->
                                                onShowFlash("LỖI NHẬN ${unitTitle.uppercase()}", err.message ?: "Không thể mở $unitLower!")
                                            }
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1.25f).height(38.dp)
                                ) {
                                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Nhận $unitLower ngay", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPickSanSheet) {
        val emptySans = sanList.filter { it.tinhTrang == TinhTrangSan.TRONG && it.isMangVe != 1 }
        AdaptiveSheet(
            title = "Chọn $unitLower trống để đặt / mở",
            subtitle = "Chạm vào $unitLower trống bên dưới để nhập thông tin khách hẹn",
            emoji = "📅",
            onDismissRequest = { showPickSanSheet = false }
        ) {
            if (emptySans.isEmpty()) {
                Text(
                    text = "Hiện tất cả $unitLower đều đang phục vụ hoặc đã có lịch.",
                    fontSize = 13.sp,
                    color = PosColors.TextMuted
                )
            } else {
                emptySans.forEach { s ->
                    PosCard(
                        onClick = {
                            showPickSanSheet = false
                            sanForQuickBook = s
                        }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            EntityAvatar(name = s.tenBan, seed = s.idBan, size = 40.dp, shapeRadius = 10.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                EntityNameText(text = s.tenBan, compact = true)
                                Text(s.tenKvuc, fontSize = 12.sp, color = PosColors.TextMuted)
                            }
                            StatusPill("Trống", PosColors.Emerald)
                        }
                    }
                }
            }
        }
    }

    if (sanForQuickBook != null) {
        BottomSheetMoSan(
            san = sanForQuickBook,
            menuList = menuList,
            onDismiss = { sanForQuickBook = null },
            onConfirmMoSan = { idBan, tenKhach, sdt, gioVao ->
                repository.moSan(idBan, tenKhach, sdt, gioVao)
                onShowFlash("ĐÃ MỞ ${unitTitle.uppercase()}", "Đã ghi nhận khách $tenKhach")
            }
        )
    }
}
