package com.example

import com.example.data.lyrics.ChineseConverter
import com.example.data.lyrics.LyricifyFormatDecoders
import com.example.data.lyrics.LyricsParser
import com.example.data.model.ChineseConversionMode
import com.example.data.model.DisplayPreferences
import com.example.data.model.LyricSourceConfig
import com.example.data.model.LyricLine
import com.example.data.model.LyricSyllable
import com.example.data.model.LyricsDocument
import com.example.data.model.LyricsProviderFilter
import com.example.data.model.isRedundantTranslation
import com.example.data.remote.BetterLyricsProvider
import com.example.data.remote.BiniLyricsProvider
import com.example.data.remote.CoverArtFetcher
import com.example.data.remote.MultiSourceLyricsProvider
import com.example.engine.LyricsEngine
import com.example.engine.LyricsPlaybackState
import com.example.service.LiveLyricsNotificationManager
import com.example.data.model.PipStyleMode
import com.example.data.model.RhythmSourceMode
import com.example.data.model.StageBackgroundStyle
import com.example.data.model.WidgetTextAlign
import com.example.engine.AudioBeatPulseDetector
import com.example.ui.components.computeMarqueeEdgeFade
import com.example.ui.components.extractCoverAccentColors
import com.example.widget.LyricsAppWidgetProvider
import com.example.widget.PlaybackControlWidgetProvider
import com.example.widget.StageLyricsWidgetProvider
import com.example.widget.VinylWidgetProvider
import com.example.widget.WidgetArtworkPosition
import com.example.widget.WidgetInstanceConfig
import com.example.widget.WidgetInstanceConfigStore
import com.example.widget.WidgetInstanceCoverStyle
import com.example.widget.WidgetInstanceThemeColor
import com.example.widget.WidgetKind
import com.example.widget.WidgetSecondLineMode
import com.example.widget.WidgetSizeTemplate
import com.example.widget.WidgetSizeTier
import com.example.widget.classifyWidgetSizeTier
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class PdfAcceptanceTest {

    private data class TrackSpec(
        val id: String,
        val title: String,
        val artist: String,
        val album: String,
        val durationSec: Long
    )

    private fun wordOnlyPrefs(): DisplayPreferences {
        val configs = LyricSourceConfig.defaults().map { cfg ->
            if (cfg.provider == LyricsProviderFilter.LRCLIB) {
                cfg.copy(enabled = false, wordByWordEnabled = false)
            } else {
                cfg
            }
        }
        return DisplayPreferences(
            preferWordByWordLyrics = true,
            sourceConfigs = configs
        )
    }

    @Test
    fun unitChecks_ttmlLineReject_perTokenOpenCC_noFakeSyllables() {
        // 1. Line TTML must be rejected when word timing is required
        val lineTtml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" itunes:timing="Line">
              <body><div>
                <p begin="00:01.000" end="00:04.000">這是一行逐行歌詞</p>
                <p begin="00:04.500" end="00:08.000">不可以假裝成逐字</p>
              </div></body>
            </tt>
        """.trimIndent()
        val timingAttr = LyricifyFormatDecoders.extractTtmlTimingAttribute(lineTtml)
        assertEquals("line", timingAttr.lowercase())
        val lineEntries = LyricifyFormatDecoders.parseTtmlDocumentEntries(lineTtml)
        assertTrue("Line TTML must produce 0 word syllables", lineEntries.all { it.syllables.isEmpty() })

        // 2. Prefix-independent lrc:timing="Word" parsing with tail spaces + x-bg separation
        val lrcTimingWordTtml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:lrc="http://lrc.red/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" lrc:timing="Word" xml:lang="zh-Hant">
              <head><metadata><transliterations><p>pinyin should be ignored</p></transliterations></metadata></head>
              <body><div>
                <p begin="21.436" end="30.079">
                  <span begin="21.436" end="24.063">三番故里</span>
                  <span begin="24.745" end="26.673">窗外雨滴打破</span>
                  <span begin="26.673" end="28.472">細碎的</span>
                  <span begin="28.472" end="29.100">玻</span>
                  <span begin="29.100" end="30.079">璃</span>
                  <span ttm:role="x-bg" begin="28.000" end="30.000">和聲</span>
                </p>
              </div></body>
            </tt>
        """.trimIndent()
        assertEquals("word", LyricifyFormatDecoders.extractTtmlTimingAttribute(lrcTimingWordTtml).lowercase())
        val wordEntries = LyricifyFormatDecoders.parseTtmlDocumentEntries(lrcTimingWordTtml)
        assertEquals(1, wordEntries.size)
        val first = wordEntries.first()
        assertEquals(21436L, first.startMs)
        assertEquals(30079L, first.explicitEndMs)
        assertEquals(5, first.syllables.size)
        assertFalse("Background vocals must not bleed into main text", first.text.contains("和聲"))
        assertTrue("Background vocals preserved separately", first.backgroundText?.contains("和聲") == true)

        // 3. Per-token OpenCC conversion preserves exact token boundaries & timestamps
        val simpTtml = """
            <tt xmlns="http://www.w3.org/ns/ttml" lrc:timing="Word" xmlns:lrc="http://lrc.red/ttml">
              <body><div>
                <p begin="1.000" end="3.000">
                  <span begin="1.000" end="1.500">这</span>
                  <span begin="1.500" end="2.000">爱</span>
                  <span begin="2.000" end="3.000">错过</span>
                </p>
              </div></body>
            </tt>
        """.trimIndent()
        val simpParsed = LyricifyFormatDecoders.parseTtmlDocumentEntries(simpTtml).first()
        val convertedTokens = simpParsed.syllables.map { syl ->
            syl.copy(text = ChineseConverter.convert(syl.text, ChineseConversionMode.TRADITIONAL))
        }
        assertEquals(simpParsed.syllables.size, convertedTokens.size)
        convertedTokens.forEachIndexed { idx, tok ->
            assertEquals(simpParsed.syllables[idx].startMs, tok.startMs)
            assertEquals(simpParsed.syllables[idx].endMs, tok.endMs)
        }
        assertEquals("這愛錯過", convertedTokens.joinToString("") { it.text })

        // 4. Plain line-synced LRC produces zero fake word syllables
        val plainLrc = "[00:10.00]沒有逐字時間軸\n[00:15.00]必須維持整行高亮"
        val doc = LyricsParser.parse(plainLrc)
        assertFalse("Line-synced doc must not claim word timing", doc.hasWordTiming)
        assertTrue("Line-synced doc must have zero fake syllables", doc.lines.all { it.syllables.isEmpty() })
    }

    @Test
    fun unitChecks_englishWordSpacing_duplicateTranslation_kugouRemoved_securityHardening() {
        // 1. TWICE〈The Feels〉: preserve inter-word spaces and keep multi-syllable "feel"+"s" attached
        val theFeelsTtml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:lrc="http://lrc.red/ttml" lrc:timing="Word">
              <body><div>
                <p begin="10.000" end="13.500">
                  <span begin="10.000" end="10.300">I</span> <span begin="10.300" end="10.700">know</span> <span begin="10.700" end="11.000">you</span> <span begin="11.000" end="11.400">get</span> <span begin="11.400" end="11.800">the</span> <span begin="11.800" end="12.600">feel</span><span begin="12.600" end="13.500">s</span>
                </p>
              </div></body>
            </tt>
        """.trimIndent()
        val feelsLine = LyricifyFormatDecoders.parseTtmlDocumentEntries(theFeelsTtml).first()
        val rebuilt = buildString {
            feelsLine.syllables.forEachIndexed { idx, syl ->
                append(syl.text)
                if (syl.spaceAfter && idx < feelsLine.syllables.lastIndex) append(' ')
            }
        }
        assertEquals("I know you get the feels", rebuilt)
        val feelToken = feelsLine.syllables.first { it.text == "feel" }
        assertFalse("'feel' must not have spaceAfter before 's'", feelToken.spaceAfter)

        // 2. HWASA〈Good Goodbye〉: redundant same-text translation must be rejected
        assertTrue(
            "Same English text with different spacing must be rejected as redundant translation",
            com.example.data.model.isRedundantTranslation(
                original = "Yougotit,yougotit,yeah",
                translation = "You got it, you got it, yeah"
            )
        )
        assertFalse(
            "Real Chinese translation must be kept",
            com.example.data.model.isRedundantTranslation(
                original = "You got it, you got it, yeah",
                translation = "你懂的，沒錯"
            )
        )

        // 3. KuGou must be completely removed from providers and default configs
        assertTrue(
            "KuGou must not exist in LyricsProviderFilter",
            LyricsProviderFilter.entries.none { it.name.contains("KUGOU", ignoreCase = true) || it.label.contains("酷狗") }
        )
        assertTrue(
            "KuGou must not exist in LyricSourceConfig defaults",
            LyricSourceConfig.defaults().none { it.provider.name.contains("KUGOU", ignoreCase = true) }
        )

        // 4. Backup rules exclude datastore & sharedpref; Manifest exports LyricsNotificationListenerService
        val projectDir = java.io.File(System.getProperty("user.dir") ?: ".")
        val appDir = if (java.io.File(projectDir, "src/main/AndroidManifest.xml").exists()) {
            projectDir
        } else {
            java.io.File(projectDir, "app")
        }
        val manifestText = java.io.File(appDir, "src/main/AndroidManifest.xml").readText()
        assertTrue(
            "LyricsNotificationListenerService must declare android:exported=\"true\"",
            manifestText.contains("LyricsNotificationListenerService") &&
                Regex("""LyricsNotificationListenerService[\s\S]{0,200}android:exported="true"""").containsMatchIn(manifestText)
        )
        val backupXml = java.io.File(appDir, "src/main/res/xml/backup_rules.xml").readText()
        assertTrue("backup_rules.xml must exclude datastore", backupXml.contains("datastore"))
        assertTrue("backup_rules.xml must exclude sharedpref", backupXml.contains("sharedpref"))
        val extractXml = java.io.File(appDir, "src/main/res/xml/data_extraction_rules.xml").readText()
        assertTrue("data_extraction_rules.xml must exclude datastore", extractXml.contains("datastore"))
        assertTrue("data_extraction_rules.xml must exclude sharedpref", extractXml.contains("sharedpref"))
    }


    @Test
    fun liveAcceptance_all7Tracks_andZeroLrclibWhenDisabled() = runBlocking {
        val prefs = wordOnlyPrefs()
        assertFalse("LRCLIB must be disabled in prefs", prefs.lineSourcesEnabled)

        val tracks = listOf(
            TrackSpec("T1", "在這座城市遺失了你", "告五人", "運氣來得若有似無", 357L),
            TrackSpec("T2", "帶你飛", "告五人", "", 232L),
            TrackSpec("T3", "你所到之處（就下雨）", "告五人", "", 240L),
            TrackSpec("T4", "一念之間", "告五人", "", 288L),
            TrackSpec("T5", "在這裡等你", "告五人", "在這裡等你", 286L),
            TrackSpec("T6", "如果沒有那麼多如果", "PA PUN BAND", "", 0L),
            TrackSpec("T7a", "愛情的大壞蛋", "美秀集團", "", 0L),
            TrackSpec("T7b", "我沒有用，沒辦法給你想要的生活", "PA PUN BAND", "", 0L),
            TrackSpec("T8", "Gee", "Girls' Generation", "Gee", 201L)
        )

        println("===== PDF ACCEPTANCE LIVE REPORT START =====")
        for (t in tracks) {
            val durMs = t.durationSec * 1000L

            // Check BiniLyrics directly for T1–T4
            if (t.id in setOf("T1", "T2", "T3", "T4")) {
                val bini = BiniLyricsProvider.findBestForMediaWithLog(
                    title = t.title,
                    artist = t.artist,
                    album = t.album,
                    durationMs = durMs,
                    allowWordByWord = true,
                    requireWordTiming = true
                )
                val log = bini.log
                println("DIRECT_BINI|${t.id}|q=${log.query}|http=${log.httpStatus}|count=${log.resultCount}|sel=${log.selectedTitle}|timing=${log.timingType}|lines=${log.lineCount}|words=${log.wordCount}|acc=${log.accepted}|reason=${log.reason}")
                if (t.id == "T1" && bini.lyrics != null) {
                    val parsed = LyricsParser.parse(bini.lyrics.rawLyrics)
                    val firstLine = parsed.lines.firstOrNull { !it.isInstrumental }
                    println("T1_FIRST_LINE|lines=${parsed.lines.size}|firstStart=${firstLine?.startMs}|firstEnd=${firstLine?.endMs}|firstText=${firstLine?.text}|firstWords=${firstLine?.syllables?.size}")
                }
                if (t.id == "T3" && bini.lyrics != null) {
                    val parsed = LyricsParser.parse(bini.lyrics.rawLyrics)
                    val firstLine = parsed.lines.firstOrNull { !it.isInstrumental }
                    println("T3_FIRST_LINE|lines=${parsed.lines.size}|firstStart=${firstLine?.startMs}|firstEnd=${firstLine?.endMs}|firstText=${firstLine?.text}")
                }
            }

            // Full autoFetch pipeline with line sources disabled
            val outcome = MultiSourceLyricsProvider.autoFetchBestForMediaWithLogs(
                title = t.title,
                artist = t.artist,
                durationMs = durMs,
                prefs = prefs,
                album = t.album
            )
            val chosen = outcome.lyrics
            val chosenParsed = chosen?.let { LyricsParser.parse(it.rawLyrics) }
            val chosenLineCount = chosenParsed?.lines?.size ?: 0
            val chosenWordCount = chosenParsed?.lines?.sumOf { it.syllables.size } ?: 0
            println("AUTO_RESULT|${t.id}|${t.title}|${t.artist}|chosen=${chosen?.sourceLabel ?: "NONE"}|hasWord=${chosen?.hasWordTiming ?: false}|lines=$chosenLineCount|words=$chosenWordCount")

            outcome.logs.forEach { lg ->
                println("  LOG|${t.id}|src=${lg.source}|q=${lg.query}|http=${lg.httpStatus}|cnt=${lg.resultCount}|sel=${lg.selectedTitle}|timing=${lg.timingType}|lines=${lg.lineCount}|words=${lg.wordCount}|acc=${lg.accepted}|reason=${lg.reason}")
                assertFalse(
                    "LRCLIB / api.lrc.cx MUST NEVER be queried when lineSourcesEnabled == false (saw ${lg.source})",
                    lg.source.contains("lrclib", ignoreCase = true) || lg.query.contains("lrc.cx", ignoreCase = true)
                )
            }

            // T5 specific assertions: BetterLyrics TTML or QQ QRC must succeed
            if (t.id == "T5") {
                val blTtml = BetterLyricsProvider.fetchTtmlWithDiagnostics(t.title, t.artist, t.album, durMs)
                val blQq = BetterLyricsProvider.fetchQqQrcWithDiagnostics(t.title, t.artist, t.album, durMs)
                println("T5_BL_TTML|http=${blTtml.diagnostic.httpStatus}|words=${blTtml.diagnostic.syllableCount}|reason=${blTtml.diagnostic.reason}")
                println("T5_BL_QQ|http=${blQq.diagnostic.httpStatus}|words=${blQq.diagnostic.syllableCount}|reason=${blQq.diagnostic.reason}")
                assertTrue("T5 must match at least one of BetterLyrics TTML or QQ QRC", blTtml.lyrics != null || blQq.lyrics != null)
            }

            // T1 assertion
            if (t.id == "T1") {
                assertNotNull("T1 must return BiniLyrics word-synced lyrics", chosen)
                assertTrue("T1 must be word-timed", chosen!!.hasWordTiming)
            }

            // T6 assertion: never return fake word lyrics from Line TTML
            if (t.id == "T6" && chosen != null) {
                assertTrue("T6 accepted result must genuinely be word-timed", chosen.hasWordTiming && chosenWordCount > 0)
            }
        }
        println("===== PDF ACCEPTANCE LIVE REPORT END =====")
    }

    @Test
    fun strictLineTiming_neverJumpsEarlyBeforeWordOrInstrumentalEndMs() {
        val wordLines = listOf(
            LyricLine(
                startMs = 1000L,
                endMs = 5000L,
                text = "在這座城市遺失了你",
                syllables = listOf(
                    LyricSyllable("在這座", 1000L, 2800L),
                    LyricSyllable("城市遺失了你", 2800L, 5200L)
                )
            ),
            LyricLine(
                startMs = 4800L, // overlaps line 0's final syllable endMs (5200ms)
                endMs = 8200L,
                text = "而我還停留在原地",
                syllables = listOf(
                    LyricSyllable("而我還停留在原地", 4800L, 8200L)
                )
            )
        )
        assertEquals(5200L, LyricsEngine.effectiveLineEndMs(wordLines[0]))
        // Even after line 1's startMs (4800), must hold line 0 until 5200ms!
        assertEquals(0, LyricsEngine.resolveLineIndex(wordLines, 4900L, currentIndex = 0))
        assertEquals(0, LyricsEngine.resolveLineIndex(wordLines, 5199L, currentIndex = 0))
        assertEquals(1, LyricsEngine.resolveLineIndex(wordLines, 5200L, currentIndex = 0))

        // Instrumental interlude ♪ must also hold until its full endMs (21000ms)
        val instrumentalLines = listOf(
            LyricLine(startMs = 0L, endMs = 21000L, text = "♪"),
            LyricLine(startMs = 20400L, endMs = 25000L, text = "第一句歌詞")
        )
        assertEquals(0, LyricsEngine.resolveLineIndex(instrumentalLines, 20500L, currentIndex = 0))
        assertEquals(0, LyricsEngine.resolveLineIndex(instrumentalLines, 20999L, currentIndex = 0))
        assertEquals(1, LyricsEngine.resolveLineIndex(instrumentalLines, 21000L, currentIndex = 0))
    }

    @Test
    fun translationFilter_rejectsRomanization_andTtmlPicksChineseOnly() {
        // Romanization / pronunciation MUST be rejected as translation
        assertTrue(isRedundantTranslation("빵야", "Bbang-ya", targetLangCode = "zh-TW"))
        assertTrue(isRedundantTranslation("안녕하세요", "An-nyeong-ha-se-yo", targetLangCode = "zh-TW"))
        assertTrue(isRedundantTranslation("ありがとう", "Arigatou", targetLangCode = "zh-TW"))

        // Real Traditional Chinese translations MUST be accepted
        assertFalse(isRedundantTranslation("빵야", "砰呀", targetLangCode = "zh-TW"))
        assertFalse(isRedundantTranslation("안녕하세요", "你好", targetLangCode = "zh-TW"))

        // TTML containing romanization + zh-Hans + zh-Hant must strictly pick zh-Hant
        val multiLangTtml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" itunes:timing="Word">
              <head>
                <metadata>
                  <iTunesMetadata>
                    <translations>
                      <translation type="subtitle" xml:lang="ko-Latn">
                        <text for="L1">Bbang-ya</text>
                      </translation>
                      <translation type="subtitle" xml:lang="zh-Hans">
                        <text for="L1">砰呀简体</text>
                      </translation>
                      <translation type="subtitle" xml:lang="zh-Hant">
                        <text for="L1">砰呀繁體</text>
                      </translation>
                    </translations>
                  </iTunesMetadata>
                </metadata>
              </head>
              <body><div>
                <p begin="00:01.000" end="00:03.000" itunes:key="L1"><span begin="00:01.000" end="00:03.000">빵야</span></p>
              </div></body>
            </tt>
        """.trimIndent()
        val parsed = LyricifyFormatDecoders.parseTtmlDocumentEntries(multiLangTtml)
        assertEquals(1, parsed.size)
        assertEquals("砰呀繁體", parsed[0].translation)

        // TTML containing ONLY ko-Latn romanization must NOT expose it as translation
        val romanOnlyTtml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" itunes:timing="Word">
              <head>
                <metadata>
                  <iTunesMetadata>
                    <translations>
                      <translation type="subtitle" xml:lang="ko-Latn">
                        <text for="L1">Bbang-ya</text>
                      </translation>
                    </translations>
                  </iTunesMetadata>
                </metadata>
              </head>
              <body><div>
                <p begin="00:01.000" end="00:03.000" itunes:key="L1"><span begin="00:01.000" end="00:03.000">빵야</span></p>
              </div></body>
            </tt>
        """.trimIndent()
        val romanParsed = LyricifyFormatDecoders.parseTtmlDocumentEntries(romanOnlyTtml)
        assertEquals(1, romanParsed.size)
        assertNull("Romanization-only TTML translation must not leak into translation field", romanParsed[0].translation)
    }

    @Test
    fun perInstanceWidgetConfig_isIndependentAndCleanedUpOnDelete() {
        val context = RuntimeEnvironment.getApplication()
        val idA = 9001
        val idB = 9002

        val cfgA = WidgetInstanceConfig(
            showLyrics = true,
            showRefreshButton = true,
            showTranslation = true,
            themeColor = WidgetInstanceThemeColor.PINK_YELLOW,
            coverStyle = WidgetInstanceCoverStyle.VINYL
        )
        val cfgB = WidgetInstanceConfig(
            showLyrics = false,
            showRefreshButton = false,
            showTranslation = false,
            themeColor = WidgetInstanceThemeColor.LIGHT,
            coverStyle = WidgetInstanceCoverStyle.IMAGE
        )

        WidgetInstanceConfigStore.save(context, idA, cfgA)
        WidgetInstanceConfigStore.save(context, idB, cfgB)

        assertTrue(WidgetInstanceConfigStore.hasSaved(context, idA))
        assertTrue(WidgetInstanceConfigStore.hasSaved(context, idB))
        assertEquals(cfgA, WidgetInstanceConfigStore.get(context, idA))
        assertEquals(cfgB, WidgetInstanceConfigStore.get(context, idB))

        // Deleting widget A must not affect widget B
        WidgetInstanceConfigStore.delete(context, idA)
        assertFalse(WidgetInstanceConfigStore.hasSaved(context, idA))
        assertTrue(WidgetInstanceConfigStore.hasSaved(context, idB))
        assertEquals(cfgB, WidgetInstanceConfigStore.get(context, idB))

        WidgetInstanceConfigStore.delete(context, idB)
    }

    @Test
    fun newFixes_coverOnlyFromNotification_liveNotifCreditFilter_marquee3StateFade_sourceStateClear_artistAliases() {
        val context = RuntimeEnvironment.getApplication()

        // 1. Artist aliases: Girls' Generation <-> 少女時代 <-> 소녀시대 <-> SNSD
        val ggAliases = MultiSourceLyricsProvider.artistSearchVariants("Girls' Generation")
        assertTrue("Expected 少女時代 alias", ggAliases.any { it.contains("少女時代") })
        assertTrue("Expected 소녀시대 alias", ggAliases.any { it.contains("소녀시대") })
        assertTrue("Expected SNSD alias", ggAliases.any { it.equals("SNSD", ignoreCase = true) })
        val zhAliases = MultiSourceLyricsProvider.artistSearchVariants("少女時代")
        assertTrue("Reverse lookup must include Girls' Generation", zhAliases.any { it.equals("Girls' Generation", ignoreCase = true) })

        // 2. CoverArtFetcher strictly uses notification/Spotify art — returns null when absent (zero online search)
        val noArt = CoverArtFetcher.loadCoverArtBlocking(
            context = context,
            title = "Gee_NoNotifCover_Test",
            artist = "Girls' Generation",
            embeddedBitmap = null,
            artUriString = null
        )
        assertNull("CoverArtFetcher must return null without notification/Spotify cover", noArt)

        // 3. LiveLyricsNotificationManager: "歌名 - 歌手" header + credit metadata filtered out of lyric body
        val creditDoc = LyricsDocument(
            title = "在這座城市遺失了你",
            artist = "告五人",
            lines = listOf(
                LyricLine(startMs = 0L, endMs = 4000L, text = "詞：潘雲安"),
                LyricLine(startMs = 21436L, endMs = 30079L, text = "三番故里 窗外雨滴打破細碎的玻璃")
            )
        )
        val stateAtCredit = LyricsPlaybackState(
            document = creditDoc,
            currentLineIndex = 0,
            positionMs = 1500L,
            isPlaying = true
        )
        assertEquals("在這座城市遺失了你 - 告五人", LiveLyricsNotificationManager.formatTrackHeader(stateAtCredit))
        assertEquals("♪", LiveLyricsNotificationManager.resolveSystemScrollText(stateAtCredit))

        val stateAtLyric = stateAtCredit.copy(currentLineIndex = 1, positionMs = 22000L)
        assertEquals("三番故里 窗外雨滴打破細碎的玻璃", LiveLyricsNotificationManager.resolveSystemScrollText(stateAtLyric))

        // 3b. Compound credit line ("詞/曲：潘雲安") & lyric-document duration fallback
        val compoundCreditDoc = LyricsDocument(
            title = "在這座城市遺失了你",
            artist = "告五人",
            durationMs = 0L,
            lines = listOf(
                LyricLine(startMs = 0L, endMs = 4000L, text = "詞/曲：潘雲安"),
                LyricLine(startMs = 21436L, endMs = 30079L, text = "三番故里 窗外雨滴打破細碎的玻璃")
            )
        )
        val stateAtCompoundCredit = LyricsPlaybackState(
            document = compoundCreditDoc,
            currentLineIndex = 0,
            positionMs = 1500L,
            isPlaying = true
        )
        assertEquals("♪", LiveLyricsNotificationManager.resolveSystemScrollText(stateAtCompoundCredit))
        assertEquals(30079L, LiveLyricsNotificationManager.resolveEffectiveDurationMs(stateAtCompoundCredit))

        // 4. Exact marquee edge fade rule:
        //    no overflow -> (false, false)
        //    start -> (false, true)
        //    middle -> (true, true)
        //    end -> (true, false) [head fades, tail crisp & unclipped!]
        assertEquals(false to false, computeMarqueeEdgeFade(isOverflowing = false, offsetPx = 0f, maxScrollPx = 0f))
        assertEquals(false to true, computeMarqueeEdgeFade(isOverflowing = true, offsetPx = 0f, maxScrollPx = 200f))
        assertEquals(true to true, computeMarqueeEdgeFade(isOverflowing = true, offsetPx = 95f, maxScrollPx = 200f))
        assertEquals(true to false, computeMarqueeEdgeFade(isOverflowing = true, offsetPx = 200f, maxScrollPx = 200f))

        // 5. All 4 PiP modes have distinct, valid Android PiP aspect ratios within [0.4184, 2.39]
        val ratios = PipStyleMode.entries.map { it.ratioWidth.toFloat() / it.ratioHeight.toFloat() }
        assertEquals("All 4 PiP modes must have distinct aspect ratios", 4, ratios.toSet().size)
        ratios.forEach { r ->
            assertTrue("PiP ratio $r must be within Android bounds [0.4184, 2.39]", r in 0.4184f..2.39f)
        }
        assertEquals(2.39f, PipStyleMode.ULTRA_WIDE_BAR.ratioWidth.toFloat() / PipStyleMode.ULTRA_WIDE_BAR.ratioHeight.toFloat(), 0.001f)
        assertTrue(
            "FULL_LYRICS_CARD must be vertical portrait card",
            PipStyleMode.FULL_LYRICS_CARD.ratioWidth < PipStyleMode.FULL_LYRICS_CARD.ratioHeight
        )
        assertEquals(PipStyleMode.ULTRA_WIDE_BAR, PipStyleMode.fromStoredName("ULTRA_WIDE_BAR"))
        assertEquals(PipStyleMode.COMPACT_CARD, PipStyleMode.fromStoredName("FLOATING_BAR"))
        assertEquals(PipStyleMode.COMPACT_CARD, PipStyleMode.fromStoredName(null))

        // 6. All 5 redesigned desktop widget size tiers classify cleanly
        assertEquals(WidgetSizeTier.BAR_2X1, classifyWidgetSizeTier(140, 56))
        assertEquals(WidgetSizeTier.BAR_4X1, classifyWidgetSizeTier(300, 64))
        assertEquals(WidgetSizeTier.SQUARE_2X2, classifyWidgetSizeTier(150, 140))
        assertEquals(WidgetSizeTier.STANDARD_4X2, classifyWidgetSizeTier(300, 140))
        assertEquals(WidgetSizeTier.STAGE_4X4, classifyWidgetSizeTier(310, 290))

        // 7. Track-change state clear resets logs & matched candidates cleanly
        MultiSourceLyricsProvider.clearCurrentTrackFetchState()
        assertTrue(MultiSourceLyricsProvider.lastFetchLogs.value.isEmpty())
        assertTrue(MultiSourceLyricsProvider.matchedSourceCandidates.value.isEmpty())
    }

    @Test
    fun v13Upgrade_coverFallback_pip4ModesWith239_rhythmEngine_4Widgets14ConfigsNoGear() {
        val context = RuntimeEnvironment.getApplication()

        // 1. Neutral deep misty gray fallback when cover art is null (low saturation, NOT rainbow pink/orange)
        val fallbackColors = extractCoverAccentColors(null)
        assertTrue("Fallback palette must contain at least 3 tones", fallbackColors.size >= 3)
        fallbackColors.forEach { c ->
            val maxC = maxOf(c.red, c.green, c.blue)
            val minC = minOf(c.red, c.green, c.blue)
            val sat = if (maxC > 0f) (maxC - minC) / maxC else 0f
            assertTrue("No-cover fallback color $c must stay low-saturation neutral gray-blue (sat=$sat)", sat < 0.35f)
            assertTrue("No-cover fallback color $c must be dark misty gray (maxC=$maxC)", maxC <= 0.40f)
        }

        // 2. DisplayPreferences defaults for 4 PiP modes (2.39:1 ULTRA_WIDE_BAR included, FLOATING_BAR removed)
        val defaults = DisplayPreferences()
        assertEquals(PipStyleMode.COMPACT_CARD, defaults.pipStyleMode)
        assertEquals(108f, defaults.pipCoverSizeDp, 0.01f)
        assertTrue("pipShowTitle must default to true", defaults.pipShowTitle)
        assertTrue("pipShowCover must default to true", defaults.pipShowCover)
        assertEquals(RhythmSourceMode.AUTO, defaults.rhythmSourceMode)
        assertEquals(5, RhythmSourceMode.entries.size)
        assertEquals(
            setOf("ULTRA_WIDE_BAR", "COMPACT_CARD", "VINYL_CARD", "FULL_LYRICS_CARD"),
            PipStyleMode.entries.map { it.name }.toSet()
        )
        assertEquals(PipStyleMode.COMPACT_CARD, PipStyleMode.fromStoredName("FLOATING_BAR"))

        // 3. All 14 WidgetInstanceConfig fields (including showTitle) persist independently per appWidgetId
        val id101 = 101
        val id202 = 202
        val cfg101 = WidgetInstanceConfig(
            showLyrics = true,
            showTitle = false,
            showRefreshButton = false,
            showTranslation = true,
            showPlaybackControls = false,
            themeColor = WidgetInstanceThemeColor.COVER,
            coverStyle = WidgetInstanceCoverStyle.VINYL,
            fontSizeSp = 21f,
            textAlign = WidgetTextAlign.CENTER,
            secondLineMode = WidgetSecondLineMode.TRANSLATION,
            vinylSizeDp = 118f,
            artworkPosition = WidgetArtworkPosition.LEFT,
            bgDimOpacity = 0.24f,
            cornerRadiusDp = 28f
        )
        val cfg202 = WidgetInstanceConfig(
            showLyrics = false,
            showTitle = true,
            showRefreshButton = true,
            showTranslation = false,
            showPlaybackControls = true,
            themeColor = WidgetInstanceThemeColor.DARK,
            coverStyle = WidgetInstanceCoverStyle.IMAGE,
            fontSizeSp = 15f,
            textAlign = WidgetTextAlign.RIGHT,
            secondLineMode = WidgetSecondLineMode.NONE,
            vinylSizeDp = 76f,
            artworkPosition = WidgetArtworkPosition.RIGHT,
            bgDimOpacity = 0.50f,
            cornerRadiusDp = 12f
        )
        WidgetInstanceConfigStore.save(context, id101, cfg101)
        WidgetInstanceConfigStore.save(context, id202, cfg202)
        assertEquals(cfg101, WidgetInstanceConfigStore.get(context, id101))
        assertEquals(cfg202, WidgetInstanceConfigStore.get(context, id202))
        WidgetInstanceConfigStore.delete(context, id101)
        assertFalse(WidgetInstanceConfigStore.hasSaved(context, id101))
        assertEquals(cfg202, WidgetInstanceConfigStore.get(context, id202))
        WidgetInstanceConfigStore.delete(context, id202)

        // 4. 4x1 (PURE_LYRICS) defaults: playback controls hidden & artwork placed on LEFT
        assertFalse(LyricsAppWidgetProvider.defaultShowControlsForKind(WidgetKind.PURE_LYRICS))
        assertTrue(LyricsAppWidgetProvider.defaultShowControlsForKind(WidgetKind.VINYL_LYRICS))
        assertTrue(LyricsAppWidgetProvider.defaultShowControlsForKind(WidgetKind.PLAYBACK_STATUS))
        assertTrue(LyricsAppWidgetProvider.defaultShowControlsForKind(WidgetKind.LARGE_STAGE))
        assertEquals(
            WidgetArtworkPosition.LEFT,
            LyricsAppWidgetProvider.defaultArtworkPositionForKind(WidgetKind.PURE_LYRICS)
        )

        // 5. All 4 independent desktop widget providers & templates + ZERO gear icons in any widget layout XML
        assertEquals(4, LyricsAppWidgetProvider.ALL_PROVIDERS.size)
        assertEquals(4, WidgetSizeTemplate.entries.size)
        assertEquals(
            setOf(
                VinylWidgetProvider::class.java,
                LyricsAppWidgetProvider::class.java,
                PlaybackControlWidgetProvider::class.java,
                StageLyricsWidgetProvider::class.java
            ),
            LyricsAppWidgetProvider.ALL_PROVIDERS.toSet()
        )
        val projectDir = java.io.File(System.getProperty("user.dir") ?: ".")
        val appDir = if (java.io.File(projectDir, "src/main/AndroidManifest.xml").exists()) {
            projectDir
        } else {
            java.io.File(projectDir, "app")
        }
        val manifestText = java.io.File(appDir, "src/main/AndroidManifest.xml").readText()
        assertTrue(manifestText.contains("StageLyricsWidgetProvider"))
        assertTrue(manifestText.contains("@xml/lyrics_widget_stage_info"))
        assertTrue(java.io.File(appDir, "src/main/res/xml/lyrics_widget_stage_info.xml").exists())

        listOf(
            "widget_tier_bar.xml",
            "widget_tier_square.xml",
            "widget_tier_standard.xml",
            "widget_tier_stage.xml",
            "widget_tier_playback.xml"
        ).forEach { fileName ->
            val xml = java.io.File(appDir, "src/main/res/layout/$fileName").readText()
            assertFalse("$fileName must NOT contain widget_btn_settings gear button", xml.contains("widget_btn_settings"))
            assertFalse("$fileName must NOT reference ic_widget_settings", xml.contains("ic_widget_settings"))
            assertTrue("$fileName must define widget_artwork_left", xml.contains("widget_artwork_left"))
            assertTrue("$fileName must define widget_artwork", xml.contains("android:id=\"@+id/widget_artwork\""))
        }

        // 6. Rhythm output device detection returns valid non-empty label & positive gain without throwing
        val detector = AudioBeatPulseDetector(context)
        val (deviceLabel, deviceGain) = detector.detectOutputDeviceLabel()
        assertTrue("Output device label must be non-empty", deviceLabel.isNotBlank())
        assertTrue("Output device gain must be positive", deviceGain > 0f)
    }

    @Test
    fun v14_threeFrostedBackgroundModes_tier4x1Defaults_andCleanup() {
        // 1. StageBackgroundStyle has 3 modes + legacy migration (APPLE_MESH -> APPLE_MUSIC, PEAR_WALL -> RHYTHM_PULSE)
        assertEquals(
            listOf(
                StageBackgroundStyle.APPLE_MUSIC,
                StageBackgroundStyle.COVER_BLUR,
                StageBackgroundStyle.RHYTHM_PULSE
            ),
            StageBackgroundStyle.entries
        )
        assertEquals(StageBackgroundStyle.APPLE_MUSIC, StageBackgroundStyle.fromStoredName("APPLE_MESH"))
        assertEquals(StageBackgroundStyle.RHYTHM_PULSE, StageBackgroundStyle.fromStoredName("PEAR_WALL"))
        assertEquals(StageBackgroundStyle.COVER_BLUR, StageBackgroundStyle.fromStoredName("COVER_BLUR"))
        assertEquals(StageBackgroundStyle.APPLE_MUSIC, StageBackgroundStyle.fromStoredName(null))

        // 2. Stage & PiP background styles are independent preferences
        val prefs = DisplayPreferences(
            stageBackgroundStyle = StageBackgroundStyle.COVER_BLUR,
            pipBackgroundStyle = StageBackgroundStyle.RHYTHM_PULSE
        )
        assertEquals(StageBackgroundStyle.COVER_BLUR, prefs.stageBackgroundStyle)
        assertEquals(StageBackgroundStyle.RHYTHM_PULSE, prefs.pipBackgroundStyle)
        assertNotEquals(prefs.stageBackgroundStyle, prefs.pipBackgroundStyle)

        // 3. Frosted-matte cover palette extraction keeps saturation soft even for neon covers; null stays misty gray
        val neonRed = android.graphics.Bitmap.createBitmap(16, 16, android.graphics.Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.rgb(255, 0, 20))
        }
        val frostedColors = com.example.ui.components.extractCoverAccentColors(neonRed)
        assertEquals(5, frostedColors.size)
        val hsv = FloatArray(3)
        frostedColors.forEach { c ->
            android.graphics.Color.colorToHSV(
                android.graphics.Color.rgb((c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt()),
                hsv
            )
            assertTrue("Frosted palette saturation must stay soft (<= 0.55), got ${hsv[1]}", hsv[1] <= 0.55f)
        }
        val nullColors = com.example.ui.components.extractCoverAccentColors(null)
        assertEquals(5, nullColors.size)
        nullColors.forEach { c ->
            android.graphics.Color.colorToHSV(
                android.graphics.Color.rgb((c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt()),
                hsv
            )
            assertTrue("No-cover fallback must stay neutral misty gray (sat <= 0.30), got ${hsv[1]}", hsv[1] <= 0.30f)
        }
        neonRed.recycle()

        // 4. Tier-based 4x1 & 2x1 defaults apply to ALL widget kinds (even VINYL_LYRICS / PLAYBACK_STATUS / LARGE_STAGE resized to 4x1)
        WidgetKind.entries.forEach { kind ->
            assertFalse(
                "$kind in BAR_4X1 must hide playback controls by default",
                LyricsAppWidgetProvider.defaultShowControlsFor(kind, WidgetSizeTier.BAR_4X1)
            )
            assertFalse(
                "$kind in BAR_2X1 must hide playback controls by default",
                LyricsAppWidgetProvider.defaultShowControlsFor(kind, WidgetSizeTier.BAR_2X1)
            )
            assertEquals(
                "$kind in BAR_4X1 must place artwork LEFT by default",
                WidgetArtworkPosition.LEFT,
                LyricsAppWidgetProvider.defaultArtworkPositionFor(kind, WidgetSizeTier.BAR_4X1)
            )
            assertEquals(
                "$kind in BAR_2X1 must place artwork LEFT by default",
                WidgetArtworkPosition.LEFT,
                LyricsAppWidgetProvider.defaultArtworkPositionFor(kind, WidgetSizeTier.BAR_2X1)
            )
        }
        assertTrue(LyricsAppWidgetProvider.defaultShowControlsFor(WidgetKind.VINYL_LYRICS, WidgetSizeTier.STANDARD_4X2))
        assertEquals(
            WidgetArtworkPosition.RIGHT,
            LyricsAppWidgetProvider.defaultArtworkPositionFor(WidgetKind.VINYL_LYRICS, WidgetSizeTier.STANDARD_4X2)
        )

        // 5. Unused ic_widget_settings.xml drawable must be deleted
        val projectDir = java.io.File(System.getProperty("user.dir") ?: ".")
        val appDir = if (java.io.File(projectDir, "src/main/AndroidManifest.xml").exists()) {
            projectDir
        } else {
            java.io.File(projectDir, "app")
        }
        assertFalse(
            "Unused ic_widget_settings.xml drawable must be removed",
            java.io.File(appDir, "src/main/res/drawable/ic_widget_settings.xml").exists()
        )
    }

    @Test
    fun v15_transportControls_sessionSelection_actionBitmasks_andSeekGrace() {
        // 1. Session selection prioritizes PLAYING > BUFFERING > other external, excluding own package
        val ownPkg = "com.aistudio.lyricpulse.qvkmrx"
        val playingSpotify = com.example.service.LyricsNotificationListenerService.Companion.MediaSessionCandidate(
            packageName = "com.spotify.music",
            playbackState = android.media.session.PlaybackState.STATE_PLAYING
        )
        val bufferingYtm = com.example.service.LyricsNotificationListenerService.Companion.MediaSessionCandidate(
            packageName = "com.google.android.apps.youtube.music",
            playbackState = android.media.session.PlaybackState.STATE_BUFFERING
        )
        val pausedApple = com.example.service.LyricsNotificationListenerService.Companion.MediaSessionCandidate(
            packageName = "com.apple.android.music",
            playbackState = android.media.session.PlaybackState.STATE_PAUSED
        )
        val ownPlaying = com.example.service.LyricsNotificationListenerService.Companion.MediaSessionCandidate(
            packageName = ownPkg,
            playbackState = android.media.session.PlaybackState.STATE_PLAYING
        )

        assertEquals(
            2,
            com.example.service.LyricsNotificationListenerService.selectBestSessionIndex(
                listOf(ownPlaying, bufferingYtm, playingSpotify, pausedApple),
                ownPkg
            )
        )
        assertEquals(
            1,
            com.example.service.LyricsNotificationListenerService.selectBestSessionIndex(
                listOf(ownPlaying, bufferingYtm, pausedApple),
                ownPkg
            )
        )
        assertEquals(
            1,
            com.example.service.LyricsNotificationListenerService.selectBestSessionIndex(
                listOf(ownPlaying, pausedApple),
                ownPkg
            )
        )
        assertEquals(
            -1,
            com.example.service.LyricsNotificationListenerService.selectBestSessionIndex(
                listOf(ownPlaying),
                ownPkg
            )
        )

        // 2. PlaybackState.actions validation rejects null/zero/missing action bits and accepts supported bits
        val cmd = com.example.service.LyricsNotificationListenerService.Companion.TransportCommand.SEEK_TO
        assertFalse(
            com.example.service.LyricsNotificationListenerService.supportsTransportAction(
                null,
                android.media.session.PlaybackState.ACTION_SEEK_TO,
                cmd
            )
        )
        assertFalse(
            com.example.service.LyricsNotificationListenerService.supportsTransportAction(
                android.media.session.PlaybackState.STATE_PLAYING,
                android.media.session.PlaybackState.ACTION_PLAY_PAUSE,
                cmd
            )
        )
        assertTrue(
            com.example.service.LyricsNotificationListenerService.supportsTransportAction(
                android.media.session.PlaybackState.STATE_PLAYING,
                android.media.session.PlaybackState.ACTION_SEEK_TO,
                cmd
            )
        )
        assertTrue(
            com.example.service.LyricsNotificationListenerService.supportsTransportAction(
                android.media.session.PlaybackState.STATE_PLAYING,
                android.media.session.PlaybackState.ACTION_PLAY_PAUSE,
                com.example.service.LyricsNotificationListenerService.Companion.TransportCommand.PLAY_PAUSE
            )
        )
        assertFalse(
            com.example.service.LyricsNotificationListenerService.supportsTransportAction(
                android.media.session.PlaybackState.STATE_PLAYING,
                android.media.session.PlaybackState.ACTION_PLAY,
                com.example.service.LyricsNotificationListenerService.Companion.TransportCommand.PLAY_PAUSE
            )
        )
        assertTrue(
            com.example.service.LyricsNotificationListenerService.supportsTransportAction(
                android.media.session.PlaybackState.STATE_PAUSED,
                android.media.session.PlaybackState.ACTION_PLAY,
                com.example.service.LyricsNotificationListenerService.Companion.TransportCommand.PLAY_PAUSE
            )
        )
        assertFalse(
            com.example.service.LyricsNotificationListenerService.supportsTransportAction(
                android.media.session.PlaybackState.STATE_PLAYING,
                android.media.session.PlaybackState.ACTION_PLAY_PAUSE,
                com.example.service.LyricsNotificationListenerService.Companion.TransportCommand.SKIP_NEXT
            )
        )
        assertTrue(
            com.example.service.LyricsNotificationListenerService.supportsTransportAction(
                android.media.session.PlaybackState.STATE_PLAYING,
                android.media.session.PlaybackState.ACTION_SKIP_TO_NEXT,
                com.example.service.LyricsNotificationListenerService.Companion.TransportCommand.SKIP_NEXT
            )
        )
        assertTrue(
            com.example.service.LyricsNotificationListenerService.supportsTransportAction(
                android.media.session.PlaybackState.STATE_PLAYING,
                android.media.session.PlaybackState.ACTION_SKIP_TO_PREVIOUS,
                com.example.service.LyricsNotificationListenerService.Companion.TransportCommand.SKIP_PREVIOUS
            )
        )

        // 3. LyricsEngine forwards commands to MediaTransportBridge even when syncSource == BUILT_IN
        val app = RuntimeEnvironment.getApplication() as LyricFlowApp
        val engine = app.lyricsEngine
        var toggleCalls = 0
        var prevCalls = 0
        var nextCalls = 0
        val seekTargets = mutableListOf<Long>()
        var bridgeShouldSucceed = true

        val testBridge = object : com.example.engine.MediaTransportBridge {
            override fun togglePlayPause(): Boolean {
                toggleCalls++
                return bridgeShouldSucceed
            }
            override fun skipToPrevious(): Boolean {
                prevCalls++
                return bridgeShouldSucceed
            }
            override fun skipToNext(): Boolean {
                nextCalls++
                return bridgeShouldSucceed
            }
            override fun seekTo(positionMs: Long): Boolean {
                seekTargets.add(positionMs)
                return bridgeShouldSucceed
            }
            override fun activeSessionPackageName(): String = "com.spotify.music"
        }

        val sampleDoc = LyricsDocument(
            id = 42L,
            title = "測試曲目",
            artist = "測試歌手",
            durationMs = 180_000L,
            lines = listOf(
                LyricLine(startMs = 5_000L, endMs = 12_000L, text = "第一句歌詞"),
                LyricLine(startMs = 20_000L, endMs = 30_000L, text = "第二句歌詞"),
                LyricLine(startMs = 65_000L, endMs = 75_000L, text = "第三句歌詞")
            )
        )

        engine.registerMediaTransportBridge(testBridge)
        // Load as BUILT_IN to prove controls are NO LONGER blocked by syncSource == BUILT_IN!
        engine.loadDocument(sampleDoc, autoPlay = false, source = com.example.data.model.SyncSource.BUILT_IN, initialPositionMs = 5_000L)
        assertEquals(com.example.data.model.SyncSource.BUILT_IN, engine.state.value.syncSource)
        assertEquals("com.spotify.music", engine.state.value.controlledSessionPackage)

        engine.togglePlayPause()
        engine.previousTrack()
        engine.nextTrack()
        engine.jumpToLine(2) // startMs = 65_000L

        assertEquals("togglePlayPause must forward to bridge even in BUILT_IN", 1, toggleCalls)
        assertEquals("previousTrack must forward to bridge even in BUILT_IN", 1, prevCalls)
        assertEquals("nextTrack must forward to bridge even in BUILT_IN", 1, nextCalls)
        assertEquals("jumpToLine(2) must forward seekTo(65000) to bridge", listOf(65_000L), seekTargets)
        assertEquals(65_000L, engine.state.value.positionMs)
        assertEquals(2, engine.state.value.currentLineIndex)

        // 4. Seek grace protects against stale Spotify position within 900ms, then commits confirmed position
        engine.onSystemMediaUpdated(
            packageName = "com.spotify.music",
            title = "測試曲目",
            artist = "測試歌手",
            durationMs = 180_000L,
            positionMs = 6_000L,
            isPlaying = true,
            playbackSpeed = 1f
        )
        // Reload document on SYSTEM_MEDIA track and tap line 2 (65_000ms)
        engine.loadDocument(sampleDoc, autoPlay = true, source = com.example.data.model.SyncSource.SYSTEM_MEDIA, initialPositionMs = 6_000L, isFromAutoMediaFetch = true)
        engine.jumpToLine(2)
        assertEquals(65_000L, engine.state.value.positionMs)

        // Stale position (6_500ms) arrives immediately within 900ms grace -> must NOT pull back to 6_500ms!
        engine.onSystemMediaUpdated(
            packageName = "com.spotify.music",
            title = "測試曲目",
            artist = "測試歌手",
            durationMs = 180_000L,
            positionMs = 6_500L,
            isPlaying = true,
            playbackSpeed = 1f
        )
        assertTrue(
            "Stale pre-seek position must be ignored within 900ms seek grace (got ${engine.state.value.positionMs})",
            engine.state.value.positionMs >= 64_500L
        )

        // Confirmed post-seek position (65_200ms) arrives -> must commit cleanly
        engine.onSystemMediaUpdated(
            packageName = "com.spotify.music",
            title = "測試曲目",
            artist = "測試歌手",
            durationMs = 180_000L,
            positionMs = 65_200L,
            isPlaying = true,
            playbackSpeed = 1f
        )
        assertEquals(65_200L, engine.state.value.positionMs)
        assertEquals(2, engine.state.value.currentLineIndex)

        // 5. When bridge returns false, togglePlayPause falls back to local built-in playback cleanly
        bridgeShouldSucceed = false
        engine.loadDocument(sampleDoc, autoPlay = false, source = com.example.data.model.SyncSource.BUILT_IN, initialPositionMs = 10_000L)
        assertFalse(engine.state.value.isPlaying)
        engine.togglePlayPause()
        assertTrue("When bridge returns false, built-in fallback must toggle local isPlaying", engine.state.value.isPlaying)

        // Cleanup bridge
        engine.registerMediaTransportBridge(null)
        assertNull(engine.state.value.controlledSessionPackage)
    }
}

