package com.kitsoft.quanlysan.security

import java.nio.charset.StandardCharsets
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

actual object KitCrypto {
    private const val KEY_STRING = "KitSoft@TBD#2026"
    private const val ALGORITHM = "AES"
    private const val TRANSFORMATION = "AES/ECB/PKCS5Padding"

    private fun encodeBase64(bytes: ByteArray): String {
        return try {
            java.util.Base64.getEncoder().encodeToString(bytes)
        } catch (e: Throwable) {
            android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
        }
    }

    private fun decodeBase64(str: String): ByteArray {
        return try {
            java.util.Base64.getDecoder().decode(str.trim())
        } catch (e: Throwable) {
            android.util.Base64.decode(str.trim(), android.util.Base64.DEFAULT)
        }
    }

    actual fun encrypt(plainText: String): String {
        if (plainText.isEmpty()) return ""
        return try {
            val key = SecretKeySpec(KEY_STRING.toByteArray(StandardCharsets.UTF_8), ALGORITHM)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val encryptedBytes = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
            encodeBase64(encryptedBytes)
        } catch (e: Exception) {
            plainText
        }
    }

    actual fun decrypt(encryptedText: String): String {
        if (encryptedText.isBlank()) return ""
        return try {
            val key = SecretKeySpec(KEY_STRING.toByteArray(StandardCharsets.UTF_8), ALGORITHM)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key)
            val decodedBytes = decodeBase64(encryptedText.trim())
            val decryptedBytes = cipher.doFinal(decodedBytes)
            String(decryptedBytes, StandardCharsets.UTF_8)
        } catch (e: Exception) {
            encryptedText
        }
    }
}
