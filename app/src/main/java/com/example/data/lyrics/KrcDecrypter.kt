package com.example.data.lyrics

import android.util.Base64
import java.io.ByteArrayOutputStream
import java.util.zip.Inflater

/**
 * KuGou KRC lyrics decrypter inspired by Lyricify.Lyrics.Helper (Decrypter/Krc/Decrypter.cs).
 * Decodes Base64-encoded `krc1`-prefixed XOR + zlib payloads into UTF-8 KRC text.
 */
object KrcDecrypter {

    private val xorKey = byteArrayOf(
        0x40, 0x47, 0x61, 0x77,
        0x5E, 0x32, 0x74, 0x47,
        0x51, 0x36, 0x31, 0x2D,
        0xCE.toByte(), 0xD2.toByte(), 0x6E, 0x69
    )

    fun decrypt(base64OrRaw: String): String? {
        val trimmed = base64OrRaw.trim()
        if (trimmed.isEmpty()) return null

        // Already plain KRC / LRC text
        if (trimmed.contains("[ti:") || trimmed.contains("[ar:") || trimmed.contains(Regex("""\[\d+,\d+]<\d+,\d+,\d+>"""))) {
            return trimmed
        }

        return runCatching {
            val encodedBytes = Base64.decode(trimmed, Base64.DEFAULT)
            if (encodedBytes.size <= 4) return@runCatching null

            // Verify optional "krc1" header
            val hasHeader = encodedBytes[0] == 'k'.code.toByte() &&
                encodedBytes[1] == 'r'.code.toByte() &&
                encodedBytes[2] == 'c'.code.toByte() &&
                encodedBytes[3] == '1'.code.toByte()

            val startOffset = if (hasHeader) 4 else 0
            val decoded = ByteArray(encodedBytes.size - startOffset)
            for (i in decoded.indices) {
                decoded[i] = (encodedBytes[i + startOffset].toInt() xor xorKey[i % xorKey.size].toInt()).toByte()
            }

            // If not header-prefixed and XOR doesn't yield zlib header, fallback to plain UTF-8
            val inflater = Inflater()
            try {
                inflater.setInput(decoded)
                val out = ByteArrayOutputStream()
                val buf = ByteArray(4096)
                while (!inflater.finished()) {
                    val count = inflater.inflate(buf)
                    if (count <= 0) {
                        if (inflater.needsInput() || inflater.needsDictionary()) break
                    } else {
                        out.write(buf, 0, count)
                    }
                }
                val result = out.toString(Charsets.UTF_8.name())
                    .removePrefix("\uFEFF")
                result.takeIf { it.isNotBlank() }
            } finally {
                inflater.end()
            }
        }.getOrElse {
            // Fallback: plain Base64 UTF-8 (LRC)
            runCatching {
                val bytes = Base64.decode(trimmed, Base64.DEFAULT)
                String(bytes, Charsets.UTF_8).removePrefix("\uFEFF").takeIf { it.isNotBlank() }
            }.getOrNull()
        }
    }
}
