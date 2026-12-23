package com.example.data.remote

import com.example.data.model.LyricsDocument
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Translates synced lyric documents line-by-line into the user's selected target language
 * using batched requests so timestamps remain aligned with the original lyric lines.
 */
object LyricsTranslator {

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Returns an LRC-formatted translation string (`[mm:ss.xxx]translated`) matching the
     * timestamps of the non-instrumental lines in [document].
     */
    fun translateDocumentToLrc(
        document: LyricsDocument,
        targetLangCode: String
    ): Result<String> = runCatching {
        val lyricLines = document.lines.filter { !it.isInstrumental && it.text.isNotBlank() }
        require(lyricLines.isNotEmpty()) { "目前沒有可翻譯的歌詞內容" }

        val chunkSize = 28
        val translatedLines = mutableListOf<String>()
        for (chunk in lyricLines.chunked(chunkSize)) {
            val sourceTexts = chunk.map { it.text.replace("\n", " ").trim() }
            val translatedChunk = translateBatch(sourceTexts, targetLangCode)
            translatedLines.addAll(translatedChunk)
        }

        val sb = StringBuilder()
        for (i in lyricLines.indices) {
            val orig = lyricLines[i]
            val trans = translatedLines.getOrNull(i)?.trim().orEmpty()
            if (trans.isNotEmpty() && !com.example.data.model.isRedundantTranslation(orig.text, trans, orig.pronunciation)) {
                sb.append('[')
                sb.append(formatTimestamp(orig.startMs))
                sb.append(']')
                sb.append(trans)
                sb.append('\n')
            }
        }
        val result = sb.toString().trim()
        require(result.isNotEmpty()) { "翻譯結果與原文相同或無法翻譯" }
        result
    }

    private fun translateBatch(lines: List<String>, targetLangCode: String): List<String> {
        val separator = "\n"
        val joined = lines.joinToString(separator)
        val encoded = URLEncoder.encode(joined, "UTF-8")
        val url = "https://translate.googleapis.com/translate_a/single" +
            "?client=gtx&sl=auto&tl=$targetLangCode&dt=t&q=$encoded"

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0")
            .build()

        val responseText = client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("翻譯服務回應錯誤 (${resp.code})")
            }
            resp.body?.string() ?: throw IllegalStateException("翻譯內容為空")
        }

        val root = JSONArray(responseText)
        val segments = root.optJSONArray(0) ?: throw IllegalStateException("無法解析翻譯資料")
        val merged = StringBuilder()
        for (i in 0 until segments.length()) {
            val seg = segments.optJSONArray(i) ?: continue
            merged.append(seg.optString(0))
        }
        return merged.toString().split("\n")
    }

    private fun formatTimestamp(ms: Long): String {
        val clamped = ms.coerceAtLeast(0L)
        val min = clamped / 60_000L
        val sec = (clamped % 60_000L) / 1000L
        val millis = clamped % 1000L
        return "%02d:%02d.%03d".format(min, sec, millis)
    }
}
