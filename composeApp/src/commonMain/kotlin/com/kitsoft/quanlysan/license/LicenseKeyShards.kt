package com.kitsoft.quanlysan.license

/**
 * Mảnh khóa công khai ECDSA P-256 (NIST secp256r1) được chia tách và làm rối XOR
 * nhằm ngăn chặn việc quét chuỗi tĩnh (strings / grep Base64) khi dịch ngược gói cài đặt.
 * Khóa bí mật (Private Key) tuyệt đối KHÔNG tồn tại trong ứng dụng khách hàng.
 */
internal object LicenseKeyShards {
    private val S0 = byteArrayOf(
        0x6A.toByte(), 0x38.toByte(), 0x58.toByte(), 0x7C.toByte(), 0x70.toByte(), 0x7A.toByte(),
        0xAE.toByte(), 0x0D.toByte(), 0xDA.toByte(), 0x57.toByte(), 0x9D.toByte(), 0xA5.toByte(),
        0xAF.toByte(), 0xB3.toByte(), 0xB4.toByte(), 0xE9.toByte(), 0x4C.toByte(), 0x99.toByte(),
        0x16.toByte(), 0xE2.toByte(), 0xE5.toByte(), 0xEC.toByte(), 0xF3.toByte()
    )

    private val S1 = byteArrayOf(
        0x0B.toByte(), 0x4D.toByte(), 0x16.toByte(), 0x19.toByte(), 0xBA.toByte(), 0xF7.toByte(),
        0x77.toByte(), 0xE6.toByte(), 0xCD.toByte(), 0x86.toByte(), 0xEF.toByte(), 0xDA.toByte(),
        0xB5.toByte(), 0xD0.toByte(), 0xC2.toByte(), 0x68.toByte(), 0xB0.toByte(), 0xF1.toByte(),
        0xDC.toByte(), 0xAA.toByte(), 0xEA.toByte(), 0xD1.toByte(), 0xB9.toByte()
    )

    private val S2 = byteArrayOf(
        0x7A.toByte(), 0x65.toByte(), 0xA9.toByte(), 0x88.toByte(), 0x94.toByte(), 0xF1.toByte(),
        0x74.toByte(), 0xA7.toByte(), 0xA0.toByte(), 0x9A.toByte(), 0x0B.toByte(), 0x5C.toByte(),
        0x83.toByte(), 0xFF.toByte(), 0x4C.toByte(), 0x16.toByte(), 0x69.toByte(), 0x0E.toByte(),
        0x13.toByte(), 0x41.toByte(), 0xB5.toByte(), 0xD8.toByte(), 0x7E.toByte()
    )

    private val S3 = byteArrayOf(
        0x2E.toByte(), 0xC1.toByte(), 0x3C.toByte(), 0x72.toByte(), 0xAB.toByte(), 0x67.toByte(),
        0x5D.toByte(), 0x22.toByte(), 0xEB.toByte(), 0x8D.toByte(), 0x25.toByte(), 0xC8.toByte(),
        0xBF.toByte(), 0x73.toByte(), 0x4D.toByte(), 0x86.toByte(), 0x56.toByte(), 0x20.toByte(),
        0x26.toByte(), 0xC3.toByte(), 0xB7.toByte(), 0xFD.toByte()
    )

    fun reconstructPublicKeyX509(): ByteArray {
        val parts = arrayOf(S0, S1, S2, S3)
        val total = parts.sumOf { it.size }
        val out = ByteArray(total)
        var globalIdx = 0
        for (p in parts.indices) {
            val arr = parts[p]
            for (j in arr.indices) {
                val mask = (0x5A + globalIdx * 7 + p * 13) and 0xFF
                out[globalIdx] = ((arr[j].toInt() and 0xFF) xor mask).toByte()
                globalIdx++
            }
        }
        return out
    }

    /** Khóa Pepper nội bộ làm rối HWID và biên nhận hủy máy cũ (chia mảnh chống đọc chuỗi tĩnh) */
    fun reconstructPepper(purpose: Int): ByteArray {
        val base = intArrayOf(
            0x4B, 0x69, 0x74, 0x53, 0x6F, 0x66, 0x74, 0x23,
            0x50, 0x4F, 0x53, 0x47, 0x75, 0x61, 0x72, 0x64,
            0x40, 0x32, 0x30, 0x32, 0x36, 0x21, 0x56, 0x31
        )
        return ByteArray(base.size) { idx ->
            ((base[idx] xor ((purpose * 31 + idx * 17) and 0x7F)) and 0xFF).toByte()
        }
    }
}
