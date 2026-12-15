package com.kitsoft.quanlysan.license

/**
 * Triển khai thuần Kotlin Multiplatform (Zero-Dependency, Constant-Format) cho:
 *  - NIST AES-256-GCM (SP 800-38D, 96-bit IV, 128-bit Auth Tag, AAD) & AES-128-ECB/PKCS7
 *  - NIST P-256 / secp256r1 (FIPS 186-4): ECDH, ECIES (`KSE1.`) và xác thực chữ ký số ECDSA-SHA256 (`KSL1.`)
 * Tương thích nhị phân 100% với Java/Android JCA (`Cipher("AES/GCM/NoPadding")`, `KeyAgreement("ECDH")`, `Signature("SHA256withECDSA")`).
 */
internal object KmpP256AesGcm {

    // =========================================================================
    // 1. AES-128 / AES-256 CORE & AES-256-GCM (NIST SP 800-38D)
    // =========================================================================

    private val SBOX = intArrayOf(
        0x63, 0x7c, 0x77, 0x7b, 0xf2, 0x6b, 0x6f, 0xc5, 0x30, 0x01, 0x67, 0x2b, 0xfe, 0xd7, 0xab, 0x76,
        0xca, 0x82, 0xc9, 0x7d, 0xfa, 0x59, 0x47, 0xf0, 0xad, 0xd4, 0xa2, 0xaf, 0x9c, 0xa4, 0x72, 0xc0,
        0xb7, 0xfd, 0x93, 0x26, 0x36, 0x3f, 0xf7, 0xcc, 0x34, 0xa5, 0xe5, 0xf1, 0x71, 0xd8, 0x31, 0x15,
        0x04, 0xc7, 0x23, 0xc3, 0x18, 0x96, 0x05, 0x9a, 0x07, 0x12, 0x80, 0xe2, 0xeb, 0x27, 0xb2, 0x75,
        0x09, 0x83, 0x2c, 0x1a, 0x1b, 0x6e, 0x5a, 0xa0, 0x52, 0x3b, 0xd6, 0xb3, 0x29, 0xe3, 0x2f, 0x84,
        0x53, 0xd1, 0x00, 0xed, 0x20, 0xfc, 0xb1, 0x5b, 0x6a, 0xcb, 0xbe, 0x39, 0x4a, 0x4c, 0x58, 0xcf,
        0xd0, 0xef, 0xaa, 0xfb, 0x43, 0x4d, 0x33, 0x85, 0x45, 0xf9, 0x02, 0x7f, 0x50, 0x3c, 0x9f, 0xa8,
        0x51, 0xa3, 0x40, 0x8f, 0x92, 0x9d, 0x38, 0xf5, 0xbc, 0xb6, 0xda, 0x21, 0x10, 0xff, 0xf3, 0xd2,
        0xcd, 0x0c, 0x13, 0xec, 0x5f, 0x97, 0x44, 0x17, 0xc4, 0xa7, 0x7e, 0x3d, 0x64, 0x5d, 0x19, 0x73,
        0x60, 0x81, 0x4f, 0xdc, 0x22, 0x2a, 0x90, 0x88, 0x46, 0xee, 0xb8, 0x14, 0xde, 0x5e, 0x0b, 0xdb,
        0xe0, 0x32, 0x3a, 0x0a, 0x49, 0x06, 0x24, 0x5c, 0xc2, 0xd3, 0xac, 0x62, 0x91, 0x95, 0xe4, 0x79,
        0xe7, 0xc8, 0x37, 0x6d, 0x8d, 0xd5, 0x4e, 0xa9, 0x6c, 0x56, 0xf4, 0xea, 0x65, 0x7a, 0xae, 0x08,
        0xba, 0x78, 0x25, 0x2e, 0x1c, 0xa6, 0xb4, 0xc6, 0xe8, 0xdd, 0x74, 0x1f, 0x4b, 0xbd, 0x8b, 0x8a,
        0x70, 0x3e, 0xb5, 0x66, 0x48, 0x03, 0xf6, 0x0e, 0x61, 0x35, 0x57, 0xb9, 0x86, 0xc1, 0x1d, 0x9e,
        0xe1, 0xf8, 0x98, 0x11, 0x69, 0xd9, 0x8e, 0x94, 0x9b, 0x1e, 0x87, 0xe9, 0xce, 0x55, 0x28, 0xdf,
        0x8c, 0xa1, 0x89, 0x0d, 0xbf, 0xe6, 0x42, 0x68, 0x41, 0x99, 0x2d, 0x0f, 0xb0, 0x54, 0xbb, 0x16
    )

    private val INV_SBOX = IntArray(256).apply {
        for (i in 0 until 256) this[SBOX[i]] = i
    }

    private val RCON = intArrayOf(
        0x00, 0x01, 0x02, 0x04, 0x08, 0x10, 0x20, 0x40, 0x80, 0x1b, 0x36
    )

    private fun subWord(w: Int): Int =
        (SBOX[(w ushr 24) and 0xFF] shl 24) or
            (SBOX[(w ushr 16) and 0xFF] shl 16) or
            (SBOX[(w ushr 8) and 0xFF] shl 8) or
            SBOX[w and 0xFF]

    private fun rotWord(w: Int): Int = (w shl 8) or (w ushr 24)

