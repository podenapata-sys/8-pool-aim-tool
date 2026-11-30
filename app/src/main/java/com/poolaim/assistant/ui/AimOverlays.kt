package com.poolaim.assistant.ui

import androidx.compose.ui.graphics.Color
import com.poolaim.assistant.data.AppSettings
import com.poolaim.assistant.engine.Ball
import com.poolaim.assistant.engine.ShotGeometry
import com.poolaim.assistant.engine.ShotIssue
import com.poolaim.assistant.engine.Vec2
import com.poolaim.assistant.ui.table.TableOverlay
import com.poolaim.assistant.ui.table.overlay
import com.poolaim.assistant.ui.theme.AccentGold
import com.poolaim.assistant.ui.theme.Danger
import com.poolaim.assistant.ui.theme.EstimateBlue
import java.util.Locale

enum class OverlayLevel { BEGINNER, ADVANCED }

/**
 * Turns a [ShotAnalysis] into drawable overlays. Solid lines = exact geometry;
 * dashed blue lines = physics estimates.
 */
object AimOverlays {

    fun build(a: ShotAnalysis?, settings: AppSettings, level: OverlayLevel, showPrediction: Boolean = settings.showCuePrediction): TableOverlay {
        if (a == null) return TableOverlay.EMPTY
        val spec = a.spec
        val lineColor = Color(settings.lineColor.toInt()).copy(alpha = settings.lineOpacity)
        val w = settings.lineThickness
        val cue = a.layout.cueBall?.position ?: return TableOverlay.EMPTY
        return overlay {
            val g = a.geometry
            // Blockers
            g?.let { (it.cueBlockers + it.objectBlockers).distinct().forEach { id -> a.layout.ball(id)?.let { b -> circle(b.position, spec.ballRadius + 10, Danger, stroke = 2.5f) } } }

            // Target line (object ball -> pocket), exact geometry.
            if (g != null) {
                val col = if (g.isPossible) AccentGold.copy(alpha = 0.75f) else Danger.copy(alpha = 0.7f)
                line(g.objectBall, g.pocket.aimPoint, col, if (level == OverlayLevel.ADVANCED) 1.5f else 2f, dashed = level == OverlayLevel.ADVANCED)
            }

            val dir = a.aimDirection
            val trace = a.trace
            if (dir != null && trace != null) {
                val maxLen = settings.guidelineLength * spec.length
                val travel = cue.distanceTo(trace.cueContact)
                val end = if (travel <= maxLen) trace.cueContact else cue + dir * maxLen
                line(cue, end, lineColor, w)
                if (trace.hitBallId != null && travel <= maxLen && settings.showGhostBall) {
                    circle(trace.cueContact, spec.ballRadius, lineColor, dashed = true, stroke = 1.5f)
                }
                if (trace.hitBallId != null && trace.objectDirection != null && trace.objectPathEnd != null) {
                    val obj = a.layout.ball(trace.hitBallId)!!.position
                    val potted = trace.pottedInto != null
                    line(obj, trace.objectPathEnd, if (potted) Color(0xFF7CFFB2) else Color(0xFFFF9E80), w * 0.9f)
                }
            }

            // Ghost ball from exact geometry (shown when manual aim differs from it).
            if (g != null && settings.showGhostBall && (a.config.aimMode == AimMode.MANUAL || dir == null)) {
                circle(g.ghostBall, spec.ballRadius, Color.White.copy(alpha = 0.55f), dashed = true)
            }

            if (level == OverlayLevel.ADVANCED && g != null && g.isPossible) {
                dot(g.contactPoint, 3.5f, Color(0xFFFF3B30))
                if (g.tangentDirection != Vec2.ZERO) {
                    line(g.ghostBall, g.ghostBall + g.tangentDirection * (spec.length * 0.12), Color.White.copy(alpha = 0.35f), 1f, dashed = true)
                }
                label(g.ghostBall, String.format(Locale.US, "%.1f°", g.cutAngleDeg))
            }

            if (showPrediction && settings.showPhysicsEstimates) a.prediction?.let { p ->
                p.paths.forEach { (id, pts) ->
                    if (id == Ball.CUE_ID) path(pts, EstimateBlue.copy(alpha = 0.9f), 2f, dashed = true)
                    else if (level == OverlayLevel.ADVANCED) path(pts, Color.White.copy(alpha = 0.35f), 1.2f, dashed = true)
                }
                p.cueFinal?.let { circle(it, spec.ballRadius, EstimateBlue, dashed = false, stroke = 2f) }
            }
        }
    }

    /** Short, plain-language instruction for beginners, derived from exact geometry. */
    fun beginnerInstruction(g: ShotGeometry?): String {
        if (g == null) return "Tap an object ball to choose your target, then tap a pocket."
        if (!g.isPossible) {
            return when {
                ShotIssue.CUE_PATH_BLOCKED in g.issues -> "Another ball is in the way. Pick a different pocket or ball."
                ShotIssue.OBJECT_PATH_BLOCKED in g.issues -> "A ball blocks the path to this pocket. Try another pocket."
                ShotIssue.CUT_TOO_THIN in g.issues -> "This pocket can't be reached from here. Try another pocket."
                else -> g.issues.first().message
            }
        }
        if (g.cutAngleDeg < 4) return "Try a straight shot: aim the cue ball at the middle of the ${g.objectBallId}."
        // Which side of the object ball (from the shooter's view) must be struck.
        val cross = g.aimDirection cross g.objectDirection
        val side = if (cross < 0) "right" else "left"
        return when {
            g.cutAngleDeg > 50 -> "Use a thinner contact: just clip the $side edge of the ball. Aim at the dashed ghost ball."
            g.cutAngleDeg > 20 -> "Hit the ball on this side: the $side half. Aim the cue ball at the ghost ball."
            else -> "Aim here: a little to the $side of centre (${"%.0f".format(Locale.US, g.cutAngleDeg)}° cut)."
        }
    }

}
