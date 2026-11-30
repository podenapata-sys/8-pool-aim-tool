package com.poolaim.assistant.ui

import com.poolaim.assistant.engine.AimEngine
import com.poolaim.assistant.engine.AimTrace
import com.poolaim.assistant.engine.Ball
import com.poolaim.assistant.engine.Difficulty
import com.poolaim.assistant.engine.DifficultyResult
import com.poolaim.assistant.engine.PhysicsSimulator
import com.poolaim.assistant.engine.PocketId
import com.poolaim.assistant.engine.PowerScale
import com.poolaim.assistant.engine.ShotGeometry
import com.poolaim.assistant.engine.ShotParams
import com.poolaim.assistant.engine.SimResult
import com.poolaim.assistant.engine.Spin
import com.poolaim.assistant.engine.TableLayout
import com.poolaim.assistant.engine.TableSpec
import com.poolaim.assistant.engine.Vec2
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

enum class AimMode(val label: String) { GHOST("Auto (ghost ball)"), MANUAL("Manual aim") }

data class ShotConfig(
    val targetBallId: Int? = null,
    val pocketId: PocketId? = null,
    val spin: Spin = Spin.CENTER,
    val power: Double = 0.45,
    val aimMode: AimMode = AimMode.GHOST,
    /** Manual aim direction (unit vector) used when aimMode == MANUAL. */
    val manualDirection: Vec2? = null,
)

data class ShotAnalysis(
    val spec: TableSpec,
    val layout: TableLayout,
    val config: ShotConfig,
    val geometry: ShotGeometry?,
    val difficulty: DifficultyResult?,
    val aimDirection: Vec2?,
    val trace: AimTrace?,
    /** Physics estimate of the current shot (null when no aim is defined). */
    val prediction: SimResult?,
)

/**
 * Holds one editable table + shot configuration and derives the analysis on a background
 * dispatcher. Intermediate states during a drag are conflated so the UI never queues work.
 */
