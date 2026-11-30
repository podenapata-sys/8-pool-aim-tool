package com.poolaim.assistant.ui.table

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.poolaim.assistant.engine.Vec2

/** Drawing primitives in table coordinates (mm). Widths are in dp. */
@Immutable
sealed interface OverlayItem

@Immutable
data class LineItem(val from: Vec2, val to: Vec2, val color: Color, val widthDp: Float = 2f, val dashed: Boolean = false) : OverlayItem

@Immutable
data class PathItem(val points: List<Vec2>, val color: Color, val widthDp: Float = 2f, val dashed: Boolean = false) : OverlayItem

@Immutable
data class CircleItem(val center: Vec2, val radiusMm: Double, val color: Color, val filled: Boolean = false, val dashed: Boolean = false, val strokeDp: Float = 1.5f) : OverlayItem

@Immutable
data class DotItem(val center: Vec2, val radiusDp: Float, val color: Color) : OverlayItem

@Immutable
data class LabelItem(val at: Vec2, val text: String, val color: Color = Color.White, val background: Color = Color(0xAA000000)) : OverlayItem

@Immutable
data class TableOverlay(val items: List<OverlayItem> = emptyList()) {
    operator fun plus(other: TableOverlay) = TableOverlay(items + other.items)
    companion object { val EMPTY = TableOverlay() }
}

class OverlayBuilder {
    private val items = mutableListOf<OverlayItem>()
    fun line(from: Vec2, to: Vec2, color: Color, width: Float = 2f, dashed: Boolean = false) { items += LineItem(from, to, color, width, dashed) }
    fun path(points: List<Vec2>, color: Color, width: Float = 2f, dashed: Boolean = false) { if (points.size >= 2) items += PathItem(points, color, width, dashed) }
    fun circle(c: Vec2, r: Double, color: Color, filled: Boolean = false, dashed: Boolean = false, stroke: Float = 1.5f) { items += CircleItem(c, r, color, filled, dashed, stroke) }
    fun dot(c: Vec2, r: Float, color: Color) { items += DotItem(c, r, color) }
    fun label(at: Vec2, text: String, color: Color = Color.White) { items += LabelItem(at, text, color) }
    fun build() = TableOverlay(items.toList())
}

inline fun overlay(block: OverlayBuilder.() -> Unit): TableOverlay = OverlayBuilder().apply(block).build()
