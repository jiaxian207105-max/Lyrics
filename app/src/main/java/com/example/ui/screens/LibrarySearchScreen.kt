package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.DisplayPreferences
import com.example.data.model.LyricSelectionStrategy
import com.example.data.model.LyricSourceConfig
import com.example.data.model.LyricsProviderFilter
import com.example.data.model.MatchQualityLevel
import com.example.data.model.SourceFetchLog
import com.example.data.model.UnavailableLyricAction
import com.example.data.remote.OnlineLyricCandidate
import com.example.ui.SearchUiState
import com.example.ui.components.LyricsSourcesSheet
import com.example.ui.components.ProviderTokenDialog
import com.example.ui.components.SourceFetchLogList
import com.example.ui.components.formatMillis

/**
 * Pure online lyrics search & manual apply screen (cached lyrics management now lives inside Settings).
 */
@Composable
fun LibrarySearchScreen(
    selectedProvider: LyricsProviderFilter,
    searchState: SearchUiState,
    downloadingCandidateId: String?,
    prefs: DisplayPreferences,
    fetchLogs: List<SourceFetchLog> = emptyList(),
    onSelectProvider: (LyricsProviderFilter, String) -> Unit,
    onSearch: (String) -> Unit,
    onClearSearch: () -> Unit,
    onSelectOnlineCandidate: (OnlineLyricCandidate) -> Unit,
    onPickLrcFile: () -> Unit,
    onSaveCustomLrc: (id: Long, title: String, artist: String, rawLrc: String) -> Unit,
    onSaveProviderTokens: (appleToken: String, musixmatchToken: String) -> Unit,
    onVerifyAppleMusicToken: (String, (Boolean, String) -> Unit) -> Unit,
    onSourceConfigsChange: (List<LyricSourceConfig>) -> Unit,
    onSelectionStrategyChange: (LyricSelectionStrategy) -> Unit,
    onMinMatchLevelChange: (MatchQualityLevel) -> Unit,
    onPreferredMatchLevelChange: (MatchQualityLevel) -> Unit,
    onUnavailableActionChange: (UnavailableLyricAction) -> Unit,
    onPreferWordByWordChange: (Boolean) -> Unit,
    onWordByWordDisplayChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var queryText by remember { mutableStateOf("") }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showTokenDialog by remember { mutableStateOf(false) }
    var showSourcesSheet by remember { mutableStateOf(false) }
    var showFetchLogs by remember { mutableStateOf(false) }
    val appleMusicToken = prefs.appleMusicToken
    val musixmatchToken = prefs.musixmatchToken

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "多來源線上搜尋",
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    FilledTonalButton(
                        onClick = { showSourcesSheet = true },
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier.testTag("open_sources_sheet_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Tune,
                            contentDescription = "設定歌詞來源與策略",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            "來源與策略",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "搜尋並手動套用逐字／同步歌詞（本機已快取歌詞請至設定選單管理）",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.78f)
                )
            }

            // Multi-source provider filter chips ordered by user's list preference
            item {
                val orderedFilters = remember(prefs.sourceConfigs) {
                    listOf(LyricsProviderFilter.ALL) + prefs.sourceConfigs.filter { it.enabled }.map { it.provider }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    orderedFilters.forEach { provider ->
                        FilterChip(
                            selected = selectedProvider == provider,
                            onClick = { onSelectProvider(provider, queryText) },
                            label = { Text(provider.label) },
                            modifier = Modifier.testTag("provider_filter_${provider.name.lowercase()}")
                        )
                    }
                }
            }

            // Prompt banner when Apple Music is chosen without a Media User Token
            if (selectedProvider == LyricsProviderFilter.APPLE_MUSIC && appleMusicToken.isBlank()) {
                item {
                    Surface(
                        onClick = { showTokenDialog = true },
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("apple_token_prompt_banner")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Key,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "使用 Apple Music 逐字歌詞需設定 Media User Token",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "點此貼上您的 media-user-token 並測試連線",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Online Search Bar
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = queryText,
                        onValueChange = { queryText = it },
                        placeholder = { Text("輸入歌名或歌手（例如：周杰倫 晴天）") },
                        singleLine = true,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Search,
                                contentDescription = stringResource(R.string.cd_search)
                            )
                        },
                        trailingIcon = {
                            if (queryText.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        queryText = ""
                                        onClearSearch()
                                    },
                                    modifier = Modifier.testTag("clear_search_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = stringResource(R.string.cd_clear_search)
                                    )
                                }
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onSearch(queryText) }),
                        shape = RoundedCornerShape(18.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Color(0xFF0E1019).copy(alpha = 0.48f),
                            unfocusedContainerColor = Color(0xFF0E1019).copy(alpha = 0.36f),
                            focusedBorderColor = Color.White.copy(alpha = 0.55f),
                            unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedLeadingIconColor = Color.White,
                            unfocusedLeadingIconColor = Color.White.copy(alpha = 0.72f),
                            focusedPlaceholderColor = Color.White.copy(alpha = 0.52f),
                            unfocusedPlaceholderColor = Color.White.copy(alpha = 0.52f)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("search_lyrics_input")
                    )

                    Button(
                        onClick = { onSearch(queryText) },
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                        modifier = Modifier.testTag("search_lyrics_submit")
                    ) {
                        Text("搜尋")
                    }
                }
            }

            // Import LRC / Custom Paste Row
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = onPickLrcFile,
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("import_lrc_file_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FolderOpen,
                            contentDescription = stringResource(R.string.cd_import_lrc),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("匯入歌詞檔")
                    }

                    OutlinedButton(
                        onClick = { showCreateDialog = true },
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("create_custom_lrc_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("貼上自訂歌詞")
                    }
                }
            }

            // Online Search Results Section
            when (searchState) {
                is SearchUiState.Loading -> {
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "正在向 ${selectedProvider.label} 搜尋同步與逐字歌詞…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                is SearchUiState.Error -> {
                    item {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = searchState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                }

                is SearchUiState.Results -> {
                    item {
                        Text(
                            text = "線上搜尋結果「${searchState.query}」(${searchState.items.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (searchState.items.isEmpty()) {
                        item {
                            Text(
                                text = "找不到相符歌詞，請嘗試切換上方來源或輸入更簡短的歌名",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        items(searchState.items.take(24), key = { it.uid }) { candidate ->
                            OnlineCandidateCard(
                                candidate = candidate,
                                isLoading = downloadingCandidateId == candidate.uid,
                                onDownloadAndPlay = { onSelectOnlineCandidate(candidate) }
                            )
                        }
                    }
                }

                SearchUiState.Idle -> {
                    item {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Color.White.copy(alpha = 0.05f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "輸入歌名與歌手搜尋各詞源，點擊結果即可立即下載並套用到目前播放。若需檢視或刪除本機快取，請點選首頁或舞台右上角「設定」→「管理已快取歌詞」。",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.72f),
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                }
            }

            // Expandable Source Fetch Diagnostic Log Section
            item {
                Surface(
                    onClick = { showFetchLogs = !showFetchLogs },
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFF0E1019).copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("library_toggle_fetch_logs")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "最近抓取診斷 Log (${fetchLogs.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = Color.White
                            )
                            Text(
                                text = "檢視每個詞源的查詢字串、HTTP 狀態、筆數、timingType 與失敗原因",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.68f)
                            )
                        }
                        Icon(
                            imageVector = if (showFetchLogs) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = "展開或收合診斷記錄",
                            tint = Color.White.copy(alpha = 0.8f)
                        )
                    }
                }
                if (showFetchLogs) {
                    Spacer(modifier = Modifier.height(8.dp))
                    SourceFetchLogList(logs = fetchLogs)
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    if (showCreateDialog) {
        LrcEditorDialog(
            initialTitle = "",
            initialArtist = "",
            initialLrc = "[00:02.50]<00:02.50>在<00:03.00>這<00:03.50>裡<00:04.00>貼<00:04.50>上<00:05.00>您<00:05.50>的<00:06.00>逐<00:06.50>字<00:07.00>歌<00:07.50>詞\n[00:09.00]支援 LRC / ELRC / YRC / QRC / TTML 格式",
            dialogTitle = "新增 / 貼上自訂歌詞",
            onDismiss = { showCreateDialog = false },
            onSave = { title, artist, raw ->
                onSaveCustomLrc(0L, title, artist, raw)
                showCreateDialog = false
            }
        )
    }

    if (showSourcesSheet) {
        LyricsSourcesSheet(
            prefs = prefs,
            onDismiss = { showSourcesSheet = false },
            onSourceConfigsChange = onSourceConfigsChange,
            onSelectionStrategyChange = onSelectionStrategyChange,
            onMinMatchLevelChange = onMinMatchLevelChange,
            onPreferredMatchLevelChange = onPreferredMatchLevelChange,
            onUnavailableActionChange = onUnavailableActionChange,
            onPreferWordByWordChange = onPreferWordByWordChange,
            onWordByWordDisplayChange = onWordByWordDisplayChange,
            onOpenTokenDialog = {
                showSourcesSheet = false
                showTokenDialog = true
            }
        )
    }

    if (showTokenDialog) {
        ProviderTokenDialog(
            initialAppleToken = appleMusicToken,
            initialMusixmatchToken = musixmatchToken,
            onDismiss = { showTokenDialog = false },
            onVerifyAppleToken = onVerifyAppleMusicToken,
            onSave = onSaveProviderTokens
        )
    }
}

@Composable
private fun OnlineCandidateCard(
    candidate: OnlineLyricCandidate,
    isLoading: Boolean,
    onDownloadAndPlay: () -> Unit
) {
    Surface(
        onClick = onDownloadAndPlay,
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF0E1019).copy(alpha = 0.42f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("online_track_${candidate.uid}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = candidate.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = listOfNotNull(
                        candidate.artist.takeIf { it.isNotBlank() },
                        candidate.album.takeIf { it.isNotBlank() }
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = when {
                            candidate.hasWordTiming -> MaterialTheme.colorScheme.primaryContainer
                            candidate.isSynced -> MaterialTheme.colorScheme.tertiaryContainer
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        }
                    ) {
                        Text(
                            text = candidate.providerBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = when {
                                candidate.hasWordTiming -> MaterialTheme.colorScheme.onPrimaryContainer
                                candidate.isSynced -> MaterialTheme.colorScheme.onTertiaryContainer
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    if (candidate.durationMs > 0L) {
                        Text(
                            text = formatMillis(candidate.durationMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 3.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            if (isLoading) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
            } else {
                Icon(
                    imageVector = Icons.Filled.CloudDownload,
                    contentDescription = "下載並套用",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@Composable
private fun LrcEditorDialog(
    initialTitle: String,
    initialArtist: String,
    initialLrc: String,
    dialogTitle: String,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var title by remember { mutableStateOf(initialTitle) }
    var artist by remember { mutableStateOf(initialArtist) }
    var rawLrc by remember { mutableStateOf(initialLrc) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(dialogTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("歌曲名稱") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = artist,
                    onValueChange = { artist = it },
                    label = { Text("歌手 / 演出者") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = rawLrc,
                    onValueChange = { rawLrc = it },
                    label = { Text("LRC / YRC / QRC / TTML 內容") },
                    minLines = 6,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(title, artist, rawLrc) },
                modifier = Modifier.testTag("save_lrc_dialog_button")
            ) {
                Text("儲存並套用")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}
