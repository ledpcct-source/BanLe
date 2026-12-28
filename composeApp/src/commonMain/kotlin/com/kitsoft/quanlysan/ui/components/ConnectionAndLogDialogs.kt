package com.kitsoft.quanlysan.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kitsoft.quanlysan.data.local.LocalSqliteService
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.ui.design.FilterPill
import com.kitsoft.quanlysan.ui.design.PosDialogSize
import com.kitsoft.quanlysan.ui.design.StatusPill
import com.kitsoft.quanlysan.utils.AppDiagnosticLogger
import com.kitsoft.quanlysan.utils.LogFilePlatform
import com.kitsoft.quanlysan.utils.SystemLogEntry
import kotlinx.coroutines.launch

/**
 * Hộp thoại Loading hiển thị rõ ràng trong suốt các thao tác kết nối mạng / mở cổng Máy chủ / dò IP / xác thực PIN,
 * khóa bấm đúp (chống xung đột socket) và thông báo tiến trình trực quan cho người dùng.
 */
@Composable
fun ConnectionLoadingDialog(
    visible: Boolean,
    title: String = "Đang xử lý kết nối...",
    message: String = "Vui lòng đợi trong giây lát, hệ thống đang thiết lập kết nối an toàn.",
    timeoutSeconds: Int? = null,
    onCancel: (() -> Unit)? = null
) {
    if (!visible) return

    var elapsedSec by remember(visible) { mutableStateOf(0) }
    LaunchedEffect(visible, timeoutSeconds) {
        elapsedSec = 0
        if (visible && timeoutSeconds != null && timeoutSeconds > 0) {
            while (elapsedSec < timeoutSeconds) {
                kotlinx.coroutines.delay(1_000L)
                elapsedSec++
            }
        }
    }

    Dialog(
        onDismissRequest = { /* Khóa đóng ngang khi đang thực thi */ },
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        )
    ) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 12.dp),
            modifier = Modifier
                .widthIn(min = 290.dp, max = PosDialogSize.COMPACT.desktopMaxWidth)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(30.dp),
                        strokeWidth = 3.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Text(
                    text = title,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = message,
                    fontSize = 12.5.sp,
                    color = PosColors.TextSecondary,
                    textAlign = TextAlign.Center,
                    lineHeight = 18.sp
                )

                if (timeoutSeconds != null && timeoutSeconds > 0) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    ) {
                        Text(
                            text = "⏱️ Đang thực thi an toàn (${elapsedSec}s / tối đa ${timeoutSeconds}s)",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PosColors.TextMuted,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                if (onCancel != null && elapsedSec >= 2) {
                    OutlinedButton(
                        onClick = onCancel,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Text("Hủy thao tác", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

/**
 * Hộp thoại báo lỗi / quá thời gian chờ (Timeout) khi chuyển đổi giữa 3 chế độ vận hành hoặc mô hình kinh doanh,
 * giúp người dùng nắm rõ nguyên nhân và giữ phần mềm luôn phản hồi mượt mà.
 */
@Composable
fun ModeSwitchErrorDialog(
    errorMessage: String?,
    onDismiss: () -> Unit,
    onOpenLogViewer: (() -> Unit)? = null
) {
    if (errorMessage.isNullOrBlank()) return
    val showDevLogAction = !com.kitsoft.quanlysan.config.AppConfig.HIDE_DEV_DIAGNOSTICS_UI && onOpenLogViewer != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.WarningAmber, contentDescription = null, tint = PosColors.Amber)
                Text("Không thể hoàn tất chuyển chế độ", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = PosColors.RoseBg,
                    border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = errorMessage,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PosColors.Rose,
                        modifier = Modifier.padding(10.dp),
                        lineHeight = 18.sp
                    )
                }
                Text(
                    text = "Dữ liệu bán hàng và phiên làm việc hiện tại vẫn được giữ an toàn.",
                    fontSize = 11.5.sp,
                    color = PosColors.TextMuted,
                    lineHeight = 16.sp
                )
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Đã hiểu", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = if (showDevLogAction) {
            {
                OutlinedButton(onClick = {
                    onDismiss()
                    onOpenLogViewer?.invoke()
                }) {
                    Text("Xem Nhật ký (Dev)")
                }
            }
        } else null
    )
}

/**
 * Hộp thoại hiển thị khi hệ thống chặn được một ngoại lệ bất ngờ (thay vì để ứng dụng tự đóng).
 */
@Composable
fun RecoverableErrorDialog(
    entry: SystemLogEntry?,
    onDismiss: () -> Unit,
    onOpenLogViewer: (() -> Unit)? = null
) {
    if (entry == null) return
    val showDevLogAction = !com.kitsoft.quanlysan.config.AppConfig.HIDE_DEV_DIAGNOSTICS_UI && onOpenLogViewer != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Shield, contentDescription = null, tint = PosColors.Amber)
                Text("Đã chặn lỗi an toàn", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = entry.thongDiep,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PosColors.Rose
                )
                if (showDevLogAction) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Thời gian: ${entry.ngayGio}\nNguồn: ${entry.nguon} (${entry.thietBi})\nThư mục Log: ${LogFilePlatform.getLogsDirPath()}",
                            fontSize = 11.5.sp,
                            color = PosColors.TextSecondary,
                            modifier = Modifier.padding(10.dp),
                            lineHeight = 16.sp
                        )
                    }
                }
                Text(
                    text = "Ứng dụng vẫn giữ nguyên dữ liệu và hoạt động bình thường.",
                    fontSize = 11.5.sp,
                    color = PosColors.TextMuted
                )
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Tiếp tục làm việc", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = if (showDevLogAction) {
            {
                OutlinedButton(onClick = {
                    onDismiss()
                    onOpenLogViewer?.invoke()
                }) {
                    Text("Xem Nhật ký (Dev)")
                }
            }
        } else null
    )
}

