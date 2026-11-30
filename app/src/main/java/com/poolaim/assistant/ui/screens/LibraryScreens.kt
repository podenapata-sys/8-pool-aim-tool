package com.poolaim.assistant.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.poolaim.assistant.data.SavedShot
import com.poolaim.assistant.ui.AppViewModel
import com.poolaim.assistant.ui.components.InfoCard
import com.poolaim.assistant.ui.components.ScreenScaffold
import com.poolaim.assistant.ui.components.StatRow
import com.poolaim.assistant.ui.theme.AccentGreen
import com.poolaim.assistant.ui.theme.Danger
import java.text.DateFormat
import java.util.Date

@Composable
fun SavedShotsScreen(vm: AppViewModel, onOpenHistory: () -> Unit, onOpenTable: () -> Unit) {
    val shots by vm.savedShots.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<SavedShot?>(null) }
    var deleting by remember { mutableStateOf<SavedShot?>(null) }
    ScreenScaffold("Saved Shots", onBack = null, actions = {
        TextButton(onClick = onOpenHistory, modifier = Modifier.testTag("openHistory")) { Text("History") }
    }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (shots.isEmpty()) item {
                Text("No saved shots yet. Set up a position on the Practice Table and tap Save.", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("emptyLibrary"))
            }
            items(shots, key = { it.id }) { s ->
                Card(Modifier.fillMaxWidth().testTag("saved_${s.name}"), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh), shape = RoundedCornerShape(14.dp)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(s.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        if (s.notes.isNotBlank()) Text(s.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${s.layout.balls.size} balls · ${s.tableSize.label}" +
                            (s.targetBallId?.let { " · target $it" } ?: "") + (s.pocketId?.let { " → ${it.label}" } ?: "") +
                            " · ${s.spin.label} · ${(s.power * 100).toInt()}% power",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(s.updatedAt)), style = MaterialTheme.typography.labelSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = { vm.loadShot(s); onOpenTable() }, modifier = Modifier.testTag("load_${s.name}")) { Text("Load") }
                            FilledTonalButton(onClick = { vm.loadShot(s, replay = true); onOpenTable() }, enabled = s.targetBallId != null) { Text("Replay") }
                            OutlinedButton(onClick = { editing = s }) { Text("Edit") }
                            OutlinedButton(onClick = { deleting = s }, modifier = Modifier.testTag("delete_${s.name}")) { Text("Delete") }
                        }
                    }
                }
            }
        }
    }
    editing?.let { s ->
        SaveShotDialog(title = "Edit shot", initialName = s.name, initialNotes = s.notes, onDismiss = { editing = null }, onSave = { n, notes ->
            vm.renameShot(s.id, n, notes); editing = null
        })
    }
    deleting?.let { s ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete \"${s.name}\"?") },
            text = { Text("This removes the shot from this device (and from your cloud backup at the next sync).") },
            confirmButton = { TextButton(onClick = { vm.deleteShot(s.id); deleting = null }, modifier = Modifier.testTag("confirmDelete")) { Text("Delete", color = Danger) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } })
    }
}

@Composable
fun HistoryScreen(vm: AppViewModel, onBack: () -> Unit) {
    val history by vm.history.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }
    val potted = history.count { it.potted }
    val withResult = history.filter { it.success != null }
    ScreenScaffold("Shot History", onBack, actions = { TextButton(onClick = { confirmClear = true }, enabled = history.isNotEmpty()) { Text("Clear") } }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                InfoCard("Summary") {
                    StatRow("Shots recorded", "${history.size}")
                    StatRow("Target ball pocketed", if (history.isEmpty()) "–" else "$potted (${potted * 100 / history.size}%)")
                    StatRow("Practice goals met", if (withResult.isEmpty()) "–" else "${withResult.count { it.success == true }} / ${withResult.size}")
                }
            }
            if (history.isEmpty()) item { Text("Shots you play (Shoot button) are recorded here.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(history, key = { it.uuid }) { h ->
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), shape = RoundedCornerShape(12.dp)) {
                    Column(Modifier.padding(10.dp)) {
                        Row {
                            Text(h.source, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                            h.success?.let { Text(if (it) "✓ goal met" else "✗ goal missed", color = if (it) AccentGreen else Danger, style = MaterialTheme.typography.labelMedium) }
                        }
                        Text(h.description + (h.cutAngleDeg?.let { " · cut ${fmt1(it)}°" } ?: "") + (h.difficulty?.let { " · $it" } ?: ""),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(h.timestamp)), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
    if (confirmClear) AlertDialog(onDismissRequest = { confirmClear = false }, title = { Text("Clear shot history?") },
        text = { Text("History on this device will be deleted.") },
        confirmButton = { TextButton(onClick = { vm.clearHistory(); confirmClear = false }) { Text("Clear", color = Danger) } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } })
}
