package com.kitsoft.quanlysan.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kitsoft.quanlysan.data.local.LocalSqliteService
import com.kitsoft.quanlysan.model.MonDichVu
import com.kitsoft.quanlysan.model.SanModel
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.theme.ThemePreferences
import com.kitsoft.quanlysan.ui.design.AdaptiveSheet
import com.kitsoft.quanlysan.ui.design.EntityNameBanner
import com.kitsoft.quanlysan.ui.design.LocalWindowSizeInfo

@Composable
fun BottomSheetMoSan(
    san: SanModel?,
    menuList: List<MonDichVu> = emptyList(),
    onDismiss: () -> Unit,
    onConfirmMoSan: (idBan: Long, tenKhach: String, sdt: String, gioVao: String) -> Unit
) {
    if (san == null) return

    val windowInfo = LocalWindowSizeInfo.current
    val defaultMon = san.resolveMonMacDinh(menuList)
    val isHourlyDefault = defaultMon?.isTinhGio == true
    val isBanTinhGio = isHourlyDefault || san.donGiaGio > 0L
    val effGiaGio = if (isHourlyDefault) defaultMon!!.donGiaGioHienTai() else san.donGiaGio

    var tenKhach by remember(san.idBan) {
        mutableStateOf(san.khachDangThue.takeIf { it.isNotBlank() && !isGenericTableGuestName(it, san.tenBan) } ?: "")
    }
    var sdt by remember(san.idBan) {
        mutableStateOf(san.sdtKhach.takeIf { it.isNotBlank() } ?: "")
    }
    var gioVao by remember(san.idBan) {
        mutableStateOf(
            san.tgBatDau.takeIf { it.isNotBlank() } ?: LocalSqliteService.currentTimeHHmm()
        )
    }

    val unitTitle = ThemePreferences.tenDonVi
    val priceNote = when {
        isHourlyDefault -> "Tính giờ theo ca: ${formatMoney(effGiaGio)}/giờ${if (san.tenKvuc.isNotBlank()) " • ${san.tenKvuc}" else ""}"
        san.donGiaGio > 0L -> "Đơn giá: ${formatMoney(san.donGiaGio)}/giờ${if (san.tenKvuc.isNotBlank()) " • ${san.tenKvuc}" else ""}"
        else -> "Phục vụ gọi món${if (san.tenKvuc.isNotBlank()) " • ${san.tenKvuc}" else ""}"
    }

    AdaptiveSheet(
        title = "MỞ ${unitTitle.uppercase()} PHỤC VỤ",
        subtitle = "Nhập thông tin khách và giờ bắt đầu",
        emoji = if (!isBanTinhGio) "☕" else "🏟️",
        maxWidth = 480.dp,
        onDismissRequest = onDismiss
    ) {
        // QUY TẮC 1: Tên bàn/sân nổi bật ở đầu hộp thoại
        EntityNameBanner(
            entityName = san.tenBan,
            subtitle = priceNote,
            emoji = san.loaiSan.icon
        )

        OutlinedTextField(
            value = tenKhach,
            onValueChange = { tenKhach = it },
            label = { Text("Tên khách hàng / Nhóm khách") },
            placeholder = { Text("Bỏ trống sẽ tự ghi Khách lẻ...") },
            leadingIcon = { Icon(Icons.Default.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = sdt,
                onValueChange = { sdt = it },
                label = { Text("Số điện thoại") },
                placeholder = { Text("09xx...") },
                leadingIcon = { Icon(Icons.Default.Phone, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1.2f)
            )

            OutlinedTextField(
                value = gioVao,
                onValueChange = { gioVao = it },
                label = { Text("Giờ vào") },
                leadingIcon = { Icon(Icons.Default.AccessTime, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(0.85f)
            )
        }

        if (isHourlyDefault && defaultMon != null) {
            Surface(
                color = PosColors.EmeraldBg,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "⚡ Ưu tiên tính tiền giờ theo món: ${defaultMon.tenFood}",
                    color = PosColors.EmeraldDark,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(10.dp)
                )
            }
        } else if (san.monMacDinh.isNotBlank()) {
            Surface(
                color = Color(0xFFF5F3FF),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "🥤 Tự động thêm khi mở: ${san.monMacDinh}",
                    color = Color(0xFF6D28D9),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(0.8f).height(windowInfo.primaryButtonHeight)
            ) {
                Text("Đóng", fontWeight = FontWeight.SemiBold)
            }

            Button(
                onClick = {
                    val finalGuest = tenKhach.trim().ifBlank { "Khách lẻ" }
                    onConfirmMoSan(san.idBan, finalGuest, sdt.trim(), gioVao.trim())
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1.4f).height(windowInfo.primaryButtonHeight)
            ) {
                Text(
                    text = "Xác nhận Mở ${ThemePreferences.tenDonViThuong}",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
    }
}
