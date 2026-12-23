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
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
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
import com.example.data.local.CachedLyricEntity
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

@Composable
fun LibrarySearchScreen(
    currentTrackId: Long?,
    libraryTracks: List<CachedLyricEntity>,
    selectedProvider: LyricsProviderFilter,
    searchState: SearchUiState,
    downloadingCandidateId: String?,
    prefs: DisplayPreferences,
    fetchLogs: List<SourceFetchLog> = emptyList(),
    onSelectProvider: (LyricsProviderFilter, String) -> Unit,
    onSearch: (String) -> Unit,
    onClearSearch: () -> Unit,
    onSelectOnlineCandidate: (OnlineLyricCandidate) -> Unit,
    onSelectCachedTrack: (CachedLyricEntity) -> Unit,
    onDeleteTrack: (Long) -> Unit,
    onDeleteTracks: (List<Long>) -> Unit,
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
    var editingEntity by remember { mutableStateOf<CachedLyricEntity?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showTokenDialog by remember { mutableStateOf(false) }
    var showSourcesSheet by remember { mutableStateOf(false) }
    var isBatchMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }
    var showFetchLogs by remember { mutableStateOf(false) }
    val appleMusicToken = prefs.appleMusicToken
    val musixmatchToken = prefs.musixmatchToken

    val validIds = remember(libraryTracks) { libraryTracks.map { it.id }.toSet() }
    val effectiveSelectedIds = remember(selectedIds, validIds) { selectedIds.intersect(validIds) }
    val allSelected = libraryTracks.isNotEmpty() && effectiveSelectedIds.size == libraryTracks.size

    BackHandler(enabled = isBatchMode) {
        isBatchMode = false
        selectedIds = emptySet()
    }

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
                        text = "多來源搜尋與本機曲庫",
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
                    text = "目前策略：${prefs.selectionStrategy.label} · 點右上角可排序詞源與逐字開關",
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

            // Import LRC / Custom Editor Row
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

                SearchUiState.Idle -> Unit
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

            // Cached Local Library Header
            item {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.LibraryMusic,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "本機已快取歌詞 (${libraryTracks.size})",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (libraryTracks.isNotEmpty()) {
                        TextButton(
                            onClick = {
                                isBatchMode = !isBatchMode
                                selectedIds = emptySet()
                            },
                            modifier = Modifier.testTag("toggle_batch_delete_button")
                        ) {
                            Icon(
                                imageVector = if (isBatchMode) Icons.Filled.Close else Icons.Filled.Checklist,
                                contentDescription = if (isBatchMode) "結束批量管理" else "批量管理快取",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isBatchMode) "完成" else "批量管理")
                        }
                    }
                }

                if (isBatchMode && libraryTracks.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFF0E1019).copy(alpha = 0.6f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            TextButton(
                                onClick = {
                                    selectedIds = if (allSelected) emptySet() else validIds
                                },
                                modifier = Modifier.testTag("batch_select_all_button")
                            ) {
                                Text(if (allSelected) "取消全選" else "全選 (${libraryTracks.size})")
                            }

                            Button(
                                onClick = { showBatchDeleteConfirm = true },
                                enabled = effectiveSelectedIds.isNotEmpty(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError
                                ),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                modifier = Modifier.testTag("batch_delete_confirm_trigger")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Delete,
                                    contentDescription = "刪除所選快取歌詞",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("刪除 (${effectiveSelectedIds.size})")
                            }
                        }
                    }
                }
            }

            items(libraryTracks, key = { "local_${it.id}" }) { entity ->
                val isSelected = entity.id == currentTrackId
                val isChecked = entity.id in effectiveSelectedIds
                CachedTrackCard(
                    entity = entity,
                    isSelected = isSelected,
                    isBatchMode = isBatchMode,
                    isChecked = isChecked,
                    onClick = {
                        if (isBatchMode) {
                            selectedIds = if (isChecked) {
                                effectiveSelectedIds - entity.id
                            } else {
                                effectiveSelectedIds + entity.id
                            }
                        } else {
                            onSelectCachedTrack(entity)
                        }
                    },
                    onEdit = { editingEntity = entity },
                    onDelete = { onDeleteTrack(entity.id) }
                )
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

    editingEntity?.let { entity ->
        LrcEditorDialog(
            initialTitle = entity.title,
            initialArtist = entity.artist,
            initialLrc = entity.rawLrc,
            dialogTitle = "編輯同步歌詞",
            onDismiss = { editingEntity = null },
            onSave = { title, artist, raw ->
                onSaveCustomLrc(entity.id, title, artist, raw)
                editingEntity = null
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

    if (showBatchDeleteConfirm && effectiveSelectedIds.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { showBatchDeleteConfirm = false },
            title = { Text("確認批量刪除？") },
            text = {
                Text("即將從本機曲庫移除 ${effectiveSelectedIds.size} 首已快取歌詞，此動作無法復原。")
            },
            confirmButton = {
                Button(
                    onClick = {
                        val toDelete = effectiveSelectedIds.toList()
                        showBatchDeleteConfirm = false
                        isBatchMode = false
                        selectedIds = emptySet()
                        onDeleteTracks(toDelete)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("batch_delete_dialog_confirm")
                ) {
                    Text("確認刪除")
                }
            },
            dismissButton = {
                TextButton(onClick = { showBatchDeleteConfirm = false }) {
                    Text("取消")
                }
            }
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
                    contentDescription = "下載並播放",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@Composable
private fun CachedTrackCard(
    entity: CachedLyricEntity,
    isSelected: Boolean,
    isBatchMode: Boolean,
    isChecked: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val highlighted = if (isBatchMode) isChecked else isSelected
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = if (highlighted) {
            if (isBatchMode) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.34f)
            else Color.White.copy(alpha = 0.18f)
        } else {
            Color(0xFF0E1019).copy(alpha = 0.42f)
        },
        border = BorderStroke(
            width = if (highlighted) 1.5.dp else 1.dp,
            color = if (highlighted) {
                if (isBatchMode) MaterialTheme.colorScheme.error.copy(alpha = 0.65f)
                else Color.White.copy(alpha = 0.48f)
            } else {
                Color.White.copy(alpha = 0.14f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("cached_track_${entity.id}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(
                start = if (isBatchMode) 6.dp else 16.dp,
                end = if (isBatchMode) 14.dp else 6.dp,
                top = 10.dp,
                bottom = 10.dp
            )
        ) {
            if (isBatchMode) {
                Checkbox(
                    checked = isChecked,
                    onCheckedChange = { onClick() },
                    modifier = Modifier.testTag("batch_checkbox_${entity.id}")
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isSelected && !isBatchMode) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = "目前播放",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = entity.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "${entity.artist} · ${entity.source}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!isBatchMode) {
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.testTag("edit_track_${entity.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.EditNote,
                        contentDescription = stringResource(R.string.cd_edit_lrc),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("delete_track_${entity.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = stringResource(R.string.cd_delete_track),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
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
