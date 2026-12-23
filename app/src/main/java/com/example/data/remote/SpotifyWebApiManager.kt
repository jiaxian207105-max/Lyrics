package com.example.data.remote

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.example.data.lyrics.ChineseConverter
import com.example.data.model.ChineseConversionMode
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs

data class SpotifyTokenResult(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtMs: Long,
    val userDisplayName: String = ""
)

data class SpotifyTrackSnapshot(
    val trackId: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val positionMs: Long,
    val isPlaying: Boolean,
    val coverUrl: String?
)

sealed interface SpotifyApiResult<out T> {
    data class Success<T>(val data: T) : SpotifyApiResult<T>
    data object NoActivePlayback : SpotifyApiResult<Nothing>
    data object Unauthorized : SpotifyApiResult<Nothing>
    data class Error(val message: String, val code: Int = -1) : SpotifyApiResult<Nothing>
}

/**
 * Real Spotify Web API client using OAuth 2.0 Authorization Code with PKCE (S256).
 * Security notes:
 * - No hardcoded client_id or client_secret in source code.
 * - Uses SecureRandom code_verifier and state validated in constant time on redirect callback.
 * - Uses HTTPS-only Spotify endpoints and never logs tokens, authorization codes, or verifiers.
 */
object SpotifyWebApiManager {

    const val REDIRECT_URI = "lyricflow://spotify-callback"
    private const val AUTH_ENDPOINT = "https://accounts.spotify.com/authorize"
    private const val TOKEN_ENDPOINT = "https://accounts.spotify.com/api/token"
    private const val API_BASE = "https://api.spotify.com/v1"
    private const val SCOPES = "user-read-currently-playing user-read-playback-state user-modify-playback-state user-read-private"
    private const val PREF_NAME = "spotify_pkce_ephemeral"
    private const val KEY_VERIFIER = "code_verifier"
    private const val KEY_STATE = "oauth_state"
    private const val KEY_CLIENT_ID = "pending_client_id"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    private val secureRandom = SecureRandom()
    private val localizedArtistCache = ConcurrentHashMap<String, String>()
    private const val ACCEPT_LANG_ZH_TW = "zh-Hant-TW,zh-TW;q=0.9,zh-Hant;q=0.8,zh;q=0.7"
    private val cjkRegex = Regex("""[\u3040-\u30FF\u3400-\u4DBF\u4E00-\u9FFF\uAC00-\uD7AF]""")

    fun buildAuthorizationUri(context: Context, rawClientId: String): Result<Uri> {
        val clientId = rawClientId.trim()
        if (clientId.length < 16) {
            return Result.failure(IllegalArgumentException("請先輸入有效的 Spotify Client ID"))
        }

        val verifierBytes = ByteArray(48)
        secureRandom.nextBytes(verifierBytes)
        val codeVerifier = base64UrlEncode(verifierBytes)

        val digest = MessageDigest.getInstance("SHA-256")
            .digest(codeVerifier.toByteArray(StandardCharsets.US_ASCII))
        val codeChallenge = base64UrlEncode(digest)

        val stateBytes = ByteArray(18)
        secureRandom.nextBytes(stateBytes)
        val oauthState = base64UrlEncode(stateBytes)

        // Persist ephemeral PKCE session briefly in private prefs in case the OS recreates MainActivity during browser redirect
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_VERIFIER, codeVerifier)
            .putString(KEY_STATE, oauthState)
            .putString(KEY_CLIENT_ID, clientId)
            .apply()

        val uri = Uri.parse(AUTH_ENDPOINT).buildUpon()
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", codeChallenge)
            .appendQueryParameter("state", oauthState)
            .appendQueryParameter("scope", SCOPES)
            .appendQueryParameter("show_dialog", "false")
            .build()

