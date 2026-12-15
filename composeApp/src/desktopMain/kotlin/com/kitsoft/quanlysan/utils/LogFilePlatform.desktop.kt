package com.kitsoft.quanlysan.utils

import java.awt.Desktop
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets

actual object LogFilePlatform {
    private val fileLock = Any()
    private const val MAX_LOG_BYTES = 5L * 1024L * 1024L // 5 MB mỗi tệp, tự xoay vòng tránh đầy ổ cứng

    private fun logsDir(): File {
        return File(DesktopRuntimeEnv.resolveAppDataDir(), "logs").apply {
            if (!exists()) runCatching { mkdirs() }
        }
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

    actual fun openLogsFolder(): Boolean {
        return runCatching {
            val dir = logsDir()
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().open(dir)
                true
            } else {
                false
            }
        }.getOrDefault(false)
    }

    actual fun currentThreadLabel(): String {
        val t = Thread.currentThread()
        val role = if (DesktopRuntimeEnv.isAndroidSimulatorMode) "AndroidSim" else "DesktopHost"
        return "$role/${t.name}#${t.id}"
    }
}
