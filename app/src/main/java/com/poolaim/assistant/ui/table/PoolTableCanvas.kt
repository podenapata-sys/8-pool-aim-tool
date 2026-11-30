package com.poolaim.assistant.ui.table

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.poolaim.assistant.engine.Ball
import com.poolaim.assistant.engine.BallGroup
import com.poolaim.assistant.engine.PocketId
import com.poolaim.assistant.engine.Spin
import com.poolaim.assistant.engine.TableLayout
import com.poolaim.assistant.engine.TableSpec
import com.poolaim.assistant.engine.Vec2
import com.poolaim.assistant.ui.theme.AccentGold
import com.poolaim.assistant.ui.theme.CushionGreen
import com.poolaim.assistant.ui.theme.FeltGreen
import com.poolaim.assistant.ui.theme.FeltGreenDark
import com.poolaim.assistant.ui.theme.RailWood
import com.poolaim.assistant.ui.theme.RailWoodLight

/** Callbacks for table interaction. Unset callbacks disable that interaction. */
class TableInteraction(
    val onBallTap: ((Int) -> Unit)? = null,
    val onPocketTap: ((PocketId) -> Unit)? = null,
    val onEmptyTap: ((Vec2) -> Unit)? = null,
    /** Ball drag. Return value ignored; the layout update flows back via state. */
    val onBallMove: ((Int, Vec2) -> Unit)? = null,
    val onBallMoveEnd: ((Int) -> Unit)? = null,
    /** Dragging on empty felt (used for manual aiming). */
    val onAimDrag: ((Vec2) -> Unit)? = null,
    /** Restrict which balls can be dragged (null = all). */
    val draggableBalls: Set<Int>? = null,
)

fun ballColor(id: Int): Color = when (id) {
    0 -> Color(0xFFF7F4EA)
    1, 9 -> Color(0xFFF5C518)
    2, 10 -> Color(0xFF1F4FD8)
    3, 11 -> Color(0xFFD62828)
    4, 12 -> Color(0xFF6A2C91)
    5, 13 -> Color(0xFFF07818)
    6, 14 -> Color(0xFF138A3E)
    7, 15 -> Color(0xFF7A1F1F)
    else -> Color(0xFF111111)
}

/**
 * Reusable interactive pool table. All geometry is drawn on a Canvas from table
 * coordinates; nothing is a static image.
 */
@Composable
fun PoolTable(
    spec: TableSpec,
    layout: TableLayout,
    modifier: Modifier = Modifier,
    overlay: TableOverlay = TableOverlay.EMPTY,
    underlay: TableOverlay = TableOverlay.EMPTY,
    selectedBallId: Int? = null,
    selectedPocket: PocketId? = null,
    cueSpin: Spin? = null,
    interaction: TableInteraction = TableInteraction(),
    zoomEnabled: Boolean = true,
    /** When non-null, balls are drawn at these positions (animation replay). */
    animatedPositions: Map<Int, Vec2>? = null,
) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var canvasSize by remember { mutableStateOf(Size.Zero) }
    val currentLayout by rememberUpdatedState(layout)
    val currentInteraction by rememberUpdatedState(interaction)
    val currentAnimating by rememberUpdatedState(animatedPositions != null)
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val textMeasurer = rememberTextMeasurer()

    val description = buildString {
        append("${layout.balls.size} balls")
        if (selectedBallId != null) append(", target ball $selectedBallId")
        if (selectedPocket != null) append(", pocket ${selectedPocket.label}")
    }

    Box(modifier) {
        Canvas(
            Modifier
                .matchParentSize()
                .testTag("poolTable")
                .semantics { contentDescription = "Pool table"; stateDescription = description }
                .pointerInput(spec, zoomEnabled) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (currentAnimating) return@awaitEachGesture
                        val t0 = TableTransform(spec, canvasSize, zoom, pan)
                        val startTable = t0.toTable(down.position)
                        val touchRadius = maxOf(spec.ballRadius * 1.6, (24.dp.toPx() / t0.scale).toDouble())
                        val inter = currentInteraction
                        val hit = currentLayout.ballAt(startTable, touchRadius)
                            ?.takeIf { inter.onBallMove != null && (inter.draggableBalls == null || it.id in inter.draggableBalls) }
                        val tappedBall = currentLayout.ballAt(startTable, touchRadius)
                        var dragging = false
                        var multi = false
                        var last = down.position
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            if (pressed.size >= 2 && zoomEnabled) {
                                multi = true
                                val z = event.calculateZoom()
                                val p = event.calculatePan()
                                zoom = (zoom * z).coerceIn(1f, 4f)
                                pan = TableTransform(spec, canvasSize, zoom, pan + p).clampPan(pan + p)
                                event.changes.forEach { it.consume() }
                                continue
                            }
                            if (multi) continue
                            val ch = pressed.first()
                            if (!dragging && (ch.position - down.position).getDistance() > touchSlop) dragging = true
                            if (dragging) {
                                val t = TableTransform(spec, canvasSize, zoom, pan)
                                when {
                                    hit != null -> inter.onBallMove?.invoke(hit.id, t.toTable(ch.position))
                                    inter.onAimDrag != null -> inter.onAimDrag.invoke(t.toTable(ch.position))
                                    zoom > 1f -> {
                                        val np = pan + (ch.position - last)
                                        pan = t.clampPan(np)
                                    }
                                }
                                ch.consume()
                            }
                            last = ch.position
                        }
                        if (dragging && hit != null) inter.onBallMoveEnd?.invoke(hit.id)
                        if (!dragging && !multi) {
                            val t = TableTransform(spec, canvasSize, zoom, pan)
                            val p = t.toTable(down.position)
                            val pocket = spec.pockets.minBy { it.aimPoint.distanceTo(p) }
                                .takeIf { it.aimPoint.distanceTo(p) < spec.ballDiameter * 1.6 }
                            when {
                                tappedBall != null && inter.onBallTap != null -> inter.onBallTap.invoke(tappedBall.id)
                                pocket != null && inter.onPocketTap != null -> inter.onPocketTap.invoke(pocket.id)
                                else -> inter.onEmptyTap?.invoke(p)
                            }
                        }
                    }
                },
        ) {
            canvasSize = size
            val t = TableTransform(spec, size, zoom, pan)
            drawTable(t, selectedPocket)
            drawOverlay(t, underlay, textMeasurer)
            val positions = animatedPositions ?: layout.balls.associate { it.id to it.position }
            positions.entries.sortedBy { if (it.key == 0) 99 else it.key }.forEach { (id, p) ->
                drawBall(t, id, p, selected = id == selectedBallId, textMeasurer = textMeasurer)
            }
            if (cueSpin != null && animatedPositions == null) {
                layout.cueBall?.let { drawSpinMarker(t, it.position, cueSpin) }
            }
            drawOverlay(t, overlay, textMeasurer)
        }
        if (zoom > 1.01f) {
            SmallFloatingActionButton(
                onClick = { zoom = 1f; pan = Offset.Zero },
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
            ) { Text("1×", style = MaterialTheme.typography.labelLarge) }
        }
    }
}

