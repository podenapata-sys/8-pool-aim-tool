package com.poolaim.assistant.data

import com.poolaim.assistant.engine.PocketId
import com.poolaim.assistant.engine.Spin
import com.poolaim.assistant.engine.TableLayout
import com.poolaim.assistant.engine.TableSize
import kotlinx.coroutines.flow.Flow
import java.util.UUID

/** Domain model for a saved table setup. */
data class SavedShot(
    val id: Long,
    val uuid: String,
    val name: String,
    val notes: String,
    val tableSize: TableSize,
    val layout: TableLayout,
    val targetBallId: Int?,
    val pocketId: PocketId?,
    val spin: Spin,
    val power: Double,
    val createdAt: Long,
    val updatedAt: Long,
)

fun SavedShotEntity.toDomain() = SavedShot(
    id, uuid, name, notes,
    TableSize.values().firstOrNull { it.name == tableSize } ?: TableSize.NINE_FT,
    TableLayout.decode(layout), targetBallId,
    PocketId.values().firstOrNull { it.name == pocketId },
    Spin(spinSide, spinVertical), power, createdAt, updatedAt,
)

/** Local-first repository. Room is the source of truth; cloud sync is layered on top. */
class ShotRepository(private val db: AppDatabase, private val clock: () -> Long = System::currentTimeMillis) {

    val savedShots: Flow<List<SavedShotEntity>> = db.savedShots().observeAll()
    val history: Flow<List<ShotHistoryEntity>> = db.history().observeRecent()
    val progress: Flow<List<PracticeProgressEntity>> = db.progress().observeAll()

    suspend fun saveShot(
        name: String, notes: String, size: TableSize, layout: TableLayout,
        targetBallId: Int?, pocketId: PocketId?, spin: Spin, power: Double,
    ): Long {
        val now = clock()
        val entity = SavedShotEntity(
            uuid = UUID.randomUUID().toString(),
            name = name.trim().ifBlank { "Untitled shot" }.take(80),
            notes = notes.trim().take(1000),
            tableSize = size.name, layout = layout.encode(),
            targetBallId = targetBallId, pocketId = pocketId?.name,
            spinSide = spin.side, spinVertical = spin.vertical, power = power,
            createdAt = now, updatedAt = now,
        )
        return db.savedShots().insert(entity)
    }

    suspend fun getShot(id: Long): SavedShot? = db.savedShots().byId(id)?.takeIf { !it.deleted }?.toDomain()
    suspend fun deleteShot(id: Long) = db.savedShots().markDeleted(id, clock())
    suspend fun renameShot(id: Long, name: String, notes: String) =
        db.savedShots().rename(id, name.trim().ifBlank { "Untitled shot" }.take(80), notes.trim().take(1000), clock())

    suspend fun recordHistory(
        source: String, description: String, targetBallId: Int?, pocketId: PocketId?,
        cutAngle: Double?, difficulty: String?, potted: Boolean, success: Boolean?, layout: TableLayout,
    ) {
        db.history().insert(
            ShotHistoryEntity(
                uuid = UUID.randomUUID().toString(), timestamp = clock(), source = source, description = description,
                targetBallId = targetBallId, pocketId = pocketId?.name, cutAngleDeg = cutAngle, difficulty = difficulty,
                potted = potted, success = success, layout = layout.encode(),
            ),
        )
    }

    suspend fun clearHistory() = db.history().clear()

    suspend fun recordPracticeAttempt(scenarioId: String, success: Boolean, score: Int) {
        val now = clock()
        val old = db.progress().byId(scenarioId)
        db.progress().upsert(
            PracticeProgressEntity(
                scenarioId = scenarioId,
                attempts = (old?.attempts ?: 0) + 1,
                successes = (old?.successes ?: 0) + if (success) 1 else 0,
                bestScore = maxOf(old?.bestScore ?: 0, score),
                completed = (old?.completed ?: false) || success,
                lastPlayed = now, updatedAt = now,
            ),
        )
    }

    internal val database get() = db
}
