package com.kitsoft.quanlysan.security

import com.kitsoft.quanlysan.license.KmpP256AesGcm
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

@OptIn(ExperimentalEncodingApi::class)
actual object KitCrypto {
    private const val KEY_STRING = "KitSoft@TBD#2026"

    actual fun encrypt(plainText: String): String {
        if (plainText.isEmpty()) return ""
        return try {
            val key16 = KEY_STRING.encodeToByteArray()
            val encrypted = KmpP256AesGcm.aes128EcbPkcs7Encrypt(plainText.encodeToByteArray(), key16)
            Base64.Default.encode(encrypted)
        } catch (_: Throwable) {
            plainText
        }
    }

    actual fun decrypt(encryptedText: String): String {
        if (encryptedText.isBlank()) return ""
        return try {
            val key16 = KEY_STRING.encodeToByteArray()
            val decoded = Base64.Default.decode(encryptedText.trim())
            val plain = KmpP256AesGcm.aes128EcbPkcs7Decrypt(decoded, key16) ?: return encryptedText
            plain.decodeToString()
        } catch (_: Throwable) {
            encryptedText
        }
    }
}