        return Result.success(uri)
    }

    fun exchangeAuthorizationCodeBlocking(
        context: Context,
        callbackUri: Uri,
        fallbackClientId: String
    ): Result<SpotifyTokenResult> {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val expectedState = prefs.getString(KEY_STATE, null)
        val codeVerifier = prefs.getString(KEY_VERIFIER, null)
        val storedClientId = prefs.getString(KEY_CLIENT_ID, null)
        // Always consume and clear ephemeral PKCE values immediately
        prefs.edit().clear().apply()

        val errorParam = callbackUri.getQueryParameter("error")
        if (!errorParam.isNullOrBlank()) {
            return Result.failure(IllegalStateException("Spotify 授權已取消或失敗（$errorParam）"))
        }

        val returnedState = callbackUri.getQueryParameter("state")
        if (expectedState.isNullOrBlank() || returnedState.isNullOrBlank()) {
            return Result.failure(SecurityException("授權驗證狀態缺失，請重新發起登入"))
        }
        val stateValid = MessageDigest.isEqual(
            expectedState.toByteArray(StandardCharsets.UTF_8),
            returnedState.toByteArray(StandardCharsets.UTF_8)
        )
        if (!stateValid) {
            return Result.failure(SecurityException("OAuth state 驗證不符，已基於安全考量拒絕此次回呼"))
        }

        val code = callbackUri.getQueryParameter("code")
        if (code.isNullOrBlank() || codeVerifier.isNullOrBlank()) {
            return Result.failure(IllegalStateException("未取得有效的 Spotify 授權碼，請重試"))
        }

        val clientId = (storedClientId?.ifBlank { fallbackClientId } ?: fallbackClientId).trim()
        if (clientId.isBlank()) {
            return Result.failure(IllegalStateException("缺少 Spotify Client ID"))
        }

        val form = FormBody.Builder()
            .add("client_id", clientId)
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("redirect_uri", REDIRECT_URI)
            .add("code_verifier", codeVerifier)
            .build()

        val tokenResult = postTokenForm(form, existingRefreshToken = "")
            .getOrElse { return Result.failure(it) }

        val displayName = fetchUserDisplayNameBlocking(tokenResult.accessToken).orEmpty()
        return Result.success(tokenResult.copy(userDisplayName = displayName))
    }

    fun refreshAccessTokenBlocking(
        clientId: String,
        refreshToken: String
    ): Result<SpotifyTokenResult> {
        val cleanClientId = clientId.trim()
        if (cleanClientId.isBlank() || refreshToken.isBlank()) {
            return Result.failure(IllegalStateException("Spotify 憑證已過期，請重新登入"))
        }
        val form = FormBody.Builder()
            .add("client_id", cleanClientId)
            .add("grant_type", "refresh_token")
            .add("refresh_token", refreshToken)
            .build()
        return postTokenForm(form, existingRefreshToken = refreshToken)
    }

    private fun postTokenForm(
        form: FormBody,
        existingRefreshToken: String
    ): Result<SpotifyTokenResult> {
        return runCatching {
            val request = Request.Builder()
                .url(TOKEN_ENDPOINT)
                .post(form)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .build()

            client.newCall(request).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val desc = runCatching {
                        JSONObject(body).optString("error_description")
                            .ifBlank { JSONObject(body).optString("error") }
                    }.getOrNull().orEmpty()
                    val msg = if (desc.isNotBlank()) "Spotify 授權失敗：$desc" else "Spotify 授權失敗（HTTP ${resp.code}）"
                    throw IllegalStateException(msg)
                }
                val json = JSONObject(body)
                val accessToken = json.optString("access_token")
                if (accessToken.isBlank()) {
                    throw IllegalStateException("Spotify 未回傳有效的存取權杖")
                }
                val refreshToken = json.optString("refresh_token").ifBlank { existingRefreshToken }
                val expiresInSec = json.optLong("expires_in", 3600L).coerceAtLeast(60L)
                val expiresAtMs = System.currentTimeMillis() + expiresInSec * 1000L
                SpotifyTokenResult(
                    accessToken = accessToken,
                    refreshToken = refreshToken,
                    expiresAtMs = expiresAtMs
                )
            }
        }
    }

    fun fetchUserDisplayNameBlocking(accessToken: String): String? {
        if (accessToken.isBlank()) return null
        return runCatching {
            val request = Request.Builder()
                .url("$API_BASE/me")
                .header("Authorization", "Bearer $accessToken")
                .build()
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val json = JSONObject(resp.body?.string().orEmpty())
                json.optString("display_name").ifBlank { json.optString("id") }.takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }

    fun fetchCurrentlyPlayingBlocking(accessToken: String): SpotifyApiResult<SpotifyTrackSnapshot> {
        if (accessToken.isBlank()) return SpotifyApiResult.Unauthorized
        return runCatching {
            val request = Request.Builder()
                .url("$API_BASE/me/player/currently-playing?market=TW")
                .header("Authorization", "Bearer $accessToken")
                .header("Accept-Language", ACCEPT_LANG_ZH_TW)
                .build()
            client.newCall(request).execute().use { resp ->
                when (resp.code) {
                    204 -> return@use SpotifyApiResult.NoActivePlayback
                    401 -> return@use SpotifyApiResult.Unauthorized
                    429 -> return@use SpotifyApiResult.Error("Spotify API 請求過於頻繁，稍後自動重試", 429)
                    in 400..599 -> return@use SpotifyApiResult.Error("Spotify 讀取失敗（HTTP ${resp.code}）", resp.code)
                }
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return@use SpotifyApiResult.NoActivePlayback
                val json = JSONObject(body)
                val item = json.optJSONObject("item") ?: return@use SpotifyApiResult.NoActivePlayback
                val trackId = item.optString("id")
                val title = item.optString("name")
                if (title.isBlank()) return@use SpotifyApiResult.NoActivePlayback

                val artistsArr = item.optJSONArray("artists")
                val rawArtist = buildString {
                    if (artistsArr != null) {
                        for (i in 0 until artistsArr.length()) {
                            val name = artistsArr.optJSONObject(i)?.optString("name").orEmpty()
                            if (name.isNotBlank()) {
                                if (isNotEmpty()) append(", ")
                                append(name)
                            }
                        }
                    }
                }
                val albumObj = item.optJSONObject("album")
                val albumName = albumObj?.optString("name").orEmpty()
                val imagesArr = albumObj?.optJSONArray("images")
                // Explicitly select the largest album cover image by pixel area
                var bestArea = -1L
                var coverUrl: String? = null
                if (imagesArr != null) {
                    for (i in 0 until imagesArr.length()) {
                        val imgObj = imagesArr.optJSONObject(i) ?: continue
                        val url = imgObj.optString("url")
                        if (!url.startsWith("https://") && !url.startsWith("http://")) continue
                        val area = imgObj.optLong("width", 0L) * imgObj.optLong("height", 0L)
                        if (area > bestArea || coverUrl == null) {
                            bestArea = area
                            coverUrl = url
                        }
                    }
                }

                val durationMs = item.optLong("duration_ms", 0L).coerceAtLeast(0L)
                val progressMs = json.optLong("progress_ms", 0L).coerceAtLeast(0L)
                val isPlaying = json.optBoolean("is_playing", false)

                val localizedArtist = localizeArtistNameBlocking(
                    title = title,
                    rawArtist = rawArtist,
                    durationMs = durationMs
                )

                SpotifyApiResult.Success(
                    SpotifyTrackSnapshot(
                        trackId = trackId,
                        title = title,
                        artist = localizedArtist,
                        album = albumName,
                        durationMs = durationMs,
                        positionMs = progressMs,
                        isPlaying = isPlaying,
                        coverUrl = coverUrl
                    )
                )
            }
        }.getOrElse { err ->
            SpotifyApiResult.Error(err.localizedMessage ?: "無法連線至 Spotify 伺服器")
        }
    }

    /**
     * Spotify Web API frequently returns romanized/English artist names (e.g. "Jay Chou",
     * "Mayday", "Constant & Change") even for Chinese/Japanese tracks. When the artist string
     * contains no CJK characters, resolve the localized Taiwan Traditional Chinese name via
     * Apple iTunes Search (TW) and NetEase fallback, caching results per track.
     */
    private fun localizeArtistNameBlocking(
        title: String,
        rawArtist: String,
        durationMs: Long
    ): String {
        val trimmedArtist = rawArtist.trim()
        if (trimmedArtist.isEmpty() || cjkRegex.containsMatchIn(trimmedArtist)) {
            return trimmedArtist
        }
        val cacheKey = "${title.trim().lowercase()}|${trimmedArtist.lowercase()}"
        localizedArtistCache[cacheKey]?.let { return it }

        val resolved = resolveArtistFromItunesTw(title, trimmedArtist, durationMs)
            ?: resolveArtistFromNetEase(title, trimmedArtist, durationMs)
            ?: trimmedArtist

        localizedArtistCache[cacheKey] = resolved
        return resolved
    }

    private fun resolveArtistFromItunesTw(
        title: String,
        rawArtist: String,
        durationMs: Long
    ): String? {
        val cleanTitle = cleanTrackTitle(title)
        val hasCjkTitle = cjkRegex.containsMatchIn(cleanTitle)
        val queries = buildList {
            if (hasCjkTitle && cleanTitle.isNotEmpty()) add(cleanTitle)
            add("$cleanTitle $rawArtist".trim())
        }.filter { it.isNotEmpty() }.distinct()
        val minRequiredScore = if (hasCjkTitle) 60 else 85

        for (q in queries) {
            val url = "https://itunes.apple.com/search?term=${URLEncoder.encode(q, "UTF-8")}" +
                "&media=music&entity=song&country=TW&lang=zh_tw&limit=8"
            val matched = runCatching {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "LyricFlowAndroid/1.0")
                    .header("Accept-Language", ACCEPT_LANG_ZH_TW)
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val results = JSONObject(resp.body?.string().orEmpty()).optJSONArray("results")
                        ?: return@use null
                    var bestScore = -1
                    var bestArtist: String? = null
                    for (i in 0 until results.length()) {
                        val item = results.optJSONObject(i) ?: continue
                        val candTitle = item.optString("trackName").trim()
                        val candArtist = item.optString("artistName").trim()
                        val candDurMs = item.optLong("trackTimeMillis", 0L)
                        if (candTitle.isEmpty() || candArtist.isEmpty()) continue
                        if (!cjkRegex.containsMatchIn(candArtist)) continue
                        val score = scoreLocalizedMatch(cleanTitle, durationMs, candTitle, candDurMs)
                        if (score > bestScore && score >= minRequiredScore) {
                            bestScore = score
                            bestArtist = candArtist
                        }
                    }
                    bestArtist
                }
            }.getOrNull()
            if (!matched.isNullOrBlank()) {
                return ChineseConverter.convert(matched, ChineseConversionMode.TRADITIONAL)
            }
        }
        return null
    }

    private fun resolveArtistFromNetEase(
        title: String,
        rawArtist: String,
        durationMs: Long
    ): String? {
        val cleanTitle = cleanTrackTitle(title)
        val hasCjkTitle = cjkRegex.containsMatchIn(cleanTitle)
        if (!hasCjkTitle) return null
        val query = cleanTitle
        val url = "https://music.163.com/api/search/get/web?s=${URLEncoder.encode(query, "UTF-8")}&type=1&limit=6"
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Android) LyricFlow/1.0")
                .header("Referer", "https://music.163.com/")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val songs = JSONObject(resp.body?.string().orEmpty())
                    .optJSONObject("result")
                    ?.optJSONArray("songs") ?: return@use null
                var bestScore = -1
                var bestArtist: String? = null
                for (i in 0 until songs.length()) {
                    val song = songs.optJSONObject(i) ?: continue
                    val candTitle = song.optString("name").trim()
                    val candDurMs = song.optLong("duration", 0L)
                    val artistsArr = song.optJSONArray("artists") ?: continue
                    val candArtist = buildString {
                        for (a in 0 until artistsArr.length()) {
                            val name = artistsArr.optJSONObject(a)?.optString("name").orEmpty().trim()
                            if (name.isNotEmpty()) {
                                if (isNotEmpty()) append(", ")
                                append(name)
                            }
                        }
                    }
                    if (!cjkRegex.containsMatchIn(candArtist)) continue
                    val score = scoreLocalizedMatch(cleanTitle, durationMs, candTitle, candDurMs)
                    if (score > bestScore && score >= 65) {
                        bestScore = score
                        bestArtist = candArtist
                    }
                }
                bestArtist?.let { ChineseConverter.convert(it, ChineseConversionMode.TRADITIONAL) }
            }
        }.getOrNull()
    }

    private fun scoreLocalizedMatch(
        targetTitle: String,
        targetDurationMs: Long,
        candTitle: String,
        candDurationMs: Long
    ): Int {
        val tt = targetTitle.lowercase().trim()
        val ct = cleanTrackTitle(candTitle).lowercase().trim()
        var score = 0
        when {
            ct == tt -> score += 60
            ct.contains(tt) || tt.contains(ct) -> score += 40
            else -> return 0
        }
        if (targetDurationMs > 0L && candDurationMs > 0L) {
            val diff = abs(targetDurationMs - candDurationMs)
            score += when {
                diff <= 2_500L -> 40
                diff <= 6_000L -> 25
                diff <= 10_000L -> 10
                else -> -30
            }
        }
        return score
    }

    private fun cleanTrackTitle(raw: String): String {
        return raw
            .replace(Regex("""\s*[\(\[]\s*(?:feat\.?|ft\.?|remaster(?:ed)?|live|ver\.?|version|official|acoustic)[^\)\]]*[\)\]]""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+-\s+(?:remaster(?:ed)?|live|single|mono|stereo|version|acoustic).*$""", RegexOption.IGNORE_CASE), "")
            .trim()
    }

    fun sendPlaybackCommandBlocking(
        accessToken: String,
        method: String,
        pathWithQuery: String
    ): SpotifyApiResult<Unit> {
        if (accessToken.isBlank()) return SpotifyApiResult.Unauthorized
        return runCatching {
            val emptyBody = ByteArray(0).toRequestBody(null)
            val builder = Request.Builder()
                .url("$API_BASE$pathWithQuery")
                .header("Authorization", "Bearer $accessToken")
            when (method) {
                "PUT" -> builder.put(emptyBody)
                "POST" -> builder.post(emptyBody)
                else -> builder.method(method, emptyBody)
            }
            client.newCall(builder.build()).execute().use { resp ->
                when (resp.code) {
                    in 200..299 -> SpotifyApiResult.Success(Unit)
                    401 -> SpotifyApiResult.Unauthorized
                    403 -> SpotifyApiResult.Error("遠端播放控制需要 Spotify Premium 訂閱帳號", 403)
                    404 -> SpotifyApiResult.Error("找不到正在播放中的 Spotify 裝置，請先開啟 Spotify 播放歌曲", 404)
                    else -> SpotifyApiResult.Error("Spotify 操作失敗（HTTP ${resp.code}）", resp.code)
                }
            }
        }.getOrElse { err ->
            SpotifyApiResult.Error(err.localizedMessage ?: "無法連線至 Spotify 伺服器")
        }
    }

    private fun base64UrlEncode(bytes: ByteArray): String {
        return Base64.encodeToString(
            bytes,
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
        )
    }
}
