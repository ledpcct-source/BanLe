package com.kitsoft.quanlysan.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kitsoft.quanlysan.theme.PosColors
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * Hộp thoại dùng chung khi người dùng bấm Tính tiền / Đóng hóa đơn nhưng chưa có món nào.
 * Tuân thủ AGENTS.md Rule 3: nút 1 dòng không xuống hàng, khóa bấm đúp khi đang xử lý.
 */
@Composable
fun EmptyInvoiceCloseDialog(
    targetName: String,
    isBusy: Boolean = false,
    onDismiss: () -> Unit,
    onConfirmClose: () -> Unit
) {
    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = {
            Text(
                text = "Đóng hóa đơn trống?",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 16.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Text(
                text = "Hóa đơn của '$targetName' hiện chưa có món nào. Bạn muốn đóng hóa đơn này (KHÔNG đưa vào doanh thu)?",
                fontSize = 13.5.sp,
                modifier = Modifier.padding(top = 2.dp)
            )
        },
        confirmButton = {
            Button(
                enabled = !isBusy,
                onClick = onConfirmClose,
                colors = ButtonDefaults.buttonColors(containerColor = PosColors.Rose)
            ) {
                Text(
                    text = if (isBusy) "Đang đóng..." else "Đóng hóa đơn",
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        },
        dismissButton = {
            OutlinedButton(enabled = !isBusy, onClick = onDismiss) {
                Text("Quay lại", maxLines = 1, softWrap = false)
            }
        }
    )
}

/**
 * Định dạng thời gian in hóa đơn dùng chung (dd/MM/yyyy HH:mm).
 */
fun buildPosReceiptTimestamp(): String {
    val dt = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
    val d = dt.dayOfMonth.toString().padStart(2, '0')
    val m = dt.monthNumber.toString().padStart(2, '0')
    val hh = dt.hour.toString().padStart(2, '0')
    val mm = dt.minute.toString().padStart(2, '0')
    return "$d/$m/${dt.year} $hh:$mm"
}
