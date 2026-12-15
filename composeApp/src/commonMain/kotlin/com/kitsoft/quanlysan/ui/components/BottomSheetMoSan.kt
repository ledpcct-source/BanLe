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
import com.kitsoft.quanlysan.model.SanModel
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.theme.ThemePreferences
import com.kitsoft.quanlysan.ui.design.AdaptiveSheet
import com.kitsoft.quanlysan.ui.design.EntityNameBanner
import com.kitsoft.quanlysan.ui.design.LocalWindowSizeInfo

@Composable
fun BottomSheetMoSan(
    san: SanModel?,
    onDismiss: () -> Unit,
    onConfirmMoSan: (idBan: Long, tenKhach: String, sdt: String, gioVao: String) -> Unit
) {
    if (san == null) return

    val windowInfo = LocalWindowSizeInfo.current
    var tenKhach by remember(san.idBan) {
        mutableStateOf(san.khachDangThue.takeIf { it.isNotBlank() } ?: "")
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
    val priceNote = if (san.donGiaGio <= 0L) {
        "Phục vụ gọi món • ${san.tenKvuc}"
    } else {
        "Đơn giá: ${formatMoney(san.donGiaGio)}/giờ • ${san.tenKvuc}"
    }

    AdaptiveSheet(
        title = "MỞ ${unitTitle.uppercase()} PHỤC VỤ",
        subtitle = "Nhập thông tin khách và giờ bắt đầu",
        emoji = if (san.donGiaGio <= 0L) "☕" else "🏟️",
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

        if (san.monMacDinh.isNotBlank()) {
            Surface(
                color = Color(0xFFF5F3FF),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "🎁 Tự động tặng kèm: ${san.monMacDinh}",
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
                    val finalGuest = tenKhach.trim().ifBlank { "Khách ${san.tenBan}" }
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
