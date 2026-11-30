package com.poolaim.assistant.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.poolaim.assistant.engine.PowerScale
import com.poolaim.assistant.engine.SimResult
import com.poolaim.assistant.engine.Spin
import com.poolaim.assistant.engine.Vec2
import com.poolaim.assistant.ui.theme.AccentGold
import com.poolaim.assistant.ui.theme.EstimateBlue
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.hypot

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenScaffold(
    title: String,
    onBack: (() -> Unit)?,
    actions: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1) },
                navigationIcon = {
                    if (onBack != null) IconButton(onClick = onBack, modifier = Modifier.testTag("back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = { actions() },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
        content = content,
    )
}

@Composable
fun InfoCard(title: String? = null, modifier: Modifier = Modifier, accent: Color? = null, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = RoundedCornerShape(14.dp),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (title != null) Text(title, style = MaterialTheme.typography.titleSmall, color = accent ?: MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
fun StatRow(label: String, value: String, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, color = valueColor, fontWeight = FontWeight.SemiBold)
    }
}

/** Small "estimate" disclaimer used wherever physics predictions are shown. */
@Composable
fun EstimateNote(text: String = "Blue dashed lines are physics estimates (simplified friction & spin model), not guarantees.") {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(EstimateBlue, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpTip(text: String) {
    val state = rememberTooltipState(isPersistent = true)
    val scope = rememberCoroutineScope()
    TooltipBox(positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(), tooltip = { PlainTooltip { Text(text) } }, state = state) {
        IconButton(onClick = { scope.launch { state.show() } }, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Default.Info, contentDescription = "Help", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
fun <T> ChipRow(options: List<T>, selected: T?, label: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { o -> FilterChip(selected = o == selected, onClick = { onSelect(o) }, label = { Text(label(o)) }) }
    }
}

@Composable
fun PowerSlider(power: Double, onChange: (Double) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Power", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.weight(1f))
            Text(String.format(Locale.US, "%d%% · %.1f m/s", (power * 100).toInt(), PowerScale.speedFor(power) / 1000),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(value = power.toFloat(), onValueChange = { onChange(it.toDouble()) }, modifier = Modifier.testTag("powerSlider").height(32.dp))
    }
}

/**
 * Cue-ball face: drag or tap to set where the cue tip strikes. Presets cover the common
 * spins. The red dot is mirrored on the cue ball on the table.
 */
@Composable
fun SpinControl(spin: Spin, onChange: (Spin) -> Unit, modifier: Modifier = Modifier, onStopPreset: (() -> Unit)? = null, compact: Boolean = false) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val face = if (compact) 72.dp else 96.dp
            Canvas(
                Modifier.size(face)
                    .semantics { contentDescription = "Cue ball spin selector: ${spin.label}" }
                    .testTag("spinControl")
                    .pointerInput(Unit) {
                        fun toSpin(o: Offset): Spin {
                            val r = size.width / 2f
                            var x = (o.x - r) / (r * 0.8f); var y = -(o.y - r) / (r * 0.8f)
                            val l = hypot(x, y)
                            if (l > 1f) { x /= l; y /= l }
                            return Spin(x.toDouble(), y.toDouble())
                        }
                        detectTapGestures { onChange(toSpin(it)) }
                    }
                    .pointerInput(Unit) {
                        fun toSpin(o: Offset): Spin {
                            val r = size.width / 2f
                            var x = (o.x - r) / (r * 0.8f); var y = -(o.y - r) / (r * 0.8f)
                            val l = hypot(x, y)
                            if (l > 1f) { x /= l; y /= l }
                            return Spin(x.toDouble(), y.toDouble())
                        }
                        detectDragGestures { change, _ -> onChange(toSpin(change.position)) }
                    },
            ) {
                val r = size.width / 2f
                val c = Offset(r, r)
                drawCircle(Color(0xFFF7F4EA), r, c)
                drawCircle(Color.Black.copy(alpha = 0.12f), r * 0.8f, c, style = Stroke(1.dp.toPx()))
                drawLine(Color.Black.copy(alpha = 0.15f), Offset(r, r * 0.2f), Offset(r, r * 1.8f), 1.dp.toPx())
                drawLine(Color.Black.copy(alpha = 0.15f), Offset(r * 0.2f, r), Offset(r * 1.8f, r), 1.dp.toPx())
                val dot = Offset(c.x + (spin.side * r * 0.8).toFloat(), c.y - (spin.vertical * r * 0.8).toFloat())
                drawCircle(Color(0xFFE53935), r * 0.14f, dot)
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(spin.label, style = MaterialTheme.typography.titleSmall, color = AccentGold)
                Text(String.format(Locale.US, "Side %+.0f%% · Vertical %+.0f%%", spin.side * 100, spin.vertical * 100),
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Tap or drag on the ball", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(6.dp))
        val presets = buildList {
            if (onStopPreset != null) add("Stop" to null)
            add("Centre" to Spin.CENTER); add("Follow" to Spin.FOLLOW); add("Draw" to Spin.DRAW)
            add("Top spin" to Spin.TOP); add("Backspin" to Spin.BACK); add("Left" to Spin.LEFT); add("Right" to Spin.RIGHT)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            presets.forEach { (name, s) ->
                FilterChip(selected = s == spin, onClick = { if (s == null) onStopPreset?.invoke() else onChange(s) }, label = { Text(name) })
            }
        }
    }
}

/** Plays back a [SimResult] frame-by-frame on the table. */
@Stable
class ShotPlayer {
    var result by mutableStateOf<SimResult?>(null)
        private set
    var frame by mutableIntStateOf(0)
    internal var onFinished: ((SimResult) -> Unit)? = null
    val isPlaying get() = result != null
    val positions: Map<Int, Vec2>? get() = result?.let { r -> r.frames.getOrNull(frame.coerceAtMost(r.frames.size - 1)) }

    fun play(r: SimResult, onFinished: (SimResult) -> Unit) { this.onFinished = onFinished; frame = 0; result = r }
    fun skip() { result?.let { r -> frame = r.frames.size - 1 } }
    internal fun finish() { val r = result ?: return; result = null; onFinished?.invoke(r) }
}

@Composable
fun rememberShotPlayer(): ShotPlayer {
    val player = remember { ShotPlayer() }
    val r = player.result
    LaunchedEffect(r) {
        if (r == null) return@LaunchedEffect
        val start = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val idx = ((now - start) / 1e9 / r.frameDt).toInt()
            if (idx >= r.frames.size || player.frame >= r.frames.size - 1) break
            player.frame = maxOf(player.frame, idx)
        }
        player.finish()
    }
    return player
}
