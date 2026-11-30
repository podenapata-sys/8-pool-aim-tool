package com.poolaim.assistant.ui.table

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.poolaim.assistant.engine.TableSpec
import com.poolaim.assistant.engine.Vec2

/**
 * Maps table millimetres to canvas pixels while preserving the table's proportions.
 * The table (plus a rail border) is centred and scaled to fit, then zoomed/panned.
 */
class TableTransform(val spec: TableSpec, val canvas: Size, val zoom: Float = 1f, val pan: Offset = Offset.Zero) {
    val railMm = 80.0
    private val totalW = spec.width + 2 * railMm
    private val totalH = spec.length + 2 * railMm
    val baseScale: Float = if (canvas.width <= 0f || canvas.height <= 0f) 1f
        else minOf(canvas.width / totalW.toFloat(), canvas.height / totalH.toFloat())
    val scale: Float = baseScale * zoom
    private val originX = (canvas.width - totalW.toFloat() * scale) / 2f + pan.x
    private val originY = (canvas.height - totalH.toFloat() * scale) / 2f + pan.y

    fun toScreen(p: Vec2): Offset = Offset(originX + ((p.x + railMm) * scale).toFloat(), originY + ((p.y + railMm) * scale).toFloat())
    fun toTable(o: Offset): Vec2 = Vec2((o.x - originX) / scale - railMm, (o.y - originY) / scale - railMm)
    fun mm(lengthMm: Double): Float = (lengthMm * scale).toFloat()

    /** Clamp pan so the table cannot be dragged completely off-screen. */
    fun clampPan(p: Offset): Offset {
        val maxX = (totalW.toFloat() * scale - canvas.width).coerceAtLeast(0f) / 2f + canvas.width * 0.25f
        val maxY = (totalH.toFloat() * scale - canvas.height).coerceAtLeast(0f) / 2f + canvas.height * 0.25f
        return Offset(p.x.coerceIn(-maxX, maxX), p.y.coerceIn(-maxY, maxY))
    }
}
