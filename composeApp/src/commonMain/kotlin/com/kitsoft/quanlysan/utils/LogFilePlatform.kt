package com.kitsoft.quanlysan.utils

import kotlinx.serialization.Serializable

@Serializable
data class SystemLogEntry(
    val idLog: Long = 0L,
    val createdAt: Long = 0L,
    val ngayGio: String = "",
    val mucDo: String = "INFO", // INFO, WARN, ERROR, FATAL
    val nguon: String = "SYSTEM",
    val thongDiep: String = "",
    val chiTiet: String = "",
    val thietBi: String = ""
)

/**
 * Cầu nối ghi nhận tệp nhật ký (File Log) đa nền tảng ngay từ lúc khởi tạo ứng dụng,
 * hoạt động độc lập trước cả khi giao diện hay cơ sở dữ liệu SQLite kịp mở.
 */
expect object LogFilePlatform {
    fun getLogsDirPath(): String
    fun getTodayLogFilePath(dateCompact: String): String
    fun getErrorLogFilePath(): String
    fun appendLogLine(filePath: String, line: String)
    fun readRecentLines(filePath: String, maxLines: Int = 150): List<String>
    fun openLogsFolder(): Boolean
    fun currentThreadLabel(): String
}
