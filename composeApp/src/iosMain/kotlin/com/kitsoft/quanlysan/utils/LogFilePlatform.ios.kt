package com.kitsoft.quanlysan.utils

import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask

actual object LogFilePlatform {
    private val inMemoryBuffer = ArrayDeque<String>()

    private fun baseDir(): String {
        val paths = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true)
        return (paths.firstOrNull() as? String ?: "") + "/logs"
    }

    actual fun getLogsDirPath(): String = baseDir()
    actual fun getTodayLogFilePath(dateCompact: String): String = "${baseDir()}/kitpos-$dateCompact.log"
    actual fun getErrorLogFilePath(): String = "${baseDir()}/kitpos-errors.log"

    actual fun appendLogLine(filePath: String, line: String) {
        if (inMemoryBuffer.size >= 300) inMemoryBuffer.removeFirst()
        inMemoryBuffer.addLast(line)
    }

    actual fun readRecentLines(filePath: String, maxLines: Int): List<String> {
        return inMemoryBuffer.takeLast(maxLines)
    }

    actual fun openLogsFolder(): Boolean = false
    actual fun currentThreadLabel(): String = "iOS/main"
}
