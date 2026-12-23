package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LyricDao {
    @Query("SELECT * FROM cached_lyrics ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<CachedLyricEntity>>

    @Query("SELECT * FROM cached_lyrics WHERE LOWER(title) = LOWER(:title) AND LOWER(artist) = LOWER(:artist) ORDER BY updatedAt DESC LIMIT 1")
    suspend fun findByTitleAndArtist(title: String, artist: String): CachedLyricEntity?

    @Query("SELECT * FROM cached_lyrics WHERE LOWER(title) = LOWER(:title) AND LOWER(artist) = LOWER(:artist) AND timingType = :timingType ORDER BY updatedAt DESC LIMIT 1")
    suspend fun findByTitleArtistAndTiming(title: String, artist: String, timingType: String): CachedLyricEntity?

    @Query("SELECT * FROM cached_lyrics WHERE LOWER(title) = LOWER(:title) AND LOWER(artist) = LOWER(:artist) ORDER BY updatedAt DESC")
    suspend fun findAllByTitleAndArtist(title: String, artist: String): List<CachedLyricEntity>

    @Query("SELECT * FROM cached_lyrics WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): CachedLyricEntity?

    @Query("SELECT COUNT(*) FROM cached_lyrics")
    suspend fun count(): Int

    @Query("SELECT * FROM cached_lyrics")
    suspend fun getAllOnce(): List<CachedLyricEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: CachedLyricEntity): Long

    @Query("DELETE FROM cached_lyrics WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM cached_lyrics WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("DELETE FROM cached_lyrics")
    suspend fun deleteAll()
}
