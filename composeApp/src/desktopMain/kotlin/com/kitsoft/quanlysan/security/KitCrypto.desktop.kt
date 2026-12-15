package com.kitsoft.quanlysan.security

import java.nio.charset.StandardCharsets
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

actual object KitCrypto {
    private const val KEY_STRING = "KitSoft@TBD#2026"
    private const val ALGORITHM = "AES"
    private const val TRANSFORMATION = "AES/ECB/PKCS5Padding"

    actual fun encrypt(plainText: String): String {
        if (plainText.isEmpty()) return ""
        return try {
            val key = SecretKeySpec(KEY_STRING.toByteArray(StandardCharsets.UTF_8), ALGORITHM)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val encryptedBytes = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
            Base64.getEncoder().encodeToString(encryptedBytes)
        } catch (_: Exception) {
            plainText
        }
    }

    actual fun decrypt(encryptedText: String): String {
        if (encryptedText.isBlank()) return ""
        return try {
            val key = SecretKeySpec(KEY_STRING.toByteArray(StandardCharsets.UTF_8), ALGORITHM)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key)
            val decodedBytes = Base64.getDecoder().decode(encryptedText.trim())
            val decryptedBytes = cipher.doFinal(decodedBytes)
            String(decryptedBytes, StandardCharsets.UTF_8)
        } catch (_: Exception) {
            encryptedText
        }
    }
}
