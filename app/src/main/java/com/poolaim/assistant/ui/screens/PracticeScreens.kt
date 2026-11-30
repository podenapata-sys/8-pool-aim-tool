package com.poolaim.assistant.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.poolaim.assistant.engine.AimEngine
import com.poolaim.assistant.engine.PhysicsSimulator
import com.poolaim.assistant.engine.PowerScale
import com.poolaim.assistant.engine.SafetyAnalyzer
import com.poolaim.assistant.engine.ScenarioOutcome
import com.poolaim.assistant.engine.Scenarios
import com.poolaim.assistant.engine.SimResult
import com.poolaim.assistant.engine.Spin
import com.poolaim.assistant.ui.AimMode
import com.poolaim.assistant.ui.AimOverlays
import com.poolaim.assistant.ui.AppViewModel
import com.poolaim.assistant.ui.OverlayLevel
import com.poolaim.assistant.ui.ShotConfig
import com.poolaim.assistant.ui.ShotSession
import com.poolaim.assistant.ui.components.EstimateNote
import com.poolaim.assistant.ui.components.InfoCard
import com.poolaim.assistant.ui.components.PowerSlider
import com.poolaim.assistant.ui.components.ScreenScaffold
import com.poolaim.assistant.ui.components.SpinControl
import com.poolaim.assistant.ui.components.StatRow
import com.poolaim.assistant.ui.components.rememberShotPlayer
import com.poolaim.assistant.ui.table.PoolTable
import com.poolaim.assistant.ui.table.TableInteraction
import com.poolaim.assistant.ui.table.TableOverlay
import com.poolaim.assistant.ui.table.overlay
import com.poolaim.assistant.ui.theme.AccentGold
import com.poolaim.assistant.ui.theme.AccentGreen
import com.poolaim.assistant.ui.theme.Danger
import com.poolaim.assistant.ui.theme.EstimateBlue

// ============================================================ Beginner guided practice

@Composable
fun ScenarioScreen(vm: AppViewModel, scenarioId: String, onBack: () -> Unit) {
    val spec by vm.spec.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val scenario = remember(spec, scenarioId) { Scenarios.beginner(spec).firstOrNull { it.id == scenarioId } }
    if (scenario == null) { ScreenScaffold("Practice", onBack) { Text("Scenario not found.", Modifier.padding(it).padding(16.dp)) }; return }
    val scope = rememberCoroutineScope()
    // The practice starts aimed at the object ball's centre – a classic beginner mistake to correct.
    val initialConfig = remember(scenario) {
        val cue = scenario.layout.cueBall!!.position
        val obj = scenario.layout.ball(scenario.targetBallId)!!.position
        ShotConfig(scenario.targetBallId, scenario.pocketId, Spin.CENTER, scenario.suggestedPower, AimMode.MANUAL, (obj - cue).normalized())
    }
    val session = remember(scenario) { ShotSession(scope, vm.spec, scenario.layout, initialConfig) }
    val layout by session.layout.collectAsStateWithLifecycle()
    val config by session.config.collectAsStateWithLifecycle()
    val a by session.analysis.collectAsStateWithLifecycle()
    val player = rememberShotPlayer()
    var outcome by remember { mutableStateOf<ScenarioOutcome?>(null) }
    var showGhost by remember { mutableStateOf(true) }
    val p = progress[scenario.id]

    val under = overlay {
        scenario.zone?.let { z ->
            circle(z.center, z.radius, AccentGreen.copy(alpha = 0.18f), filled = true)
            circle(z.center, z.radius, AccentGreen, dashed = true)
        }
    }
    ScreenScaffold(scenario.title, onBack) { pad ->
        TableWithPanel(Modifier.padding(pad), table = { m ->
            PoolTable(spec, layout, m,
                overlay = if (player.isPlaying) TableOverlay.EMPTY else AimOverlays.build(a, settings.copy(showGhostBall = showGhost), OverlayLevel.BEGINNER, showPrediction = false),
                underlay = under, selectedBallId = config.targetBallId, selectedPocket = config.pocketId,
                cueSpin = config.spin.takeIf { it != Spin.CENTER }, animatedPositions = player.positions,
                interaction = TableInteraction(onEmptyTap = { session.aimAt(it) }, onAimDrag = { session.aimAt(it) }))
        }) {
            InfoCard(scenario.goal.label) {
                Text(scenario.description, style = MaterialTheme.typography.bodyMedium)
                scenario.tips.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Text("Drag on the felt to aim. Line the white aim line up with the dashed ghost ball.", style = MaterialTheme.typography.labelSmall, color = AccentGold)
                if (p != null) Text("Attempts ${p.attempts} · successes ${p.successes} · best ${p.bestScore}", style = MaterialTheme.typography.labelSmall)
            }
            outcome?.let { o ->
                InfoCard(if (o.success) "Success!" else "Not yet", accent = if (o.success) AccentGreen else Danger) {
                    Text(o.message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("scenarioOutcome"))
                    StatRow("Score", "${o.score}/100")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    val dir = a?.aimDirection ?: return@Button
                    val res = PhysicsSimulator(spec).simulate(layout, com.poolaim.assistant.engine.ShotParams(dir, PowerScale.speedFor(config.power), config.spin))
                    val analysisAtShot = a
                    player.play(res) { r ->
                        val o = Scenarios.evaluate(spec, scenario, r)
                        outcome = o
                        vm.recordPractice(scenario.id, o.success, o.score)
                        vm.recordShot("Beginner: ${scenario.title}", r, o.success, analysisAtShot)
                        session.applyResult(r)
                    }
                }, enabled = !player.isPlaying && layout == scenario.layout, modifier = Modifier.testTag("scenarioShoot")) { Text("Shoot") }
                OutlinedButton(onClick = { outcome = null; session.reset(scenario.layout, initialConfig) }, modifier = Modifier.testTag("scenarioRetry")) { Text("Try again") }
                OutlinedButton(onClick = { session.rotateAim(-0.2) }) { Text("◀") }
                OutlinedButton(onClick = { session.rotateAim(0.2) }) { Text("▶") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Show ghost ball guide", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(showGhost, { showGhost = it })
            }
            a?.trace?.let { t ->
                val g = a?.geometry
                if (g != null && t.cutAngleDeg != null) {
                    val err = AimEngine.cutAngle(t.direction, g.aimDirection)
                    Text("Aim error vs. perfect line: ${fmt2(err)}° (tolerance ±${fmt2(a?.difficulty?.aimToleranceDeg ?: 0.0)}°)",
                        style = MaterialTheme.typography.labelMedium, color = if (err <= (a?.difficulty?.aimToleranceDeg ?: 0.0)) AccentGreen else AccentGold)
                }
            }
            PowerSlider(config.power, { session.setPower(it) })
            if (scenario.goal != com.poolaim.assistant.engine.ScenarioGoal.POT) {
                SpinControl(config.spin, { session.setSpin(it) }, compact = true, onStopPreset = {
                    val travel = a?.geometry?.cueTravel ?: return@SpinControl
                    PhysicsSimulator.stopShotVertical(travel, PowerScale.speedFor(config.power))?.let { session.setSpin(Spin(0.0, it)) }
                })
                EstimateNote("Cue-ball results use a simplified spin/friction model.")
            }
        }
    }
}