class ShotSession(
    scope: CoroutineScope,
    val spec: StateFlow<TableSpec>,
    initialLayout: TableLayout,
    initialConfig: ShotConfig = ShotConfig(),
) {
    private val _layout = MutableStateFlow(initialLayout)
    val layout: StateFlow<TableLayout> = _layout.asStateFlow()
    private val _config = MutableStateFlow(initialConfig)
    val config: StateFlow<ShotConfig> = _config.asStateFlow()
    private val undoStack = ArrayDeque<TableLayout>()
    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()

    val analysis: StateFlow<ShotAnalysis?> = combine(spec, _layout, _config) { s, l, c -> Triple(s, l, c) }
        .conflate()
        .map { (s, l, c) -> compute(s, l, c) }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.Eagerly, null)

    val currentSpec: TableSpec get() = spec.value

    private fun pushUndo() {
        undoStack.addLast(_layout.value)
        while (undoStack.size > 30) undoStack.removeFirst()
        _canUndo.value = true
    }

    fun undo() {
        val prev = undoStack.removeLastOrNull() ?: return
        _layout.value = prev
        _canUndo.value = undoStack.isNotEmpty()
    }

    /** Call once at the start of a drag so the whole drag is one undo step. */
    fun beginEdit() = pushUndo()

    fun moveBall(id: Int, p: Vec2) { _layout.value = _layout.value.moveBall(currentSpec, id, p) }

    fun selectTarget(id: Int) {
        if (id == Ball.CUE_ID || !_layout.value.contains(id)) return
        val best = bestPocketFor(id)
        _config.value = _config.value.copy(targetBallId = id, pocketId = best ?: _config.value.pocketId, manualDirection = null)
    }

    fun selectPocket(id: PocketId) { _config.value = _config.value.copy(pocketId = id) }
    fun setSpin(spin: Spin) { _config.value = _config.value.copy(spin = spin.clamped()) }
    fun setPower(p: Double) { _config.value = _config.value.copy(power = p.coerceIn(0.0, 1.0)) }

    fun setAimMode(mode: AimMode) {
        val c = _config.value
        val dir = if (mode == AimMode.MANUAL) c.manualDirection ?: analysis.value?.aimDirection else c.manualDirection
        _config.value = c.copy(aimMode = mode, manualDirection = dir)
    }

    /** Manual aim toward a table point (finger position). */
    fun aimAt(p: Vec2) {
        val cue = _layout.value.cueBall?.position ?: return
        val dir = (p - cue).normalizedOrNull() ?: return
        _config.value = _config.value.copy(aimMode = AimMode.MANUAL, manualDirection = dir)
    }

    fun rotateAim(deg: Double) {
        val base = _config.value.manualDirection ?: analysis.value?.aimDirection ?: return
        _config.value = _config.value.copy(aimMode = AimMode.MANUAL, manualDirection = AimEngine.rotateDeg(base, deg))
    }

    /** Snap manual aim to the exact ghost-ball line. */
    fun snapToGhost() { _config.value = _config.value.copy(aimMode = AimMode.GHOST, manualDirection = null) }

    fun addBall(id: Int): Boolean {
        if (_layout.value.contains(id)) return false
        val spec = currentSpec
        val preferred = if (id == Ball.CUE_ID) spec.headSpot else spec.footSpot
        val spot = _layout.value.findFreeSpot(spec, preferred) ?: return false
        pushUndo()
        _layout.value = _layout.value.withBall(Ball(id, spot))
        return true
    }

    fun removeBall(id: Int) {
        if (!_layout.value.contains(id)) return
        pushUndo()
        _layout.value = _layout.value.without(id)
        if (_config.value.targetBallId == id) _config.value = _config.value.copy(targetBallId = null)
    }

    fun reset(layout: TableLayout, config: ShotConfig? = null) {
        pushUndo()
        _layout.value = layout
        _config.value = config ?: _config.value.copy(targetBallId = null, manualDirection = null)
    }

    fun setConfig(config: ShotConfig) { _config.value = config }

    /** Apply the end position of a simulated shot. A scratched cue ball returns to the head spot. */
    fun applyResult(result: SimResult) {
        pushUndo()
        var l = result.finalLayout
        if (result.cueScratched) {
            val spot = l.findFreeSpot(currentSpec, currentSpec.headSpot)
            if (spot != null) l = l.withBall(Ball(Ball.CUE_ID, spot))
        }
        _layout.value = l
        val c = _config.value
        _config.value = c.copy(targetBallId = c.targetBallId?.takeIf { l.contains(it) }, manualDirection = null)
    }

    fun bestPocketFor(id: Int): PocketId? {
        val spec = currentSpec
        return spec.pockets.mapNotNull { p ->
            val g = AimEngine.analyze(spec, _layout.value, id, p.id) ?: return@mapNotNull null
            if (!g.isPossible) null else p.id to Difficulty.evaluate(g, spec.ballRadius).aimToleranceDeg
        }.maxByOrNull { it.second }?.first
    }

    companion object {
        fun compute(spec: TableSpec, layout: TableLayout, config: ShotConfig): ShotAnalysis {
            val target = config.targetBallId?.takeIf { it != Ball.CUE_ID && layout.contains(it) }
            val geometry = if (target != null && config.pocketId != null) AimEngine.analyze(spec, layout, target, config.pocketId) else null
            val difficulty = geometry?.let { Difficulty.evaluate(it, spec.ballRadius) }
            val dir = when (config.aimMode) {
                AimMode.GHOST -> geometry?.aimDirection
                AimMode.MANUAL -> config.manualDirection ?: geometry?.aimDirection
            }
            val trace = dir?.let { AimEngine.traceAim(spec, layout, it) }
            val prediction = if (dir != null && layout.cueBall != null) {
                PhysicsSimulator(spec).simulate(layout, ShotParams(dir, PowerScale.speedFor(config.power), config.spin))
            } else null
            return ShotAnalysis(spec, layout, config, geometry, difficulty, dir, trace, prediction)
        }
    }
}