    private fun gmul(aIn: Int, bIn: Int): Int {
        var a = aIn and 0xFF
        var b = bIn and 0xFF
        var p = 0
        for (i in 0 until 8) {
            if ((b and 1) != 0) p = p xor a
            val hi = a and 0x80
            a = (a shl 1) and 0xFF
            if (hi != 0) a = a xor 0x1b
            b = b ushr 1
        }
        return p
    }

    private fun xtime(x: Int): Int {
        val v = x and 0xFF
        return ((v shl 1) xor (if ((v and 0x80) != 0) 0x1b else 0)) and 0xFF
    }

    internal fun expandAesKey(key: ByteArray): IntArray {
        require(key.size == 16 || key.size == 32) { "Invalid AES key size: ${key.size}" }
        val nk = key.size / 4
        val nr = if (nk == 8) 14 else 10
        val totalWords = 4 * (nr + 1)
        val w = IntArray(totalWords)
        for (i in 0 until nk) {
            val j = i * 4
            w[i] = ((key[j].toInt() and 0xFF) shl 24) or
                ((key[j + 1].toInt() and 0xFF) shl 16) or
                ((key[j + 2].toInt() and 0xFF) shl 8) or
                (key[j + 3].toInt() and 0xFF)
        }
        for (i in nk until totalWords) {
            var temp = w[i - 1]
            if (i % nk == 0) {
                temp = subWord(rotWord(temp)) xor (RCON[i / nk] shl 24)
            } else if (nk == 8 && i % nk == 4) {
                temp = subWord(temp)
            }
            w[i] = w[i - nk] xor temp
        }
        return w
    }

    internal fun aesEncryptBlock(input: ByteArray, inOff: Int, w: IntArray, output: ByteArray, outOff: Int) {
        val nr = w.size / 4 - 1
        val s = IntArray(16)
        for (i in 0 until 16) s[i] = input[inOff + i].toInt() and 0xFF

        fun addRoundKey(round: Int) {
            val base = round * 4
            for (c in 0 until 4) {
                val kw = w[base + c]
                val col = c * 4
                s[col] = s[col] xor ((kw ushr 24) and 0xFF)
                s[col + 1] = s[col + 1] xor ((kw ushr 16) and 0xFF)
                s[col + 2] = s[col + 2] xor ((kw ushr 8) and 0xFF)
                s[col + 3] = s[col + 3] xor (kw and 0xFF)
            }
        }

        addRoundKey(0)

        val t = IntArray(16)
        for (round in 1 until nr) {
            // SubBytes + ShiftRows
            t[0] = SBOX[s[0]];  t[4] = SBOX[s[4]];  t[8] = SBOX[s[8]];   t[12] = SBOX[s[12]]
            t[1] = SBOX[s[5]];  t[5] = SBOX[s[9]];  t[9] = SBOX[s[13]];  t[13] = SBOX[s[1]]
            t[2] = SBOX[s[10]]; t[6] = SBOX[s[14]]; t[10] = SBOX[s[2]];  t[14] = SBOX[s[6]]
            t[3] = SBOX[s[15]]; t[7] = SBOX[s[3]];  t[11] = SBOX[s[7]];  t[15] = SBOX[s[11]]

            // MixColumns
            for (c in 0 until 4) {
                val col = c * 4
                val a0 = t[col]; val a1 = t[col + 1]; val a2 = t[col + 2]; val a3 = t[col + 3]
                val sum = a0 xor a1 xor a2 xor a3
                s[col] = a0 xor sum xor xtime(a0 xor a1)
                s[col + 1] = a1 xor sum xor xtime(a1 xor a2)
                s[col + 2] = a2 xor sum xor xtime(a2 xor a3)
                s[col + 3] = a3 xor sum xor xtime(a3 xor a0)
            }
            addRoundKey(round)
        }

        // Final round (SubBytes + ShiftRows + AddRoundKey, no MixColumns)
        t[0] = SBOX[s[0]];  t[4] = SBOX[s[4]];  t[8] = SBOX[s[8]];   t[12] = SBOX[s[12]]
        t[1] = SBOX[s[5]];  t[5] = SBOX[s[9]];  t[9] = SBOX[s[13]];  t[13] = SBOX[s[1]]
        t[2] = SBOX[s[10]]; t[6] = SBOX[s[14]]; t[10] = SBOX[s[2]];  t[14] = SBOX[s[6]]
        t[3] = SBOX[s[15]]; t[7] = SBOX[s[3]];  t[11] = SBOX[s[7]];  t[15] = SBOX[s[11]]
        for (i in 0 until 16) s[i] = t[i]
        addRoundKey(nr)

        for (i in 0 until 16) output[outOff + i] = s[i].toByte()
    }

