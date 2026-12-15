package com.kitsoft.quanlysan.security

/**
 * Tiện ích mã hóa & giải mã dữ liệu bảo mật AES-128 hai đầu Client - Server
 * Đáp ứng tiêu chuẩn an toàn bảo mật dữ liệu ứng dụng của Google Play.
 */
expect object KitCrypto {
    fun encrypt(plainText: String): String
    fun decrypt(encryptedText: String): String
}
