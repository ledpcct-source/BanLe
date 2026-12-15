package com.kitsoft.quanlysan.license

import com.kitsoft.quanlysan.utils.DesktopRuntimeEnv
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.io.FilenameFilter
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Triển khai Desktop không đọc Serial phần cứng / Registry MachineGuid / WMIC:
 *  - Chỉ dùng mã phiên cài đặt ngẫu nhiên lưu trong thư mục dữ liệu riêng của ứng dụng.
 */
actual object LicensePlatform {
    actual val platformCode: String
        get() {
            val os = System.getProperty("os.name").orEmpty().lowercase()
            return when {
                os.contains("win") -> "WINDOWS"
                os.contains("mac") -> "MACOS"
                else -> "LINUX"
            }
        }

    actual val deviceDisplayLabel: String
        get() = when (platformCode) {
            "WINDOWS" -> "Máy tính Windows"
            "MACOS" -> "Máy tính macOS"
            else -> "Máy tính Linux"
        }

    @Volatile
    private var cachedParts: Triple<String, String, String>? = null

    private fun appInstanceDir(): File {
        val dir = File(DesktopRuntimeEnv.resolveAppDataDir(), "instance")
        if (!dir.exists()) runCatching { dir.mkdirs() }
        return dir
    }

    actual fun collectRawHardwareParts(): Triple<String, String, String> {
        cachedParts?.let { return it }
        synchronized(this) {
            cachedParts?.let { return it }
            val instanceFile = File(appInstanceDir(), "install_uuid_v2.txt")
            val installUuid = runCatching {
                if (instanceFile.exists()) {
                    instanceFile.readText(Charsets.UTF_8).trim().takeIf { it.length >= 16 }
                } else null
            }.getOrNull() ?: UUID.randomUUID().toString().uppercase().also { generated ->
                runCatching { instanceFile.writeText(generated, Charsets.UTF_8) }
            }

            val computed = Triple("INST_A|$installUuid", "INST_B|$installUuid", "INST_C|$installUuid")
            cachedParts = computed
            return computed
        }
    }

    actual fun verifyEcdsaP256(data: ByteArray, signatureRawOrDer: ByteArray, publicKeyX509: ByteArray): Boolean {
        return try {
            val kf = KeyFactory.getInstance("EC")
            val pubKey = kf.generatePublic(X509EncodedKeySpec(publicKeyX509))
            val derSig = if (signatureRawOrDer.size == 64 && signatureRawOrDer[0] != 0x30.toByte()) {
                rawP256ToDer(signatureRawOrDer)
            } else {
                signatureRawOrDer
            }
            val verifier = Signature.getInstance("SHA256withECDSA")
            verifier.initVerify(pubKey)
            verifier.update(data)
            verifier.verify(derSig)
        } catch (_: Throwable) {
            false
        }
    }

    private fun rawP256ToDer(raw64: ByteArray): ByteArray {
        val r = BigInteger(1, raw64.copyOfRange(0, 32)).toByteArray()
        val s = BigInteger(1, raw64.copyOfRange(32, 64)).toByteArray()
        val totalLen = 2 + r.size + 2 + s.size
        val out = ByteArray(2 + totalLen)
        var idx = 0
        out[idx++] = 0x30
        out[idx++] = totalLen.toByte()
        out[idx++] = 0x02
        out[idx++] = r.size.toByte()
        System.arraycopy(r, 0, out, idx, r.size)
        idx += r.size
        out[idx++] = 0x02
        out[idx++] = s.size.toByte()
        System.arraycopy(s, 0, out, idx, s.size)
        return out
    }

    actual fun hmacSha256(data: ByteArray, key: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }

    actual fun sha256(data: ByteArray): ByteArray {
        return MessageDigest.getInstance("SHA-256").digest(data)
    }

    actual fun derivePbkdf2HmacSha256(password: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations.coerceAtLeast(10_000), 256)
        val skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return skf.generateSecret(spec).encoded
    }

    actual fun readHiddenAnchors(): List<String> {
        val list = mutableListOf<String>()
        runCatching {
            val f = File(appInstanceDir(), "rt_guard_v2.dat")
            if (f.exists()) {
                val v = f.readText(Charsets.UTF_8).trim()
                if (v.isNotBlank()) list.add(v)
            }
        }
        return list
    }

    actual fun writeHiddenAnchor(content: String) {
        runCatching {
            val f = File(appInstanceDir(), "rt_guard_v2.dat")
            f.writeText(content, Charsets.UTF_8)
        }
    }

    actual fun monotonicElapsedMs(): Long = System.nanoTime() / 1_000_000L

    actual fun pickLicenseFileContent(): String? {
        return try {
            val fd = FileDialog(null as Frame?, "Chọn tệp Bản quyền (.klic / .txt)", FileDialog.LOAD)
            fd.filenameFilter = FilenameFilter { _, name ->
                val lower = name.lowercase()
                lower.endsWith(".klic") || lower.endsWith(".lic") || lower.endsWith(".txt")
            }
            fd.isVisible = true
            val dir = fd.directory ?: return null
            val file = fd.file ?: return null
            File(dir, file).readText(Charsets.UTF_8)
        } catch (_: Throwable) {
            null
        }
    }

    actual fun saveTextFileDialog(defaultFileName: String, content: String): String? {
        return try {
            val fd = FileDialog(null as Frame?, "Lưu tệp Bản quyền", FileDialog.SAVE)
            fd.file = defaultFileName
            fd.isVisible = true
            val dir = fd.directory ?: return null
            val file = fd.file ?: return null
            val target = File(dir, file)
            target.writeText(content, Charsets.UTF_8)
            target.absolutePath
        } catch (_: Throwable) {
            null
        }
    }

    actual fun encryptEciesP256(plainBytes: ByteArray, recipientPublicKeyX509: ByteArray): ByteArray? {
        return try {
            val kf = KeyFactory.getInstance("EC")
            val recipientPub = kf.generatePublic(X509EncodedKeySpec(recipientPublicKeyX509))

            val kpg = KeyPairGenerator.getInstance("EC")
            val rng = SecureRandom()
            kpg.initialize(ECGenParameterSpec("secp256r1"), rng)
            val ephKp = kpg.generateKeyPair()
            val ephPubBytes = ephKp.public.encoded

            val ka = KeyAgreement.getInstance("ECDH")
            ka.init(ephKp.private)
            ka.doPhase(recipientPub, true)
            val sharedSecret = ka.generateSecret()

            val md = MessageDigest.getInstance("SHA-256")
            md.update("KS_ECIES_V1|".toByteArray(Charsets.UTF_8))
            md.update(sharedSecret)
            md.update(ephPubBytes)
            val aesKey = md.digest()

            val iv = ByteArray(12).also { rng.nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(aesKey, "AES"), GCMParameterSpec(128, iv))
            cipher.updateAAD(ephPubBytes)
            val encrypted = cipher.doFinal(plainBytes)

            val pubLen = ephPubBytes.size
            val out = ByteArray(2 + pubLen + 12 + encrypted.size)
            out[0] = ((pubLen ushr 8) and 0xFF).toByte()
            out[1] = (pubLen and 0xFF).toByte()
            System.arraycopy(ephPubBytes, 0, out, 2, pubLen)
            System.arraycopy(iv, 0, out, 2 + pubLen, 12)
            System.arraycopy(encrypted, 0, out, 2 + pubLen + 12, encrypted.size)
            out
        } catch (_: Throwable) {
            null
        }
    }

    actual fun encryptAes256Gcm(plainBytes: ByteArray, key32: ByteArray, aad: ByteArray): Pair<ByteArray, ByteArray>? {
        return try {
            if (key32.size != 32) return null
            val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key32, "AES"), GCMParameterSpec(128, iv))
            if (aad.isNotEmpty()) {
                cipher.updateAAD(aad)
            }
            iv to cipher.doFinal(plainBytes)
        } catch (_: Throwable) {
            null
        }
    }

    actual fun decryptAes256Gcm(iv12: ByteArray, cipherWithTag: ByteArray, key32: ByteArray, aad: ByteArray): ByteArray? {
        return try {
            if (iv12.size != 12 || key32.size != 32 || cipherWithTag.size < 16) return null
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key32, "AES"), GCMParameterSpec(128, iv12))
            if (aad.isNotEmpty()) {
                cipher.updateAAD(aad)
            }
            cipher.doFinal(cipherWithTag)
        } catch (_: Throwable) {
            null
        }
    }
}
