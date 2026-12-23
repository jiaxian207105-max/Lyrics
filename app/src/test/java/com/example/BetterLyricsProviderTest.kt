package com.example

import com.example.data.lyrics.ChineseConverter
import com.example.data.lyrics.LyricifyFormatDecoders
import com.example.data.lyrics.LyricsParser
import com.example.data.model.ChineseConversionMode
import com.example.data.remote.BetterLyricsProvider
import com.example.data.remote.DisabledLyricsPlusProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder

@RunWith(RobolectricTestRunner::class)
class BetterLyricsProviderTest {

    @Test
    fun qrcEnvelopeExtractsLyricContentAndConvertsToTraditional() {
        val sampleXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <QrcInfos>
              <QrcHeadInfo SaveTime="123" Version="100"/>
              <LyricInfo LyricCount="1">
                <Lyric_1 LyricType="1" LyricContent="[1000,3000]爱(1000,500)人(1500,500)错(2000,1000)过(3000,1000)&quot;呀&quot;"/>
              </LyricInfo>
            </QrcInfos>
        """.trimIndent()

        val extracted = BetterLyricsProvider.extractQrcContentFromEnvelope(sampleXml)
        assertNotNull(extracted)
        assertTrue(BetterLyricsProvider.looksLikeWordQrc(extracted!!))

        val traditional = ChineseConverter.convert(extracted, ChineseConversionMode.TRADITIONAL)
        assertTrue(traditional.contains("愛"))
        assertTrue(traditional.contains("錯"))
        assertTrue(traditional.contains("過"))

        val parsed = LyricsParser.parse(traditional)
        val syllableCount = parsed.lines.sumOf { it.syllables.size }
        assertTrue("Expected QRC syllables > 0, got $syllableCount", syllableCount >= 4)
    }

    @Test
    fun plainLrcIsRejectedAsWordQrc() {
        val plainLrc = "[00:10.00]這只是逐行歌詞\n[00:14.00]沒有逐字時間"
        assertFalse(BetterLyricsProvider.looksLikeWordQrc(plainLrc))
        assertNull(BetterLyricsProvider.extractQrcContentFromEnvelope(plainLrc))
    }

    @Test
    fun ttmlWordVsLineCheckWorks() {
        val wordTtml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" itunes:timing="Word">
              <body><div>
                <p begin="00:01.000" end="00:04.000"><span begin="00:01.000" end="00:02.000">帶</span><span begin="00:02.000" end="00:03.000">你</span><span begin="00:03.000" end="00:04.000">飛</span></p>
              </div></body>
            </tt>
        """.trimIndent()
        val entries = LyricifyFormatDecoders.parseTtmlDocumentEntries(wordTtml)
        assertEquals(3, entries.sumOf { it.syllables.size })
    }

    @Test
    fun lyricsPlusRemainsDisabled() = runBlocking {
        assertFalse(DisabledLyricsPlusProvider.isEnabled)
        assertNull(DisabledLyricsPlusProvider.fetchWordSyncedLyrics("在這裡等你", "告五人", "在這裡等你", 286_000L))
    }

    @Test
    fun probeLiveBetterLyricsEndpoints() {
        val http = OkHttpClient()
        fun rawSnippet(url: String): String {
            return runCatching {
                http.newCall(Request.Builder().url(url).header("User-Agent", "LyricFlowAndroid/1.0").build()).execute().use { r ->
                    "HTTP=${r.code} BODY=${r.body?.string()?.take(260)?.replace("\n", " ")}"
                }
            }.getOrElse { "ERR=${it.message}" }
        }
        val s1 = URLEncoder.encode("在這裡等你", "UTF-8")
        val a1 = URLEncoder.encode("告五人", "UTF-8")
        println("RAW_TTML|" + rawSnippet("https://api.betterlyrics.org/getLyrics?s=$s1&a=$a1&al=$s1&d=286"))
        println("RAW_QQ|" + rawSnippet("https://api.betterlyrics.org/qq/getLyrics?s=$s1&a=$a1&al=$s1&d=286"))

        data class Case(val title: String, val artist: String, val album: String, val durationSec: Long)
        val cases = listOf(
            Case("在這裡等你", "告五人", "在這裡等你", 286L),
            Case("如果沒有那麼多如果", "怕胖團", "", 0L),
            Case("如果沒有那麼多如果", "PA PUN BAND", "", 0L),
            Case("愛情的大壞蛋", "美秀集團", "", 0L),
            Case("我沒有用，沒辦法給你想要的生活", "怕胖團", "", 0L),
            Case("我沒有用，沒辦法給你想要的生活", "PA PUN BAND", "", 0L)
        )

        for (c in cases) {
            val durMs = c.durationSec * 1000L
            val ttml = BetterLyricsProvider.fetchTtmlWithDiagnostics(c.title, c.artist, c.album, durMs)
            val qq = BetterLyricsProvider.fetchQqQrcWithDiagnostics(c.title, c.artist, c.album, durMs)
            val uni = BetterLyricsProvider.fetchUnisonWithDiagnostics(c.title, c.artist, c.album, durMs)
            println("CASE|${c.artist}|${c.title}|TTML|HTTP=${ttml.diagnostic.httpStatus}|timing=${ttml.diagnostic.timingType}|words=${ttml.diagnostic.syllableCount}|accepted=${ttml.diagnostic.accepted}|reason=${ttml.diagnostic.reason}")
            println("CASE|${c.artist}|${c.title}|QQ|HTTP=${qq.diagnostic.httpStatus}|timing=${qq.diagnostic.timingType}|words=${qq.diagnostic.syllableCount}|accepted=${qq.diagnostic.accepted}|reason=${qq.diagnostic.reason}")
            println("CASE|${c.artist}|${c.title}|UNISON|HTTP=${uni.diagnostic.httpStatus}|timing=${uni.diagnostic.timingType}|words=${uni.diagnostic.syllableCount}|accepted=${uni.diagnostic.accepted}|reason=${uni.diagnostic.reason}")
        }
    }
}
