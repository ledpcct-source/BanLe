package com.kitsoft.quanlysan.utils

import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets

actual object LogFilePlatform {
    private val fileLock = Any()
    private const val MAX_LOG_BYTES = 3L * 1024L * 1024L // 3 MB trên thiết bị di động

    private fun logsDir(): File {
        val ctx = KitStorage.appContext
        val base = ctx?.getExternalFilesDir("logs")
            ?: ctx?.filesDir?.let { File(it, "logs") }
            ?: File(System.getProperty("java.io.tmpdir") ?: ".", "kitpos_logs")
        if (!base.exists()) runCatching { base.mkdirs() }
        return base
    }

    actual fun getLogsDirPath(): String = logsDir().absolutePath

    actual fun getTodayLogFilePath(dateCompact: String): String {
        return File(logsDir(), "kitpos-$dateCompact.log").absolutePath
    }

    actual fun getErrorLogFilePath(): String {
        return File(logsDir(), "kitpos-errors.log").absolutePath
    }

    actual fun appendLogLine(filePath: String, line: String) {
        synchronized(fileLock) {
            runCatching {
                val f = File(filePath)
                f.parentFile?.let { if (!it.exists()) it.mkdirs() }
                if (f.exists() && f.length() > MAX_LOG_BYTES) {
                    val rotated = File("${f.absolutePath}.old")
                    runCatching {
                        if (rotated.exists()) rotated.delete()
                        f.renameTo(rotated)
                    }
                }
                FileOutputStream(f, true).use { fos ->
                    OutputStreamWriter(fos, StandardCharsets.UTF_8).use { writer ->
                        writer.write(line)
                        if (!line.endsWith("\n")) writer.write("\n")
                        writer.flush()
                    }
                }
            }
        }
    }

    actual fun readRecentLines(filePath: String, maxLines: Int): List<String> {
        synchronized(fileLock) {
            return runCatching {
                val f = File(filePath)
                if (!f.exists()) return emptyList()
                val all = f.readLines(StandardCharsets.UTF_8)
                if (all.size <= maxLines) all else all.takeLast(maxLines)
            }.getOrDefault(emptyList())
        }
    }

    actual fun openLogsFolder(): Boolean = false

    actual fun currentThreadLabel(): String {
        val t = Thread.currentThread()
        return "Android/${t.name}#${t.id}"
    }
}
