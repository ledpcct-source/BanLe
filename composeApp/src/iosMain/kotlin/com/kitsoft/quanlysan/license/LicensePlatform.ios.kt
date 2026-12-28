package com.kitsoft.quanlysan.license

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSDate
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSThread
import platform.Foundation.NSUUID
import platform.Foundation.NSUserDefaults
import platform.UIKit.UIDevice
import platform.posix.arc4random_buf
import kotlin.time.TimeSource

actual object LicensePlatform {
    actual val platformCode: String = "IOS"

    @kotlin.concurrent.Volatile
    private var cachedDeviceModelLabel: String = "Thiết bị iOS"

    actual val deviceDisplayLabel: String
        get() {
            if (NSThread.isMainThread) {
                ensureInitializedOnMain()
            }
            return cachedDeviceModelLabel
        }

    fun ensureInitializedOnMain() {
        if (!NSThread.isMainThread) return
        runCatching {
            val model = UIDevice.currentDevice.model.trim()
            if (model.isNotBlank()) {
                cachedDeviceModelLabel = "Thiết bị $model"
            }
        }
    }
    private val monoMark = TimeSource.Monotonic.markNow()

    actual fun collectRawHardwareParts(): Triple<String, String, String> {
        val defaults = NSUserDefaults.standardUserDefaults
        var inst = defaults.stringForKey("ks_ios_inst_uuid_v2").orEmpty()
        if (inst.isBlank()) {
            inst = NSUUID().UUIDString.uppercase()
            defaults.setObject(inst, forKey = "ks_ios_inst_uuid_v2")
        }
        return Triple("INST_A|$inst", "INST_B|$inst", "INST_C|$inst")
    }

    @OptIn(ExperimentalForeignApi::class)
    private fun secureRandomBytes(size: Int): ByteArray {
        val out = ByteArray(size)
        if (size > 0) {
            out.usePinned { pinned ->
                arc4random_buf(pinned.addressOf(0), size.toULong())
            }
        }
        return out
    }

    actual fun verifyEcdsaP256(data: ByteArray, signatureRawOrDer: ByteArray, publicKeyX509: ByteArray): Boolean {
        return KmpP256AesGcm.verifyEcdsaP256(
            data = data,
            signatureRawOrDer = signatureRawOrDer,
            publicKeyX509 = publicKeyX509,
            sha256Fn = ::pureSha256
        )
    }

    actual fun hmacSha256(data: ByteArray, key: ByteArray): ByteArray {
        val blockSize = 64
        val k = if (key.size > blockSize) sha256(key) else key
        val padded = ByteArray(blockSize)
        k.copyInto(padded, 0, 0, k.size)
        val oKeyPad = ByteArray(blockSize) { (padded[it].toInt() xor 0x5c).toByte() }
        val iKeyPad = ByteArray(blockSize) { (padded[it].toInt() xor 0x36).toByte() }
        val inner = sha256(iKeyPad + data)
        return sha256(oKeyPad + inner)
    }

    actual fun sha256(data: ByteArray): ByteArray = pureSha256(data)

    actual fun derivePbkdf2HmacSha256(password: String, salt: ByteArray, iterations: Int): ByteArray {
        val pwdBytes = password.encodeToByteArray()
        val blockSalt = ByteArray(salt.size + 4)
        salt.copyInto(blockSalt, 0, 0, salt.size)
        blockSalt[salt.size] = 0
        blockSalt[salt.size + 1] = 0
        blockSalt[salt.size + 2] = 0
        blockSalt[salt.size + 3] = 1
        var u = hmacSha256(blockSalt, pwdBytes)
        val out = u.copyOf()
        val rounds = iterations.coerceAtLeast(10_000)
        for (i in 2..rounds) {
            u = hmacSha256(u, pwdBytes)
            for (b in out.indices) {
                out[b] = (out[b].toInt() xor u[b].toInt()).toByte()
            }
        }
        return out
    }

    actual fun readHiddenAnchors(): List<String> {
        val v = NSUserDefaults.standardUserDefaults.stringForKey("ks_ios_rt_anchor_v1").orEmpty().trim()
        return if (v.isNotBlank()) listOf(v) else emptyList()
    }

    actual fun writeHiddenAnchor(content: String) {
        NSUserDefaults.standardUserDefaults.setObject(content, forKey = "ks_ios_rt_anchor_v1")
    }

    actual fun monotonicElapsedMs(): Long = monoMark.elapsedNow().inWholeMilliseconds

    actual fun pickLicenseFileContent(): String? = null

    actual fun saveTextFileDialog(defaultFileName: String, content: String): String? = null

    actual fun encryptEciesP256(plainBytes: ByteArray, recipientPublicKeyX509: ByteArray): ByteArray? {
        return KmpP256AesGcm.encryptEciesP256(
            plainBytes = plainBytes,
            recipientPublicKeyX509 = recipientPublicKeyX509,
            randomSeed44 = secureRandomBytes(44),
            sha256Fn = ::pureSha256
        )
    }

    actual fun encryptAes256Gcm(plainBytes: ByteArray, key32: ByteArray, aad: ByteArray): Pair<ByteArray, ByteArray>? {
        return KmpP256AesGcm.aes256GcmEncrypt(
            plainBytes = plainBytes,
            key32 = key32,
            iv12 = secureRandomBytes(12),
            aad = aad
        )
    }

    actual fun decryptAes256Gcm(iv12: ByteArray, cipherWithTag: ByteArray, key32: ByteArray, aad: ByteArray): ByteArray? {
        return KmpP256AesGcm.aes256GcmDecrypt(
            iv12 = iv12,
            cipherWithTag = cipherWithTag,
            key32 = key32,
            aad = aad
        )
    }

    private val K = intArrayOf(
        0x428a2f98, 0x71374491, -0x4a3f0431, -0x164a245b, 0x3956c25b, 0x59f111f1, -0x6dc07d5c, -0x54e3a12b,
        -0x27f85568, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, -0x7f214e02, -0x6423f959, -0x3e640e8c,
        -0x1b64963f, -0x1041b87a, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
        -0x67c1aeae, -0x57ce3993, -0x4ffcd838, -0x40a68039, -0x391ff40d, -0x2a586eb9, 0x06ca6351, 0x14292967,
        0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, -0x7e3d36d2, -0x6d8dd37b,
        -0x5d40175f, -0x57e599b5, -0x3db47490, -0x3893ae5d, -0x2e6d17e7, -0x2966f9dc, -0x0bf1ca7b, 0x106aa070,
        0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
        0x748f82ee, 0x78a5636f, -0x7b3787ec, -0x7338fdf8, -0x6f410006, -0x5baf9315, -0x41065c09, -0x398e870e
    )

    private fun Int.rr(n: Int): Int = (this ushr n) or (this shl (32 - n))

    private fun pureSha256(msg: ByteArray): ByteArray {
        var h0 = 0x6a09e667
        var h1 = -0x4498517b
        var h2 = 0x3c6ef372
        var h3 = -0x5ab00ac6
        var h4 = 0x510e527f
        var h5 = -0x64fa9774
        var h6 = 0x1f83d9ab
        var h7 = 0x5be0cd19

        val bitLen = msg.size.toLong() * 8L
        val padLen = ((56 - (msg.size + 1) % 64) + 64) % 64
        val total = msg.size + 1 + padLen + 8
        val padded = ByteArray(total)
        msg.copyInto(padded)
        padded[msg.size] = 0x80.toByte()
        for (i in 0 until 8) {
            padded[total - 8 + i] = ((bitLen ushr ((7 - i) * 8)) and 0xffL).toByte()
        }

        val w = IntArray(64)
        var offset = 0
        while (offset < total) {
            for (i in 0 until 16) {
                val j = offset + i * 4
                w[i] = ((padded[j].toInt() and 0xff) shl 24) or
                    ((padded[j + 1].toInt() and 0xff) shl 16) or
                    ((padded[j + 2].toInt() and 0xff) shl 8) or
                    (padded[j + 3].toInt() and 0xff)
            }
            for (i in 16 until 64) {
                val s0 = w[i - 15].rr(7) xor w[i - 15].rr(18) xor (w[i - 15] ushr 3)
                val s1 = w[i - 2].rr(17) xor w[i - 2].rr(19) xor (w[i - 2] ushr 10)
                w[i] = w[i - 16] + s0 + w[i - 7] + s1
            }
            var a = h0; var b = h1; var c = h2; var d = h3
            var e = h4; var f = h5; var g = h6; var h = h7
            for (i in 0 until 64) {
                val S1 = e.rr(6) xor e.rr(11) xor e.rr(25)
                val ch = (e and f) xor (e.inv() and g)
                val temp1 = h + S1 + ch + K[i] + w[i]
                val S0 = a.rr(2) xor a.rr(13) xor a.rr(22)
                val maj = (a and b) xor (a and c) xor (b and c)
                val temp2 = S0 + maj
                h = g; g = f; f = e; e = d + temp1
                d = c; c = b; b = a; a = temp1 + temp2
            }
            h0 += a; h1 += b; h2 += c; h3 += d
            h4 += e; h5 += f; h6 += g; h7 += h
            offset += 64
        }

        val out = ByteArray(32)
        val hs = intArrayOf(h0, h1, h2, h3, h4, h5, h6, h7)
        for (i in hs.indices) {
            out[i * 4] = (hs[i] ushr 24).toByte()
            out[i * 4 + 1] = (hs[i] ushr 16).toByte()
            out[i * 4 + 2] = (hs[i] ushr 8).toByte()
            out[i * 4 + 3] = hs[i].toByte()
        }
        return out
    }
}
