package com.kitsoft.quanlysan.utils

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.util.Properties

actual object KitStorage {
    private fun appDir(): File = DesktopRuntimeEnv.resolveAppDataDir()

    private fun prefsFile(): File = File(appDir(), "quan_ly_san_prefs.properties")

    private val props: Properties by lazy {
        Properties().apply {
            val pf = prefsFile()
            if (pf.exists()) {
                runCatching {
                    FileInputStream(pf).use { fis ->
                        InputStreamReader(fis, StandardCharsets.UTF_8).use { reader ->
                            load(reader)
                        }
                    }
                }
            }
        }
    }

    @Synchronized
    private fun persist() {
        runCatching {
            FileOutputStream(prefsFile()).use { fos ->
                OutputStreamWriter(fos, StandardCharsets.UTF_8).use { writer ->
                    props.store(writer, "QuanLySan POS Desktop Preferences")
                }
            }
        }
    }

    @Synchronized
    actual fun getString(key: String, default: String): String {
        return props.getProperty(key) ?: default
    }

    @Synchronized
    actual fun putString(key: String, value: String) {
        props.setProperty(key, value)
        persist()
    }

    @Synchronized
    actual fun getInt(key: String, default: Int): Int {
        return props.getProperty(key)?.toIntOrNull() ?: default
    }

    @Synchronized
    actual fun putInt(key: String, value: Int) {
        props.setProperty(key, value.toString())
        persist()
    }

    @Synchronized
    actual fun getBoolean(key: String, default: Boolean): Boolean {
        return props.getProperty(key)?.toBooleanStrictOrNull() ?: default
    }

    @Synchronized
    actual fun putBoolean(key: String, value: Boolean) {
        props.setProperty(key, value.toString())
        persist()
    }
}
