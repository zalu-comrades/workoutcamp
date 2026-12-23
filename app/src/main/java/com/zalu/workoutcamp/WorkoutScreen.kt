package com.zalu.workoutcamp

import android.content.Context
import android.net.ConnectivityManager
import android.os.SystemClock
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import java.time.LocalDate

@Composable
fun WorkoutScreen(state: AppState, model: WorkoutViewModel, onExercise: (String) -> Unit) {
    val context = LocalContext.current
    val session = state.active ?: return
    val index = session.currentSet.coerceIn(session.sets.indices)
    val set = session.sets[index]
    var weightInput by remember(session.id, index) { mutableStateOf(set.weight) }
    var repsInput by remember(session.id, index) { mutableStateOf(set.reps) }
    var rpeInput by remember(session.id, index) { mutableStateOf(set.rpe) }
    LaunchedEffect(set.unit) {
        weightInput = set.weight
    }
    var tick by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(state.timer) {
        while (state.timer.running) {
            tick = SystemClock.elapsedRealtime()
            delay(1000)
        }
    }
    val remaining = remember(state.timer, tick) { RestAlarm.remaining(context, state.timer) }
    Text(session.title, style = MaterialTheme.typography.headlineSmall)
    Text("Set ${index + 1} of ${session.sets.size} · ${session.sets.count { it.completedAt != null }} complete")
    TextButton(onClick = { onExercise(set.exercise) }) { Text("${set.exercise}  ⓘ") }
    Text("Target: ${set.target}${if (set.intensity.isNotBlank()) " · ${set.intensity}" else ""}")
    val last = (state.history.flatMap { it.sets } + session.sets)
        .filter { it.exercise == set.exercise && it.completedAt != null && it !== set }
        .maxByOrNull { it.completedAt ?: 0 }
    if (last != null) Text("Last: ${last.weight} ${last.unit} × ${last.reps}")

    fun change(transform: (LoggedSet) -> LoggedSet) {
        model.update { current ->
            val active = current.active ?: return@update current
            if (active.id != session.id || index !in active.sets.indices) return@update current
            val sets = active.sets.toMutableList()
            sets[index] = transform(sets[index]).copy(edited = true)
            current.copy(active = active.copy(sets = sets))
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = weightInput,
            onValueChange = { value -> weightInput = value; change { it.copy(weight = value, unit = state.unit) } },
            label = { Text("Load (${set.unit})") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.weight(1f),
            enabled = set.completedAt == null,
        )
        OutlinedTextField(
            value = repsInput, onValueChange = { value -> repsInput = value; change { it.copy(reps = value) } },
            label = { Text("Reps") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f),
            enabled = set.completedAt == null,
        )
    }
    OutlinedTextField(value = rpeInput, onValueChange = { value -> rpeInput = value; change { it.copy(rpe = value) } },
        label = { Text("RPE (optional)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        enabled = set.completedAt == null)
    if (set.completedAt == null) {
        Button(onClick = {
            val weight = weightInput.toBigDecimalOrNull()
            val reps = repsInput.toIntOrNull()
            val rpe = rpeInput.toBigDecimalOrNull()
            if (weight == null || weight.signum() < 0 || reps == null || reps !in 1..1000 ||
                (rpeInput.isNotEmpty() && (rpe == null || rpe < java.math.BigDecimal.ZERO || rpe > java.math.BigDecimal.TEN))
            ) {
                model.error.value = "Enter a non-negative load, reps from 1 to 1000, and an optional RPE from 0 to 10."
            } else {
                val recordedWeight = weightInput
                val recordedReps = repsInput
                val recordedRpe = rpeInput
                model.act {
                    var newTimer = TimerState()
                    model.store.update { current ->
                        val active = current.active ?: error("No active workout.")
                        val list = active.sets.toMutableList()
                        val currentSet = list[index]
                        if (currentSet.completedAt != null) return@update current
                        list[index] = currentSet.copy(
                            weight = recordedWeight, reps = recordedReps, rpe = recordedRpe,
                            unit = current.unit, edited = true, completedAt = System.currentTimeMillis(),
                        )
                        val next = ((index + 1 until list.size) + (0 until index)).firstOrNull { list[it].completedAt == null } ?: index
                        val updated = active.copy(sets = list, currentSet = next)
                        val duration = current.exerciseRest[currentSet.exercise]
                            ?: active.day.exercises.firstOrNull { it.name == currentSet.exercise }?.restSeconds
                            ?: current.restSeconds
                        newTimer = RestAlarm.start(context, duration * 1000L)
                        current.copy(active = prefill(updated, current.history, current.unit), timer = newTimer)
                    }
                    if (newTimer.running) RestAlarm.schedule(context, newTimer)
                }
            }
        }) { Text("Complete set") }
    } else {
        Text("Completed")
        OutlinedButton(onClick = {
            model.update { current ->
                val active = current.active ?: return@update current
                val list = active.sets.toMutableList()
                list[index] = list[index].copy(completedAt = null)
                current.copy(active = active.copy(sets = list))
            }
        }) { Text("Undo completion") }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(enabled = index > 0, onClick = {
            model.update { current ->
                val active = current.active ?: return@update current
                current.copy(active = prefill(active.copy(currentSet = index - 1), current.history, current.unit))
            }
        }) { Text("Previous") }
        OutlinedButton(enabled = index < session.sets.lastIndex, onClick = {
            model.update { current ->
                val active = current.active ?: return@update current
                current.copy(active = prefill(active.copy(currentSet = index + 1), current.history, current.unit))
            }
        }) { Text("Next") }
    }
    HorizontalDivider()
    var exerciseRest by remember(set.exercise, state.exerciseRest[set.exercise]) {
        mutableStateOf((state.exerciseRest[set.exercise] ?: state.restSeconds).toString())
    }
    OutlinedTextField(
        exerciseRest, { exerciseRest = it }, label = { Text("Rest for ${set.exercise} (seconds)") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedButton(onClick = {
            val seconds = exerciseRest.toIntOrNull()
            if (seconds == null || seconds !in 1..3600) model.error.value = "Enter a rest time from 1 to 3600 seconds."
            else model.update { it.copy(exerciseRest = it.exerciseRest + (set.exercise to seconds)) }
        }) { Text("Save exercise rest") }
        TextButton(onClick = { model.update { it.copy(exerciseRest = it.exerciseRest - set.exercise) } }) { Text("Use default") }
    }
    Text("Rest: ${remaining / 60000}:${(remaining / 1000 % 60).toString().padStart(2, '0')}",
        style = MaterialTheme.typography.titleLarge)
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedButton(onClick = {
            model.act {
                val timer = if (state.timer.running) TimerState(pausedMillis = RestAlarm.remaining(context, state.timer))
                    else RestAlarm.start(context, if (state.timer.pausedMillis > 0) state.timer.pausedMillis else (state.exerciseRest[set.exercise] ?: state.restSeconds) * 1000L)
                model.store.update { it.copy(timer = timer) }
                if (timer.running) RestAlarm.schedule(context, timer) else RestAlarm.cancel(context)
            }
        }) { Text(if (state.timer.running) "Pause" else "Start") }
        OutlinedButton(onClick = {
            model.act {
                val timer = RestAlarm.start(context, (state.exerciseRest[set.exercise] ?: state.restSeconds) * 1000L)
                model.store.update { it.copy(timer = timer) }
                RestAlarm.schedule(context, timer)
            }
        }) { Text("Restart") }
        OutlinedButton(onClick = {
            model.act { model.store.update { it.copy(timer = TimerState()) }; RestAlarm.cancel(context) }
        }) { Text("Skip") }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(-30, 30).forEach { adjustment ->
            OutlinedButton(onClick = {
                model.act {
                    val duration = (RestAlarm.remaining(context, state.timer) + adjustment * 1000L).coerceAtLeast(1000)
                    val timer = if (state.timer.running) RestAlarm.start(context, duration) else TimerState(pausedMillis = duration)
                    model.store.update { it.copy(timer = timer) }
                    if (timer.running) RestAlarm.schedule(context, timer)
                }
            }) { Text(if (adjustment > 0) "+30s" else "−30s") }
        }
    }
    HorizontalDivider()
    Button(onClick = {
        if (session.sets.none { it.completedAt != null }) {
            model.error.value = "Complete at least one set before finishing the workout."
        } else {
            model.act {
                model.store.update { current ->
                    val active = current.active ?: error("No active workout.")
                    current.copy(active = null, history = current.history + active.copy(finishedDate = LocalDate.now().toString()), timer = TimerState())
                }
                RestAlarm.cancel(context)
            }
        }
    }) { Text("Finish workout") }
}

@Composable
fun ExerciseDetails(exercise: ExercisePlan, onBack: () -> Unit) {
    val context = LocalContext.current
    var play by remember(exercise.videoId) { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    TextButton(onClick = onBack) { Text("‹ Back to workout") }
    Text(exercise.name, style = MaterialTheme.typography.headlineSmall)
    Text(exercise.instructions.ifBlank { "Instructions are not available for this exercise yet." })
    val videoId = exercise.videoId
    if (videoId == null) {
        Text("No exercise video has been added yet.")
    } else if (!play) {
        Text("Playing this video connects to YouTube and is subject to its privacy practices.")
        Button(onClick = {
            val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            if (manager.activeNetwork == null) problem = "Connect to the internet to play this video."
            else { problem = null; play = true }
        }) { Text("Play YouTube video") }
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    } else {
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun onReceivedError(view: WebView, request: android.webkit.WebResourceRequest, error: android.webkit.WebResourceError) {
                            if (request.isForMainFrame) problem = "Video unavailable. Check your connection or retry."
                        }
                    }
                    loadDataWithBaseURL(
                        "https://www.youtube-nocookie.com/",
                        """<html><body style="margin:0"><iframe width="100%" height="100%" src="https://www.youtube-nocookie.com/embed/$videoId" allow="accelerometer; autoplay; encrypted-media; gyroscope; picture-in-picture" allowfullscreen></iframe></body></html>""",
                        "text/html", "UTF-8", null,
                    )
                }
            },
            modifier = Modifier.fillMaxWidth().height(220.dp),
            onRelease = { it.stopLoading(); it.destroy() },
        )
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        TextButton(onClick = { play = false }) { Text("Close / retry video") }
    }
}
