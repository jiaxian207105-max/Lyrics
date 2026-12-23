package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.CachedLyricEntity

/**
 * Dedicated cached lyrics manager sheet launched from Settings.
 * Separates local cache inspection / editing / single & batch deletion cleanly from online lyrics search.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CacheManagerSheet(
    currentTrackId: Long?,
    libraryTracks: List<CachedLyricEntity>,
    onDismiss: () -> Unit,
    onSelectCachedTrack: (CachedLyricEntity) -> Unit,
    onDeleteTrack: (Long) -> Unit,
    onDeleteTracks: (List<Long>) -> Unit,
    onClearAutoCacheOnly: () -> Unit,
    onSaveCustomLrc: (id: Long, title: String, artist: String, rawLrc: String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var isBatchMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }
    var editingEntity by remember { mutableStateOf<CachedLyricEntity?>(null) }

    val validIds = remember(libraryTracks) { libraryTracks.map { it.id }.toSet() }
    val effectiveSelectedIds = remember(selectedIds, validIds) { selectedIds.intersect(validIds) }
    val allSelected = libraryTracks.isNotEmpty() && effectiveSelectedIds.size == libraryTracks.size

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF141622),
        contentColor = Color.White,
        scrimColor = Color.Black.copy(alpha = 0.35f)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 600.dp)
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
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
                        tint = Color(0xFF34D399),
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "本機已快取歌詞 (${libraryTracks.size})",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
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
                        modifier = Modifier.testTag("cache_manager_toggle_batch_button")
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

            OutlinedButton(
                onClick = onClearAutoCacheOnly,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("cache_manager_clear_auto_button")
            ) {
                Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("清除自動歌詞快取（保留手動匯入／編輯／選定）")
            }

            if (isBatchMode && libraryTracks.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color.White.copy(alpha = 0.08f),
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
                            modifier = Modifier.testTag("cache_manager_select_all_button")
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
                            modifier = Modifier.testTag("cache_manager_batch_delete_trigger")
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

            if (libraryTracks.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color.White.copy(alpha = 0.05f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "目前尚無本機快取歌詞。播放歌曲或搜尋並套用歌詞後會自動顯示於此。",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.7f),
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                ) {
                    items(libraryTracks, key = { "cache_mgr_${it.id}" }) { entity ->
                        val isSelected = entity.id == currentTrackId
                        val isChecked = entity.id in effectiveSelectedIds
                        CachedTrackManagerCard(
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
                                    onDismiss()
                                }
                            },
                            onEdit = { editingEntity = entity },
                            onDelete = { onDeleteTrack(entity.id) }
                        )
                    }
                }
            }
        }
    }

    editingEntity?.let { entity ->
        var title by remember(entity.id) { mutableStateOf(entity.title) }
        var artist by remember(entity.id) { mutableStateOf(entity.artist) }
        var rawLrc by remember(entity.id) { mutableStateOf(entity.rawLrc) }

        AlertDialog(
            onDismissRequest = { editingEntity = null },
            title = { Text("編輯快取歌詞") },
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
                    onClick = {
                        onSaveCustomLrc(entity.id, title, artist, rawLrc)
                        editingEntity = null
                    },
                    modifier = Modifier.testTag("cache_manager_save_edit_button")
                ) {
                    Text("儲存並套用")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingEntity = null }) {
                    Text("取消")
                }
            }
        )
    }

    if (showBatchDeleteConfirm && effectiveSelectedIds.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { showBatchDeleteConfirm = false },
            title = { Text("確認批量刪除？") },
            text = {
                Text("即將從本機快取移除 ${effectiveSelectedIds.size} 首歌詞，此動作無法復原。")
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
                    modifier = Modifier.testTag("cache_manager_batch_delete_confirm")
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
private fun CachedTrackManagerCard(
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
        shape = RoundedCornerShape(18.dp),
        color = if (highlighted) {
            if (isBatchMode) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.34f)
            else Color.White.copy(alpha = 0.16f)
        } else {
            Color.White.copy(alpha = 0.06f)
        },
        border = BorderStroke(
            width = if (highlighted) 1.5.dp else 1.dp,
            color = if (highlighted) {
                if (isBatchMode) MaterialTheme.colorScheme.error.copy(alpha = 0.65f)
                else Color(0xFF34D399).copy(alpha = 0.65f)
            } else {
                Color.White.copy(alpha = 0.12f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("cached_track_${entity.id}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(
                start = if (isBatchMode) 6.dp else 14.dp,
                end = if (isBatchMode) 12.dp else 4.dp,
                top = 8.dp,
                bottom = 8.dp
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
                            tint = Color(0xFF34D399),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = entity.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${entity.artist} · ${entity.source}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.68f),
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
                        tint = Color.White.copy(alpha = 0.78f)
                    )
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("delete_track_${entity.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = stringResource(R.string.cd_delete_track),
                        tint = Color.White.copy(alpha = 0.78f)
                    )
                }
            }
        }
    }
}