    internal fun aesDecryptBlock(input: ByteArray, inOff: Int, w: IntArray, output: ByteArray, outOff: Int) {
        val nr = w.size / 4 - 1
        val s = IntArray(16)
        for (i in 0 until 16) s[i] = input[inOff + i].toInt() and 0xFF

        fun addRoundKey(round: Int) {
            val base = round * 4
            for (c in 0 until 4) {
                val kw = w[base + c]
                val col = c * 4
                s[col] = s[col] xor ((kw ushr 24) and 0xFF)
                s[col + 1] = s[col + 1] xor ((kw ushr 16) and 0xFF)
                s[col + 2] = s[col + 2] xor ((kw ushr 8) and 0xFF)
                s[col + 3] = s[col + 3] xor (kw and 0xFF)
            }
        }

        addRoundKey(nr)
        val t = IntArray(16)
        for (round in (nr - 1) downTo 1) {
            // InvShiftRows + InvSubBytes
            t[0] = INV_SBOX[s[0]];  t[4] = INV_SBOX[s[4]];  t[8] = INV_SBOX[s[8]];   t[12] = INV_SBOX[s[12]]
            t[5] = INV_SBOX[s[1]];  t[9] = INV_SBOX[s[5]];  t[13] = INV_SBOX[s[9]];  t[1] = INV_SBOX[s[13]]
            t[10] = INV_SBOX[s[2]]; t[14] = INV_SBOX[s[6]]; t[2] = INV_SBOX[s[10]];  t[6] = INV_SBOX[s[14]]
            t[15] = INV_SBOX[s[3]]; t[3] = INV_SBOX[s[7]];  t[7] = INV_SBOX[s[11]];  t[11] = INV_SBOX[s[15]]

            for (i in 0 until 16) s[i] = t[i]
            addRoundKey(round)

            // InvMixColumns
            for (c in 0 until 4) {
                val col = c * 4
                val a0 = s[col]; val a1 = s[col + 1]; val a2 = s[col + 2]; val a3 = s[col + 3]
                s[col] = gmul(a0, 0x0e) xor gmul(a1, 0x0b) xor gmul(a2, 0x0d) xor gmul(a3, 0x09)
                s[col + 1] = gmul(a0, 0x09) xor gmul(a1, 0x0e) xor gmul(a2, 0x0b) xor gmul(a3, 0x0d)
                s[col + 2] = gmul(a0, 0x0d) xor gmul(a1, 0x09) xor gmul(a2, 0x0e) xor gmul(a3, 0x0b)
                s[col + 3] = gmul(a0, 0x0b) xor gmul(a1, 0x0d) xor gmul(a2, 0x09) xor gmul(a3, 0x0e)
            }
        }

        t[0] = INV_SBOX[s[0]];  t[4] = INV_SBOX[s[4]];  t[8] = INV_SBOX[s[8]];   t[12] = INV_SBOX[s[12]]
        t[5] = INV_SBOX[s[1]];  t[9] = INV_SBOX[s[5]];  t[13] = INV_SBOX[s[9]];  t[1] = INV_SBOX[s[13]]
        t[10] = INV_SBOX[s[2]]; t[14] = INV_SBOX[s[6]]; t[2] = INV_SBOX[s[10]];  t[6] = INV_SBOX[s[14]]
        t[15] = INV_SBOX[s[3]]; t[3] = INV_SBOX[s[7]];  t[7] = INV_SBOX[s[11]];  t[11] = INV_SBOX[s[15]]
        for (i in 0 until 16) s[i] = t[i]
        addRoundKey(0)

        for (i in 0 until 16) output[outOff + i] = s[i].toByte()
    }

    fun aes128EcbPkcs7Encrypt(plain: ByteArray, key16: ByteArray): ByteArray {
        val w = expandAesKey(key16)
        val padLen = 16 - (plain.size % 16)
        val padded = ByteArray(plain.size + padLen)
        plain.copyInto(padded)
        for (i in plain.size until padded.size) padded[i] = padLen.toByte()
        val out = ByteArray(padded.size)
        for (off in 0 until padded.size step 16) {
            aesEncryptBlock(padded, off, w, out, off)
        }
        return out
    }

    fun aes128EcbPkcs7Decrypt(cipher: ByteArray, key16: ByteArray): ByteArray? {
        if (cipher.isEmpty() || cipher.size % 16 != 0) return null
        val w = expandAesKey(key16)
        val out = ByteArray(cipher.size)
        for (off in 0 until cipher.size step 16) {
            aesDecryptBlock(cipher, off, w, out, off)
        }
        val padLen = out[out.size - 1].toInt() and 0xFF
        if (padLen < 1 || padLen > 16 || padLen > out.size) return null
        for (i in (out.size - padLen) until out.size) {
            if ((out[i].toInt() and 0xFF) != padLen) return null
        }
        return out.copyOfRange(0, out.size - padLen)
    }

    private fun readBeULong(buf: ByteArray, off: Int): ULong {
        var v = 0uL
        for (i in 0 until 8) {
            v = (v shl 8) or (buf[off + i].toULong() and 0xFFuL)
        }
        return v
    }

    private fun writeBeULong(v: ULong, buf: ByteArray, off: Int) {
        for (i in 0 until 8) {
            buf[off + i] = ((v shr ((7 - i) * 8)) and 0xFFuL).toByte()
        }
    }

    private fun ghashMul(xHi: ULong, xLo: ULong, hHi: ULong, hLo: ULong): Pair<ULong, ULong> {
        var zHi = 0uL
        var zLo = 0uL
        var vHi = hHi
        var vLo = hLo
        for (i in 0 until 64) {
            if (((xHi shr (63 - i)) and 1uL) != 0uL) {
                zHi = zHi xor vHi
                zLo = zLo xor vLo
            }
            val lsb = (vLo and 1uL) != 0uL
            vLo = (vLo shr 1) or (vHi shl 63)
            vHi = vHi shr 1
            if (lsb) vHi = vHi xor 0xE100000000000000uL
        }
        for (i in 0 until 64) {
            if (((xLo shr (63 - i)) and 1uL) != 0uL) {
                zHi = zHi xor vHi
                zLo = zLo xor vLo
            }
            val lsb = (vLo and 1uL) != 0uL
            vLo = (vLo shr 1) or (vHi shl 63)
            vHi = vHi shr 1
            if (lsb) vHi = vHi xor 0xE100000000000000uL
        }
        return zHi to zLo
    }

