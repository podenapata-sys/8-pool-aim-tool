package com.poolaim.assistant.engine

import kotlin.math.atan
import kotlin.math.cos

enum class DifficultyLevel(val label: String) { EASY("Easy"), MEDIUM("Medium"), HARD("Hard"), IMPOSSIBLE("Not makeable") }

/**
 * Transparent, explainable shot difficulty.
 *
 * 1. Pocket tolerance (δ): how far the object-ball direction may deviate and still drop.
 *    The usable half-mouth is (mouth − ball)/2, shrunk as the approach angle moves off the
 *    pocket axis. δ = atan(usableHalfMouth / objectTravel).
 * 2. Contact tolerance: a lateral cue-ball error Δb at contact rotates the object ball by
 *    Δb / (2R·cos θ), so the allowed lateral error is Δb = 2R·cos θ·δ.
 * 3. Aim tolerance (α): the angular error allowed at the cue ball, α = Δb / cueTravel.
 *
 * α (degrees) is the single number that drives the level: bigger α = easier shot.
 */
data class DifficultyResult(
    val level: DifficultyLevel,
    /** 0 (impossible) .. 100 (very easy). */
    val score: Int,
    val aimToleranceDeg: Double,
    val pocketToleranceDeg: Double,
    val allowedContactErrorMm: Double,
    val reasons: List<String>,
)

object Difficulty {
    const val EASY_ALPHA_DEG = 0.30
    const val MEDIUM_ALPHA_DEG = 0.12
    private const val SCORE_FULL_ALPHA = 0.8

    fun usableHalfMouth(pocket: Pocket, approachDeg: Double): Double {
        val nominal = (pocket.mouthWidth - TableSpec.BALL_DIAMETER) / 2
        val factor = if (pocket.id.isCorner) {
            // Corner pockets lose roughly half their margin at a 45° (along-the-rail) approach.
            (1.0 - 0.5 * (approachDeg / 45.0)).coerceIn(0.35, 1.0)
        } else {
            cos(approachDeg.toRadians()).coerceIn(0.0, 1.0)
        }
        return nominal * factor
    }

    fun evaluate(g: ShotGeometry, ballRadius: Double = TableSpec.BALL_DIAMETER / 2): DifficultyResult {
        if (!g.isPossible) {
            return DifficultyResult(DifficultyLevel.IMPOSSIBLE, 0, 0.0, 0.0, 0.0, g.issues.map { it.message })
        }
        val halfMouth = usableHalfMouth(g.pocket, g.pocketApproachDeg)
        val delta = atan(halfMouth / g.objectTravel.coerceAtLeast(1.0))
        val cosCut = cos(g.cutAngleDeg.toRadians())
        val allowedLateral = 2 * ballRadius * cosCut * delta
        val alphaDeg = (allowedLateral / g.cueTravel.coerceAtLeast(ballRadius)).toDegrees()

        val level = when {
            alphaDeg >= EASY_ALPHA_DEG -> DifficultyLevel.EASY
            alphaDeg >= MEDIUM_ALPHA_DEG -> DifficultyLevel.MEDIUM
            else -> DifficultyLevel.HARD
        }
        val score = ((alphaDeg / SCORE_FULL_ALPHA) * 100).toInt().coerceIn(1, 100)

        val reasons = mutableListOf<String>()
        reasons += when {
            g.cutAngleDeg < 5 -> "Almost straight-in (${fmt(g.cutAngleDeg)}° cut)."
            g.cutAngleDeg < 30 -> "Gentle ${fmt(g.cutAngleDeg)}° cut."
            g.cutAngleDeg < 55 -> "Medium ${fmt(g.cutAngleDeg)}° cut – contact accuracy matters."
            else -> "Thin ${fmt(g.cutAngleDeg)}° cut – very little margin on the contact point."
        }
        reasons += "Cue ball travels ${fmtMm(g.cueTravel)}, object ball ${fmtMm(g.objectTravel)}."
        reasons += "Pocket accepts about ±${fmt(delta.toDegrees())}° of object-ball error."
        reasons += "You may miss the aim line by about ±${fmt2(alphaDeg)}° (±${fmt(allowedLateral)} mm at contact)."
        if (!g.pocket.id.isCorner && g.pocketApproachDeg > 35) reasons += "Steep angle into the side pocket narrows the opening."
        return DifficultyResult(level, score, alphaDeg, delta.toDegrees(), allowedLateral, reasons)
    }

    internal fun fmt(v: Double) = String.format(java.util.Locale.US, "%.1f", v)
    internal fun fmt2(v: Double) = String.format(java.util.Locale.US, "%.2f", v)
    internal fun fmtMm(v: Double) = if (v >= 1000) String.format(java.util.Locale.US, "%.2f m", v / 1000) else "${v.toInt()} mm"
}
