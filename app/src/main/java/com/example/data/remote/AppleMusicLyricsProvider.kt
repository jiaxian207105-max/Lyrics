package com.example.data.remote

import com.example.data.model.LyricsProviderFilter
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Apple Music lyrics provider following Lyricify.Lyrics.Helper:
 * - Automatically extracts & caches the public Apple Music web developer JWT
 * - Uses the user-provided `media-user-token` to auto-detect storefront and fetch
 *   word-by-word TTML (`/syllable-lyrics`) or line-synced TTML (`/lyrics`).
 */
object AppleMusicLyricsProvider {

    private const val WEB_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    @Volatile
    private var cachedDevToken: String? = null

    @Volatile
    private var cachedDevTokenAtMs: Long = 0L

    @Volatile
    private var cachedStorefrontTokenHash: Int = 0

    @Volatile
    private var cachedStorefront: String = "tw"

    private const val DEV_TOKEN_TTL_MS = 12L * 60L * 60L * 1000L

    private val scriptRegex = Regex("""src="(/assets/[^"]+\.js)"""")
    private val jwtRegex = Regex("""eyJhbGciOiJFUzI1NiIs[A-Za-z0-9._-]{60,}""")

    /**
     * Validates a user-supplied Media User Token by querying `/v1/me/storefront`.
     */
    fun verifyMediaUserToken(mediaUserToken: String): Result<String> {
        val trimmed = mediaUserToken.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("請先輸入 Media User Token"))
        }
        val devToken = getDeveloperToken()
            ?: return Result.failure(IllegalStateException("無法取得 Apple Music 網頁存取權杖，請檢查網路連線"))

