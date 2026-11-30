package com.poolaim.assistant.engine

import kotlin.math.abs

/** Standard pool table sizes (playing surface, cushion nose to cushion nose). All are 2:1. */
enum class TableSize(val label: String, val lengthMm: Double, val widthMm: Double) {
    NINE_FT("9 ft (tournament)", 2540.0, 1270.0),
    EIGHT_FT("8 ft (home)", 2235.0, 1117.5),
    SEVEN_FT("7 ft (bar box)", 1981.0, 990.5);
}

enum class PocketId(val label: String, val isCorner: Boolean) {
    TOP_LEFT("Top-left corner", true),
    TOP_RIGHT("Top-right corner", true),
    MIDDLE_LEFT("Left side", false),
    MIDDLE_RIGHT("Right side", false),
    BOTTOM_LEFT("Bottom-left corner", true),
    BOTTOM_RIGHT("Bottom-right corner", true);
}

/**
 * @param aimPoint point an object ball is sent toward to be pocketed (cushion-nose corner
 *                 for corner pockets, centre of the mouth for side pockets).
 * @param opening  unit vector pointing from the pocket into the table (pocket axis).
 * @param mouthWidth distance between the cushion jaws.
 */
data class Pocket(
    val id: PocketId,
    val aimPoint: Vec2,
    val opening: Vec2,
    val mouthWidth: Double,
)

enum class Rail(val label: String) { LEFT("Left"), RIGHT("Right"), TOP("Top"), BOTTOM("Bottom") }

/**
 * Geometric description of the table. Ball centres are constrained to the rectangle
 * [R, width-R] x [R, length-R]. Each rail has gaps at the pockets where no cushion exists.
 */
class TableSpec(val size: TableSize = TableSize.NINE_FT) {
    val width: Double = size.widthMm
    val length: Double = size.lengthMm
    val ballRadius: Double = BALL_DIAMETER / 2.0
    val ballDiameter: Double = BALL_DIAMETER

    /** Distance along a rail, from the corner, where the cushion starts. */
    val cornerGap: Double = 90.0
    /** Half-width of the side-pocket opening along the long rail. */
    val sideHalfGap: Double = 65.0

    val pockets: List<Pocket> = listOf(
        Pocket(PocketId.TOP_LEFT, Vec2(0.0, 0.0), Vec2(1.0, 1.0).normalized(), CORNER_MOUTH),
        Pocket(PocketId.TOP_RIGHT, Vec2(width, 0.0), Vec2(-1.0, 1.0).normalized(), CORNER_MOUTH),
        Pocket(PocketId.MIDDLE_LEFT, Vec2(0.0, length / 2), Vec2(1.0, 0.0), SIDE_MOUTH),
        Pocket(PocketId.MIDDLE_RIGHT, Vec2(width, length / 2), Vec2(-1.0, 0.0), SIDE_MOUTH),
        Pocket(PocketId.BOTTOM_LEFT, Vec2(0.0, length), Vec2(1.0, -1.0).normalized(), CORNER_MOUTH),
        Pocket(PocketId.BOTTOM_RIGHT, Vec2(width, length), Vec2(-1.0, -1.0).normalized(), CORNER_MOUTH),
    )

    fun pocket(id: PocketId): Pocket = pockets.first { it.id == id }

    val minX get() = ballRadius
    val maxX get() = width - ballRadius
    val minY get() = ballRadius
    val maxY get() = length - ballRadius

    /** Coordinate of the line a ball centre touches when it contacts this rail. */
    fun railLine(rail: Rail): Double = when (rail) {
        Rail.LEFT -> minX
        Rail.RIGHT -> maxX
        Rail.TOP -> minY
        Rail.BOTTOM -> maxY
    }

    /** Unit normal of the rail pointing into the table. */
    fun railNormal(rail: Rail): Vec2 = when (rail) {
        Rail.LEFT -> Vec2(1.0, 0.0)
        Rail.RIGHT -> Vec2(-1.0, 0.0)
        Rail.TOP -> Vec2(0.0, 1.0)
        Rail.BOTTOM -> Vec2(0.0, -1.0)
    }

    /**
     * True when a ball centre at coordinate `along` (y for side rails, x for end rails)
     * would strike cushion rubber rather than a pocket opening.
     */
    fun isCushionAt(rail: Rail, along: Double): Boolean = when (rail) {
        Rail.TOP, Rail.BOTTOM -> along > cornerGap && along < width - cornerGap
        Rail.LEFT, Rail.RIGHT -> along > cornerGap && along < length - cornerGap &&
            abs(along - length / 2) > sideHalfGap
    }

    fun isValidCoordinate(p: Vec2): Boolean = p.isFinite() &&
        p.x >= minX - 1e-6 && p.x <= maxX + 1e-6 && p.y >= minY - 1e-6 && p.y <= maxY + 1e-6

    fun clampToTable(p: Vec2): Vec2 {
        val sx = if (p.x.isFinite()) p.x else width / 2
        val sy = if (p.y.isFinite()) p.y else length / 2
        return Vec2(sx.coerceIn(minX, maxX), sy.coerceIn(minY, maxY))
    }

    /** Distance from a ball centre to the nearest cushion contact line. */
    fun distanceToCushion(p: Vec2): Double =
        minOf(p.x - minX, maxX - p.x, p.y - minY, maxY - p.y).coerceAtLeast(0.0)

    fun nearestPocket(p: Vec2): Pocket = pockets.minBy { it.aimPoint.distanceTo(p) }

    /** Head string (break line) and foot spot, useful for racks. */
    val headStringY get() = length * 0.75
    val footSpot get() = Vec2(width / 2, length * 0.25)
    val headSpot get() = Vec2(width / 2, length * 0.75)

    /** Convert normalised (0..1) table fractions into table millimetres. */
    fun fromFraction(fx: Double, fy: Double) = clampToTable(Vec2(fx * width, fy * length))

    companion object {
        const val BALL_DIAMETER = 57.15
        const val CORNER_MOUTH = 114.0
        const val SIDE_MOUTH = 130.0
    }
}
