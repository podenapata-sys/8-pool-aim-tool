package com.poolaim.assistant.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.poolaim.assistant.data.PlayerMode
import com.poolaim.assistant.engine.Scenarios
import com.poolaim.assistant.ui.AppViewModel
import com.poolaim.assistant.ui.Routes
import com.poolaim.assistant.ui.components.ScreenScaffold
import com.poolaim.assistant.ui.theme.AccentGreen

@Composable
fun BeginnerModeScreen(vm: AppViewModel, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    val spec by vm.spec.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val scenarios = Scenarios.beginner(spec)
    val done = scenarios.count { progress[it.id]?.completed == true }
    ScreenScaffold("Beginner Mode", onBack) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Learn to aim with the ghost ball: the spot where the cue ball must be when it touches the object ball.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = { vm.setPlayerMode(PlayerMode.BEGINNER); onNavigate(Routes.TABLE) }, modifier = Modifier.fillMaxWidth().testTag("easyAimTable")) {
                        Text("Open Easy Aim Table")
                    }
                    Text("Guided practice · $done / ${scenarios.size} completed", style = MaterialTheme.typography.titleMedium)
                    LinearProgressIndicator(progress = { done / scenarios.size.toFloat() }, modifier = Modifier.fillMaxWidth())
                }
            }
            items(scenarios, key = { it.id }) { sc ->
                val p = progress[sc.id]
                Card(
                    Modifier.fillMaxWidth().clickable { onNavigate(Routes.scenario(sc.id)) }.testTag("scenario_${sc.id}"),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(sc.category.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            Text(sc.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(sc.goal.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (p != null) Text("${p.successes}/${p.attempts} successful · best ${p.bestScore}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (p?.completed == true) Icon(Icons.Default.CheckCircle, "Completed", tint = AccentGreen)
                    }
                }
            }
            item { Spacer(Modifier.width(1.dp)) }
        }
    }
}

private data class Tool(val title: String, val description: String, val route: String)

@Composable
fun MediumModeScreen(vm: AppViewModel, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    val tools = listOf(
        Tool("Precision Aim Calculator", "Ghost ball, contact point, cut angle and aim tolerance.", Routes.PRECISION),
        Tool("Bank Shot Calculator", "1, 2 and 3-cushion routes using the mirror method.", Routes.BANK),
        Tool("Cue Ball Control", "Spin simulator: stop, follow, draw and English.", Routes.CUE_BALL),
        Tool("Position Play", "Landing zone, next-shot score and power/spin suggestions.", Routes.POSITION),
        Tool("Shot Selection", "Compare every available shot and rank them.", Routes.SELECTION),
        Tool("Safety Shot Practice", "Defensive scenarios with opponent shot analysis.", Routes.SAFETY),
    )
    ScreenScaffold("Medium Player Mode", onBack) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("All tools share the same table. Set up a position once, then analyse it from every angle.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(onClick = { vm.setPlayerMode(PlayerMode.MEDIUM); onNavigate(Routes.TABLE) }, modifier = Modifier.fillMaxWidth().testTag("advancedTable")) {
                        Text("Open Practice Table (advanced overlay)")
                    }
                }
            }
            items(tools) { t ->
                Card(
                    Modifier.fillMaxWidth().clickable { onNavigate(t.route) }.testTag("tool_${t.route}"),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(t.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(t.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
