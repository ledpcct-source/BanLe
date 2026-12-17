package com.kitsoft.quanlysan.utils

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.Properties

actual object KitStorage {
    private fun appDir(): File = DesktopRuntimeEnv.resolveAppDataDir()

    private fun prefsFile(): File = File(appDir(), "quan_ly_san_prefs.properties")

    private val win1252: Charset = runCatching { Charset.forName("windows-1252") }.getOrDefault(StandardCharsets.ISO_8859_1)
    private val mojibakeHintRegex = Regex("""(Ã[\u0080-\u00FF]|á[º»].|Ä[\u0080-\u00FF‘’“”†‡•]|Æ[\u0080-\u00FF¡°]|â€[œ”™•–—])""")

    private fun repairMojibakeIfNeeded(raw: String): String {
        if (raw.isEmpty() || !mojibakeHintRegex.containsMatchIn(raw)) return raw
        return runCatching {
            val encoder = win1252.newEncoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            val bytesBuf = encoder.encode(CharBuffer.wrap(raw))
            val bytes = ByteArray(bytesBuf.remaining()).also { bytesBuf.get(it) }
            val decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            val decoded = decoder.decode(ByteBuffer.wrap(bytes)).toString()
            if (decoded.length < raw.length && !mojibakeHintRegex.containsMatchIn(decoded)) decoded else raw
        }.getOrDefault(raw)
    }

    private val props: Properties by lazy {
        Properties().apply {
            val pf = prefsFile()
            if (pf.exists()) {
                var repairedAny = false
                runCatching {
                    FileInputStream(pf).use { fis ->
                        InputStreamReader(fis, StandardCharsets.UTF_8).use { reader ->
                            load(reader)
                        }
                    }
                    val keysSnap = stringPropertyNames().toList()
                    for (k in keysSnap) {
                        if (k.startsWith("\uFEFF")) {
                            remove(k)
                            repairedAny = true
                            continue
                        }
                        val v = getProperty(k) ?: continue
                        val fixed = repairMojibakeIfNeeded(v)
                        if (fixed != v) {
                            setProperty(k, fixed)
                            repairedAny = true
                        }
                    }
                }
                if (repairedAny) {
                    runCatching {
                        FileOutputStream(pf).use { fos ->
                            OutputStreamWriter(fos, StandardCharsets.UTF_8).use { writer ->
                                store(writer, "QuanLySan POS Desktop Preferences")
                            }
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
