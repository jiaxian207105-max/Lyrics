package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Key
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.data.model.DisplayPreferences
import com.example.data.model.LyricSelectionStrategy
import com.example.data.model.LyricSourceConfig
import com.example.data.model.LyricsProviderFilter
import com.example.data.model.MatchQualityLevel
import com.example.data.model.UnavailableLyricAction

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricsSourcesSheet(
    prefs: DisplayPreferences,
    onDismiss: () -> Unit,
    onSourceConfigsChange: (List<LyricSourceConfig>) -> Unit,
    onSelectionStrategyChange: (LyricSelectionStrategy) -> Unit,
    onMinMatchLevelChange: (MatchQualityLevel) -> Unit,
    onPreferredMatchLevelChange: (MatchQualityLevel) -> Unit,
    onUnavailableActionChange: (UnavailableLyricAction) -> Unit,
    onPreferWordByWordChange: (Boolean) -> Unit,
    onWordByWordDisplayChange: (Boolean) -> Unit,
    onOpenTokenDialog: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val density = LocalDensity.current
    val rowStepPx = with(density) { 64.dp.toPx() }

    var draggingIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF1F1F22),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = "歌詞來源",
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 26.sp
                ),
                textAlign = TextAlign.Center,
                color = Color.White,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(18.dp))

            // Section 1: Reorderable Source List with per-source enable & word-by-word control
            Text(
                text = "歌詞來源順序（長按右側圖示拖曳或使用上下鍵調整）",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White.copy(alpha = 0.9f)
            )
            Spacer(modifier = Modifier.height(8.dp))

            val configs = prefs.sourceConfigs
            Column(
                modifier = Modifier.fillMaxWidth()
            ) {
                configs.forEachIndexed { index, config ->
                    val isDragging = draggingIndex == index
                    val translationY = if (isDragging) dragOffsetY else 0f

                    val tokenBadge = when {
                        config.provider == LyricsProviderFilter.BETTER_LYRICS -> "快取免 Key · TTML 逐字"
                        config.provider == LyricsProviderFilter.BETTER_LYRICS_QQ -> "快取免 Key · QRC 逐字"
                        config.provider == LyricsProviderFilter.UNISON -> "社群逐字 · 需標示來源"
                        config.provider == LyricsProviderFilter.BINILYRICS -> "免 Token · TTML 逐字"
                        config.provider == LyricsProviderFilter.APPLE_MUSIC && prefs.appleMusicToken.isBlank() -> "需輸入 Token"
                        config.provider == LyricsProviderFilter.APPLE_MUSIC -> "已連線"
                        config.provider == LyricsProviderFilter.AMLL -> "免 Token · TTML 逐字"
                        config.provider == LyricsProviderFilter.LRC_RED -> "免 Token · TTML / LRC"
                        config.provider == LyricsProviderFilter.MUSIXMATCH && prefs.musixmatchToken.isNotBlank() -> "自訂 Token"
                        config.provider == LyricsProviderFilter.MUSIXMATCH -> "自動 Token"
                        else -> null
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .zIndex(if (isDragging) 1f else 0f)
                            .graphicsLayer {
                                this.translationY = translationY
                                scaleX = if (isDragging) 1.02f else 1f
                                scaleY = if (isDragging) 1.02f else 1f
                            }
                            .background(
                                if (isDragging) Color(0xFF2E2E34) else Color.Transparent,
                                RoundedCornerShape(12.dp)
                            )
                            .padding(vertical = 4.dp)
                            .testTag("source_row_${config.provider.name.lowercase()}")
                    ) {
                        Checkbox(
                            checked = config.enabled,
                            onCheckedChange = { checked ->
                                val updated = configs.toMutableList().apply {
                                    this[index] = config.copy(enabled = checked)
                                }
                                onSourceConfigsChange(updated)
                            },
                            modifier = Modifier.testTag("source_enable_${config.provider.name.lowercase()}")
                        )

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 6.dp)
                        ) {
                            Text(
                                text = config.provider.fullName,
                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp),
                                color = if (config.enabled) Color.White else Color.White.copy(alpha = 0.42f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (tokenBadge != null) {
                                Text(
                                    text = tokenBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (
                                        config.provider == LyricsProviderFilter.APPLE_MUSIC &&
                                        prefs.appleMusicToken.isBlank()
                                    ) {
                                        Color(0xFFFFB48A)
                                    } else {
                                        Color(0xFF83E5C5)
                                    }
                                )
                            }
                        }

                        // Independent per-source word-by-word toggle pill
                        val wordSupported = config.provider.supportsNativeWordByWord
                        val wordActive = wordSupported && config.wordByWordEnabled && config.enabled
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (wordActive) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                            } else {
                                Color.White.copy(alpha = 0.08f)
                            },
                            border = BorderStroke(
                                1.dp,
                                if (wordActive) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.16f)
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable(enabled = wordSupported && config.enabled) {
                                    val updated = configs.toMutableList().apply {
                                        this[index] = config.copy(wordByWordEnabled = !config.wordByWordEnabled)
                                    }
                                    onSourceConfigsChange(updated)
                                }
                                .semantics {
                                    contentDescription = if (wordSupported) {
                                        "${config.provider.fullName} 逐字歌詞${if (config.wordByWordEnabled) "已開啟" else "已關閉"}"
                                    } else {
                                        "${config.provider.fullName} 僅支援逐行歌詞"
                                    }
                                }
                                .testTag("source_word_toggle_${config.provider.name.lowercase()}")
                        ) {
                            Text(
                                text = when {
                                    !wordSupported -> "逐行"
                                    config.wordByWordEnabled -> "逐字開"
                                    else -> "逐字關"
                                },
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = when {
                                    !wordSupported || !config.enabled -> Color.White.copy(alpha = 0.38f)
                                    config.wordByWordEnabled -> Color.White
                                    else -> Color.White.copy(alpha = 0.65f)
                                },
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }

                        // Move Up / Down accessible reorder buttons (compact icon inside 48dp touch area)
                        IconButton(
                            onClick = {
                                if (index > 0) {
                                    val updated = configs.toMutableList()
                                    val moved = updated.removeAt(index)
                                    updated.add(index - 1, moved)
                                    onSourceConfigsChange(updated)
                                }
                            },
                            enabled = index > 0,
                            modifier = Modifier.testTag("source_up_${config.provider.name.lowercase()}")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ArrowUpward,
                                contentDescription = "上移 ${config.provider.fullName}",
                                tint = if (index > 0) Color.White.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.2f),
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                if (index < configs.lastIndex) {
                                    val updated = configs.toMutableList()
                                    val moved = updated.removeAt(index)
                                    updated.add(index + 1, moved)
                                    onSourceConfigsChange(updated)
                                }
                            },
                            enabled = index < configs.lastIndex,
                            modifier = Modifier.testTag("source_down_${config.provider.name.lowercase()}")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ArrowDownward,
                                contentDescription = "下移 ${config.provider.fullName}",
                                tint = if (index < configs.lastIndex) Color.White.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.2f),
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        // Drag Handle for touch drag-and-drop reordering
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(36.dp)
                                .pointerInput(configs.size, index) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            draggingIndex = index
                                            dragOffsetY = 0f
                                        },
                                        onDragEnd = {
                                            val from = draggingIndex
                                            if (from != null) {
                                                val steps = (dragOffsetY / rowStepPx).toInt()
                                                val to = (from + steps).coerceIn(0, configs.lastIndex)
                                                if (to != from) {
                                                    val updated = configs.toMutableList()
                                                    val item = updated.removeAt(from)
                                                    updated.add(to, item)
                                                    onSourceConfigsChange(updated)
                                                }
                                            }
                                            draggingIndex = null
                                            dragOffsetY = 0f
                                        },
                                        onDragCancel = {
                                            draggingIndex = null
                                            dragOffsetY = 0f
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragOffsetY += dragAmount.y
                                        }
                                    )
                                }
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DragHandle,
                                contentDescription = "拖曳排序 ${config.provider.fullName}",
                                tint = Color.White.copy(alpha = 0.55f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            // Section 2: Selection Strategy (matches screenshot underline selector style)
            UnderlineSelectorField(
                label = "歌詞選擇策略",
                selectedText = prefs.selectionStrategy.label,
                description = prefs.selectionStrategy.description,
                options = LyricSelectionStrategy.entries,
                optionLabel = { it.label },
                onSelect = onSelectionStrategyChange,
                testTag = "strategy_selector"
            )

            Spacer(modifier = Modifier.height(18.dp))

            UnderlineSelectorField(
                label = "最低匹配",
                selectedText = prefs.minMatchLevel.label,
                description = null,
                options = MatchQualityLevel.entries,
                optionLabel = { it.label },
                onSelect = onMinMatchLevelChange,
                testTag = "min_match_selector"
            )

            Spacer(modifier = Modifier.height(18.dp))

            UnderlineSelectorField(
                label = "優選匹配",
                selectedText = prefs.preferredMatchLevel.label,
                description = null,
                options = MatchQualityLevel.entries,
                optionLabel = { it.label },
                onSelect = onPreferredMatchLevelChange,
                testTag = "preferred_match_selector"
            )

            Spacer(modifier = Modifier.height(18.dp))

            UnderlineSelectorField(
                label = "歌詞無法使用時",
                selectedText = prefs.unavailableAction.label,
                description = prefs.unavailableAction.description,
                options = UnavailableLyricAction.entries,
                optionLabel = { it.label },
                onSelect = onUnavailableActionChange,
                testTag = "unavailable_action_selector"
            )

            Spacer(modifier = Modifier.height(20.dp))

            // Section 3: Independent Word-by-Word Switches
            SheetSwitchRow(
                title = "優先使用逐字歌詞",
                subtitle = "自動抓詞時優先選擇開啟逐字的 TTML / YRC / RichSync 詞源",
                checked = prefs.preferWordByWordLyrics,
                onCheckedChange = onPreferWordByWordChange,
                testTag = "sheet_prefer_word_switch"
            )

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = Color.White.copy(alpha = 0.1f))
            Spacer(modifier = Modifier.height(10.dp))

            SheetSwitchRow(
                title = "逐字發光掃描動效",
                subtitle = "關閉後即使載入逐字歌詞也僅以整句高亮方式顯示",
                checked = prefs.wordByWordEnabled,
                onCheckedChange = onWordByWordDisplayChange,
                testTag = "sheet_word_display_switch"
            )

            Spacer(modifier = Modifier.height(20.dp))
            HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
            Spacer(modifier = Modifier.height(14.dp))

            // Section 4: Token Credentials Entry (matches screenshot bottom row)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenTokenDialog() }
                    .padding(vertical = 10.dp)
                    .testTag("sheet_apple_token_row")
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Apple Music Media User Token",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White
                    )
                    Text(
                        text = if (prefs.appleMusicToken.isNotBlank()) {
                            "已設定 Media User Token（點此修改或測試連線）"
                        } else {
                            "手動輸入 Media User Token 以解鎖 Apple 逐字歌詞"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.65f)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Icon(
                    imageVector = Icons.Filled.Key,
                    contentDescription = "設定 Token",
                    tint = if (prefs.appleMusicToken.isNotBlank()) Color(0xFF83E5C5) else Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.size(20.dp)
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenTokenDialog() }
                    .padding(vertical = 10.dp)
                    .testTag("sheet_mxm_token_row")
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Musixmatch User Token",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White
                    )
                    Text(
                        text = if (prefs.musixmatchToken.isNotBlank()) {
                            "已設定自訂 User Token（點此修改）"
                        } else {
                            "目前自動匿名取得 Token，也可手動覆蓋"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.65f)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Icon(
                    imageVector = Icons.Filled.Key,
                    contentDescription = "設定 Musixmatch Token",
                    tint = Color.White.copy(alpha = 0.6f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun <T> UnderlineSelectorField(
    label: String,
    selectedText: String,
    description: String?,
    options: List<T>,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
    testTag: String
) {
    var expanded by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = Color.White.copy(alpha = 0.9f)
        )
        Spacer(modifier = Modifier.height(6.dp))

        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = true }
                    .padding(vertical = 10.dp)
                    .testTag(testTag)
            ) {
                Text(
                    text = selectedText,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp),
                    color = Color.White
                )
                Icon(
                    imageVector = Icons.Filled.ArrowDropDown,
                    contentDescription = "展開 $label 選項",
                    tint = Color.White.copy(alpha = 0.65f)
                )
            }

            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                containerColor = Color(0xFF2B2B31)
            ) {
                options.forEach { option ->
                    val optionText = optionLabel(option)
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = optionText,
                                color = Color.White
                            )
                        },
                        trailingIcon = if (optionText == selectedText) {
                            {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        } else null,
                        onClick = {
                            onSelect(option)
                            expanded = false
                        }
                    )
                }
            }
        }

        HorizontalDivider(color = Color.White.copy(alpha = 0.55f), thickness = 1.dp)

        if (!description.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.65f),
                lineHeight = 18.sp
            )
        }
    }
}

@Composable
private fun SheetSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.65f)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}
