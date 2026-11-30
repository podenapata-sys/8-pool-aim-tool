package com.poolaim.assistant.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface SavedShotDao {
    @Query("SELECT * FROM saved_shots WHERE deleted = 0 ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<SavedShotEntity>>

    @Query("SELECT * FROM saved_shots")
    suspend fun allIncludingDeleted(): List<SavedShotEntity>

    @Query("SELECT * FROM saved_shots WHERE id = :id")
    suspend fun byId(id: Long): SavedShotEntity?

    @Query("SELECT * FROM saved_shots WHERE uuid = :uuid")
    suspend fun byUuid(uuid: String): SavedShotEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(shot: SavedShotEntity): Long

    @Upsert
    suspend fun upsert(shot: SavedShotEntity)

    @Query("UPDATE saved_shots SET deleted = 1, updatedAt = :now WHERE id = :id")
    suspend fun markDeleted(id: Long, now: Long)

    @Query("UPDATE saved_shots SET name = :name, notes = :notes, updatedAt = :now WHERE id = :id")
    suspend fun rename(id: Long, name: String, notes: String, now: Long)
}

@Dao
interface ShotHistoryDao {
    @Query("SELECT * FROM shot_history ORDER BY timestamp DESC LIMIT 500")
    fun observeRecent(): Flow<List<ShotHistoryEntity>>

    @Query("SELECT * FROM shot_history")
    suspend fun all(): List<ShotHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(item: ShotHistoryEntity): Long

    @Query("DELETE FROM shot_history")
    suspend fun clear()
}

@Dao
interface PracticeProgressDao {
    @Query("SELECT * FROM practice_progress")
    fun observeAll(): Flow<List<PracticeProgressEntity>>

    @Query("SELECT * FROM practice_progress")
    suspend fun all(): List<PracticeProgressEntity>

    @Query("SELECT * FROM practice_progress WHERE scenarioId = :id")
    suspend fun byId(id: String): PracticeProgressEntity?

    @Upsert
    suspend fun upsert(p: PracticeProgressEntity)
}