/**
 * Trình xem Nhật ký Khởi tạo, Kết nối & Lỗi dành cho Dev / Quản trị viên:
 *  - Tab 1: Đọc từ bảng SQLite `system_logs` (lọc Tất cả / Chỉ Cảnh báo & Lỗi, xem chi tiết StackTrace)
 *  - Tab 2: Đọc trực tiếp nội dung tệp `kitpos-errors.log` trên ổ đĩa
 */
@Composable
fun SystemLogViewerDialog(
    onDismissRequest: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val memoryLogs by AppDiagnosticLogger.recentLogsFlow.collectAsState()

    var activeSourceTab by remember { mutableStateOf(0) } // 0: SQLite DB + RAM, 1: File kitpos-errors.log
    var onlyErrors by remember { mutableStateOf(false) }
    var dbLogs by remember { mutableStateOf<List<SystemLogEntry>>(emptyList()) }
    var fileLines by remember { mutableStateOf<List<String>>(emptyList()) }
    var expandedId by remember { mutableStateOf<Long?>(null) }
    var isLoading by remember { mutableStateOf(false) }

    fun reloadLogs() {
        isLoading = true
        scope.launch {
            runCatching {
                dbLogs = LocalSqliteService.getSystemLogs(limit = 200, onlyErrors = onlyErrors)
                fileLines = LogFilePlatform.readRecentLines(LogFilePlatform.getErrorLogFilePath(), maxLines = 180)
            }
            isLoading = false
        }
    }

    LaunchedEffect(onlyErrors, activeSourceTab) {
        reloadLogs()
    }

    val displayEntries = remember(dbLogs, memoryLogs, onlyErrors) {
        val base = if (dbLogs.isNotEmpty()) dbLogs else memoryLogs
        if (onlyErrors) base.filter { it.mucDo in setOf("WARN", "ERROR", "FATAL") } else base
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .systemBarsPadding()
                .imePadding()
                .widthIn(max = PosDialogSize.WIDE.desktopMaxWidth)
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.86f),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 10.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "📋 NHẬT KÝ KHỞI TẠO, KẾT NỐI & LỖI (DEV LOG)",
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Thư mục tệp log: ${LogFilePlatform.getLogsDirPath()}",
                            fontSize = 11.sp,
                            color = PosColors.TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismissRequest) {
                        Icon(Icons.Default.Close, contentDescription = "Đóng")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterPill(
                        label = "💾 Bảng SQLite system_logs (${displayEntries.size})",
                        selected = activeSourceTab == 0,
                        onClick = { activeSourceTab = 0 }
                    )
                    FilterPill(
                        label = "📄 Tệp kitpos-errors.log (${fileLines.size} dòng)",
                        selected = activeSourceTab == 1,
                        onClick = { activeSourceTab = 1 }
                    )
                    if (activeSourceTab == 0) {
                        FilterPill(
                            label = if (onlyErrors) "⚠️ Đang lọc: Lỗi & Cảnh báo" else "🔍 Hiện: Tất cả mức độ",
                            selected = onlyErrors,
                            color = PosColors.Rose,
                            onClick = { onlyErrors = !onlyErrors }
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                        .padding(8.dp)
                ) {
                    if (isLoading) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    } else if (activeSourceTab == 0) {
                        if (displayEntries.isEmpty()) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    text = if (onlyErrors) "✅ Không có lỗi hoặc cảnh báo nào được ghi nhận!"
                                    else "Chưa có bản ghi nhật ký nào.",
                                    color = PosColors.EmeraldDark,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                items(displayEntries, key = { if (it.idLog != 0L) it.idLog else it.hashCode().toLong() }) { item ->
                                    val keyId = if (item.idLog != 0L) item.idLog else item.hashCode().toLong()
                                    val isExp = expandedId == keyId
                                    val levelColor = when (item.mucDo) {
                                        "FATAL", "ERROR" -> PosColors.Rose
                                        "WARN" -> PosColors.Amber
                                        else -> PosColors.EmeraldDark
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, levelColor.copy(alpha = 0.35f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                if (item.chiTiet.isNotBlank()) {
                                                    expandedId = if (isExp) null else keyId
                                                }
                                            }
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    StatusPill(item.mucDo, levelColor, filled = item.mucDo in setOf("ERROR", "FATAL"))
                                                    Text(
                                                        text = item.nguon,
                                                        fontSize = 11.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                                Text(item.ngayGio, fontSize = 11.sp, color = PosColors.TextMuted)
                                            }
                                            Text(
                                                text = item.thongDiep,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                            if (item.chiTiet.isNotBlank()) {
                                                Text(
                                                    text = if (isExp) "🔼 Ẩn chi tiết StackTrace" else "🔽 Bấm để xem chi tiết lỗi / StackTrace",
                                                    fontSize = 11.sp,
                                                    color = PosColors.Blue,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                if (isExp) {
                                                    Surface(
                                                        shape = RoundedCornerShape(8.dp),
                                                        color = Color(0xFF0F172A),
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Text(
                                                            text = item.chiTiet,
                                                            color = Color(0xFFE2E8F0),
                                                            fontSize = 10.5.sp,
                                                            fontFamily = FontFamily.Monospace,
                                                            modifier = Modifier
                                                                .padding(8.dp)
                                                                .horizontalScroll(rememberScrollState())
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        if (fileLines.isEmpty()) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    text = "✅ Tệp kitpos-errors.log hiện chưa có dòng lỗi nào!",
                                    color = PosColors.EmeraldDark,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        } else {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFF0F172A),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState())
                                        .horizontalScroll(rememberScrollState())
                                        .padding(10.dp)
                                ) {
                                    Text(
                                        text = fileLines.joinToString("\n"),
                                        color = Color(0xFFE2E8F0),
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        lineHeight = 16.sp
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { reloadLogs() },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Làm mới")
                    }

                    OutlinedButton(
                        onClick = { LogFilePlatform.openLogsFolder() },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1.1f)
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Mở thư mục")
                    }

                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                LocalSqliteService.clearSystemLogs()
                                reloadLogs()
                            }
                        },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.Rose),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Xóa DB log")
                    }

                    Button(
                        onClick = onDismissRequest,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(0.9f)
                    ) {
                        Text("Đóng", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
