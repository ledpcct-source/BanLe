package com.kitsoft.quanlysan.utils

import java.io.File

/**
 * Cấu hình runtime cho bản Desktop:
 * Cho phép chạy song song nhiều tiến trình độc lập trên cùng 1 máy tính
 * (VD: 1 tiến trình Máy chủ chính + 1 tiến trình Mô phỏng Điện thoại Android kết nối qua LAN)
 * bằng tham số dòng lệnh `--data-dir=...` hoặc `-Dkitpos.dataDir=...` và `--role=android-sim`.
 */
object DesktopRuntimeEnv {
    @Volatile
    var customDataDir: String = System.getProperty("kitpos.dataDir").orEmpty().trim()

    @Volatile
    var isAndroidSimulatorMode: Boolean =
        System.getProperty("kitpos.role").orEmpty().equals("android-sim", ignoreCase = true)

    @Volatile
    var isIosSimulatorMode: Boolean =
        System.getProperty("kitpos.role").orEmpty().equals("ios-sim", ignoreCase = true) ||
            System.getProperty("kitpos.iosSim").orEmpty().equals("true", ignoreCase = true)

    @Volatile
    var allowMultiInstance: Boolean =
        System.getProperty("kitpos.allowMultiInstance").orEmpty().equals("true", ignoreCase = true)

    @Volatile
    var initialConnectHost: String = System.getProperty("kitpos.connectHost").orEmpty().trim()

    @Volatile
    var initialConnectPort: Int = System.getProperty("kitpos.connectPort")?.toIntOrNull() ?: 0

    @Volatile
    var initialConnectPin: String = System.getProperty("kitpos.connectPin").orEmpty().trim()

    fun parseArgs(args: Array<String>) {
        args.forEach { raw ->
            val arg = raw.trim()
            when {
                arg.startsWith("--data-dir=", ignoreCase = true) -> {
                    customDataDir = arg.substringAfter("=").trim().trim('"')
                }
                arg.equals("--role=android-sim", ignoreCase = true) ||
                    arg.equals("--android-sim", ignoreCase = true) -> {
                    isAndroidSimulatorMode = true
                    if (customDataDir.isBlank()) {
                        val home = System.getProperty("user.home") ?: "."
                        customDataDir = File(home, ".quanlysan_pos_android_sim").absolutePath
                    }
                }
                arg.equals("--allow-multi-instance", ignoreCase = true) -> {
                    allowMultiInstance = true
                }
                arg.startsWith("--connect-host=", ignoreCase = true) -> {
                    initialConnectHost = arg.substringAfter("=").trim()
                }
                arg.startsWith("--connect-port=", ignoreCase = true) -> {
                    initialConnectPort = arg.substringAfter("=").trim().toIntOrNull() ?: 0
                }
                arg.startsWith("--connect-pin=", ignoreCase = true) -> {
                    initialConnectPin = arg.substringAfter("=").trim()
                }
            }
        }
    }

    fun resolveAppDataDir(): File {
        val dir = if (customDataDir.isNotBlank()) {
            File(customDataDir)
        } else {
            val home = System.getProperty("user.home") ?: "."
            File(home, ".quanlysan_pos")
        }
        if (!dir.exists()) {
            runCatching { dir.mkdirs() }
        }
        return dir
    }
}
