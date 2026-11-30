package com.poolaim.assistant.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.poolaim.assistant.engine.Ball
import com.poolaim.assistant.engine.Homography
import com.poolaim.assistant.engine.TableLayout
import com.poolaim.assistant.engine.Vec2
import com.poolaim.assistant.ui.AppViewModel
import com.poolaim.assistant.ui.ShotConfig
import com.poolaim.assistant.ui.components.ChipRow
import com.poolaim.assistant.ui.components.InfoCard
import com.poolaim.assistant.ui.components.ScreenScaffold
import com.poolaim.assistant.ui.table.PoolTable
import com.poolaim.assistant.ui.theme.AccentGold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Decodes an image with downsampling so large photos never exhaust memory on 4 GB devices. */
private fun decodeSampled(context: Context, uri: Uri, maxDim: Int = 1600): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
}.getOrNull()

private enum class ImportStep { CORNERS, BALLS }

/**
 * Manual table setup from a screenshot or photo. The user drags four handles onto the
 * playing-surface corners; a homography maps every tap on the image to table coordinates.
 * No automatic recognition and no cloud processing: everything is local and manual.
 */
@Composable
fun ImageImportScreen(vm: AppViewModel, onBack: () -> Unit, onApplied: () -> Unit) {
    val context = LocalContext.current
    val spec by vm.spec.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val corners = remember { mutableStateListOf<Offset>() } // image pixel coordinates
    var rotation by remember { mutableIntStateOf(0) }
    var step by remember { mutableStateOf(ImportStep.CORNERS) }
    var placing by remember { mutableIntStateOf(0) }
    var target by remember { mutableStateOf<Int?>(null) }
    var layout by remember { mutableStateOf(TableLayout.EMPTY) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bmp = withContext(Dispatchers.IO) { decodeSampled(context, uri) }
            if (bmp == null) { error = "Could not open that image."; return@launch }
            image = bmp.asImageBitmap(); error = null
            corners.clear()
            val w = bmp.width.toFloat(); val h = bmp.height.toFloat()
            corners.addAll(listOf(Offset(w * 0.1f, h * 0.1f), Offset(w * 0.9f, h * 0.1f), Offset(w * 0.9f, h * 0.9f), Offset(w * 0.1f, h * 0.9f)))
            step = ImportStep.CORNERS; layout = TableLayout.EMPTY
        }
    }

    // Table corners in the order TL, TR, BR, BL; `rotation` shifts which image corner maps to which.
    val tableCorners = listOf(Vec2(0.0, 0.0), Vec2(spec.width, 0.0), Vec2(spec.width, spec.length), Vec2(0.0, spec.length))
    val homography = remember(corners.toList(), rotation, spec) {
        if (corners.size != 4) null
        else Homography.fromPoints(corners.map { Vec2(it.x.toDouble(), it.y.toDouble()) }, List(4) { tableCorners[(it + rotation) % 4] })
    }

    ScreenScaffold("Import Table from Image", onBack) { pad ->
        TableWithPanel(Modifier.padding(pad), panelMaxHeightFraction = 0.45f, table = { m ->
            val img = image
            if (img == null) Box(m, contentAlignment = Alignment.Center) {
                Text("Pick a screenshot or photo of a pool table to recreate the position.", Modifier.padding(24.dp), style = MaterialTheme.typography.bodyMedium)
            } else if (step == ImportStep.CORNERS || homography == null) {
                ImageCornerEditor(img, corners, m, rotation)
            } else {
                Box(m) {
                    ImageTapPlacer(img, corners, Modifier.fillMaxSize()) { pImg ->
                        val tp = homography.map(Vec2(pImg.x.toDouble(), pImg.y.toDouble())) ?: return@ImageTapPlacer
                        if (tp.x < -spec.ballDiameter || tp.x > spec.width + spec.ballDiameter || tp.y < -spec.ballDiameter || tp.y > spec.length + spec.ballDiameter) {
                            error = "That point is outside the calibrated table."; return@ImageTapPlacer
                        }
                        error = null
                        val base = if (layout.contains(placing)) layout else layout.withBall(Ball(placing, spec.clampToTable(tp)))
                        layout = base.moveBall(spec, placing, tp)
                        // Advance to the next missing ball for fast entry.
                        placing = (0..15).firstOrNull { !layout.contains(it) } ?: placing
                    }
                    PoolTable(spec, layout, Modifier.align(Alignment.BottomEnd).padding(6.dp).fillMaxSize(0.28f), zoomEnabled = false, selectedBallId = target)
                }
            }
        }) {
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text(if (image == null) "Choose image" else "Change image") }
                if (image != null && step == ImportStep.BALLS) OutlinedButton(onClick = { step = ImportStep.CORNERS }) { Text("Adjust corners") }
            }
            if (image != null && step == ImportStep.CORNERS) {
                InfoCard("Step 1 · Calibrate the table") {
                    Text("Drag the four handles onto the corners of the playing surface (where the cushions meet). Handle 1 maps to the table corner shown in gold on the right.", style = MaterialTheme.typography.bodySmall)
                    Text("Landscape screenshot? Tap Rotate until handle 1 is the corner you want at the top-left of the portrait table.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { rotation = (rotation + 1) % 4 }) { Text("Rotate mapping") }
                    Button(onClick = {
                        if (homography == null) error = "Corners form an invalid shape – spread them out." else { step = ImportStep.BALLS; error = null }
                    }) { Text("Next: place balls") }
                }
            }
            if (image != null && step == ImportStep.BALLS) {
                InfoCard("Step 2 · Place the balls") {
                    Text("Choose a ball, then tap its centre on the image. Tap again to move it. The preview shows the result.", style = MaterialTheme.typography.bodySmall)
                }
                Text("Placing", style = MaterialTheme.typography.labelLarge)
                ChipRow((0..15).toList(), placing, { if (it == 0) "Cue" else "$it" + if (layout.contains(it)) " ✓" else "" }, { placing = it })
                Text("Target ball (optional)", style = MaterialTheme.typography.labelLarge)
                ChipRow(layout.objectBalls.map { it.id }.sorted(), target, { "Ball $it" }, { target = it })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { layout = layout.without(placing) }, enabled = layout.contains(placing)) { Text("Remove ${if (placing == 0) "cue" else placing}") }
                    Button(onClick = {
                        vm.table.reset(layout, ShotConfig(targetBallId = target))
                        target?.let { vm.table.selectTarget(it) }
                        onApplied()
                    }, enabled = layout.cueBall != null && layout.objectBalls.isNotEmpty()) { Text("Use on Practice Table") }
                }
                if (layout.cueBall == null) Text("Place the cue ball to continue.", style = MaterialTheme.typography.labelSmall, color = AccentGold)
            }
            Text("Recognition is manual by design: you mark corners and balls yourself, so the setup is exactly what you see. Nothing is uploaded.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private class ImageFit(imgW: Int, imgH: Int, canvas: Size) {
    val scale = minOf(canvas.width / imgW, canvas.height / imgH)
    val left = (canvas.width - imgW * scale) / 2f
    val top = (canvas.height - imgH * scale) / 2f
    fun toCanvas(p: Offset) = Offset(left + p.x * scale, top + p.y * scale)
    fun toImage(o: Offset) = Offset((o.x - left) / scale, (o.y - top) / scale)
}

