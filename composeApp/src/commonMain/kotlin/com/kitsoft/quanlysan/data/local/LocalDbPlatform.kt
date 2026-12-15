package com.kitsoft.quanlysan.data.local

import kotlinx.serialization.Serializable

@Serializable
data class LocalBackupFileInfo(
    val fileName: String,
    val filePath: String,
    val dbCopyPath: String = "",
    val publicDownloadPath: String = "",
    val sizeBytes: Long = 0L,
    val createdAtMillis: Long = 0L
)

/**
 * Tiện ích hệ thống tệp đa nền tảng (Android / iOS) phục vụ lưu trữ file SQLite (.db)
 * và xuất/nhập bản sao lưu cục bộ không cần mạng.
 */
expect object LocalDbPlatform {
    fun getDatabasePath(dbFileName: String = "quanlysan_offline.db"): String
    fun getDatabaseSizeBytes(dbFileName: String = "quanlysan_offline.db"): Long
    fun saveLocalBackupFile(
        backupNameWithoutExt: String,
        jsonSnapshot: String,
        sourceDbFileName: String = "quanlysan_offline.db"
    ): Result<LocalBackupFileInfo>
    fun listLocalBackups(): List<LocalBackupFileInfo>
    fun readBackupJson(filePath: String? = null): Result<String>
    fun shareBackupFile(filePath: String): Boolean
}
