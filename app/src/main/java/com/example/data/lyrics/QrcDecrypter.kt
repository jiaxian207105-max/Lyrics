package com.example.data.lyrics

import java.io.ByteArrayOutputStream
import java.util.zip.Inflater
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * QQ Music QRC lyrics TripleDES (DESede/ECB/NoPadding) + zlib decrypter.
 *
 * Compatible with QQ Music's `lyric_download.fcg` hex-encoded XML payloads:
 * - Decodes hex string (ignoring whitespace) into raw encrypted bytes
 * - Decrypts 8-byte blocks using the 24-byte QQ Music QRC key `!@#)(*$%123ZXC!@!@#)(NHL`
 * - Automatically detects standard JCE `DESede` order (`D(K3)-E(K2)-D(K1)`) vs QQ Music
 *   legacy key schedule order (`D(K1)-E(K2)-D(K3)`, i.e. reversed subkeys `K3K2K1`) via
 *   zlib header validation
 * - Inflates the zlib-compressed payload into UTF-8 XML / QRC text
 */
object QrcDecrypter {

    private const val QRC_KEY_TEXT = "!@#)(*\$%123ZXC!@!@#)(NHL"

    private val qrcKeyBytes: ByteArray = QRC_KEY_TEXT.toByteArray(Charsets.US_ASCII)

    private val reversedQrcKeyBytes: ByteArray = ByteArray(24).apply {
        // K3 (16..23) -> K2 (8..15) -> K1 (0..7) so standard DESede decrypt matches D(K1)-E(K2)-D(K3)
        System.arraycopy(qrcKeyBytes, 16, this, 0, 8)
        System.arraycopy(qrcKeyBytes, 8, this, 8, 8)
        System.arraycopy(qrcKeyBytes, 0, this, 16, 8)
    }

    private val cdataRegex = Regex("""<!\[CDATA\[([\s\S]*?)]]>""")

    /**
     * Extracts text inside an XML tag (e.g. `<content>`, `<contentts>`, `<contentroma>`),
     * automatically stripping optional `<![CDATA[...]]>` wrappers.
     */
    fun extractXmlTagContent(xml: String, tagName: String): String? {
        val tagRegex = Regex("""<$tagName[^>]*>([\s\S]*?)</$tagName>""", RegexOption.IGNORE_CASE)
        val inner = tagRegex.find(xml)?.groupValues?.get(1)?.trim() ?: return null
        val cdata = cdataRegex.find(inner)?.groupValues?.get(1)?.trim()
        return (cdata ?: inner).takeIf { it.isNotBlank() }
    }

    /**
     * Decrypts a hex-encoded TripleDES+zlib QQ Music QRC payload into UTF-8 XML/QRC text.
     * Also accepts already-decrypted plain QRC/XML/LRC strings.
     */
    fun decrypt(hexOrRaw: String): String? {
        val trimmed = hexOrRaw.trim()
        if (trimmed.isEmpty()) return null

        // Already plain XML or QRC text
        if (trimmed.contains("LyricContent=", ignoreCase = true) ||
            trimmed.contains("<QrcInfos", ignoreCase = true) ||
            trimmed.contains(Regex("""^\[\d+,\d+][^\r\n]*\(\d+,\d+\)""", RegexOption.MULTILINE))
        ) {
            return trimmed
        }

        val cipherBytes = decodeHex(trimmed) ?: return null
        if (cipherBytes.isEmpty() || cipherBytes.size % 8 != 0) return null

        // Try QQ Music legacy order D(K1)-E(K2)-D(K3) first, then standard K1K2K3
        val keyCandidates = listOf(reversedQrcKeyBytes, qrcKeyBytes)
        for (key in keyCandidates) {
            val decrypted = decryptTripleDesEcb(cipherBytes, key) ?: continue
            if (looksLikeZlibHeader(decrypted)) {
                inflateZlibUtf8(decrypted)?.let { return it }
            }
        }

        // Last resort: try inflating either decryption even with non-standard header bytes
        for (key in keyCandidates) {
            val decrypted = decryptTripleDesEcb(cipherBytes, key) ?: continue
            inflateZlibUtf8(decrypted)?.let { return it }
        }

        return null
    }

    /**
     * Performs block-wise TripleDES ECB decryption without padding (`DESede/ECB/NoPadding`).
     */
    internal fun decryptTripleDesEcb(cipherBytes: ByteArray, key24: ByteArray): ByteArray? {
        return runCatching {
            val keySpec = SecretKeySpec(key24, "DESede")
            val cipher = Cipher.getInstance("DESede/ECB/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, keySpec)
            cipher.doFinal(cipherBytes)
        }.getOrNull()
    }

    private fun looksLikeZlibHeader(bytes: ByteArray): Boolean {
        if (bytes.size < 2) return false
        val cmf = bytes[0].toInt() and 0xFF
        val flg = bytes[1].toInt() and 0xFF
        // Method must be deflate (8) and 16-bit header must be divisible by 31
        return (cmf and 0x0F) == 8 && (cmf shr 4) <= 7 && ((cmf shl 8) or flg) % 31 == 0
    }

    private fun inflateZlibUtf8(data: ByteArray): String? {
        return runCatching {
            val inflater = Inflater()
            try {
                inflater.setInput(data)
                val out = ByteArrayOutputStream()
                val buf = ByteArray(4096)
                while (!inflater.finished()) {
                    val count = inflater.inflate(buf)
                    if (count <= 0) {
                        if (inflater.needsInput() || inflater.needsDictionary()) break
                        break
                    }
                    out.write(buf, 0, count)
                }
                val text = out.toString(Charsets.UTF_8.name()).removePrefix("\uFEFF")
                text.takeIf { it.isNotBlank() }
            } finally {
                inflater.end()
            }
        }.getOrNull()
    }

    private fun decodeHex(input: String): ByteArray? {
        val clean = buildString(input.length) {
            for (ch in input) {
                if (!ch.isWhitespace()) append(ch)
            }
        }
        if (clean.isEmpty() || clean.length % 2 != 0) return null
        val out = ByteArray(clean.length / 2)
        for (i in out.indices) {
            val hi = hexDigit(clean[i * 2])
            val lo = hexDigit(clean[i * 2 + 1])
            if (hi < 0 || lo < 0) return null
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }

    private fun hexDigit(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> -1
    }
}
