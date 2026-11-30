package com.poolaim.assistant.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.poolaim.assistant.data.PlayerMode
import com.poolaim.assistant.engine.Scenarios
import com.poolaim.assistant.engine.TableSize
import com.poolaim.assistant.ui.AppViewModel
import com.poolaim.assistant.ui.components.ChipRow
import com.poolaim.assistant.ui.components.InfoCard
import com.poolaim.assistant.ui.components.ScreenScaffold
import com.poolaim.assistant.ui.components.StatRow
import java.text.DateFormat
import java.util.Date

@Composable
private fun ToggleRow(label: String, checked: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked, onChange, modifier = Modifier.testTag(tag))
    }
}

@Composable
fun SettingsScreen(vm: AppViewModel, onBack: () -> Unit) {
    val s by vm.settings.collectAsStateWithLifecycle()
    ScreenScaffold("Settings", onBack) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            InfoCard("Player mode") {
                ChipRow(PlayerMode.values().toList(), s.playerMode, { it.label }, { m -> vm.setPlayerMode(m) }, Modifier.testTag("modeChips"))
                Text(if (s.playerMode == PlayerMode.BEGINNER) "Simple aim line, ghost ball and plain instructions." else "Full geometry: contact point, tangent line, cut angle, manual aim and spin.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("modeDescription"))
            }
            InfoCard("Table size") {
                ChipRow(TableSize.values().toList(), s.tableSize, { it.label }, { t -> vm.updateSettings { it.copy(tableSize = t) } })
                Text("All sizes use a 2:1 playing surface and standard 57.15 mm balls.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            InfoCard("Display") {
                ToggleRow("Show ghost ball", s.showGhostBall, "toggleGhost") { v -> vm.updateSettings { it.copy(showGhostBall = v) } }
                ToggleRow("Show cue-ball prediction", s.showCuePrediction, "togglePrediction") { v -> vm.updateSettings { it.copy(showCuePrediction = v) } }
                ToggleRow("Show physics estimates (paths)", s.showPhysicsEstimates, "togglePhysics") { v -> vm.updateSettings { it.copy(showPhysicsEstimates = v) } }
                ToggleRow("Practice table opens full-screen", s.fullscreenPractice, "toggleFullscreen") { v -> vm.updateSettings { it.copy(fullscreenPractice = v) } }
            }
            GuidelineSettings(vm)
            InfoCard("About") {
                Text("Pool Aim Trainer is an offline training and analysis tool for pool geometry. It does not connect to, read, modify or overlay any game, and does not automate gameplay.",
                    style = MaterialTheme.typography.bodySmall)
                Text("Geometry (ghost ball, cut angle, mirror banks) is exact. Spin, speed and cushion behaviour come from a simplified physics model and are shown as estimates.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun ProfileScreen(vm: AppViewModel, onOpenSettings: () -> Unit) {
    val account by vm.cloud.state.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val saved by vm.savedShots.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val spec by vm.spec.collectAsStateWithLifecycle()
    val context = LocalContext.current
    ScreenScaffold("Profile", onBack = null, actions = { TextButton(onClick = onOpenSettings, modifier = Modifier.testTag("profileSettings")) { Text("Settings") } }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            InfoCard("Your progress") {
                val beginnerTotal = Scenarios.beginner(spec).size
                StatRow("Beginner drills completed", "${progress.values.count { it.completed && it.scenarioId.startsWith("b") }} / $beginnerTotal")
                StatRow("Safety drills completed", "${progress.values.count { it.completed && it.scenarioId.startsWith("s") }} / ${Scenarios.safety(spec).size}")
                StatRow("Practice attempts", "${progress.values.sumOf { it.attempts }}")
                StatRow("Saved shots", "${saved.size}")
                StatRow("Shots in history", "${history.size}")
            }
            InfoCard("Account & cloud backup") {
                if (!account.firebaseConfigured) {
                    Text("Cloud sync is not configured in this build, so everything is stored on this device only. The app works fully offline.",
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("cloudNotConfigured"))
                    Text("To enable sign-in and backup, add your own Firebase project (see docs/FIREBASE_SETUP.md) and rebuild.",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    StatRow("Status", when {
                        !account.signedIn -> "Signed out"
                        account.isAnonymous -> "Anonymous account"
                        else -> account.email ?: account.displayName ?: "Google account"
                    })
                    account.lastSync?.let { StatRow("Last sync", DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it))) }
                    if (!account.signedIn) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { vm.signInAnonymously() }, enabled = !account.busy) { Text("Continue anonymously") }
                        FilledTonalButton(onClick = { vm.signInWithGoogle(context) }, enabled = !account.busy) { Text("Google") }
                    } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { vm.syncNow() }, enabled = !account.busy) { Text("Sync now") }
                        if (account.isAnonymous) FilledTonalButton(onClick = { vm.signInWithGoogle(context) }, enabled = !account.busy) { Text("Link Google") }
                        OutlinedButton(onClick = { vm.signOut() }, enabled = !account.busy) { Text("Sign out") }
                    }
                    ToggleRow("Back up automatically after changes", settings.cloudSyncEnabled, "toggleAutoSync") { v -> vm.updateSettings { it.copy(cloudSyncEnabled = v) } }
                    if (account.busy) CircularProgressIndicator(Modifier.padding(4.dp))
                }
                account.status?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary) }
            }
        }
    }
}
