package com.example.data.local

/**
 * Bundled starter tracks with Intro (前奏), Interlude (間奏), Enhanced LRC word-by-word timing,
 * and dual-line translations so users immediately experience ♪ instrumental breaks,
 * Apple Music iOS Classic backgrounds, cover art notifications, and track switching.
 */
object StarterLyricsCatalog {

    val starterTracks: List<CachedLyricEntity> = listOf(
        CachedLyricEntity(
            title = "星夜霓虹",
            artist = "詞韻示範演出",
            album = "午夜黑膠 Vol.1",
            durationMs = 76_000L,
            source = "內建示範",
            rawLrc = """
                [ti:星夜霓虹]
                [ar:詞韻示範演出]
                [al:午夜黑膠 Vol.1]
                [00:03.60]<00:03.60>當<00:04.05>夜<00:04.50>色<00:04.95>輕<00:05.40>輕<00:05.85>落<00:06.30>在<00:06.75>城<00:07.20>市<00:07.65>窗<00:08.10>邊
                [00:03.60]When midnight softly settles by the city window
                [00:09.20]<00:09.20>耳<00:09.65>機<00:10.10>裡<00:10.55>流<00:11.00>動<00:11.45>著<00:11.90>溫<00:12.35>暖<00:12.80>的<00:13.25>和<00:13.70>弦
                [00:09.20]Warm chords drift gently through the headphones
                [00:15.00]<00:15.00>每<00:15.45>一<00:15.90>句<00:16.35>歌<00:16.80>詞<00:17.25>在<00:17.70>桌<00:18.15>面<00:18.60>輕<00:19.05>輕<00:19.50>亮<00:19.95>起
                [00:15.00]Every single lyric glows softly on your home screen
                [00:21.20]<00:21.20>跟<00:21.70>隨<00:22.20>著<00:22.70>旋<00:23.20>律<00:23.70>穿<00:24.20>越<00:24.70>整<00:25.20>片<00:25.70>星<00:26.20>空
                [00:21.20]Following the melody across the starry sky
                [00:27.40]
                [00:33.20]<00:33.20>即<00:33.65>時<00:34.10>通<00:34.55>知<00:35.00>記<00:35.45>錄<00:35.90>每<00:36.35>一<00:36.80>刻<00:37.25>心<00:37.70>跳
                [00:33.20]Live notifications capture every single heartbeat
                [00:39.00]<00:39.00>子<00:39.50>母<00:40.00>畫<00:40.50>面<00:41.00>陪<00:41.50>伴<00:42.00>你<00:42.50>漫<00:43.00>遊<00:43.50>世<00:44.00>界
                [00:39.00]Picture-in-Picture floats beside you anywhere
                [00:45.40]<00:45.40>風<00:45.95>吹<00:46.50>過<00:47.05>霓<00:47.60>虹<00:48.15>閃<00:48.70>爍<00:49.25>的<00:49.80>街<00:50.35>角
                [00:45.40]The breeze sweeps past neon-lit corners
                [00:51.60]<00:51.60>把<00:52.10>未<00:52.60>完<00:53.10>的<00:53.60>夢<00:54.10>寫<00:54.60>進<00:55.10>下<00:55.60>一<00:56.10>段<00:56.60>副<00:57.10>歌
                [00:51.60]Writing unfinished dreams into the next chorus
                [00:58.50]<00:58.50>無<00:59.05>論<00:59.60>切<01:00.15>換<01:00.70>到<01:01.25>哪<01:01.80>一<01:02.35>個<01:02.90>畫<01:03.45>面
                [00:58.50]No matter which screen you switch to next
                [01:04.80]<01:04.80>旋<01:05.35>律<01:05.90>與<01:06.45>詞<01:07.00>韻<01:07.55>始<01:08.10>終<01:08.65>與<01:09.20>你<01:09.75>同<01:10.30>頻
                [01:04.80]Melody and lyrics stay forever in sync with you
            """.trimIndent()
        ),
        CachedLyricEntity(
            title = "Midnight Vinyl Echo",
            artist = "Velvet Horizon",
            album = "After Hours Sessions",
            durationMs = 64_000L,
            source = "內建示範",
            rawLrc = """
                [ti:Midnight Vinyl Echo]
                [ar:Velvet Horizon]
                [al:After Hours Sessions]
                [00:03.50]<00:03.50>City <00:04.40>lights <00:05.30>are <00:05.90>fading <00:06.70>into <00:07.50>amber <00:08.30>gold
                [00:03.50]城市燈火漸漸融成琥珀金黃
                [00:09.60]<00:09.60>Spinning <00:10.50>slow <00:11.30>on <00:11.90>midnight <00:12.80>vinyl <00:13.70>grooves
                [00:09.60]在午夜黑膠紋路裡緩緩旋轉
                [00:15.20]<00:15.20>Every <00:16.00>word <00:16.80>is <00:17.40>floating <00:18.40>in <00:19.00>the <00:19.60>quiet <00:20.40>air
                [00:15.20]每一個字句都飄浮在寧靜空氣裡
                [00:21.80]
                [00:28.00]<00:28.00>Hold <00:28.80>the <00:29.40>moment <00:30.40>while <00:31.20>the <00:31.80>rhythm <00:32.80>breathes
                [00:28.00]趁著節奏呼吸時留住此刻
                [00:34.60]<00:34.60>Across <00:35.50>the <00:36.10>glass <00:37.00>your <00:37.70>favorite <00:38.70>lines <00:39.60>appear
                [00:34.60]最愛的詞句躍然浮現於螢幕玻璃之上
                [00:41.40]<00:41.40>Echoes <00:42.40>linger <00:43.40>softly <00:44.40>till <00:45.20>the <00:46.00>morning <00:47.00>glow
                [00:41.40]餘韻輕柔繚繞直至晨曦微亮
                [00:48.80]<00:48.80>Let <00:49.60>the <00:50.30>music <00:51.30>carry <00:52.30>every <00:53.30>dream <00:54.30>home
                [00:48.80]讓音樂載著所有夢境歸航
            """.trimIndent()
        ),
        CachedLyricEntity(
            title = "雨後晴空",
            artist = "林間微風",
            album = "晴雨詩集",
            durationMs = 56_000L,
            source = "內建示範",
            rawLrc = """
                [ti:雨后晴空]
                [ar:林间微风]
                [al:晴雨诗集]
                [00:03.20]雨滴轻轻敲打着玻璃窗棂
                [00:08.40]远处云层慢慢散开露出了阳光
                [00:14.00]风声穿过树叶唱着温柔的歌谣
                [00:19.60]
                [00:25.60]那些留在记忆里的画面再次闪烁
                [00:31.40]切换繁体或简体都能清晰阅读
                [00:37.20]时间轴精准贴合每一段节奏与和声
                [00:43.00]把喜欢的歌词放进桌面小工具与通知栏
                [00:49.00]随时随地听见属于你的旋律与诗篇
            """.trimIndent()
        )
    )
}
