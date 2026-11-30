package com.poolaim.assistant.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.poolaim.assistant.PoolAimApp
import com.poolaim.assistant.data.AppSettings
import com.poolaim.assistant.data.PlayerMode
import com.poolaim.assistant.data.SavedShot
import com.poolaim.assistant.data.toDomain
import com.poolaim.assistant.engine.SimResult
import com.poolaim.assistant.engine.TableLayout
import com.poolaim.assistant.engine.TableSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** App-wide state: settings, the shared practice table, library and account. */
class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as PoolAimApp).container
    val repository = container.repository
    val cloud = container.cloud
    val settings: StateFlow<AppSettings> = container.settings.settings

    val spec: StateFlow<TableSpec> = settings.map { TableSpec(it.tableSize) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, TableSpec(settings.value.tableSize))

    /** The shared table used by Practice Table and all Medium-mode tools. */
    val table = ShotSession(viewModelScope, spec, TableLayout.practiceDefault(spec.value))

    val savedShots = repository.savedShots.map { list -> list.map { it.toDomain() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val history = repository.history.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val progress = repository.progress.map { l -> l.associateBy { it.scenarioId } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    /** Set when a saved shot should be replayed on the practice table. */
    private val _pendingReplay = MutableStateFlow(false)
    val pendingReplay: StateFlow<Boolean> = _pendingReplay.asStateFlow()
    fun consumeReplay() { _pendingReplay.value = false }

    private var lastSpec = spec.value
    init {
        // When the table size changes, rescale the shared table so balls keep their relative spots.
        viewModelScope.launch {
            spec.collect { s ->
                if (s.size != lastSpec.size) {
                    val old = lastSpec
                    val scaled = TableLayout(table.layout.value.balls.map {
                        it.copy(position = s.clampToTable(com.poolaim.assistant.engine.Vec2(it.position.x / old.width * s.width, it.position.y / old.length * s.length)))
                    })
                    table.reset(scaled)
                    lastSpec = s
                }
            }
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) = container.settings.update(transform)
    fun setPlayerMode(mode: PlayerMode) = updateSettings { it.copy(playerMode = mode) }

    fun saveCurrentShot(name: String, notes: String, onSaved: (Long) -> Unit = {}) {
        val cfg = table.config.value
        viewModelScope.launch {
            val id = repository.saveShot(name, notes, spec.value.size, table.layout.value, cfg.targetBallId, cfg.pocketId, cfg.spin, cfg.power)
            onSaved(id)
            autoSync()
        }
    }

    fun loadShot(shot: SavedShot, replay: Boolean = false) {
        if (shot.tableSize != spec.value.size) updateSettings { it.copy(tableSize = shot.tableSize) }
        lastSpec = TableSpec(shot.tableSize)
        table.reset(shot.layout, ShotConfig(shot.targetBallId, shot.pocketId, shot.spin, shot.power))
        _pendingReplay.value = replay
    }

    fun deleteShot(id: Long) = viewModelScope.launch { repository.deleteShot(id); autoSync() }
    fun renameShot(id: Long, name: String, notes: String) = viewModelScope.launch { repository.renameShot(id, name, notes) }
    fun clearHistory() = viewModelScope.launch { repository.clearHistory() }

    fun recordShot(source: String, result: SimResult, success: Boolean? = null, analysis: ShotAnalysis? = table.analysis.value) {
        val g = analysis?.geometry
        val target = analysis?.config?.targetBallId
        val potted = result.pocketed.keys.filter { it != 0 }
        val desc = buildString {
            append(if (potted.isEmpty()) "No ball pocketed" else "Pocketed ${potted.joinToString()}")
            if (result.cueScratched) append(" · scratch")
        }
        viewModelScope.launch {
            repository.recordHistory(source, desc, target, analysis?.config?.pocketId, g?.cutAngleDeg, analysis?.difficulty?.level?.label,
                target != null && result.pocketed.containsKey(target), success, analysis?.layout ?: table.layout.value)
        }
    }

    fun recordPractice(scenarioId: String, success: Boolean, score: Int) = viewModelScope.launch {
        repository.recordPracticeAttempt(scenarioId, success, score); autoSync()
    }

    fun signInAnonymously() = viewModelScope.launch { cloud.signInAnonymously() }
    fun signInWithGoogle(activity: Context) = viewModelScope.launch { cloud.signInWithGoogle(activity) }
    fun signOut() = cloud.signOut()
    fun syncNow() = viewModelScope.launch { cloud.syncNow() }

    private suspend fun autoSync() {
        if (settings.value.cloudSyncEnabled && cloud.state.value.signedIn) cloud.syncNow()
    }

}
