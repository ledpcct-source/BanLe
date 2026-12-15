package com.kitsoft.quanlysan.license

import android.content.Context
import android.os.Build
import android.os.SystemClock
import com.kitsoft.quanlysan.utils.KitStorage
import java.io.File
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
 * Triển khai Android tuân thủ tuyệt đối chính sách Google Play Data Safety:
 *  - KHÔNG truy cập ANDROID_ID, Widevine MediaDrm, IMEI, Serial hay MAC.
 *  - Chỉ sinh mã phiên cài đặt ngẫu nhiên cục bộ (App-Instance UUID) trong bộ nhớ riêng của ứng dụng.
 */
actual object LicensePlatform {
    actual val platformCode: String = "ANDROID"

    actual val deviceDisplayLabel: String
        get() {
            val brand = Build.MANUFACTURER.orEmpty().trim().replaceFirstChar { it.uppercase() }
            val model = Build.MODEL.orEmpty().trim()
            val combined = if (model.startsWith(brand, ignoreCase = true)) model else "$brand $model".trim()
            return "Điện thoại ${combined.ifBlank { "Android" }.take(28)}"
        }

    @Volatile
    private var cachedParts: Triple<String, String, String>? = null

    actual fun collectRawHardwareParts(): Triple<String, String, String> {
        cachedParts?.let { return it }
        synchronized(this) {
            cachedParts?.let { return it }
            val ctx = KitStorage.appContext
            val installUuid = runCatching {
                if (ctx != null) {
                    val sp = ctx.getSharedPreferences("ks_app_instance_v2", Context.MODE_PRIVATE)
                    var id = sp.getString("instance_uuid", "").orEmpty().trim()
                    if (id.length < 16) {
                        id = UUID.randomUUID().toString().uppercase()
                        sp.edit().putString("instance_uuid", id).apply()
                    }
                    id
                } else {
                    UUID.randomUUID().toString().uppercase()
                }
            }.getOrElse { UUID.randomUUID().toString().uppercase() }

            val res = Triple("INST_A|$installUuid", "INST_B|$installUuid", "INST_C|$installUuid")
            cachedParts = res
            return res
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
        val ctx = KitStorage.appContext ?: return emptyList()
        val out = mutableListOf<String>()
        runCatching {
            val sp = ctx.getSharedPreferences("ks_rt_guard_v1", Context.MODE_PRIVATE)
            val v = sp.getString("anchor_v1", "").orEmpty().trim()
            if (v.isNotBlank()) out.add(v)
        }
        runCatching {
            val f = File(ctx.noBackupFilesDir, ".rt_anchor_v1")
            if (f.exists()) {
                val v = f.readText(Charsets.UTF_8).trim()
                if (v.isNotBlank()) out.add(v)
            }
        }
        return out
    }

    actual fun writeHiddenAnchor(content: String) {
        val ctx = KitStorage.appContext ?: return
        runCatching {
            val sp = ctx.getSharedPreferences("ks_rt_guard_v1", Context.MODE_PRIVATE)
            sp.edit().putString("anchor_v1", content).apply()
        }
        runCatching {
            val f = File(ctx.noBackupFilesDir, ".rt_anchor_v1")
            f.writeText(content, Charsets.UTF_8)
        }
    }

    actual fun monotonicElapsedMs(): Long = SystemClock.elapsedRealtime()

    actual fun pickLicenseFileContent(): String? = null

    actual fun saveTextFileDialog(defaultFileName: String, content: String): String? = null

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
