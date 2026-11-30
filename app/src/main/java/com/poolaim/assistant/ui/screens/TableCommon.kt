package com.poolaim.assistant.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.poolaim.assistant.engine.Ball
import com.poolaim.assistant.engine.DifficultyLevel
import com.poolaim.assistant.engine.DifficultyResult
import com.poolaim.assistant.engine.ShotGeometry
import com.poolaim.assistant.engine.TableLayout
import com.poolaim.assistant.ui.components.InfoCard
import com.poolaim.assistant.ui.components.StatRow
import com.poolaim.assistant.ui.table.ballColor
import com.poolaim.assistant.ui.theme.AccentGold
import com.poolaim.assistant.ui.theme.AccentGreen
import com.poolaim.assistant.ui.theme.Danger
import java.util.Locale

/** Standard layout for table tools: table on top (largest area), scrollable controls below. */
@Composable
fun TableWithPanel(
    modifier: Modifier = Modifier,
    panelMaxHeightFraction: Float = 0.42f,
    table: @Composable (Modifier) -> Unit,
    panel: @Composable ColumnScope.() -> Unit,
) {
    val screenH = LocalConfiguration.current.screenHeightDp
    Column(modifier.fillMaxSize()) {
        table(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 4.dp))
        Column(
            Modifier.fillMaxWidth().heightIn(max = (screenH * panelMaxHeightFraction).dp)
                .verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = panel,
        )
    }
}

fun difficultyColor(level: DifficultyLevel?): Color = when (level) {
    DifficultyLevel.EASY -> AccentGreen
    DifficultyLevel.MEDIUM -> AccentGold
    DifficultyLevel.HARD -> Color(0xFFFF8A65)
    DifficultyLevel.IMPOSSIBLE -> Danger
    null -> Color.Gray
}

@Composable
fun DifficultyCard(g: ShotGeometry?, d: DifficultyResult?, detailed: Boolean) {
    if (g == null || d == null) return
    InfoCard("Shot difficulty: ${d.level.label}", accent = difficultyColor(d.level)) {
        Text(d.reasons.first(), style = MaterialTheme.typography.bodySmall)
        if (detailed) {
            d.reasons.drop(1).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            StatRow("Difficulty score", "${d.score}/100")
        }
    }
}

@Composable
fun SaveShotDialog(onDismiss: () -> Unit, onSave: (String, String) -> Unit, initialName: String = "", initialNotes: String = "", title: String = "Save shot") {
    var name by remember { mutableStateOf(initialName) }
    var notes by remember { mutableStateOf(initialNotes) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.take(80) }, label = { Text("Name") }, singleLine = true, modifier = Modifier.testTag("shotName"))
                OutlinedTextField(notes, { notes = it.take(1000) }, label = { Text("Notes") }, minLines = 2, modifier = Modifier.testTag("shotNotes"))
            }
        },
        confirmButton = { Button(onClick = { onSave(name, notes) }, modifier = Modifier.testTag("confirmSave")) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddBallDialog(layout: TableLayout, onDismiss: () -> Unit, onAdd: (Int) -> Unit) {
    val missing = (0..15).filter { !layout.contains(it) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a ball") },
        text = {
            if (missing.isEmpty()) Text("All 16 balls are already on the table.")
            else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                missing.forEach { id ->
                    Button(
                        onClick = { onAdd(id) },
                        modifier = Modifier.size(52.dp).testTag("addBall_$id"),
                        shape = CircleShape,
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = ballColor(id), contentColor = if (id == 0 || id in listOf(1, 9)) Color.Black else Color.White),
                    ) { Text(if (id == Ball.CUE_ID) "Cue" else "$id") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

fun fmt1(v: Double) = String.format(Locale.US, "%.1f", v)
fun fmt2(v: Double) = String.format(Locale.US, "%.2f", v)

/**
 * Standard interaction for the shared table: tap ball = target, tap pocket = pocket,
 * drag balls (one undo step per drag), and manual aiming when enabled.
 */
@Composable
fun rememberSessionInteraction(session: com.poolaim.assistant.ui.ShotSession, manualAim: Boolean, allowAim: Boolean = true): com.poolaim.assistant.ui.table.TableInteraction {
    val dragging = remember { BooleanArray(1) }
    return com.poolaim.assistant.ui.table.TableInteraction(
        onBallTap = { id -> if (id != 0) session.selectTarget(id) },
        onPocketTap = { session.selectPocket(it) },
        onBallMove = { id, p ->
            if (!dragging[0]) { session.beginEdit(); dragging[0] = true }
            session.moveBall(id, p)
        },
        onBallMoveEnd = { dragging[0] = false },
        onEmptyTap = { p -> if (allowAim && manualAim) session.aimAt(p) },
        onAimDrag = if (allowAim && manualAim) { p -> session.aimAt(p) } else null,
    )
}