@Composable
private fun ImageCornerEditor(img: ImageBitmap, corners: MutableList<Offset>, modifier: Modifier, rotation: Int) {
    var size by remember { mutableStateOf(Size.Zero) }
    Canvas(modifier.pointerInput(img) {
        awaitEachGesture {
            val down = awaitFirstDown()
            val fit = ImageFit(img.width, img.height, size)
            val idx = corners.indices.minByOrNull { (fit.toCanvas(corners[it]) - down.position).getDistance() } ?: return@awaitEachGesture
            if ((fit.toCanvas(corners[idx]) - down.position).getDistance() > 48.dp.toPx()) return@awaitEachGesture
            while (true) {
                val e = awaitPointerEvent()
                val ch = e.changes.firstOrNull() ?: break
                if (!ch.pressed) break
                val p = fit.toImage(ch.position)
                corners[idx] = Offset(p.x.coerceIn(0f, img.width.toFloat()), p.y.coerceIn(0f, img.height.toFloat()))
                ch.consume()
            }
        }
    }) {
        size = this.size
        val fit = ImageFit(img.width, img.height, this.size)
        drawImage(img, dstOffset = IntOffset(fit.left.toInt(), fit.top.toInt()), dstSize = IntSize((img.width * fit.scale).toInt(), (img.height * fit.scale).toInt()))
        if (corners.size == 4) {
            val path = Path().apply { corners.forEachIndexed { i, c -> val s = fit.toCanvas(c); if (i == 0) moveTo(s.x, s.y) else lineTo(s.x, s.y) }; close() }
            drawPath(path, Color(0xFF2EE88A), style = Stroke(2.dp.toPx()))
            corners.forEachIndexed { i, c ->
                val s = fit.toCanvas(c)
                val mapsToTopLeft = (i + rotation) % 4 == 0
                drawCircle(if (mapsToTopLeft) AccentGold else Color.White, 14.dp.toPx(), s, style = Stroke(3.dp.toPx()))
                drawCircle(Color.Black.copy(alpha = 0.4f), 12.dp.toPx(), s)
            }
        }
    }
}

@Composable
private fun ImageTapPlacer(img: ImageBitmap, corners: List<Offset>, modifier: Modifier, onTap: (Offset) -> Unit) {
    var size by remember { mutableStateOf(Size.Zero) }
    Canvas(modifier.pointerInput(img) {
        awaitEachGesture {
            val down = awaitFirstDown()
            var up = down
            while (true) {
                val ch = awaitPointerEvent().changes.first()
                if (!ch.pressed) break
                up = ch
            }
            if ((up.position - down.position).getDistance() < 24.dp.toPx()) onTap(ImageFit(img.width, img.height, size).toImage(down.position))
        }
    }) {
        size = this.size
        val fit = ImageFit(img.width, img.height, this.size)
        drawImage(img, dstOffset = IntOffset(fit.left.toInt(), fit.top.toInt()), dstSize = IntSize((img.width * fit.scale).toInt(), (img.height * fit.scale).toInt()))
        if (corners.size == 4) {
            val path = Path().apply { corners.forEachIndexed { i, c -> val s = fit.toCanvas(c); if (i == 0) moveTo(s.x, s.y) else lineTo(s.x, s.y) }; close() }
            drawPath(path, Color(0x882EE88A), style = Stroke(1.5.dp.toPx()))
        }
    }
}
