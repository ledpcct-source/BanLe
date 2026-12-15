package com.kitsoft.quanlysan.data.local

import com.kitsoft.quanlysan.utils.DesktopRuntimeEnv
import java.awt.Desktop
import java.io.File

actual object LocalDbPlatform {

    private fun appDataDir(): File = DesktopRuntimeEnv.resolveAppDataDir()

    private fun dbDir(): File {
        return File(appDataDir(), "database").apply {
            if (!exists()) mkdirs()
        }
    }

    private fun backupsDir(): File {
        val home = System.getProperty("user.home") ?: "."
        val downloadsDir = File(home, "Downloads")
        val target = if (downloadsDir.exists()) {
            File(downloadsDir, "QuanLyPosBackup")
        } else {
            File(appDataDir(), "Backups")
        }
        if (!target.exists()) target.mkdirs()
        return target
    }

    actual fun getDatabasePath(dbFileName: String): String {
        return File(dbDir(), dbFileName).absolutePath
    }

    actual fun getDatabaseSizeBytes(dbFileName: String): Long {
        val dbFile = File(dbDir(), dbFileName)
        val walFile = File("${dbFile.absolutePath}-wal")
        var total = 0L
        if (dbFile.exists()) total += dbFile.length()
        if (walFile.exists()) total += walFile.length()
        return total
    }

    actual fun saveLocalBackupFile(
        backupNameWithoutExt: String,
        jsonSnapshot: String,
        sourceDbFileName: String
    ): Result<LocalBackupFileInfo> = runCatching {
        val backupFolder = backupsDir()
        val jsonFile = File(backupFolder, "$backupNameWithoutExt.json")
        jsonFile.writeText(jsonSnapshot, Charsets.UTF_8)

        val srcDb = File(dbDir(), sourceDbFileName)
        val dstDb = File(backupFolder, "$backupNameWithoutExt.db")
        if (srcDb.exists()) {
            srcDb.copyTo(dstDb, overwrite = true)
        }

        LocalBackupFileInfo(
            fileName = jsonFile.name,
            filePath = jsonFile.absolutePath,
            dbCopyPath = if (dstDb.exists()) dstDb.absolutePath else "",
            publicDownloadPath = backupFolder.absolutePath,
            sizeBytes = jsonFile.length() + (if (dstDb.exists()) dstDb.length() else 0L),
            createdAtMillis = jsonFile.lastModified()
        )
    }

    actual fun listLocalBackups(): List<LocalBackupFileInfo> {
        val backupFolder = backupsDir()
        val files = backupFolder.listFiles { f -> f.isFile && f.name.endsWith(".json") } ?: return emptyList()
        return files
            .sortedByDescending { it.lastModified() }
            .map { jsonFile ->
                val dbFile = File(backupFolder, jsonFile.nameWithoutExtension + ".db")
                LocalBackupFileInfo(
                    fileName = jsonFile.name,
                    filePath = jsonFile.absolutePath,
                    dbCopyPath = if (dbFile.exists()) dbFile.absolutePath else "",
                    publicDownloadPath = backupFolder.absolutePath,
                    sizeBytes = jsonFile.length() + (if (dbFile.exists()) dbFile.length() else 0L),
                    createdAtMillis = jsonFile.lastModified()
                )
            }
    }

    actual fun readBackupJson(filePath: String?): Result<String> = runCatching {
        val target = if (!filePath.isNullOrBlank()) {
            File(filePath)
        } else {
            val latest = listLocalBackups().firstOrNull()
                ?: throw Exception("Chưa có bản sao lưu nào trong thư mục ${backupsDir().absolutePath}")
            File(latest.filePath)
        }
        if (!target.exists()) {
            throw Exception("Không tìm thấy tệp sao lưu: ${target.absolutePath}")
        }
        target.readText(Charsets.UTF_8)
    }

    actual fun shareBackupFile(filePath: String): Boolean {
        return try {
            val file = File(filePath)
            val folder = file.parentFile ?: backupsDir()
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().open(folder)
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }
}
