package com.example.widget

import android.content.Context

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

/**
 * Independent per-instance widget configuration persisted locally per appWidgetId.
 */
data class WidgetInstanceConfig(
    val showLyrics: Boolean = true,
    val showRefreshButton: Boolean = true,
    val showTranslation: Boolean = true,
    val themeColor: WidgetInstanceThemeColor = WidgetInstanceThemeColor.COVER,
    val coverStyle: WidgetInstanceCoverStyle = WidgetInstanceCoverStyle.VINYL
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
        defaultCoverStyle: WidgetInstanceCoverStyle = WidgetInstanceCoverStyle.VINYL
    ): WidgetInstanceConfig {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val p = keyPrefix(appWidgetId)
        if (!prefs.getBoolean("${p}exists", false)) {
            return WidgetInstanceConfig(coverStyle = defaultCoverStyle)
        }
        val themeName = prefs.getString("${p}theme", WidgetInstanceThemeColor.COVER.name)
        val styleName = prefs.getString("${p}cover_style", defaultCoverStyle.name)
        return WidgetInstanceConfig(
            showLyrics = prefs.getBoolean("${p}show_lyrics", true),
            showRefreshButton = prefs.getBoolean("${p}show_refresh", true),
            showTranslation = prefs.getBoolean("${p}show_translation", true),
            themeColor = runCatching { WidgetInstanceThemeColor.valueOf(themeName.orEmpty()) }
                .getOrDefault(WidgetInstanceThemeColor.COVER),
            coverStyle = runCatching { WidgetInstanceCoverStyle.valueOf(styleName.orEmpty()) }
                .getOrDefault(defaultCoverStyle)
        )
    }

    fun save(context: Context, appWidgetId: Int, config: WidgetInstanceConfig) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val p = keyPrefix(appWidgetId)
        prefs.edit()
            .putBoolean("${p}exists", true)
            .putBoolean("${p}show_lyrics", config.showLyrics)
            .putBoolean("${p}show_refresh", config.showRefreshButton)
            .putBoolean("${p}show_translation", config.showTranslation)
            .putString("${p}theme", config.themeColor.name)
            .putString("${p}cover_style", config.coverStyle.name)
            .apply()
    }

    fun delete(context: Context, appWidgetId: Int) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val p = keyPrefix(appWidgetId)
        prefs.edit()
            .remove("${p}exists")
            .remove("${p}show_lyrics")
            .remove("${p}show_refresh")
            .remove("${p}show_translation")
            .remove("${p}theme")
            .remove("${p}cover_style")
            .apply()
    }
}
