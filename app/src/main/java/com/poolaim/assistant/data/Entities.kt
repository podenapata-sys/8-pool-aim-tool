package com.poolaim.assistant.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "saved_shots", indices = [Index(value = ["uuid"], unique = true)])
data class SavedShotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uuid: String,
    val name: String,
    val notes: String,
    val tableSize: String,
    /** TableLayout.encode() */
    val layout: String,
    val targetBallId: Int?,
    val pocketId: String?,
    val spinSide: Double,
    val spinVertical: Double,
    val power: Double,
    val createdAt: Long,
    val updatedAt: Long,
    /** Tombstone so deletions can be propagated to the cloud backup. */
    val deleted: Boolean = false,
)

@Entity(tableName = "shot_history", indices = [Index(value = ["uuid"], unique = true)])
data class ShotHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uuid: String,
    val timestamp: Long,
    /** Screen / mode that produced the shot, e.g. "Practice Table", "Beginner: b04". */
    val source: String,
    val description: String,
    val targetBallId: Int?,
    val pocketId: String?,
    val cutAngleDeg: Double?,
    val difficulty: String?,
    val potted: Boolean,
    val success: Boolean?,
    val layout: String,
)

@Entity(tableName = "practice_progress")
data class PracticeProgressEntity(
    @PrimaryKey val scenarioId: String,
    val attempts: Int,
    val successes: Int,
    val bestScore: Int,
    val completed: Boolean,
    val lastPlayed: Long,
    val updatedAt: Long,
)
