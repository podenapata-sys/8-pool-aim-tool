package com.poolaim.assistant.ui.screens

import android.app.Activity
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.poolaim.assistant.data.PlayerMode
import com.poolaim.assistant.engine.PhysicsSimulator
import com.poolaim.assistant.engine.PowerScale
import com.poolaim.assistant.engine.Spin
import com.poolaim.assistant.engine.TableLayout
import com.poolaim.assistant.ui.AimMode
import com.poolaim.assistant.ui.AimOverlays
import com.poolaim.assistant.ui.AppViewModel
import com.poolaim.assistant.ui.FullscreenState
import com.poolaim.assistant.ui.OverlayLevel
import com.poolaim.assistant.ui.components.ChipRow
import com.poolaim.assistant.ui.components.EstimateNote
import com.poolaim.assistant.ui.components.InfoCard
import com.poolaim.assistant.ui.components.PowerSlider
import com.poolaim.assistant.ui.components.ScreenScaffold
import com.poolaim.assistant.ui.components.SpinControl
import com.poolaim.assistant.ui.components.rememberShotPlayer
import com.poolaim.assistant.ui.table.PoolTable
import com.poolaim.assistant.ui.table.TableInteraction

@Composable
fun PracticeTableScreen(vm: AppViewModel, fullscreen: FullscreenState, onBack: (() -> Unit)?, onNavigate: (String) -> Unit) {
    val session = vm.table
    val spec by vm.spec.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val layout by session.layout.collectAsStateWithLifecycle()
    val config by session.config.collectAsStateWithLifecycle()
    val analysis by session.analysis.collectAsStateWithLifecycle()
    val canUndo by session.canUndo.collectAsStateWithLifecycle()
    val pendingReplay by vm.pendingReplay.collectAsStateWithLifecycle()
    val player = rememberShotPlayer()
    val dragging = remember { BooleanArray(1) }
    var message by remember { mutableStateOf<String?>(null) }
    var showSave by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }
    var resetMenu by remember { mutableStateOf(false) }
    val beginner = settings.playerMode == PlayerMode.BEGINNER
    val level = if (beginner) OverlayLevel.BEGINNER else OverlayLevel.ADVANCED

    // Fullscreen practice: hide system bars and the bottom navigation.
    LaunchedEffect(settings.fullscreenPractice) { fullscreen.enabled = settings.fullscreenPractice }
    val view = LocalView.current
    val activity = LocalContext.current as? Activity
    DisposableEffect(fullscreen.enabled) {
        val window = activity?.window
        if (window != null) {
            val ctl = WindowCompat.getInsetsController(window, view)
            if (fullscreen.enabled) {
                ctl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                ctl.hide(WindowInsetsCompat.Type.systemBars())
            } else ctl.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { if (window != null) WindowCompat.getInsetsController(window, view).show(WindowInsetsCompat.Type.systemBars()) }
    }
    DisposableEffect(Unit) { onDispose { fullscreen.enabled = false } }

    // Replay a saved shot once its analysis is ready (layout is restored afterwards).
    LaunchedEffect(pendingReplay, analysis) {
        val a = analysis
        if (pendingReplay && a != null && a.layout == layout && a.prediction != null) {
            vm.consumeReplay()
            player.play(a.prediction) { message = "Replay finished. The table was not changed." }
        }
    }

    ScreenScaffold(
        title = if (beginner) "Easy Aim Table" else "Practice Table",
        onBack = onBack,
        actions = {
            OutlinedButton(onClick = { fullscreen.enabled = !fullscreen.enabled }, modifier = Modifier.padding(end = 8.dp).testTag("fullscreenToggle")) {
                Text(if (fullscreen.enabled) "Exit full" else "Full screen")
            }
        },
    ) { pad ->
        TableWithPanel(
            modifier = Modifier.padding(pad),
            panelMaxHeightFraction = if (fullscreen.enabled) 0.3f else 0.42f,
            table = { m ->
                Box(m) {
                    PoolTable(
                        spec = spec, layout = layout, modifier = Modifier.fillMaxSize(),
                        overlay = if (player.isPlaying) com.poolaim.assistant.ui.table.TableOverlay.EMPTY else AimOverlays.build(analysis, settings, level),
                        selectedBallId = config.targetBallId, selectedPocket = config.pocketId,
                        cueSpin = config.spin.takeIf { !beginner || it != Spin.CENTER },
                        animatedPositions = player.positions,
                        interaction = TableInteraction(
                            onBallTap = { id -> if (id != 0) session.selectTarget(id) },
                            onPocketTap = { session.selectPocket(it) },
                            onBallMove = { id, p ->
                                // Group the whole drag into one undo step.
                                if (!dragging[0]) { session.beginEdit(); dragging[0] = true }
                                session.moveBall(id, p)
                            },
                            onBallMoveEnd = { dragging[0] = false },
                            onEmptyTap = { p -> if (config.aimMode == AimMode.MANUAL) session.aimAt(p) },
                            onAimDrag = if (config.aimMode == AimMode.MANUAL) { p -> session.aimAt(p) } else null,
                        ),
                    )
                }
            },
        ) {
            val g = analysis?.geometry
            InfoCard(if (beginner) "What to do" else "Shot") {
                Text(AimOverlays.beginnerInstruction(g), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("instruction"))
                if (!beginner && g != null) Text("Cut ${fmt1(g.cutAngleDeg)}° · ${g.pocket.id.label} · drag balls to reposition",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary, modifier = Modifier.testTag("shotMessage")) }
            }
            DifficultyCard(g, analysis?.difficulty, detailed = !beginner)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val r = analysis?.prediction ?: return@Button
                        player.play(r) { res ->
                            vm.recordShot("Practice Table", res, analysis = analysis)
                            session.applyResult(res)
                            message = when {
                                res.cueScratched -> "Scratch – cue ball returned to the head spot."
                                res.pocketed.isEmpty() -> "No ball pocketed."
                                else -> "Pocketed: ${res.pocketed.keys.filter { it != 0 }.joinToString()}"
                            }
                        }
                    },
                    enabled = analysis?.prediction != null && !player.isPlaying,
                    modifier = Modifier.testTag("shoot"),
                ) { Text("Shoot") }
                if (player.isPlaying) OutlinedButton(onClick = { player.skip() }) { Text("Skip") }
                FilledTonalButton(onClick = { session.undo() }, enabled = canUndo && !player.isPlaying, modifier = Modifier.testTag("undo")) { Text("Undo") }
                Box {
                    FilledTonalButton(onClick = { resetMenu = true }, modifier = Modifier.testTag("reset")) { Text("Reset") }
                    DropdownMenu(resetMenu, onDismissRequest = { resetMenu = false }) {
                        DropdownMenuItem(text = { Text("Practice layout") }, onClick = { session.reset(TableLayout.practiceDefault(spec)); resetMenu = false }, modifier = Modifier.testTag("reset_default"))
                        DropdownMenuItem(text = { Text("Full rack (break)") }, onClick = { session.reset(TableLayout.standardRack(spec)); resetMenu = false }, modifier = Modifier.testTag("reset_rack"))
                        DropdownMenuItem(text = { Text("Cue ball only") }, onClick = { session.reset(TableLayout(listOfNotNull(layout.cueBall))); resetMenu = false }, modifier = Modifier.testTag("reset_clear"))
                    }
                }
                FilledTonalButton(onClick = { showAdd = true }, modifier = Modifier.testTag("addBall")) { Text("Add ball") }
                FilledTonalButton(onClick = { config.targetBallId?.let { session.removeBall(it) } }, enabled = config.targetBallId != null, modifier = Modifier.testTag("removeBall")) { Text("Remove target") }
                FilledTonalButton(onClick = { showSave = true }, modifier = Modifier.testTag("saveShot")) { Text("Save") }
            }
            if (!beginner) {
                ChipRow(AimMode.values().toList(), config.aimMode, { it.label }, { session.setAimMode(it) })
                if (config.aimMode == AimMode.MANUAL) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(-1.0, -0.1, 0.1, 1.0).forEach { d -> OutlinedButton(onClick = { session.rotateAim(d) }) { Text(if (d > 0) "+$d°" else "$d°") } }
                    OutlinedButton(onClick = { session.snapToGhost() }) { Text("Snap") }
                }
            }
            PowerSlider(config.power, { session.setPower(it) })
            SpinControl(config.spin, { session.setSpin(it) }, compact = beginner, onStopPreset = {
                val travel = analysis?.geometry?.cueTravel ?: return@SpinControl
                PhysicsSimulator.stopShotVertical(travel, PowerScale.speedFor(config.power))?.let { session.setSpin(Spin(0.0, it)) }
                    ?: run { message = "Too far for a stop shot at this power – add power or move closer." }
            })
            if (settings.showCuePrediction) EstimateNote()
        }
    }

    if (showSave) SaveShotDialog(onDismiss = { showSave = false }, onSave = { n, notes ->
        vm.saveCurrentShot(n, notes) { message = "Saved to your library." }
        showSave = false
    })
    if (showAdd) AddBallDialog(layout, onDismiss = { showAdd = false }, onAdd = { if (!session.addBall(it)) message = "No free space for that ball." })
}