    private fun computeGhash(hHi: ULong, hLo: ULong, aad: ByteArray, cipher: ByteArray, cipherLen: Int): ByteArray {
        var sHi = 0uL
        var sLo = 0uL
        val blk = ByteArray(16)

        var off = 0
        while (off < aad.size) {
            blk.fill(0)
            val take = minOf(16, aad.size - off)
            aad.copyInto(blk, 0, off, off + take)
            sHi = sHi xor readBeULong(blk, 0)
            sLo = sLo xor readBeULong(blk, 8)
            val p = ghashMul(sHi, sLo, hHi, hLo)
            sHi = p.first; sLo = p.second
            off += 16
        }

        off = 0
        while (off < cipherLen) {
            blk.fill(0)
            val take = minOf(16, cipherLen - off)
            cipher.copyInto(blk, 0, off, off + take)
            sHi = sHi xor readBeULong(blk, 0)
            sLo = sLo xor readBeULong(blk, 8)
            val p = ghashMul(sHi, sLo, hHi, hLo)
            sHi = p.first; sLo = p.second
            off += 16
        }

        val aadBits = aad.size.toULong() * 8uL
        val cipherBits = cipherLen.toULong() * 8uL
        sHi = sHi xor aadBits
        sLo = sLo xor cipherBits
        val fin = ghashMul(sHi, sLo, hHi, hLo)

        val out = ByteArray(16)
        writeBeULong(fin.first, out, 0)
        writeBeULong(fin.second, out, 8)
        return out
    }

    private fun aesGctr(w: IntArray, iv12: ByteArray, input: ByteArray, inLen: Int): ByteArray {
        val out = ByteArray(inLen)
        val cb = ByteArray(16)
        iv12.copyInto(cb, 0, 0, 12)
        val ks = ByteArray(16)
        var counter = 2u
        var off = 0
        while (off < inLen) {
            cb[12] = ((counter shr 24) and 0xFFu).toByte()
            cb[13] = ((counter shr 16) and 0xFFu).toByte()
            cb[14] = ((counter shr 8) and 0xFFu).toByte()
            cb[15] = (counter and 0xFFu).toByte()
            aesEncryptBlock(cb, 0, w, ks, 0)
            val take = minOf(16, inLen - off)
            for (i in 0 until take) {
                out[off + i] = (input[off + i].toInt() xor ks[i].toInt()).toByte()
            }
            counter++
            off += 16
        }
        return out
    }

    fun aes256GcmEncrypt(plainBytes: ByteArray, key32: ByteArray, iv12: ByteArray, aad: ByteArray = ByteArray(0)): Pair<ByteArray, ByteArray>? {
        if (key32.size != 32 || iv12.size != 12) return null
        return try {
            val w = expandAesKey(key32)
            val hBlock = ByteArray(16)
            aesEncryptBlock(ByteArray(16), 0, w, hBlock, 0)
            val hHi = readBeULong(hBlock, 0)
            val hLo = readBeULong(hBlock, 8)

            val j0 = ByteArray(16)
            iv12.copyInto(j0, 0, 0, 12)
            j0[15] = 1
            val ej0 = ByteArray(16)
            aesEncryptBlock(j0, 0, w, ej0, 0)

            val cipher = aesGctr(w, iv12, plainBytes, plainBytes.size)
            val ghash = computeGhash(hHi, hLo, aad, cipher, cipher.size)

            val cipherWithTag = ByteArray(cipher.size + 16)
            cipher.copyInto(cipherWithTag, 0, 0, cipher.size)
            for (i in 0 until 16) {
                cipherWithTag[cipher.size + i] = (ghash[i].toInt() xor ej0[i].toInt()).toByte()
            }
            iv12.copyOf() to cipherWithTag
        } catch (_: Throwable) {
            null
        }
    }

    fun aes256GcmDecrypt(iv12: ByteArray, cipherWithTag: ByteArray, key32: ByteArray, aad: ByteArray = ByteArray(0)): ByteArray? {
        if (key32.size != 32 || iv12.size != 12 || cipherWithTag.size < 16) return null
        return try {
            val w = expandAesKey(key32)
            val hBlock = ByteArray(16)
            aesEncryptBlock(ByteArray(16), 0, w, hBlock, 0)
            val hHi = readBeULong(hBlock, 0)
            val hLo = readBeULong(hBlock, 8)

            val j0 = ByteArray(16)
            iv12.copyInto(j0, 0, 0, 12)
            j0[15] = 1
            val ej0 = ByteArray(16)
            aesEncryptBlock(j0, 0, w, ej0, 0)

            val cipherLen = cipherWithTag.size - 16
            val ghash = computeGhash(hHi, hLo, aad, cipherWithTag, cipherLen)

            var diff = 0
            for (i in 0 until 16) {
                val expected = (ghash[i].toInt() xor ej0[i].toInt()) and 0xFF
                val given = cipherWithTag[cipherLen + i].toInt() and 0xFF
                diff = diff or (expected xor given)
            }
            if (diff != 0) return null

            aesGctr(w, iv12, cipherWithTag, cipherLen)
        } catch (_: Throwable) {
            null
        }
    }

