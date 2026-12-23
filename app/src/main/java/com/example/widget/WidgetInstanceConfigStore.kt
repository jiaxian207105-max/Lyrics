package com.example.widget

import android.content.Context
import com.example.data.model.WidgetTextAlign

enum class WidgetInstanceThemeColor(val label: String) {
    COVER("專輯封面"),
    DARK("深色霧面"),
    PINK_YELLOW("粉黃漸層"),
    LIGHT("暖白極簡")
}

enum class WidgetInstanceCoverStyle(val label: String) {
    VINYL("黑膠唱片"),
    IMAGE("方形封面")
}

enum class WidgetSecondLineMode(val label: String) {
    NONE("不顯示"),
    NEXT_LINE("下一行"),
    TRANSLATION("翻譯行")
}

enum class WidgetArtworkPosition(val label: String) {
    LEFT("靠左"),
    RIGHT("靠右")
}

/**
 * Fully independent 14-option per-instance widget configuration persisted locally per appWidgetId.
 * Zero shared state across instances — editing one widget NEVER modifies any other widget.
 * Note: vinylSizeDp controls BOTH vinyl turntable AND square album cover uniformly.
 */
data class WidgetInstanceConfig(
    val showLyrics: Boolean = true,
    val showTitle: Boolean = true,
    val showRefreshButton: Boolean = true,
    val showTranslation: Boolean = true,
    val showPlaybackControls: Boolean = true,
    val themeColor: WidgetInstanceThemeColor = WidgetInstanceThemeColor.COVER,
    val coverStyle: WidgetInstanceCoverStyle = WidgetInstanceCoverStyle.VINYL,
    val fontSizeSp: Float = 17f,
    val textAlign: WidgetTextAlign = WidgetTextAlign.LEFT,
    val secondLineMode: WidgetSecondLineMode = WidgetSecondLineMode.NEXT_LINE,
    val vinylSizeDp: Float = 104f,
    val artworkPosition: WidgetArtworkPosition = WidgetArtworkPosition.RIGHT,
    val bgDimOpacity: Float = 0.08f,
    val cornerRadiusDp: Float = 22f
)

/**
 * Stores independent configuration for each home-screen AppWidget instance (keyed by appWidgetId).
 * Backed by SharedPreferences (already excluded from cloud backup / device transfer).
 */
object WidgetInstanceConfigStore {

    private const val PREFS_NAME = "lyricflow_widget_instance_configs"

    private fun keyPrefix(appWidgetId: Int): String = "widget_${appWidgetId}_"

    fun hasSaved(context: Context, appWidgetId: Int): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean("${keyPrefix(appWidgetId)}exists", false)
    }

    fun get(
        context: Context,
        appWidgetId: Int,
        defaultCoverStyle: WidgetInstanceCoverStyle = WidgetInstanceCoverStyle.VINYL,
        defaultShowPlaybackControls: Boolean = true,
        defaultArtworkPosition: WidgetArtworkPosition = WidgetArtworkPosition.RIGHT
    ): WidgetInstanceConfig {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val p = keyPrefix(appWidgetId)
        if (!prefs.getBoolean("${p}exists", false)) {
            return WidgetInstanceConfig(
                showPlaybackControls = defaultShowPlaybackControls,
                coverStyle = defaultCoverStyle,
                artworkPosition = defaultArtworkPosition
            )
        }
        val themeName = prefs.getString("${p}theme", WidgetInstanceThemeColor.COVER.name)
        val styleName = prefs.getString("${p}cover_style", defaultCoverStyle.name)
        val alignName = prefs.getString("${p}text_align", WidgetTextAlign.LEFT.name)
        val secondLineName = prefs.getString("${p}second_line_mode", WidgetSecondLineMode.NEXT_LINE.name)
        val artPosName = prefs.getString("${p}artwork_pos", defaultArtworkPosition.name)
        return WidgetInstanceConfig(
            showLyrics = prefs.getBoolean("${p}show_lyrics", true),
            showTitle = prefs.getBoolean("${p}show_title", true),
            showRefreshButton = prefs.getBoolean("${p}show_refresh", true),
            showTranslation = prefs.getBoolean("${p}show_translation", true),
            showPlaybackControls = prefs.getBoolean("${p}show_controls", defaultShowPlaybackControls),
            themeColor = runCatching { WidgetInstanceThemeColor.valueOf(themeName.orEmpty()) }
                .getOrDefault(WidgetInstanceThemeColor.COVER),
            coverStyle = runCatching { WidgetInstanceCoverStyle.valueOf(styleName.orEmpty()) }
                .getOrDefault(defaultCoverStyle),
            fontSizeSp = prefs.getFloat("${p}font_size_sp", 17f).coerceIn(13f, 26f),
            textAlign = runCatching { WidgetTextAlign.valueOf(alignName.orEmpty()) }
                .getOrDefault(WidgetTextAlign.LEFT),
            secondLineMode = runCatching { WidgetSecondLineMode.valueOf(secondLineName.orEmpty()) }
                .getOrDefault(WidgetSecondLineMode.NEXT_LINE),
            vinylSizeDp = prefs.getFloat("${p}vinyl_size_dp", 104f).coerceIn(64f, 126f),
            artworkPosition = runCatching { WidgetArtworkPosition.valueOf(artPosName.orEmpty()) }
                .getOrDefault(defaultArtworkPosition),
            bgDimOpacity = prefs.getFloat("${p}bg_dim_opacity", 0.08f).coerceIn(0f, 0.72f),
            cornerRadiusDp = prefs.getFloat("${p}corner_radius_dp", 22f).coerceIn(4f, 34f)
        )
    }

    fun save(context: Context, appWidgetId: Int, config: WidgetInstanceConfig) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val p = keyPrefix(appWidgetId)
        prefs.edit()
            .putBoolean("${p}exists", true)
            .putBoolean("${p}show_lyrics", config.showLyrics)
            .putBoolean("${p}show_title", config.showTitle)
            .putBoolean("${p}show_refresh", config.showRefreshButton)
            .putBoolean("${p}show_translation", config.showTranslation)
            .putBoolean("${p}show_controls", config.showPlaybackControls)
            .putString("${p}theme", config.themeColor.name)
            .putString("${p}cover_style", config.coverStyle.name)
            .putFloat("${p}font_size_sp", config.fontSizeSp.coerceIn(13f, 26f))
            .putString("${p}text_align", config.textAlign.name)
            .putString("${p}second_line_mode", config.secondLineMode.name)
            .putFloat("${p}vinyl_size_dp", config.vinylSizeDp.coerceIn(64f, 126f))
            .putString("${p}artwork_pos", config.artworkPosition.name)
            .putFloat("${p}bg_dim_opacity", config.bgDimOpacity.coerceIn(0f, 0.72f))
            .putFloat("${p}corner_radius_dp", config.cornerRadiusDp.coerceIn(4f, 34f))
            .apply()
    }

    fun delete(context: Context, appWidgetId: Int) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val p = keyPrefix(appWidgetId)
        prefs.edit()
            .remove("${p}exists")
            .remove("${p}show_lyrics")
            .remove("${p}show_title")
            .remove("${p}show_refresh")
            .remove("${p}show_translation")
            .remove("${p}show_controls")
            .remove("${p}theme")
            .remove("${p}cover_style")
            .remove("${p}font_size_sp")
            .remove("${p}text_align")
            .remove("${p}second_line_mode")
            .remove("${p}vinyl_size_dp")
            .remove("${p}artwork_pos")
            .remove("${p}bg_dim_opacity")
            .remove("${p}corner_radius_dp")
            .apply()
    }
}
