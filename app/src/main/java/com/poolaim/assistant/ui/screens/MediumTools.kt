package com.poolaim.assistant.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import com.poolaim.assistant.engine.Ball
import com.poolaim.assistant.engine.BankShotCalculator
import com.poolaim.assistant.engine.GroupFilter
import com.poolaim.assistant.engine.PhysicsSimulator
import com.poolaim.assistant.engine.PositionPlay
import com.poolaim.assistant.engine.PowerScale
import com.poolaim.assistant.engine.ShotParams
import com.poolaim.assistant.engine.ShotRank
import com.poolaim.assistant.engine.ShotSelection
import com.poolaim.assistant.engine.ShotSelector
import com.poolaim.assistant.engine.Spin
import com.poolaim.assistant.engine.Vec2
import com.poolaim.assistant.engine.angleBetween
import com.poolaim.assistant.engine.toDegrees
import com.poolaim.assistant.ui.AimMode
import com.poolaim.assistant.ui.AimOverlays
import com.poolaim.assistant.ui.AppViewModel
import com.poolaim.assistant.ui.OverlayLevel
import com.poolaim.assistant.ui.components.ChipRow
import com.poolaim.assistant.ui.components.EstimateNote
import com.poolaim.assistant.ui.components.HelpTip
import com.poolaim.assistant.ui.components.InfoCard
import com.poolaim.assistant.ui.components.PowerSlider
import com.poolaim.assistant.ui.components.ScreenScaffold
import com.poolaim.assistant.ui.components.SpinControl
import com.poolaim.assistant.ui.components.StatRow
import com.poolaim.assistant.ui.components.rememberShotPlayer
import com.poolaim.assistant.ui.table.PoolTable
import com.poolaim.assistant.ui.table.TableOverlay
import com.poolaim.assistant.ui.table.overlay
import com.poolaim.assistant.ui.theme.AccentGold
import com.poolaim.assistant.ui.theme.AccentGreen
import com.poolaim.assistant.ui.theme.Danger
import com.poolaim.assistant.ui.theme.EstimateBlue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val LINE_COLORS = listOf(0xFFFFFFFF, 0xFF2EE88A, 0xFFFFC94D, 0xFF6EC6FF, 0xFFFF6E9C)

// ============================================================ Precision Aim Calculator