    // =========================================================================
    // 2. NIST P-256 (secp256r1) 256-BIT MODULAR & ELLIPTIC CURVE ARITHMETIC
    // =========================================================================

    // X.509 SubjectPublicKeyInfo ASN.1 DER header cho khóa công khai P-256 không nén (26 bytes)
    private val X509_P256_SPKI_HEADER = byteArrayOf(
        0x30, 0x59, 0x30, 0x13, 0x06, 0x07, 0x2A, 0x86.toByte(), 0x48, 0xCE.toByte(), 0x3D, 0x02, 0x01,
        0x06, 0x08, 0x2A, 0x86.toByte(), 0x48, 0xCE.toByte(), 0x3D, 0x03, 0x01, 0x07, 0x03, 0x42, 0x00
    )

    // Biểu diễn số nguyên không dấu 256-bit dạng 8 limb 32-bit little-endian (limb[0] là LSW, limb[7] là MSW)
    private fun hexToU256(hex: String): ULongArray {
        val clean = hex.trim().padStart(64, '0')
        val bytes = ByteArray(32) { i -> clean.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
        return bytesBeToU256(bytes)
    }

    private fun bytesBeToU256(be32: ByteArray): ULongArray {
        val padded = if (be32.size == 32) be32 else {
            val out = ByteArray(32)
            val take = minOf(32, be32.size)
            be32.copyInto(out, 32 - take, be32.size - take, be32.size)
            out
        }
        val limbs = ULongArray(8)
        for (i in 0 until 8) {
            val off = (7 - i) * 4
            limbs[i] = ((padded[off].toULong() and 0xFFuL) shl 24) or
                ((padded[off + 1].toULong() and 0xFFuL) shl 16) or
                ((padded[off + 2].toULong() and 0xFFuL) shl 8) or
                (padded[off + 3].toULong() and 0xFFuL)
        }
        return limbs
    }

    private fun u256ToBytesBe(a: ULongArray): ByteArray {
        val out = ByteArray(32)
        for (i in 0 until 8) {
            val v = a[7 - i]
            val off = i * 4
            out[off] = ((v shr 24) and 0xFFuL).toByte()
            out[off + 1] = ((v shr 16) and 0xFFuL).toByte()
            out[off + 2] = ((v shr 8) and 0xFFuL).toByte()
            out[off + 3] = (v and 0xFFuL).toByte()
        }
        return out
    }

    private val P256_P = hexToU256("FFFFFFFF00000001000000000000000000000000FFFFFFFFFFFFFFFFFFFFFFFF")
    private val P256_A = hexToU256("FFFFFFFF00000001000000000000000000000000FFFFFFFFFFFFFFFFFFFFFFFC")
    private val P256_B = hexToU256("5AC635D8AA3A93E7B3EBBD55769886BC651D06B0CC53B0F63BCE3C3E27D2604B")
    private val P256_N = hexToU256("FFFFFFFF00000000FFFFFFFFFFFFFFFFBCE6FAADA7179E84F3B9CAC2FC632551")
    private val P256_N_MINUS_1 = hexToU256("FFFFFFFF00000000FFFFFFFFFFFFFFFFBCE6FAADA7179E84F3B9CAC2FC632550")
    private val P256_GX = hexToU256("6B17D1F2E12C4247F8BCE6E563A440F277037D812DEB33A0F4A13945D898C296")
    private val P256_GY = hexToU256("4FE342E2FE1A7F9B8EE7EB4A7C0F9E162BCE33576B315ECECBB6406837BF51F5")
    private val U256_ZERO = ULongArray(8)
    private val U256_ONE = ULongArray(8).apply { this[0] = 1uL }

    private fun isZero(a: ULongArray): Boolean {
        var acc = 0uL
        for (i in 0 until 8) acc = acc or a[i]
        return acc == 0uL
    }

    private fun cmpU256(a: ULongArray, b: ULongArray): Int {
        for (i in 7 downTo 0) {
            if (a[i] != b[i]) return if (a[i] > b[i]) 1 else -1
        }
        return 0
    }

    private fun subRawInPlace(a: ULongArray, b: ULongArray) {
        var borrow = 0uL
        for (i in 0 until 8) {
            val ai = a[i]
            val bi = b[i]
            val diff = ai - bi - borrow
            borrow = if (ai < bi + borrow || (borrow == 1uL && bi == 0xFFFFFFFFuL)) 1uL else 0uL
            a[i] = diff and 0xFFFFFFFFuL
        }
    }

    private fun addMod(a: ULongArray, b: ULongArray, m: ULongArray): ULongArray {
        val out = ULongArray(8)
        var carry = 0uL
        for (i in 0 until 8) {
            val s = a[i] + b[i] + carry
            out[i] = s and 0xFFFFFFFFuL
            carry = s shr 32
        }
        if (carry != 0uL || cmpU256(out, m) >= 0) {
            subRawInPlace(out, m)
        }
        return out
    }

    private fun subMod(a: ULongArray, b: ULongArray, m: ULongArray): ULongArray {
        val out = ULongArray(8)
        if (cmpU256(a, b) >= 0) {
            for (i in 0 until 8) out[i] = a[i]
            subRawInPlace(out, b)
        } else {
            // out = a + m - b
            var carry = 0uL
            for (i in 0 until 8) {
                val s = a[i] + m[i] + carry
                out[i] = s and 0xFFFFFFFFuL
                carry = s shr 32
            }
            subRawInPlace(out, b)
        }
        return out
    }

    private fun modU256(a: ULongArray, m: ULongArray): ULongArray {
        val out = a.copyOf()
        while (cmpU256(out, m) >= 0) {
            subRawInPlace(out, m)
        }
        return out
    }

    private fun mulMod(a: ULongArray, b: ULongArray, m: ULongArray): ULongArray {
        val prod = ULongArray(16)
        for (i in 0 until 8) {
            var carry = 0uL
            val ai = a[i]
            for (j in 0 until 8) {
                val cur = prod[i + j] + ai * b[j] + carry
                prod[i + j] = cur and 0xFFFFFFFFuL
                carry = cur shr 32
            }
            prod[i + 8] = carry
        }

        // Exact bitwise reduction of 512-bit prod modulo 256-bit m
        val rem = ULongArray(8)
        for (bitIdx in 511 downTo 0) {
            val limbIdx = bitIdx ushr 5
            val bitOff = bitIdx and 31
            val inBit = (prod[limbIdx] shr bitOff) and 1uL

            var carry = inBit
            for (k in 0 until 8) {
                val shifted = (rem[k] shl 1) or carry
                rem[k] = shifted and 0xFFFFFFFFuL
                carry = shifted shr 32
            }
            if (carry != 0uL || cmpU256(rem, m) >= 0) {
                subRawInPlace(rem, m)
            }
        }
        return rem
    }

    private fun sqrMod(a: ULongArray, m: ULongArray): ULongArray = mulMod(a, a, m)

    private fun powMod(baseIn: ULongArray, exp: ULongArray, m: ULongArray): ULongArray {
        var result = U256_ONE.copyOf()
        var base = modU256(baseIn, m)
        for (bitIdx in 0 until 256) {
            val limbIdx = bitIdx ushr 5
            val bitOff = bitIdx and 31
            if (((exp[limbIdx] shr bitOff) and 1uL) != 0uL) {
                result = mulMod(result, base, m)
            }
            if (bitIdx < 255) {
                base = sqrMod(base, m)
            }
        }
        return result
    }

    private fun invMod(a: ULongArray, primeMod: ULongArray): ULongArray {
        // Fermat's Little Theorem: a^(p - 2) mod p
        val two = ULongArray(8).apply { this[0] = 2uL }
        val exp = subMod(primeMod, two, primeMod)
        return powMod(a, exp, primeMod)
    }

    // Điểm Jacobian trên P-256: (X : Y : Z) tương ứng affine (X / Z^2, Y / Z^3); điểm vô cực khi Z == 0
    private class JacPoint(val x: ULongArray, val y: ULongArray, val z: ULongArray) {
        val isInfinity: Boolean get() = isZero(z)

        companion object {
            val INFINITY = JacPoint(U256_ONE, U256_ONE, U256_ZERO)
            fun fromAffine(ax: ULongArray, ay: ULongArray) = JacPoint(ax, ay, U256_ONE)
        }
    }

    private fun pointDouble(pt: JacPoint): JacPoint {
        if (pt.isInfinity || isZero(pt.y)) return JacPoint.INFINITY
        val p = P256_P
        // Công thức nhân đôi Jacobian tối ưu cho a = -3 (FIPS / Hankerson-Menezes-Vanstone):
        // delta = Z1^2, gamma = Y1^2, beta = X1 * gamma
        // alpha = 3 * (X1 - delta) * (X1 + delta)
        // X3 = alpha^2 - 8 * beta
        // Z3 = (Y1 + Z1)^2 - gamma - delta
        // Y3 = alpha * (4 * beta - X3) - 8 * gamma^2
        val delta = sqrMod(pt.z, p)
        val gamma = sqrMod(pt.y, p)
        val beta = mulMod(pt.x, gamma, p)

        val xMinusDelta = subMod(pt.x, delta, p)
        val xPlusDelta = addMod(pt.x, delta, p)
        val prod = mulMod(xMinusDelta, xPlusDelta, p)
        val alpha = addMod(addMod(prod, prod, p), prod, p)

        val twoBeta = addMod(beta, beta, p)
        val fourBeta = addMod(twoBeta, twoBeta, p)
        val eightBeta = addMod(fourBeta, fourBeta, p)

        val x3 = subMod(sqrMod(alpha, p), eightBeta, p)

        val yPlusZ = addMod(pt.y, pt.z, p)
        val z3 = subMod(subMod(sqrMod(yPlusZ, p), gamma, p), delta, p)

        val gammaSq = sqrMod(gamma, p)
        val twoGammaSq = addMod(gammaSq, gammaSq, p)
        val fourGammaSq = addMod(twoGammaSq, twoGammaSq, p)
        val eightGammaSq = addMod(fourGammaSq, fourGammaSq, p)

        val y3 = subMod(mulMod(alpha, subMod(fourBeta, x3, p), p), eightGammaSq, p)
        return JacPoint(x3, y3, z3)
    }

    private fun pointAdd(p1: JacPoint, p2: JacPoint): JacPoint {
        if (p1.isInfinity) return p2
        if (p2.isInfinity) return p1
        val p = P256_P

        val z1z1 = sqrMod(p1.z, p)
        val z2z2 = sqrMod(p2.z, p)
        val u1 = mulMod(p1.x, z2z2, p)
        val u2 = mulMod(p2.x, z1z1, p)
        val s1 = mulMod(p1.y, mulMod(p2.z, z2z2, p), p)
        val s2 = mulMod(p2.y, mulMod(p1.z, z1z1, p), p)

        if (cmpU256(u1, u2) == 0) {
            return if (cmpU256(s1, s2) == 0) pointDouble(p1) else JacPoint.INFINITY
        }

        val h = subMod(u2, u1, p)
        val twoH = addMod(h, h, p)
        val i = sqrMod(twoH, p)
        val j = mulMod(h, i, p)
        val r = subMod(s2, s1, p)
        val twoR = addMod(r, r, p)
        val v = mulMod(u1, i, p)

        val twoV = addMod(v, v, p)
        val x3 = subMod(subMod(sqrMod(twoR, p), j, p), twoV, p)

        val twoS1J = addMod(mulMod(s1, j, p), mulMod(s1, j, p), p)
        val y3 = subMod(mulMod(twoR, subMod(v, x3, p), p), twoS1J, p)

        val z1PlusZ2 = addMod(p1.z, p2.z, p)
        val z3 = mulMod(subMod(subMod(sqrMod(z1PlusZ2, p), z1z1, p), z2z2, p), h, p)
        return JacPoint(x3, y3, z3)
    }

    private fun scalarMul(k: ULongArray, basePt: JacPoint): JacPoint {
        var acc = JacPoint.INFINITY
        var addend = basePt
        for (bitIdx in 0 until 256) {
            val limbIdx = bitIdx ushr 5
            val bitOff = bitIdx and 31
            if (((k[limbIdx] shr bitOff) and 1uL) != 0uL) {
                acc = pointAdd(acc, addend)
            }
            if (bitIdx < 255) {
                addend = pointDouble(addend)
            }
        }
        return acc
    }

    private fun toAffine(pt: JacPoint): Pair<ULongArray, ULongArray>? {
        if (pt.isInfinity) return null
        val p = P256_P
        val zInv = invMod(pt.z, p)
        val zInv2 = sqrMod(zInv, p)
        val zInv3 = mulMod(zInv2, zInv, p)
        return mulMod(pt.x, zInv2, p) to mulMod(pt.y, zInv3, p)
    }

    private fun isOnP256Curve(x: ULongArray, y: ULongArray): Boolean {
        if (cmpU256(x, P256_P) >= 0 || cmpU256(y, P256_P) >= 0) return false
        val p = P256_P
        val lhs = sqrMod(y, p)
        val x2 = sqrMod(x, p)
        val x3 = mulMod(x2, x, p)
        val ax = mulMod(P256_A, x, p)
        val rhs = addMod(addMod(x3, ax, p), P256_B, p)
        return cmpU256(lhs, rhs) == 0
    }

    private fun decodeRecipientPublicKeyPoint(pubX509OrRaw: ByteArray): Pair<ULongArray, ULongArray>? {
        val raw65 = when {
            pubX509OrRaw.size == 91 -> {
                for (i in X509_P256_SPKI_HEADER.indices) {
                    if (pubX509OrRaw[i] != X509_P256_SPKI_HEADER[i]) return null
                }
                pubX509OrRaw.copyOfRange(26, 91)
            }
            pubX509OrRaw.size == 65 -> pubX509OrRaw
            // Trường hợp SPKI có chiều dài header khác nhưng kết thúc bằng BIT STRING 0x03 0x42 0x00 0x04 <64B>
            pubX509OrRaw.size > 68 &&
                pubX509OrRaw[pubX509OrRaw.size - 68] == 0x03.toByte() &&
                pubX509OrRaw[pubX509OrRaw.size - 67] == 0x42.toByte() &&
                pubX509OrRaw[pubX509OrRaw.size - 66] == 0x00.toByte() ->
                pubX509OrRaw.copyOfRange(pubX509OrRaw.size - 65, pubX509OrRaw.size)
            else -> return null
        }
        if (raw65[0] != 0x04.toByte()) return null
        val qx = bytesBeToU256(raw65.copyOfRange(1, 33))
        val qy = bytesBeToU256(raw65.copyOfRange(33, 65))
        if (!isOnP256Curve(qx, qy)) return null
        return qx to qy
    }

    private fun encodeX509PublicKey(qx: ULongArray, qy: ULongArray): ByteArray {
        val out = ByteArray(91)
        X509_P256_SPKI_HEADER.copyInto(out, 0)
        out[26] = 0x04
        u256ToBytesBe(qx).copyInto(out, 27)
        u256ToBytesBe(qy).copyInto(out, 59)
        return out
    }

    /**
     * Mã hóa ECIES P-256 chuẩn gói `KSE1.` khớp 100% với `AdminCryptoVault.decryptEciesRegistrationEnvelope`:
     *  - `randomSeed44`: 44 byte ngẫu nhiên từ CSPRNG hệ điều hành (32 byte cho khóa tạm ECDH + 12 byte cho GCM IV).
     */
    fun encryptEciesP256(
        plainBytes: ByteArray,
        recipientPublicKeyX509: ByteArray,
        randomSeed44: ByteArray,
        sha256Fn: (ByteArray) -> ByteArray
    ): ByteArray? {
        if (randomSeed44.size < 44) return null
        return try {
            val (recX, recY) = decodeRecipientPublicKeyPoint(recipientPublicKeyX509) ?: return null

            // d = (rand32 mod (n - 1)) + 1 in [1, n - 1]
            val rawD = bytesBeToU256(randomSeed44.copyOfRange(0, 32))
            val d = addMod(modU256(rawD, P256_N_MINUS_1), U256_ONE, P256_N)
            if (isZero(d)) return null

            val gPt = JacPoint.fromAffine(P256_GX, P256_GY)
            val (ephX, ephY) = toAffine(scalarMul(d, gPt)) ?: return null
            val ephPubBytes = encodeX509PublicKey(ephX, ephY)

            val recPt = JacPoint.fromAffine(recX, recY)
            val (sharedX, _) = toAffine(scalarMul(d, recPt)) ?: return null
            val sharedSecret32 = u256ToBytesBe(sharedX)

            val prefix = "KS_ECIES_V1|".encodeToByteArray()
            val kdfInput = ByteArray(prefix.size + sharedSecret32.size + ephPubBytes.size)
            prefix.copyInto(kdfInput, 0)
            sharedSecret32.copyInto(kdfInput, prefix.size)
            ephPubBytes.copyInto(kdfInput, prefix.size + sharedSecret32.size)
            val aesKey32 = sha256Fn(kdfInput)

            val iv12 = randomSeed44.copyOfRange(32, 44)
            val (_, cipherWithTag) = aes256GcmEncrypt(plainBytes, aesKey32, iv12, aad = ephPubBytes) ?: return null

            val pubLen = ephPubBytes.size
            val out = ByteArray(2 + pubLen + 12 + cipherWithTag.size)
            out[0] = ((pubLen ushr 8) and 0xFF).toByte()
            out[1] = (pubLen and 0xFF).toByte()
            ephPubBytes.copyInto(out, 2)
            iv12.copyInto(out, 2 + pubLen)
            cipherWithTag.copyInto(out, 2 + pubLen + 12)
            out
        } catch (_: Throwable) {
            null
        }
    }

    private fun decodeEcdsaSignatureRS(sigRawOrDer: ByteArray): Pair<ULongArray, ULongArray>? {
        if (sigRawOrDer.size == 64 && sigRawOrDer[0] != 0x30.toByte()) {
            val r = bytesBeToU256(sigRawOrDer.copyOfRange(0, 32))
            val s = bytesBeToU256(sigRawOrDer.copyOfRange(32, 64))
            return r to s
        }
        // ASN.1 DER: 0x30 <totalLen> 0x02 <rLen> <rBytes> 0x02 <sLen> <sBytes>
        if (sigRawOrDer.size < 8 || sigRawOrDer[0] != 0x30.toByte()) return null
        var idx = 1
        val firstLen = sigRawOrDer[idx++].toInt() and 0xFF
        if ((firstLen and 0x80) != 0) {
            val numLenBytes = firstLen and 0x7F
            if (numLenBytes != 1 || idx >= sigRawOrDer.size) return null
            idx++
        }
        if (idx >= sigRawOrDer.size || sigRawOrDer[idx++] != 0x02.toByte()) return null
        if (idx >= sigRawOrDer.size) return null
        val rLen = sigRawOrDer[idx++].toInt() and 0xFF
        if (rLen < 1 || rLen > 33 || idx + rLen > sigRawOrDer.size) return null
        var rBytes = sigRawOrDer.copyOfRange(idx, idx + rLen)
        idx += rLen
        if (rBytes.size == 33) {
            if (rBytes[0] != 0.toByte()) return null
            rBytes = rBytes.copyOfRange(1, 33)
        }

        if (idx >= sigRawOrDer.size || sigRawOrDer[idx++] != 0x02.toByte()) return null
        if (idx >= sigRawOrDer.size) return null
        val sLen = sigRawOrDer[idx++].toInt() and 0xFF
        if (sLen < 1 || sLen > 33 || idx + sLen > sigRawOrDer.size) return null
        var sBytes = sigRawOrDer.copyOfRange(idx, idx + sLen)
        if (sBytes.size == 33) {
            if (sBytes[0] != 0.toByte()) return null
            sBytes = sBytes.copyOfRange(1, 33)
        }
        return bytesBeToU256(rBytes) to bytesBeToU256(sBytes)
    }

    /**
     * Xác thực chữ ký số thực sự ECDSA P-256 SHA-256 cho chứng chỉ bản quyền `KSL1.`.
     */
    fun verifyEcdsaP256(
        data: ByteArray,
        signatureRawOrDer: ByteArray,
        publicKeyX509: ByteArray,
        sha256Fn: (ByteArray) -> ByteArray
    ): Boolean {
        return try {
            val (qx, qy) = decodeRecipientPublicKeyPoint(publicKeyX509) ?: return false
            val (r, s) = decodeEcdsaSignatureRS(signatureRawOrDer) ?: return false
            if (isZero(r) || cmpU256(r, P256_N) >= 0) return false
            if (isZero(s) || cmpU256(s, P256_N) >= 0) return false

            val hash = sha256Fn(data)
            val e = modU256(bytesBeToU256(hash), P256_N)
            val w = invMod(s, P256_N)
            val u1 = mulMod(e, w, P256_N)
            val u2 = mulMod(r, w, P256_N)

            val gPt = JacPoint.fromAffine(P256_GX, P256_GY)
            val qPt = JacPoint.fromAffine(qx, qy)
            val sumPt = pointAdd(scalarMul(u1, gPt), scalarMul(u2, qPt))
            val (rx, _) = toAffine(sumPt) ?: return false
            val v = modU256(rx, P256_N)
            cmpU256(v, r) == 0
        } catch (_: Throwable) {
            false
        }
    }
}