// ============================================================ Safety practice

@Composable
fun SafetyListScreen(vm: AppViewModel, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val spec by vm.spec.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val list = remember(spec) { Scenarios.safety(spec) }
    ScreenScaffold("Safety Shot Practice", onBack) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text("A good safety leaves your opponent without an easy pot. Each scenario scores the opponent's best direct shot from where your cue ball ends up.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(list, key = { it.id }) { sc ->
                Card(Modifier.fillMaxWidth().clickable { onOpen(sc.id) }.testTag("safety_${sc.id}"),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh), shape = RoundedCornerShape(14.dp)) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(sc.mode.label.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            Text(sc.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            progress[sc.id]?.let { Text("${it.successes}/${it.attempts} passed · best ${it.bestScore}", style = MaterialTheme.typography.labelSmall) }
                        }
                        if (progress[sc.id]?.completed == true) Icon(Icons.Default.CheckCircle, "Completed", tint = AccentGreen)
                    }
                }
            }
        }
    }
}

@Composable
fun SafetyScenarioScreen(vm: AppViewModel, scenarioId: String, onBack: () -> Unit) {
    val spec by vm.spec.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val sc = remember(spec, scenarioId) { Scenarios.safety(spec).firstOrNull { it.id == scenarioId } }
    if (sc == null) { ScreenScaffold("Safety", onBack) { Text("Scenario not found.", Modifier.padding(it).padding(16.dp)) }; return }
    val scope = rememberCoroutineScope()
    val placement = sc.mode == Scenarios.SafetyMode.PLACEMENT
    val initialConfig = remember(sc) {
        val cue = sc.layout.cueBall!!.position
        val first = sc.layout.ball(sc.myBalls.first())!!.position
        ShotConfig(null, null, Spin.CENTER, 0.25, AimMode.MANUAL, (first - cue).normalized())
    }
    val session = remember(sc) { ShotSession(scope, vm.spec, sc.layout, initialConfig) }
    val layout by session.layout.collectAsStateWithLifecycle()
    val config by session.config.collectAsStateWithLifecycle()
    val a by session.analysis.collectAsStateWithLifecycle()
    val player = rememberShotPlayer()
    var outcome by remember { mutableStateOf<ScenarioOutcome?>(null) }
    var lastShot by remember { mutableStateOf<SimResult?>(null) }
    val eval = remember(layout, spec) { SafetyAnalyzer.evaluate(spec, layout, sc.opponentBalls) }
    val shotTaken = layout != sc.layout && !placement

    val ov = overlay {
        if (placement || shotTaken) eval.lines.forEach { l ->
            if (l.clear) { line(l.from, l.ghost, EstimateBlue.copy(alpha = 0.9f), 1.5f); line(l.ghost, l.objectToPocketEnd, EstimateBlue.copy(alpha = 0.5f), 1f, dashed = true) }
            else line(l.from, l.ghost, Danger.copy(alpha = 0.35f), 1f, dashed = true)
        }
        sc.opponentBalls.forEach { id -> layout.ball(id)?.let { circle(it.position, spec.ballRadius + 8, Danger.copy(alpha = 0.8f), dashed = true) } }
        sc.myBalls.forEach { id -> layout.ball(id)?.let { circle(it.position, spec.ballRadius + 8, AccentGreen.copy(alpha = 0.8f), dashed = true) } }
    }
    val aimOverlay = if (!placement && !shotTaken) AimOverlays.build(a, settings.copy(showPhysicsEstimates = true), OverlayLevel.ADVANCED, true) else TableOverlay.EMPTY
    val dragging = remember { BooleanArray(1) }

    ScreenScaffold(sc.title, onBack) { pad ->
        TableWithPanel(Modifier.padding(pad), table = { m ->
            PoolTable(spec, layout, m, overlay = if (player.isPlaying) TableOverlay.EMPTY else ov + aimOverlay, animatedPositions = player.positions,
                cueSpin = if (!placement) config.spin else null,
                interaction = if (placement) TableInteraction(
                    onBallMove = { id, p -> if (!dragging[0]) { session.beginEdit(); dragging[0] = true }; session.moveBall(id, p) },
                    onBallMoveEnd = { dragging[0] = false }, draggableBalls = setOf(0),
                ) else TableInteraction(onEmptyTap = { if (!shotTaken) session.aimAt(it) }, onAimDrag = if (!shotTaken) { p -> session.aimAt(p) } else null))
        }) {
            InfoCard(sc.mode.label) {
                Text(sc.description, style = MaterialTheme.typography.bodyMedium)
                sc.tips.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Text("Green rings: your balls. Red rings: opponent's balls. Blue lines: shots the opponent would have.", style = MaterialTheme.typography.labelSmall, color = AccentGold)
            }
            if (placement || shotTaken) InfoCard("Opponent analysis", accent = if (eval.safetyScore >= sc.passScore) AccentGreen else AccentGold) {
                StatRow("Safety score", "${eval.safetyScore}/100 (pass ≥ ${sc.passScore})")
                StatRow("Opponent's clear pots", "${eval.clearShots}")
                eval.opponentBest?.let { (g, d) -> StatRow("Opponent's best", "Ball ${g.objectBallId} → ${g.pocket.id.label}, ${d.level.label}") }
                Text(eval.verdict, style = MaterialTheme.typography.bodySmall)
            }
            outcome?.let { o -> InfoCard(if (o.success) "Safety achieved" else "Try again", accent = if (o.success) AccentGreen else Danger) { Text(o.message, style = MaterialTheme.typography.bodySmall) } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (placement) {
                    Button(onClick = {
                        val (o, _) = Scenarios.evaluateSafety(spec, sc, layout, null)
                        outcome = o; vm.recordPractice(sc.id, o.success, o.score)
                    }, modifier = Modifier.testTag("checkSafety")) { Text("Check safety") }
                } else {
                    Button(onClick = {
                        val r = a?.prediction ?: return@Button
                        player.play(r) { res ->
                            lastShot = res
                            session.applyResult(res)
                            val (o, _) = Scenarios.evaluateSafety(spec, sc, if (res.cueScratched) res.finalLayout else session.layout.value, res)
                            outcome = o; vm.recordPractice(sc.id, o.success, o.score)
                            vm.recordShot("Safety: ${sc.title}", res, o.success, a)
                        }
                    }, enabled = !shotTaken && !player.isPlaying && a?.prediction != null) { Text("Play safety") }
                    OutlinedButton(onClick = { lastShot?.let { r -> session.reset(sc.layout, initialConfig); player.play(r) { res -> session.applyResult(res) } } },
                        enabled = lastShot != null && !player.isPlaying) { Text("Replay") }
                }
                OutlinedButton(onClick = { outcome = null; session.reset(sc.layout, initialConfig) }) { Text("Reset") }
            }
            if (!placement) {
                PowerSlider(config.power, { session.setPower(it) })
                SpinControl(config.spin, { session.setSpin(it) }, compact = true)
                EstimateNote()
            } else {
                Text("Drag the cue ball. The score updates live.", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