private fun DrawScope.drawTable(t: TableTransform, selectedPocket: PocketId?) {
    val spec = t.spec
    val tl = t.toScreen(Vec2(-t.railMm, -t.railMm))
    val br = t.toScreen(Vec2(spec.width + t.railMm, spec.length + t.railMm))
    // Wooden rail
    drawRoundRect(RailWood, tl, Size(br.x - tl.x, br.y - tl.y), CornerRadius(t.mm(40.0)))
    drawRoundRect(RailWoodLight, tl + Offset(t.mm(8.0), t.mm(8.0)), Size(br.x - tl.x - t.mm(16.0), br.y - tl.y - t.mm(16.0)), CornerRadius(t.mm(34.0)), style = Stroke(t.mm(3.0)))
    // Cushions
    val cTl = t.toScreen(Vec2(-45.0, -45.0)); val cBr = t.toScreen(Vec2(spec.width + 45.0, spec.length + 45.0))
    drawRect(CushionGreen, cTl, Size(cBr.x - cTl.x, cBr.y - cTl.y))
    // Felt
    val fTl = t.toScreen(Vec2(0.0, 0.0)); val fBr = t.toScreen(Vec2(spec.width, spec.length))
    drawRect(FeltGreen, fTl, Size(fBr.x - fTl.x, fBr.y - fTl.y))
    // Subtle felt shading
    drawRect(FeltGreenDark.copy(alpha = 0.35f), fTl, Size(fBr.x - fTl.x, fBr.y - fTl.y), style = Stroke(t.mm(18.0)))
    // Head string and foot spot
    drawLine(Color.White.copy(alpha = 0.10f), t.toScreen(Vec2(0.0, spec.headStringY)), t.toScreen(Vec2(spec.width, spec.headStringY)), 1f)
    drawCircle(Color.White.copy(alpha = 0.35f), t.mm(5.0), t.toScreen(spec.footSpot))
    // Diamonds (sights): long rails every 1/8 of length, short rails every 1/4 of width
    val diamond = Color(0xFFE9DFC6)
    for (k in 1..7) {
        if (k == 4) continue
        val y = spec.length * k / 8
        drawCircle(diamond, t.mm(7.0), t.toScreen(Vec2(-t.railMm / 2 - 10, y)))
        drawCircle(diamond, t.mm(7.0), t.toScreen(Vec2(spec.width + t.railMm / 2 + 10, y)))
    }
    for (k in 1..3) {
        val x = spec.width * k / 4
        drawCircle(diamond, t.mm(7.0), t.toScreen(Vec2(x, -t.railMm / 2 - 10)))
        drawCircle(diamond, t.mm(7.0), t.toScreen(Vec2(x, spec.length + t.railMm / 2 + 10)))
    }
    // Pockets
    for (p in spec.pockets) {
        val c = if (p.id.isCorner) p.aimPoint - p.opening * 18.0 else p.aimPoint - p.opening * 22.0
        val r = p.mouthWidth / 2 + 8
        drawCircle(Color(0xFF050505), t.mm(r), t.toScreen(c))
        drawCircle(Color(0xFF2B2B2B), t.mm(r), t.toScreen(c), style = Stroke(t.mm(4.0)))
        if (p.id == selectedPocket) {
            drawCircle(AccentGold, t.mm(r + 12), t.toScreen(c), style = Stroke(3.dp.toPx()))
        }
    }
}

