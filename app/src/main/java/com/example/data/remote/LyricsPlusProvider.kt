package com.example.data.remote

/**
 * Reserved provider contract for LyricsPlus.
 *
 * Intentionally kept disabled with NO hardcoded or fabricated endpoint URLs until
 * an official, verifiable LyricsPlus endpoint and response schema are confirmed.
 */
interface LyricsPlusProvider {
    val isEnabled: Boolean

    suspend fun fetchWordSyncedLyrics(
        title: String,
        artist: String,
        album: String,
        durationMs: Long
    ): ResolvedOnlineLyrics?
}

/**
 * Default disabled implementation — never performs network requests.
 */
object DisabledLyricsPlusProvider : LyricsPlusProvider {
    override val isEnabled: Boolean = false

    override suspend fun fetchWordSyncedLyrics(
        title: String,
        artist: String,
        album: String,
        durationMs: Long
    ): ResolvedOnlineLyrics? = null
}
