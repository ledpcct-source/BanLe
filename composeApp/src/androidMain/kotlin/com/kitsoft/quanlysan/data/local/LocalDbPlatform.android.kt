package com.kitsoft.quanlysan.data.local

import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.kitsoft.quanlysan.MainActivity
import com.kitsoft.quanlysan.utils.KitStorage
import java.io.File

actual object LocalDbPlatform {

    private var lastDownloadJsonUri: Uri? = null

    private fun resolveDbFile(dbFileName: String): File {
        val ctx = KitStorage.appContext
        return if (ctx != null) {
            ctx.getDatabasePath(dbFileName).apply {
                parentFile?.mkdirs()
            }
        } else {
            File(System.getProperty("java.io.tmpdir") ?: ".", dbFileName).apply {
                parentFile?.mkdirs()
            }
        }
    }

    private fun resolveBackupDir(): File {
        val ctx = KitStorage.appContext
        val dir = ctx?.getExternalFilesDir("Backups")
            ?: ctx?.filesDir?.let { File(it, "Backups") }
            ?: File(System.getProperty("java.io.tmpdir") ?: ".", "Backups")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    actual fun getDatabasePath(dbFileName: String): String {
        return resolveDbFile(dbFileName).absolutePath
    }

    actual fun getDatabaseSizeBytes(dbFileName: String): Long {
        val dbFile = resolveDbFile(dbFileName)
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
        val backupDir = resolveBackupDir()
        val jsonFile = File(backupDir, "$backupNameWithoutExt.json")
        jsonFile.writeText(jsonSnapshot, Charsets.UTF_8)

        val srcDb = resolveDbFile(sourceDbFileName)
        val dstDb = File(backupDir, "$backupNameWithoutExt.db")
        if (srcDb.exists()) {
            srcDb.copyTo(dstDb, overwrite = true)
        }

        // Đồng thời xuất bản sao ra thư mục Download/QuanLyPosBackup để dễ chép sang máy tính / USB
        var publicDisplayPath = ""
        val ctx = KitStorage.appContext
        if (ctx != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val resolver = ctx.contentResolver
                val jsonValues = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, "$backupNameWithoutExt.json")
                    put(MediaStore.Downloads.MIME_TYPE, "application/json")
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/QuanLyPosBackup")
                }
                val jsonUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, jsonValues)
                if (jsonUri != null) {
                    resolver.openOutputStream(jsonUri)?.use { out ->
                        out.write(jsonSnapshot.toByteArray(Charsets.UTF_8))
                    }
                    lastDownloadJsonUri = jsonUri
                    publicDisplayPath = "Download/QuanLyPosBackup/$backupNameWithoutExt.db & .json"
                }

                if (srcDb.exists()) {
                    val dbValues = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, "$backupNameWithoutExt.db")
                        put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
                        put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/QuanLyPosBackup")
                    }
                    val dbUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, dbValues)
                    if (dbUri != null) {
                        resolver.openOutputStream(dbUri)?.use { out ->
                            srcDb.inputStream().use { input -> input.copyTo(out) }
                        }
                    }
                }
            }
        }

        LocalBackupFileInfo(
            fileName = jsonFile.name,
            filePath = jsonFile.absolutePath,
            dbCopyPath = if (dstDb.exists()) dstDb.absolutePath else "",
            publicDownloadPath = publicDisplayPath.ifBlank { backupDir.absolutePath },
            sizeBytes = jsonFile.length() + (if (dstDb.exists()) dstDb.length() else 0L),
            createdAtMillis = jsonFile.lastModified()
        )
    }

    actual fun listLocalBackups(): List<LocalBackupFileInfo> {
        val backupDir = resolveBackupDir()
        val files = backupDir.listFiles { f -> f.isFile && f.name.endsWith(".json") } ?: return emptyList()
        return files
            .sortedByDescending { it.lastModified() }
            .map { jsonFile ->
                val dbCompanion = File(backupDir, jsonFile.nameWithoutExtension + ".db")
                LocalBackupFileInfo(
                    fileName = jsonFile.name,
                    filePath = jsonFile.absolutePath,
                    dbCopyPath = if (dbCompanion.exists()) dbCompanion.absolutePath else "",
                    publicDownloadPath = "Download/QuanLyPosBackup/${jsonFile.name}",
                    sizeBytes = jsonFile.length() + (if (dbCompanion.exists()) dbCompanion.length() else 0L),
                    createdAtMillis = jsonFile.lastModified()
                )
            }
    }

    actual fun readBackupJson(filePath: String?): Result<String> = runCatching {
        val targetFile = if (!filePath.isNullOrBlank()) {
            File(filePath)
        } else {
            val latest = listLocalBackups().firstOrNull()
                ?: throw Exception("Chưa tìm thấy tệp sao lưu nào trên thiết bị!")
            File(latest.filePath)
        }
        if (!targetFile.exists()) {
            throw Exception("Không tìm thấy tệp sao lưu: ${targetFile.absolutePath}")
        }
        targetFile.readText(Charsets.UTF_8)
    }

    actual fun shareBackupFile(filePath: String): Boolean {
        val act = MainActivity.currentActivity?.get() ?: return false
        return try {
            val shareUri = lastDownloadJsonUri
            val intent = if (shareUri != null) {
                Intent(Intent.ACTION_SEND).apply {
                    type = "application/json"
                    putExtra(Intent.EXTRA_STREAM, shareUri)
                    putExtra(Intent.EXTRA_SUBJECT, "Bản sao lưu POS Quản Lý Quán / Sân")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            } else {
                val content = File(filePath).readText(Charsets.UTF_8)
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "Bản sao lưu POS (${File(filePath).name})")
                    putExtra(Intent.EXTRA_TEXT, content)
                }
            }
            act.startActivity(Intent.createChooser(intent, "Chia sẻ / Gửi bản sao lưu dữ liệu"))
            true
        } catch (_: Exception) {
            false
        }
    }
}