private fun DrawScope.drawBall(t: TableTransform, id: Int, p: Vec2, selected: Boolean, textMeasurer: androidx.compose.ui.text.TextMeasurer) {
    val r = t.mm(t.spec.ballRadius)
    val c = t.toScreen(p)
    // Shadow
    drawCircle(Color.Black.copy(alpha = 0.35f), r, c + Offset(r * 0.18f, r * 0.22f))
    val color = ballColor(id)
    if (Ball.groupOf(id) == BallGroup.STRIPE) {
        drawCircle(Color(0xFFF7F4EA), r, c)
        val circle = Path().apply { addOval(Rect(c, r)) }
        clipPath(circle) { drawRect(color, Offset(c.x - r, c.y - r * 0.55f), Size(2 * r, r * 1.1f)) }
    } else {
        drawCircle(color, r, c)
    }
    if (id != Ball.CUE_ID) {
        drawCircle(Color(0xFFF7F4EA), r * 0.48f, c)
        if (r > 7f) {
            val style = TextStyle(color = Color.Black, fontSize = (r * 0.55f / density).sp, fontWeight = FontWeight.Bold)
            val layout = textMeasurer.measure(id.toString(), style)
            drawText(layout, topLeft = Offset(c.x - layout.size.width / 2f, c.y - layout.size.height / 2f))
        }
    }
    // Specular highlight
    drawCircle(Color.White.copy(alpha = 0.35f), r * 0.28f, c + Offset(-r * 0.35f, -r * 0.38f))
    if (selected) drawCircle(AccentGold, r + 3.dp.toPx(), c, style = Stroke(2.5.dp.toPx()))
}

private fun DrawScope.drawSpinMarker(t: TableTransform, cue: Vec2, spin: Spin) {
    val r = t.mm(t.spec.ballRadius)
    val c = t.toScreen(cue)
    // Visual tip position on the ball face (up = follow, right = right English).
    val dot = c + Offset((spin.side * r * 0.55).toFloat(), (-spin.vertical * r * 0.55).toFloat())
    drawCircle(Color(0xFFE53935), maxOf(2.5f, r * 0.22f), dot)
}

private fun DrawScope.drawOverlay(t: TableTransform, overlay: TableOverlay, tm: androidx.compose.ui.text.TextMeasurer) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx(), 7.dp.toPx()))
    for (item in overlay.items) when (item) {
        is LineItem -> drawLine(item.color, t.toScreen(item.from), t.toScreen(item.to), item.widthDp.dp.toPx(), StrokeCap.Round, if (item.dashed) dash else null)
        is PathItem -> {
            val path = Path()
            item.points.forEachIndexed { i, p -> val s = t.toScreen(p); if (i == 0) path.moveTo(s.x, s.y) else path.lineTo(s.x, s.y) }
            drawPath(path, item.color, style = Stroke(item.widthDp.dp.toPx(), cap = StrokeCap.Round, pathEffect = if (item.dashed) dash else null))
        }
        is CircleItem -> if (item.filled) drawCircle(item.color, t.mm(item.radiusMm), t.toScreen(item.center))
            else drawCircle(item.color, t.mm(item.radiusMm), t.toScreen(item.center), style = Stroke(item.strokeDp.dp.toPx(), pathEffect = if (item.dashed) dash else null))
        is DotItem -> drawCircle(item.color, item.radiusDp.dp.toPx(), t.toScreen(item.center))
        is LabelItem -> {
            val layout = tm.measure(item.text, TextStyle(color = item.color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold))
            val s = t.toScreen(item.at)
            val pad = 3.dp.toPx()
            val tl = Offset((s.x - layout.size.width / 2f).coerceIn(0f, size.width - layout.size.width), (s.y - layout.size.height - 6.dp.toPx()).coerceIn(0f, size.height - layout.size.height))
            drawRoundRect(item.background, tl - Offset(pad, pad), Size(layout.size.width + 2 * pad, layout.size.height + 2 * pad), CornerRadius(4.dp.toPx()))
            drawText(layout, topLeft = tl)
        }
    }
}

