package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "cached_lyrics")
data class CachedLyricEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0L,
    val rawLrc: String,
    val source: String = "本地",
    val timingType: String = "line",
    val updatedAt: Long = System.currentTimeMillis()
)
