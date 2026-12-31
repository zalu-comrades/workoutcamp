package com.zalu.workoutcamp

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale

@Composable
fun TrainScreen(
    state: AppState,
    onPlans: () -> Unit,
    onHistory: () -> Unit,
    onContinue: () -> Unit,
    onStart: (Plan, Int, Int) -> Unit,
) {
    val today = LocalDate.now()
    val completedDates = state.history.mapNotNull { it.finishedDate }.toSet()
    val streak = weeklyStreak(completedDates.toList(), today)
    val selectedPlan = state.plans.find { it.id == state.active?.planId }
        ?: state.history.asReversed().firstNotNullOfOrNull { session -> state.plans.find { it.id == session.planId } }
        ?: state.plans.firstOrNull()

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Train", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        TextButton(onClick = onHistory) { Text("History") }
    }
    Spacer(Modifier.height(4.dp))
    Text("$streak week${if (streak == 1) "" else "s"} streak", style = MaterialTheme.typography.titleMedium)
    val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        repeat(7) { offset ->
            val date = monday.plusDays(offset.toLong())
            val done = date.toString() in completedDates
            val outline = if (date == today || done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
            Box(
                Modifier.size(36.dp).clip(CircleShape)
                    .background(if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface)
                    .border(1.dp, outline, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    date.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                    color = if (done) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    Text("YOUR TRAINING", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (state.active != null) {
        Card(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("IN PROGRESS", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                Text(state.active.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("${state.active.sets.count { it.completedAt != null }} of ${state.active.sets.size} sets complete",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = onContinue, modifier = Modifier.fillMaxWidth()) { Text("Continue workout") }
            }
        }
    } else if (selectedPlan == null) {
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Ready to train?", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Download a plan to see your next workout here.")
                Button(onClick = onPlans, modifier = Modifier.fillMaxWidth()) { Text("Explore plans") }
            }
        }
    } else {
        val progress = planProgress(selectedPlan, state.history)
        val week = progress.nextWeek
        val day = progress.nextDay
        Card(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (week != null && day != null) {
                    val workout = selectedPlan.weeks[week][day]
                    Text("NEXT UP  ·  WEEK ${week + 1}  ·  DAY ${day + 1}",
                        color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                    Text(workout.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(selectedPlan.name, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LinearProgressIndicator(
                        progress = { progress.completed.toFloat() / progress.total },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                    Text("${progress.completed} of ${progress.total} workouts complete",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    workout.exercises.take(3).forEach { exercise ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(exercise.name, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("${exercise.sets.size} sets", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (workout.exercises.size > 3) {
                        Text("+ ${workout.exercises.size - 3} more exercises", color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall)
                    }
                    Button(onClick = { onStart(selectedPlan, week, day) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Start workout")
                    }
                } else {
                    Text("PLAN COMPLETE", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                    Text(selectedPlan.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("You completed all ${progress.total} workouts. Choose a day to train again.")
                    Button(onClick = onPlans, modifier = Modifier.fillMaxWidth()) { Text("View plan") }
                }
            }
        }
    }
    OutlinedButton(onClick = onPlans, modifier = Modifier.fillMaxWidth()) { Text("Browse plans") }
}
