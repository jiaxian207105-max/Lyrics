package com.example.ui.theme

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.example.R
import com.example.data.model.DisplayPreferences
import com.example.data.model.LyricFontPreset
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Resolves built-in bundled Google Fonts (via font-util) and user-imported custom TTF/OTF files
 * into Compose [FontFamily] instances with safe fallback and in-memory caching so font switching
 * never interrupts syllable sync or scroll position.
 */
object LyricFontResolver {

    private val customFamilyCache = ConcurrentHashMap<String, FontFamily>()

    private val notoSansFamily: FontFamily by lazy {
        FontFamily(Font(R.font.noto_sans_tc, FontWeight.Normal))
    }
    private val notoSerifFamily: FontFamily by lazy {
        FontFamily(Font(R.font.noto_serif_tc, FontWeight.Normal))
    }
    private val zenMaruFamily: FontFamily by lazy {
        FontFamily(Font(R.font.zen_maru_gothic, FontWeight.Normal))
    }

    fun resolve(preset: LyricFontPreset, customPath: String): FontFamily {
        return when (preset) {
            LyricFontPreset.DEFAULT -> FontFamily.Default
            LyricFontPreset.NOTO_SANS -> notoSansFamily
            LyricFontPreset.NOTO_SERIF -> notoSerifFamily
            LyricFontPreset.ZEN_MARU -> zenMaruFamily
            LyricFontPreset.SYSTEM_SERIF -> FontFamily.Serif
            LyricFontPreset.CUSTOM -> loadCustomFontFamily(customPath) ?: FontFamily.Default
        }
    }

    fun loadCustomFontFamily(path: String): FontFamily? {
        if (path.isBlank()) return null
        val file = File(path)
        if (!file.exists() || !file.isFile || file.length() <= 0L) return null
        val key = "${file.absolutePath}|${file.lastModified()}|${file.length()}"
        customFamilyCache[key]?.let { return it }
        return runCatching {
            val typeface = Typeface.createFromFile(file)
                ?: error("無法解析字體檔")
            FontFamily(typeface).also { customFamilyCache[key] = it }
        }.getOrNull()
    }

    /**
     * Safely copies a user-selected TTF/OTF file from a SAF [Uri] into app-private storage,
     * validates it with [Typeface.createFromFile], and returns `(absolutePath, displayName)`.
     */
    fun importCustomFontFromUri(context: Context, uri: Uri): Result<Pair<String, String>> {
        return runCatching {
            val displayName = resolveDisplayName(context, uri)
            val ext = displayName.substringAfterLast('.', "").lowercase()
            if (ext !in setOf("ttf", "otf", "ttc")) {
                error("僅支援 TTF / OTF 字體檔格式")
            }

            val dir = File(context.filesDir, "fonts").apply {
                if (!exists()) mkdirs()
            }
            val destFile = File(dir, "custom_lyric_font_${System.currentTimeMillis()}.$ext")
            context.contentResolver.openInputStream(uri)?.use { input ->
                destFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: error("無法讀取所選字體檔")

            if (destFile.length() < 1024L) {
                destFile.delete()
                error("字體檔內容不完整或檔案過小")
            }

            // Validate before activating so corrupt files fall back cleanly
            val validated = runCatching { Typeface.createFromFile(destFile) }.getOrNull()
            if (validated == null) {
                destFile.delete()
                error("無法解析此字體檔，已維持預設字體")
            }

            // Clean up older custom font copies to avoid wasting internal storage
            dir.listFiles()?.forEach { old ->
                if (old.absolutePath != destFile.absolutePath && old.name.startsWith("custom_lyric_font_")) {
                    runCatching { old.delete() }
                }
            }
            customFamilyCache.clear()
            destFile.absolutePath to displayName
        }
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        val queried = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
        val raw = queried?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "custom_font.ttf"
        return raw.trim()
    }
}

@Composable
fun rememberLyricFontFamily(prefs: DisplayPreferences): FontFamily {
    return remember(prefs.stageFontPreset, prefs.stageCustomFontPath) {
        LyricFontResolver.resolve(prefs.stageFontPreset, prefs.stageCustomFontPath)
    }
}
