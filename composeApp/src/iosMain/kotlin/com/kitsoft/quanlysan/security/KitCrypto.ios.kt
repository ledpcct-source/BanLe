package com.kitsoft.quanlysan.security

actual object KitCrypto {
    actual fun encrypt(plainText: String): String {
        return plainText
    }

    actual fun decrypt(encryptedText: String): String {
        return encryptedText
    }
}