@Composable
fun PrecisionAimScreen(vm: AppViewModel, onBack: () -> Unit) {
    val s = vm.table
    val spec by vm.spec.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val layout by s.layout.collectAsStateWithLifecycle()
    val config by s.config.collectAsStateWithLifecycle()
    val a by s.analysis.collectAsStateWithLifecycle()
    var showPrediction by remember { mutableStateOf(false) }
    ScreenScaffold("Precision Aim Calculator", onBack) { pad ->
        TableWithPanel(Modifier.padding(pad), table = { m ->
            PoolTable(spec, layout, m, overlay = AimOverlays.build(a, settings, OverlayLevel.ADVANCED, showPrediction),
                selectedBallId = config.targetBallId, selectedPocket = config.pocketId,
                interaction = rememberSessionInteraction(s, config.aimMode == AimMode.MANUAL))
        }) {
            val g = a?.geometry
            if (g == null) {
                Text("Tap an object ball, then tap a pocket. Drag balls to set up any position.", style = MaterialTheme.typography.bodyMedium)
            } else {
                InfoCard("Cut angle: ${fmt1(g.cutAngleDeg)}°", accent = AccentGold) {
                    StatRow("Collision angle (cue path vs. line of centres)", "${fmt1(g.cutAngleDeg)}°")
                    StatRow("Ball fullness (overlap seen from cue)", "${(g.ballFullness * 100).toInt()}%")
                    StatRow("Aim offset from object-ball centre", "${fmt1(g.aimOffsetMm)} mm")
                    StatRow("Pocket approach angle", "${fmt1(g.pocketApproachDeg)}°")
                    StatRow("Cue travel / object travel", "${g.cueTravel.toInt()} / ${g.objectTravel.toInt()} mm")
                    a?.difficulty?.let { StatRow("Aim tolerance", "±${fmt2(it.aimToleranceDeg)}°", difficultyColor(it.level)) }
                    Text(cutExplanation(g.cutAngleDeg), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (!g.isPossible) g.issues.forEach { Text("⚠ ${it.message}", color = Danger, style = MaterialTheme.typography.bodySmall) }
                }
                DifficultyCard(g, a?.difficulty, detailed = true)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                ChipRow(AimMode.values().toList(), config.aimMode, { it.label }, { s.setAimMode(it) }, Modifier.weight(1f))
                HelpTip("Manual aim: drag on the felt to point the cue. The dashed white circle is the exact ghost ball; compare your aim to it.")
            }
            if (config.aimMode == AimMode.MANUAL) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(-1.0, -0.1, 0.1, 1.0).forEach { d -> OutlinedButton(onClick = { s.rotateAim(d) }) { Text(if (d > 0) "+$d°" else "$d°") } }
                OutlinedButton(onClick = { s.snapToGhost() }) { Text("Snap") }
            }
            a?.trace?.let { t ->
                if (config.aimMode == AimMode.MANUAL) InfoCard("Your aim") {
                    Text(when {
                        t.hitBallId == null -> "Misses every ball (reaches the cushion)."
                        t.pottedInto != null -> "Hits ball ${t.hitBallId} at ${fmt1(t.cutAngleDeg ?: 0.0)}° → pockets it in the ${t.pottedInto.label} (ideal, no throw)."
                        else -> "Hits ball ${t.hitBallId} at ${fmt1(t.cutAngleDeg ?: 0.0)}° but the ball misses the pocket."
                    }, style = MaterialTheme.typography.bodySmall)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Show cue-ball estimate", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(showPrediction, { showPrediction = it })
            }
            GuidelineSettings(vm)
        }
    }
}

fun cutExplanation(cut: Double): String = when {
    cut < 5 -> "Full-ball hit: aim straight through the centre of the object ball."
    cut < 25 -> "Thick hit: most of the cue ball overlaps the object ball. Small aiming changes have a big effect on the object ball's path."
    cut < 35 -> "Around half-ball: the edge of the cue ball points at the centre of the object ball (30° = exactly half-ball)."
    cut < 60 -> "Thin hit: less than half the cue ball overlaps. The cue ball keeps more speed and travels further after contact."
    else -> "Very thin hit: only a sliver of contact. The object ball moves slowly; contact accuracy is critical."
}

@Composable
fun GuidelineSettings(vm: AppViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    InfoCard("Guideline style") {
        Text("Length ${(settings.guidelineLength * 100).toInt()}% of table", style = MaterialTheme.typography.labelMedium)
        Slider(settings.guidelineLength, { v -> vm.updateSettings { it.copy(guidelineLength = v) } }, valueRange = 0.2f..1f)
        Text("Opacity ${(settings.lineOpacity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
        Slider(settings.lineOpacity, { v -> vm.updateSettings { it.copy(lineOpacity = v) } }, valueRange = 0.2f..1f)
        Text("Thickness ${fmt1(settings.lineThickness.toDouble())} dp", style = MaterialTheme.typography.labelMedium)
        Slider(settings.lineThickness, { v -> vm.updateSettings { it.copy(lineThickness = v) } }, valueRange = 1f..6f)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            LINE_COLORS.forEach { c ->
                FilterChip(selected = settings.lineColor == c, onClick = { vm.updateSettings { it.copy(lineColor = c) } },
                    label = { Text("●", color = Color(c)) })
            }
        }
    }
}

// ============================================================ Bank Shot Calculator

enum class BankMode(val label: String) { OBJECT("Object-ball bank"), KICK("Kick (cue ball)") }

@Composable
fun BankShotScreen(vm: AppViewModel, onBack: () -> Unit) {
    val s = vm.table
    val spec by vm.spec.collectAsStateWithLifecycle()
    val layout by s.layout.collectAsStateWithLifecycle()
    val config by s.config.collectAsStateWithLifecycle()
    var cushions by remember { mutableIntStateOf(1) }
    var mode by remember { mutableStateOf(BankMode.OBJECT) }
    var selected by remember { mutableIntStateOf(0) }
    val player = rememberShotPlayer()
    val target = config.targetBallId
    val pocket = config.pocketId
    val routes = remember(spec, layout, target, pocket, cushions, mode) {
        selected = 0
        if (target == null || pocket == null) emptyList()
        else if (mode == BankMode.OBJECT) BankShotCalculator.objectBallBanks(spec, layout, target, pocket, cushions)
        else BankShotCalculator.kickRoutes(spec, layout, target, pocket, cushions)
    }
    val route = routes.getOrNull(selected)
    val ov = overlay {
        routes.forEachIndexed { i, r -> if (i != selected) path(r.points, Color.White.copy(alpha = 0.18f), 1f, dashed = true) }
        route?.let { r ->
            path(r.points, if (r.isClear) AccentGold else Danger, 2.5f)
            r.cushionContacts.forEachIndexed { i, c ->
                dot(c, 4f, Color.White)
                label(c, "${fmt1(r.reflectionAnglesDeg[i])}°")
            }
            val cue = layout.cueBall?.position
            val obj = target?.let { layout.ball(it) }?.position
            if (mode == BankMode.OBJECT && cue != null && obj != null) {
                val ghost = obj - r.firstDirection * (2 * spec.ballRadius)
                line(cue, ghost, Color.White.copy(alpha = 0.8f), 1.5f)
                circle(ghost, spec.ballRadius, Color.White.copy(alpha = 0.6f), dashed = true)
            }
            r.blockedBy.forEach { id -> layout.ball(id)?.let { circle(it.position, spec.ballRadius + 10, Danger, stroke = 2.5f) } }
        }
    }
    ScreenScaffold("Bank Shot Calculator", onBack) { pad ->
        TableWithPanel(Modifier.padding(pad), table = { m ->
            PoolTable(spec, layout, m, overlay = if (player.isPlaying) TableOverlay.EMPTY else ov, selectedBallId = target, selectedPocket = pocket,
                animatedPositions = player.positions, interaction = rememberSessionInteraction(s, false))
        }) {
            ChipRow(BankMode.values().toList(), mode, { it.label }, { mode = it })
            ChipRow(listOf(1, 2, 3), cushions, { "$it cushion" + if (it > 1) "s" else "" }, { cushions = it })
            if (target == null || pocket == null) Text("Tap the object ball and the target pocket.", style = MaterialTheme.typography.bodyMedium)
            else if (routes.isEmpty()) Text("No valid $cushions-cushion route: every mirror path lands in a pocket opening or leaves the table. Try another pocket or cushion count.", style = MaterialTheme.typography.bodySmall)
            route?.let { r ->
                InfoCard("Route ${selected + 1} of ${routes.size}: ${r.description}", accent = if (r.isClear) AccentGold else Danger) {
                    r.cushionContacts.forEachIndexed { i, c ->
                        StatRow("Cushion ${i + 1} (${r.rails[i].label}) contact", "${c.x.toInt()}, ${c.y.toInt()} mm · ${fmt1(r.reflectionAnglesDeg[i])}°")
                    }
                    StatRow("Total path length", "${r.totalLength.toInt()} mm")
                    if (!r.isClear) Text("Blocked by ball ${r.blockedBy.joinToString()}", color = Danger, style = MaterialTheme.typography.bodySmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { selected = (selected - 1 + routes.size) % routes.size }, enabled = routes.size > 1) { Text("Previous") }
                    OutlinedButton(onClick = { selected = (selected + 1) % routes.size }, enabled = routes.size > 1) { Text("Next") }
                    Button(onClick = {
                        val cue = layout.cueBall?.position ?: return@Button
                        val dir = if (mode == BankMode.KICK) r.firstDirection else {
                            val obj = layout.ball(target!!)!!.position
                            (obj - r.firstDirection * (2 * spec.ballRadius) - cue).normalized()
                        }
                        val res = PhysicsSimulator(spec).simulate(layout, ShotParams(dir, PowerScale.speedFor(maxOf(config.power, 0.55)), Spin.CENTER))
                        player.play(res) {}
                    }, enabled = !player.isPlaying) { Text("Simulate") }
                }
            }
            PowerSlider(config.power, { s.setPower(it) })
            Text("Routes use ideal mirror reflection (angle in = angle out). Real cushions shorten or lengthen banks with speed, spin and cushion condition. The simulation uses a simplified cushion model (restitution 0.75), so it shows how real rebounds differ from the ideal line.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ============================================================ Cue Ball Control

@Composable
fun CueBallControlScreen(vm: AppViewModel, onBack: () -> Unit) {
    val s = vm.table
    val spec by vm.spec.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val layout by s.layout.collectAsStateWithLifecycle()
    val config by s.config.collectAsStateWithLifecycle()
    val a by s.analysis.collectAsStateWithLifecycle()
    val player = rememberShotPlayer()
    var message by remember { mutableStateOf<String?>(null) }
    ScreenScaffold("Cue Ball Control", onBack) { pad ->
        TableWithPanel(Modifier.padding(pad), table = { m ->
            PoolTable(spec, layout, m, overlay = if (player.isPlaying) TableOverlay.EMPTY else AimOverlays.build(a, settings.copy(showPhysicsEstimates = true), OverlayLevel.ADVANCED, true),
                selectedBallId = config.targetBallId, selectedPocket = config.pocketId, cueSpin = config.spin, animatedPositions = player.positions,
                interaction = rememberSessionInteraction(s, config.aimMode == AimMode.MANUAL))
        }) {
            SpinControl(config.spin, { s.setSpin(it) }, onStopPreset = {
                val travel = a?.geometry?.cueTravel ?: return@SpinControl
                PhysicsSimulator.stopShotVertical(travel, PowerScale.speedFor(config.power))?.let { s.setSpin(Spin(0.0, it)) }
                    ?: run { message = "Too far for a stop shot at this power. Add power or move closer." }
            })
            PowerSlider(config.power, { s.setPower(it) })
            message?.let { Text(it, color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.bodySmall) }
            val p = a?.prediction
            if (p == null) Text("Select a target ball and pocket (tap them) to predict the cue ball.", style = MaterialTheme.typography.bodyMedium)
            else InfoCard("Cue-ball prediction (estimate)", accent = EstimateBlue) {
                val path = p.paths[Ball.CUE_ID].orEmpty()
                var length = 0.0; for (i in 1 until path.size) length += path[i - 1].distanceTo(path[i])
                val contact = p.cueCollisionPoint()
                StatRow("First ball hit", p.firstBallHitByCue?.let { "Ball $it" } ?: "None")
                contact?.let { c ->
                    StatRow("Collision point", "${c.x.toInt()}, ${c.y.toInt()} mm")
                    val after = path.firstOrNull { it.distanceTo(c) > 120 && path.indexOf(it) > path.indexOfFirst { q -> q.distanceTo(c) < 2 } }
                    val g = a?.geometry
                    if (after != null && g != null && g.tangentDirection != Vec2.ZERO) {
                        val dev = angleBetween(after - c, g.tangentDirection).toDegrees()
                        StatRow("Post-collision direction vs tangent line", "${fmt1(dev)}°")
                    }
                }
                StatRow("Cue-ball travel", "${length.toInt()} mm")
                StatRow("Cushions hit", "${p.cueCushionsBeforeStop}")
                p.cueFinal?.let { StatRow("Estimated stop position", "${it.x.toInt()}, ${it.y.toInt()} mm") }
                if (p.cueScratched) Text("⚠ Predicted scratch into the ${p.pocketed[0]?.label}", color = Danger, style = MaterialTheme.typography.bodySmall)
                config.targetBallId?.let { t -> StatRow("Target ball", if (p.pocketed.containsKey(t)) "Pocketed (${p.pocketed[t]?.label})" else "Not pocketed") }
                p.cueFinal?.let { cf ->
                    val next = p.finalLayout.objectBalls.map { it.id to PositionPlay.score(spec, p.finalLayout, cf, it.id) }.maxByOrNull { it.second.total }
                    next?.let { StatRow("Best next shot from there", "Ball ${it.first}: ${it.second.total}/100 (${it.second.rating})") }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { a?.prediction?.let { r -> player.play(r) { res -> vm.recordShot("Cue Ball Control", res, analysis = a); s.applyResult(res) } } },
                    enabled = a?.prediction != null && !player.isPlaying) { Text("Shoot") }
                OutlinedButton(onClick = { a?.prediction?.let { r -> player.play(r) {} } }, enabled = a?.prediction != null && !player.isPlaying) { Text("Preview") }
                OutlinedButton(onClick = { s.undo() }) { Text("Undo") }
            }
            Text("Spin model: the tip offset sets the initial spin (Rω/v = 1.25 × offset), sliding friction converts it to roll, and the cue ball keeps its spin through the collision. That produces the tangent line for stun, forward curve for follow and backward curve for draw. Left/right English only changes cushion rebounds here; squirt, swerve and throw are not modelled.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            EstimateNote()
        }
    }
}

// ============================================================ Position Play

@Composable
fun PositionPlayScreen(vm: AppViewModel, onBack: () -> Unit) {
    val s = vm.table
    val spec by vm.spec.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val layout by s.layout.collectAsStateWithLifecycle()
    val config by s.config.collectAsStateWithLifecycle()
    val a by s.analysis.collectAsStateWithLifecycle()
    var nextBall by remember { mutableStateOf<Int?>(null) }
    var showHeat by remember { mutableStateOf(true) }
    var suggesting by remember { mutableStateOf(false) }
    var suggestionText by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val candidates = layout.objectBalls.map { it.id }.filter { it != config.targetBallId }.sorted()
    LaunchedEffect(candidates, nextBall) { if (nextBall == null || nextBall !in candidates) nextBall = candidates.firstOrNull() }

    val pred = a?.prediction
    val afterLayout = pred?.finalLayout
    val cueFinal = pred?.cueFinal
    val score = remember(afterLayout, cueFinal, nextBall, spec) {
        val nb = nextBall
        if (afterLayout != null && cueFinal != null && nb != null && afterLayout.contains(nb)) PositionPlay.score(spec, afterLayout, cueFinal, nb) else null
    }
    val heat by produceState<List<Pair<Vec2, Int>>>(emptyList(), afterLayout, nextBall, showHeat, spec) {
        val nb = nextBall; val l = afterLayout
        value = if (showHeat && nb != null && l != null && l.contains(nb)) withContext(Dispatchers.Default) { PositionPlay.heatGrid(spec, l, nb) } else emptyList()
    }
    val region by produceState<List<Vec2>>(emptyList(), layout, a?.aimDirection, config.power, config.spin, spec) {
        val dir = a?.aimDirection
        value = if (dir != null) withContext(Dispatchers.Default) { PositionPlay.landingRegion(spec, layout, ShotParams(dir, PowerScale.speedFor(config.power), config.spin)) } else emptyList()
    }
    val under = overlay {
        heat.forEach { (p, v) ->
            val col = when { v >= 75 -> AccentGreen.copy(alpha = 0.55f); v >= 55 -> AccentGreen.copy(alpha = 0.3f); v >= 35 -> AccentGold.copy(alpha = 0.25f); else -> Danger.copy(alpha = 0.15f) }
            dot(p, 4f, col)
        }
    }
    val over = AimOverlays.build(a, settings.copy(showPhysicsEstimates = true), OverlayLevel.ADVANCED, true) + overlay {
        region.forEach { dot(it, 3f, EstimateBlue) }
        score?.bestShot?.let { g ->
            line(g.cue, g.ghostBall, AccentGreen.copy(alpha = 0.8f), 1.5f, dashed = true)
            line(g.objectBall, g.pocket.aimPoint, AccentGreen.copy(alpha = 0.6f), 1.2f, dashed = true)
        }
    }
    ScreenScaffold("Position Play", onBack) { pad ->
        TableWithPanel(Modifier.padding(pad), table = { m ->
            PoolTable(spec, layout, m, overlay = over, underlay = under, selectedBallId = config.targetBallId, selectedPocket = config.pocketId,
                cueSpin = config.spin, interaction = rememberSessionInteraction(s, false))
        }) {
            if (config.targetBallId == null) Text("Tap the ball you will pot first, then choose the next ball below.", style = MaterialTheme.typography.bodyMedium)
            Text("Next ball", style = MaterialTheme.typography.labelLarge)
            ChipRow(candidates, nextBall, { "Ball $it" }, { nextBall = it })
            if (score != null) {
                InfoCard("Position quality: ${score.total}/100 · ${score.rating}", accent = if (score.total >= 55) AccentGreen else AccentGold) {
                    score.components.forEach { c ->
                        StatRow(c.name, "${c.points.toInt()}/${c.weight.toInt()}")
                        Text(c.explanation, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("Estimate: based on where the simulated cue ball stops. It is a guide, not a guaranteed route.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else if (pred != null) {
                Text(if (pred.cueScratched) "The cue ball scratches with these settings." else "The next ball was pocketed or moved off. Pick another next ball.", style = MaterialTheme.typography.bodySmall)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Heat map of good leave areas", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(showHeat, { showHeat = it })
            }
            Text("Blue dots = landing region (±10% power, ±15% spin). Green dots = good places to leave the cue ball.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            PowerSlider(config.power, { s.setPower(it) })
            SpinControl(config.spin, { s.setSpin(it) }, compact = true)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    val dir = a?.aimDirection; val t = config.targetBallId; val nb = nextBall
                    if (dir == null || t == null || nb == null) { suggestionText = "Select target, pocket and next ball first."; return@Button }
                    suggesting = true
                    scope.launch {
                        val sug = withContext(Dispatchers.Default) { PositionPlay.suggest(spec, layout, dir, t, nb) }
                        suggesting = false
                        if (sug == null) suggestionText = "No tested power/spin combination pots the ball without scratching. Try a different pocket."
                        else {
                            s.setPower(sug.power); s.setSpin(sug.spin)
                            suggestionText = "Suggested: ${(sug.power * 100).toInt()}% power, ${sug.spin.label} → position ${sug.score.total}/100."
                        }
                    }
                }, enabled = !suggesting, modifier = Modifier.testTag("suggestPosition")) { Text("Suggest power & spin") }
                if (suggesting) CircularProgressIndicator(Modifier.padding(4.dp))
            }
            suggestionText?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary) }
        }
    }
}

// ============================================================ Shot Selection

@Composable
fun ShotSelectionScreen(vm: AppViewModel, onBack: () -> Unit) {
    val s = vm.table
    val spec by vm.spec.collectAsStateWithLifecycle()
    val layout by s.layout.collectAsStateWithLifecycle()
    val config by s.config.collectAsStateWithLifecycle()
    var group by remember { mutableStateOf(GroupFilter.ANY) }
    var selection by remember { mutableStateOf<ShotSelection?>(null) }
    var busy by remember { mutableStateOf(false) }
    var selected by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(layout, group, config.power, config.spin) { selection = null }
    val cand = selection?.candidates?.getOrNull(selected)
    val ov = overlay {
        cand?.let { c ->
            val g = c.geometry
            line(g.cue, g.ghostBall, Color.White, 2f)
            circle(g.ghostBall, spec.ballRadius, Color.White.copy(alpha = 0.7f), dashed = true)
            line(g.objectBall, g.pocket.aimPoint, AccentGold, 2f)
            c.simulation.paths[Ball.CUE_ID]?.let { path(it, EstimateBlue, 2f, dashed = true) }
            c.cueFinal?.let { circle(it, spec.ballRadius, EstimateBlue, stroke = 2f) }
            label(g.ghostBall, "${c.rank.label} · ${fmt1(g.cutAngleDeg)}°")
        }
    }
    ScreenScaffold("Shot Selection", onBack) { pad ->
        TableWithPanel(Modifier.padding(pad), table = { m ->
            PoolTable(spec, layout, m, overlay = ov, selectedBallId = cand?.geometry?.objectBallId, selectedPocket = cand?.geometry?.pocket?.id,
                interaction = rememberSessionInteraction(s, false).let { base ->
                    com.poolaim.assistant.ui.table.TableInteraction(onBallMove = base.onBallMove, onBallMoveEnd = base.onBallMoveEnd)
                })
        }) {
            ChipRow(GroupFilter.values().toList(), group, { it.label }, { group = it })
            PowerSlider(config.power, { s.setPower(it) })
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    busy = true
                    scope.launch {
                        selection = withContext(Dispatchers.Default) { ShotSelector.analyze(spec, layout, group, config.power, config.spin) }
                        selected = 0; busy = false
                    }
                }, enabled = !busy, modifier = Modifier.testTag("analyzeShots")) { Text("Compare shots") }
                if (busy) CircularProgressIndicator(Modifier.padding(4.dp))
            }
            selection?.explanation?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary) }
            selection?.candidates?.forEachIndexed { i, c ->
                val color = when (c.rank) { ShotRank.RECOMMENDED -> AccentGreen; ShotRank.ALTERNATIVE -> AccentGold; ShotRank.RISKY -> Danger }
                Card(
                    Modifier.fillMaxWidth().clickable { selected = i },
                    colors = CardDefaults.cardColors(containerColor = if (i == selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Column(Modifier.padding(10.dp)) {
                        Row {
                            Text("${c.rank.label}", color = color, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                            Text("  Ball ${c.geometry.objectBallId} → ${c.geometry.pocket.id.label}", style = MaterialTheme.typography.labelLarge)
                            androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                            Text("${c.total}", fontWeight = FontWeight.Bold)
                        }
                        Text("Angle ${fmt1(c.geometry.cutAngleDeg)}° · ${c.difficulty.level.label} · pocket ${if (c.pots) "makes it" else "miss in sim"} · next shot ${c.nextShot?.total ?: 0}/100${c.nextBallId?.let { " (ball $it)" } ?: ""} · risk ${c.risk}",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (c.riskReasons.isNotEmpty()) Text(c.riskReasons.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = Danger.copy(alpha = 0.9f))
                    }
                }
            }
            cand?.let { c ->
                OutlinedButton(onClick = { s.selectTarget(c.geometry.objectBallId); s.selectPocket(c.geometry.pocket.id); s.snapToGhost() }) {
                    Text("Use this shot on the table")
                }
            }
            Text("Score = 60% makeability + 40% next-shot quality − risk. All values come from deterministic geometry and the same physics estimate for every shot.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
