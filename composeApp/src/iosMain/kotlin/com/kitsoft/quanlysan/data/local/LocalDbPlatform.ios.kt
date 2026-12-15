package com.kitsoft.quanlysan.data.local

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.*

@OptIn(ExperimentalForeignApi::class)
actual object LocalDbPlatform {

    private fun documentsDirectory(): String {
        val paths = NSSearchPathForDirectoriesInDomains(
            NSDocumentDirectory,
            NSUserDomainMask,
            true
        )
        return (paths.firstOrNull() as? String) ?: NSTemporaryDirectory()
    }

    private fun backupsDirectory(): String {
        val dir = "${documentsDirectory()}/Backups"
        val fm = NSFileManager.defaultManager
        if (!fm.fileExistsAtPath(dir)) {
            fm.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
        }
        return dir
    }

    actual fun getDatabasePath(dbFileName: String): String {
        val dir = documentsDirectory()
        return "$dir/$dbFileName"
    }

    actual fun getDatabaseSizeBytes(dbFileName: String): Long {
        val fm = NSFileManager.defaultManager
        val path = getDatabasePath(dbFileName)
        val attrs = fm.attributesOfItemAtPath(path, error = null) ?: return 0L
        val sizeNum = attrs[NSFileSize] as? NSNumber
        return sizeNum?.longLongValue ?: 0L
    }

    actual fun saveLocalBackupFile(
        backupNameWithoutExt: String,
        jsonSnapshot: String,
        sourceDbFileName: String
    ): Result<LocalBackupFileInfo> = runCatching {
        val backupDir = backupsDirectory()
        val jsonPath = "$backupNameWithoutExt.json".let { "$backupDir/$it" }
        val nsStr = jsonSnapshot as NSString
        nsStr.writeToFile(jsonPath, atomically = true, encoding = NSUTF8StringEncoding, error = null)

        val fm = NSFileManager.defaultManager
        val srcDb = getDatabasePath(sourceDbFileName)
        val dstDb = "$backupDir/$backupNameWithoutExt.db"
        if (fm.fileExistsAtPath(srcDb)) {
            if (fm.fileExistsAtPath(dstDb)) {
                fm.removeItemAtPath(dstDb, error = null)
            }
            fm.copyItemAtPath(srcDb, toPath = dstDb, error = null)
        }

        val attrs = fm.attributesOfItemAtPath(jsonPath, error = null)
        val sizeBytes = (attrs?.get(NSFileSize) as? NSNumber)?.longLongValue ?: jsonSnapshot.length.toLong()
        val nowMs = (NSDate().timeIntervalSince1970 * 1000.0).toLong()

        LocalBackupFileInfo(
            fileName = "$backupNameWithoutExt.json",
            filePath = jsonPath,
            dbCopyPath = if (fm.fileExistsAtPath(dstDb)) dstDb else "",
            publicDownloadPath = "Files/On My iPhone/Backups/$backupNameWithoutExt.json",
            sizeBytes = sizeBytes,
            createdAtMillis = nowMs
        )
    }

    actual fun listLocalBackups(): List<LocalBackupFileInfo> {
        val fm = NSFileManager.defaultManager
        val dir = backupsDirectory()
        val items = fm.contentsOfDirectoryAtPath(dir, error = null) ?: return emptyList()
        val list = mutableListOf<LocalBackupFileInfo>()
        for (item in items) {
            val name = item as? String ?: continue
            if (!name.endsWith(".json")) continue
            val fullPath = "$dir/$name"
            val attrs = fm.attributesOfItemAtPath(fullPath, error = null)
            val size = (attrs?.get(NSFileSize) as? NSNumber)?.longLongValue ?: 0L
            val modDate = (attrs?.get(NSFileModificationDate) as? NSDate)?.let {
                (it.timeIntervalSince1970 * 1000.0).toLong()
            } ?: 0L
            val dbPath = "$dir/${name.removeSuffix(".json")}.db"
            list.add(
                LocalBackupFileInfo(
                    fileName = name,
                    filePath = fullPath,
                    dbCopyPath = if (fm.fileExistsAtPath(dbPath)) dbPath else "",
                    publicDownloadPath = fullPath,
                    sizeBytes = size,
                    createdAtMillis = modDate
                )
            )
        }
        return list.sortedByDescending { it.createdAtMillis }
    }

    actual fun readBackupJson(filePath: String?): Result<String> = runCatching {
        val target = if (!filePath.isNullOrBlank()) {
            filePath
        } else {
            listLocalBackups().firstOrNull()?.filePath
                ?: throw Exception("Chưa tìm thấy tệp sao lưu nào trên thiết bị!")
        }
        val content = NSString.stringWithContentsOfFile(target, encoding = NSUTF8StringEncoding, error = null)
            ?: throw Exception("Không thể đọc tệp sao lưu: $target")
        content
    }

    actual fun shareBackupFile(filePath: String): Boolean {
        return false
    }
}