        return runCatching {
            val req = Request.Builder()
                .url("https://amp-api.music.apple.com/v1/me/storefront")
                .header("Authorization", "Bearer $devToken")
                .header("Media-User-Token", trimmed)
                .header("Origin", "https://music.apple.com")
                .header("Referer", "https://music.apple.com/")
                .header("User-Agent", WEB_USER_AGENT)
                .build()

            client.newCall(req).execute().use { resp ->
                if (resp.code == 401 || resp.code == 403) {
                    throw IllegalStateException("Media User Token 無效或已過期，請重新登入 Apple Music 網頁複製")
                }
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Apple Music 驗證失敗 (HTTP ${resp.code})")
                }
                val body = resp.body?.string().orEmpty()
                val sf = JSONObject(body)
                    .optJSONArray("data")
                    ?.optJSONObject(0)
                    ?.optString("id")
                    ?.takeIf { it.isNotBlank() }
                    ?: "tw"
                cachedStorefront = sf
                cachedStorefrontTokenHash = trimmed.hashCode()
                sf.uppercase()
            }
        }
    }

    fun search(query: String, mediaUserToken: String): List<OnlineLyricCandidate> {
        val trimmedQuery = query.trim()
        if (trimmedQuery.isEmpty()) return emptyList()
        val devToken = getDeveloperToken() ?: return emptyList()
        val userToken = mediaUserToken.trim()
        val storefront = resolveStorefront(devToken, userToken)

        return runCatching {
            val encoded = URLEncoder.encode(trimmedQuery, "UTF-8")
            val url = "https://amp-api.music.apple.com/v1/catalog/$storefront/search?types=songs&term=$encoded&limit=8"
            val reqBuilder = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $devToken")
                .header("Origin", "https://music.apple.com")
                .header("Referer", "https://music.apple.com/")
                .header("User-Agent", WEB_USER_AGENT)
            if (userToken.isNotEmpty()) {
                reqBuilder.header("Media-User-Token", userToken)
            }

            val body = client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                resp.body?.string()
            } ?: return@runCatching emptyList()

            val songs = JSONObject(body)
                .optJSONObject("results")
                ?.optJSONObject("songs")
                ?.optJSONArray("data")
                ?: return@runCatching emptyList()

            buildList {
                for (i in 0 until songs.length()) {
                    val item = songs.optJSONObject(i) ?: continue
                    val id = item.optString("id")
                    if (id.isBlank()) continue
                    val attrs = item.optJSONObject("attributes") ?: continue
                    val name = attrs.optString("name")
                    val artist = attrs.optString("artistName")
                    val album = attrs.optString("albumName")
                    val durationMs = attrs.optLong("durationInMillis", 0L)
                    val hasTimeSynced = attrs.optBoolean("hasTimeSyncedLyrics", true)
                    val artworkUrl = attrs.optJSONObject("artwork")
                        ?.optString("url")
                        ?.replace("{w}", "600")
                        ?.replace("{h}", "600")
                        ?.takeIf { it.startsWith("http") }

                    val badge = when {
                        userToken.isEmpty() -> "Apple Music · 需設定 Token"
                        hasTimeSynced -> "Apple Music · 逐字 TTML"
                        else -> "Apple Music · 歌詞"
                    }

                    add(
                        OnlineLyricCandidate(
                            uid = "apple_${storefront}_$id",
                            provider = LyricsProviderFilter.APPLE_MUSIC,
                            providerBadge = badge,
                            title = name,
                            artist = artist,
                            album = album,
                            durationMs = durationMs,
                            coverUrl = artworkUrl,
                            hasWordTiming = hasTimeSynced,
                            isSynced = hasTimeSynced,
                            providerSongId = id,
                            extraHash = storefront
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun fetchLyrics(candidate: OnlineLyricCandidate, mediaUserToken: String): ResolvedOnlineLyrics? {
        val userToken = mediaUserToken.trim()
        if (userToken.isEmpty()) return null
        val devToken = getDeveloperToken() ?: return null
        val storefront = candidate.extraHash.ifBlank { resolveStorefront(devToken, userToken) }
        val songId = candidate.providerSongId
        if (songId.isBlank()) return null

        // Priority 1: Syllable-level TTML (word-by-word)
        val syllableTtml = requestTtml(
            url = "https://amp-api.music.apple.com/v1/catalog/$storefront/songs/$songId/syllable-lyrics",
            devToken = devToken,
            userToken = userToken
        )

        // Priority 2: Standard line-synced TTML
        val ttml = syllableTtml ?: requestTtml(
            url = "https://amp-api.music.apple.com/v1/catalog/$storefront/songs/$songId/lyrics",
            devToken = devToken,
            userToken = userToken
        ) ?: return null

        val hasSyllables = syllableTtml != null &&
            ttml.contains("<span", ignoreCase = true) &&
            ttml.contains("begin=", ignoreCase = true)

        return ResolvedOnlineLyrics(
            title = candidate.title,
            artist = candidate.artist,
            album = candidate.album,
            durationMs = candidate.durationMs,
            rawLyrics = ttml,
            translationLrc = null,
            sourceLabel = if (hasSyllables) "Apple Music · 逐字TTML" else "Apple Music · TTML",
            coverUrl = candidate.coverUrl,
            hasWordTiming = hasSyllables
        )
    }

    private fun requestTtml(url: String, devToken: String, userToken: String): String? {
        val candidateUrls = if (url.contains("?")) {
            listOf(url)
        } else {
            listOf(url, "$url?l=zh-Hant-TW")
        }
        for (targetUrl in candidateUrls) {
            val found = runCatching {
                val req = Request.Builder()
                    .url(targetUrl)
                    .header("Authorization", "Bearer $devToken")
                    .header("Media-User-Token", userToken)
                    .header("Accept", "application/json")
                    .header("Origin", "https://music.apple.com")
                    .header("Referer", "https://music.apple.com/")
                    .header("User-Agent", WEB_USER_AGENT)
                    .build()

                val body = client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching null
                    resp.body?.string()
                } ?: return@runCatching null

                val attrs = JSONObject(body)
                    .optJSONArray("data")
                    ?.optJSONObject(0)
                    ?.optJSONObject("attributes")
                    ?: return@runCatching null

                attrs.optString("ttml").takeIf { it.isNotBlank() }
                    ?: attrs.optString("ttmlLocalizations").takeIf { it.isNotBlank() }
            }.getOrNull()
            if (!found.isNullOrBlank()) return found
        }
        return null
    }

    private fun resolveStorefront(devToken: String, userToken: String): String {
        if (userToken.isEmpty()) return cachedStorefront
        val hash = userToken.hashCode()
        if (cachedStorefrontTokenHash == hash && cachedStorefront.isNotBlank()) {
            return cachedStorefront
        }
        val detected = runCatching {
            val req = Request.Builder()
                .url("https://amp-api.music.apple.com/v1/me/storefront")
                .header("Authorization", "Bearer $devToken")
                .header("Media-User-Token", userToken)
                .header("Origin", "https://music.apple.com")
                .header("Referer", "https://music.apple.com/")
                .header("User-Agent", WEB_USER_AGENT)
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val body = resp.body?.string() ?: return@runCatching null
                JSONObject(body)
                    .optJSONArray("data")
                    ?.optJSONObject(0)
                    ?.optString("id")
                    ?.takeIf { it.isNotBlank() }
            }
        }.getOrNull()

        if (!detected.isNullOrBlank()) {
            cachedStorefront = detected
            cachedStorefrontTokenHash = hash
        }
        return cachedStorefront
    }

    private fun getDeveloperToken(): String? {
        val now = System.currentTimeMillis()
        val existing = cachedDevToken
        if (!existing.isNullOrBlank() && now - cachedDevTokenAtMs < DEV_TOKEN_TTL_MS) {
            return existing
        }

        val browseUrls = listOf(
            "https://music.apple.com/tw/browse",
            "https://music.apple.com/us/browse"
        )
        for (browseUrl in browseUrls) {
            val token = runCatching {
                val browseReq = Request.Builder()
                    .url(browseUrl)
                    .header("User-Agent", WEB_USER_AGENT)
                    .build()
                val html = client.newCall(browseReq).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching null
                    resp.body?.string()
                } ?: return@runCatching null

                val directJwt = jwtRegex.find(html)?.value
                if (!directJwt.isNullOrBlank()) return@runCatching directJwt

                val scriptPaths = scriptRegex.findAll(html)
                    .map { it.groupValues[1] }
                    .distinct()
                    .take(5)
                    .toList()

                for (scriptPath in scriptPaths) {
                    val js = runCatching {
                        val jsReq = Request.Builder()
                            .url("https://music.apple.com$scriptPath")
                            .header("User-Agent", WEB_USER_AGENT)
                            .header("Referer", "https://music.apple.com/")
                            .build()
                        client.newCall(jsReq).execute().use { resp ->
                            if (!resp.isSuccessful) null else resp.body?.string()
                        }
                    }.getOrNull() ?: continue

                    val foundJwt = jwtRegex.find(js)?.value
                    if (!foundJwt.isNullOrBlank()) return@runCatching foundJwt
                }
                null
            }.getOrNull()

            if (!token.isNullOrBlank()) {
                cachedDevToken = token
                cachedDevTokenAtMs = now
                return token
            }
        }
        return null
    }
}
