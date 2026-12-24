package com.kitsoft.quanlysan.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kitsoft.quanlysan.data.SessionManager
import com.kitsoft.quanlysan.model.formatQuantity
import com.kitsoft.quanlysan.theme.PosColors
import kotlin.math.roundToLong

/**
 * Dialog xác nhận hủy món tại bước ĐÃ TÍNH TIỀN (nhưng CHƯA THU TIỀN):
 *  - Bắt buộc nhập lý do hủy (nhầm món, dư món, sai số lượng...).
 *  - Hỗ trợ hủy lẻ số lượng (VD: dư 1 món) hoặc hủy hết dòng món.
 *  - Lưu ID_NVIEN_HUY vào chi tiết hóa đơn để thống kê.
 */
@Composable
fun DialogHuyMon(
    tenFood: String,
    dviTinh: String,
    soLuong: Double,
    thanhTien: Long,
    defaultCancelQty: Double = soLuong,
    isSubmitting: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (lyDoHuy: String, soLuongHuy: Double) -> Unit
) {
    val maxQty = soLuong.coerceAtLeast(0.0)
    val minQty = if (maxQty >= 1.0) 1.0 else maxQty
    var cancelQty by remember(tenFood, soLuong, defaultCancelQty) {
        mutableStateOf(defaultCancelQty.coerceIn(minQty, maxQty))
    }
    var lyDo by remember(tenFood) { mutableStateOf("") }
    var showBlankReasonError by remember(tenFood) { mutableStateOf(false) }

    val currentUser = SessionManager.currentUser
    val quickReasons = remember {
        listOf("Gọi nhầm món", "Nhập dư / sai SL", "Sai đơn giá", "Khách đổi ý", "Lên món trễ")
    }
    val unitLabel = dviTinh.ifBlank { "phần" }
    val donGiaUocTinh = if (soLuong > 0.0) (thanhTien / soLuong) else thanhTien.toDouble()
    val giaTriHuy = if (cancelQty >= soLuong - 1e-6) thanhTien else (donGiaUocTinh * cancelQty).roundToLong()

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        modifier = Modifier.systemBarsPadding().imePadding(),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Cancel,
                    contentDescription = null,
                    tint = PosColors.Rose
                )
                Column {
                    Text(
                        text = "Hủy món sau khi Tính tiền",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.5.sp
                    )
                    Text(
                        text = "Ghi nhận vào Thống kê Hủy món",
                        fontSize = 11.sp,
                        color = PosColors.TextSecondary,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = PosColors.RoseBg.copy(alpha = 0.6f),
                    border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = tenFood,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Trên bill: ${formatQuantity(soLuong)} $unitLabel (${formatMoney(thanhTien)}) • Hủy: ${formatQuantity(cancelQty)} $unitLabel (${formatMoney(giaTriHuy)})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = PosColors.Rose
                        )
                        Text(
                            text = "Nhân viên hủy: ${currentUser?.tenNhanVien ?: "Quản lý"} (ID: ${currentUser?.idNhanVien ?: 1})",
                            fontSize = 11.5.sp,
                            color = PosColors.TextSecondary
                        )
                    }
                }

                if (soLuong > 1.0 + 1e-6) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Số lượng hủy",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (cancelQty < soLuong - 1e-6) {
                                        "Còn lại trên hóa đơn: ${formatQuantity(soLuong - cancelQty)} $unitLabel"
                                    } else {
                                        "Hủy toàn bộ dòng món này"
                                    },
                                    fontSize = 11.sp,
                                    color = PosColors.TextSecondary
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedIconButton(
                                    onClick = { cancelQty = (cancelQty - 1.0).coerceAtLeast(1.0) },
                                    enabled = !isSubmitting && cancelQty > 1.0 + 1e-6,
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(Icons.Default.Remove, contentDescription = "Giảm SL hủy", modifier = Modifier.size(15.dp))
                                }
                                Text(
                                    text = formatQuantity(cancelQty),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = PosColors.Rose,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                                OutlinedIconButton(
                                    onClick = { cancelQty = (cancelQty + 1.0).coerceAtMost(maxQty) },
                                    enabled = !isSubmitting && cancelQty < maxQty - 1e-6,
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = "Tăng SL hủy", modifier = Modifier.size(15.dp))
                                }
                                Surface(
                                    shape = RoundedCornerShape(7.dp),
                                    color = if (cancelQty >= maxQty - 1e-6) PosColors.Rose else MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.5f)),
                                    modifier = Modifier.clickable(enabled = !isSubmitting) { cancelQty = maxQty }
                                ) {
                                    Text(
                                        text = "Hủy hết",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (cancelQty >= maxQty - 1e-6) Color.White else PosColors.Rose,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Text(
                    text = "Chọn nhanh hoặc nhập lý do hủy (* bắt buộc):",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    quickReasons.forEach { r ->
                        val isSel = lyDo == r
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSel) PosColors.Rose else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            border = if (isSel) null else BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.clickable(enabled = !isSubmitting) {
                                lyDo = if (isSel) "" else r
                                if (lyDo.isNotBlank()) showBlankReasonError = false
                            }
                        ) {
                            Text(
                                text = r,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isSel) Color.White else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = lyDo,
                    onValueChange = {
                        if (it.length <= 200) {
                            lyDo = it
                            if (it.isNotBlank()) showBlankReasonError = false
                        }
                    },
                    label = { Text("Lý do hủy món (*)", fontSize = 12.sp) },
                    placeholder = { Text("Bắt buộc: nhầm món, dư món, sai SL...") },
                    isError = showBlankReasonError && lyDo.isBlank(),
                    supportingText = if (showBlankReasonError && lyDo.isBlank()) {
                        {
                            Text(
                                text = "Vui lòng chọn hoặc nhập lý do hủy món (nhầm, sai, dư món...)!",
                                color = PosColors.Rose,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    } else null,
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val clean = lyDo.trim()
                    if (clean.isBlank()) {
                        showBlankReasonError = true
                    } else {
                        onConfirm(clean, cancelQty)
                    }
                },
                enabled = !isSubmitting,
                colors = ButtonDefaults.buttonColors(containerColor = PosColors.Rose)
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = if (isSubmitting) "Đang hủy..." else "Xác nhận hủy (${formatQuantity(cancelQty)})",
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss, enabled = !isSubmitting) {
                Text("Đóng")
            }
        }
    )
}
