package com.kitsoft.quanlysan.license

/**
 * Tầng nền tảng (Desktop / Android / iOS) tuân thủ 100% chính sách Google Play & App Store:
 *  - KHÔNG thu thập IMEI, Serial, MAC, ANDROID_ID, Widevine DRM hay IDFV phần cứng.
 *  - Chỉ sử dụng mã phiên cài đặt ngẫu nhiên cục bộ (App-Instance UUID) kết hợp Tài khoản (Email / SĐT).
 *  - Hỗ trợ ECDSA P-256, ECIES P-256, AES-256-GCM và PBKDF2-HMAC-SHA256.
 */
expect object LicensePlatform {
    val platformCode: String
    val deviceDisplayLabel: String
    fun collectRawHardwareParts(): Triple<String, String, String>
    fun verifyEcdsaP256(data: ByteArray, signatureRawOrDer: ByteArray, publicKeyX509: ByteArray): Boolean
    fun hmacSha256(data: ByteArray, key: ByteArray): ByteArray
    fun sha256(data: ByteArray): ByteArray
    fun derivePbkdf2HmacSha256(password: String, salt: ByteArray, iterations: Int = 60_000): ByteArray
    fun readHiddenAnchors(): List<String>
    fun writeHiddenAnchor(content: String)
    fun monotonicElapsedMs(): Long
    fun pickLicenseFileContent(): String?
    fun saveTextFileDialog(defaultFileName: String, content: String): String?

    /** Mã hóa bất đối xứng ECIES (ECDH P-256 + SHA-256 KDF + AES-256-GCM) tới Khóa công khai Admin (X.509). */
    fun encryptEciesP256(plainBytes: ByteArray, recipientPublicKeyX509: ByteArray): ByteArray?

    /** Mã hóa AES-256-GCM trả về cặp (iv12, cipherWithTag). */
    fun encryptAes256Gcm(plainBytes: ByteArray, key32: ByteArray, aad: ByteArray = ByteArray(0)): Pair<ByteArray, ByteArray>?

    /** Giải mã gói AES-256-GCM (kèm xác thực AAD chống sửa đổi bản mã trên Cloud). */
    fun decryptAes256Gcm(iv12: ByteArray, cipherWithTag: ByteArray, key32: ByteArray, aad: ByteArray = ByteArray(0)): ByteArray?
}
