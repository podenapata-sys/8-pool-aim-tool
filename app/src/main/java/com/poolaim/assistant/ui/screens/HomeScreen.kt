package com.poolaim.assistant.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.poolaim.assistant.data.PlayerMode
import com.poolaim.assistant.engine.Scenarios
import com.poolaim.assistant.ui.AppViewModel
import com.poolaim.assistant.ui.Routes
import com.poolaim.assistant.ui.theme.AccentGold
import com.poolaim.assistant.ui.theme.AccentGreen
import com.poolaim.assistant.ui.theme.FeltGreen

@Composable
fun HomeScreen(vm: AppViewModel, onNavigate: (String) -> Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val saved by vm.savedShots.collectAsStateWithLifecycle()
    val spec by vm.spec.collectAsStateWithLifecycle()
    val total = Scenarios.beginner(spec).size
    val completed = progress.values.count { it.completed && it.scenarioId.startsWith("b") }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Pool Aim Trainer", style = MaterialTheme.typography.headlineSmall)
                Text("Learn the geometry. Own the table.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { onNavigate(Routes.SETTINGS) }, modifier = Modifier.testTag("openSettings")) { Icon(Icons.Default.Settings, "Settings") }
        }

        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                .background(Brush.linearGradient(listOf(FeltGreen, Color(0xFF07331C))))
                .padding(16.dp),
        ) {
            Column {
                Text("Current mode: ${settings.playerMode.label}", color = AccentGold, style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(4.dp))
                Text("Beginner practice: $completed / $total completed", color = Color.White, style = MaterialTheme.typography.titleMedium)
                Text("${saved.size} saved shot(s) in your library", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
            }
        }

        ModeCard("Beginner Mode", "Easy aim line, ghost ball, simple instructions and ${total} guided drills.", AccentGreen, "mode_beginner") {
            vm.setPlayerMode(PlayerMode.BEGINNER); onNavigate(Routes.BEGINNER)
        }
        ModeCard("Medium Player Mode", "Cut angles, spin simulator, bank shots, position play, shot selection and safeties.", AccentGold, "mode_medium") {
            vm.setPlayerMode(PlayerMode.MEDIUM); onNavigate(Routes.MEDIUM)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SmallCard("Practice Table", "Free table", Modifier.weight(1f), "home_table") { onNavigate(Routes.TABLE) }
            SmallCard("Import Table", "From a screenshot", Modifier.weight(1f), "home_import") { onNavigate(Routes.IMPORT) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SmallCard("Saved Shots", "${saved.size} saved", Modifier.weight(1f), "home_saved") { onNavigate(Routes.SAVED) }
            SmallCard("Shot History", "Your attempts", Modifier.weight(1f), "home_history") { onNavigate(Routes.HISTORY) }
        }
        Text(
            "Training and analysis app. It is not connected to, and does not modify or overlay, any game.",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ModeCard(title: String, subtitle: String, accent: Color, tag: String, onClick: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().clickable(onClick = onClick).testTag(tag),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).background(accent, RoundedCornerShape(6.dp)))
            Spacer(Modifier.width(12.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun SmallCard(title: String, subtitle: String, modifier: Modifier, tag: String, onClick: () -> Unit) {
    Card(
        modifier.clickable(onClick = onClick).testTag(tag),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(14.dp),
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
