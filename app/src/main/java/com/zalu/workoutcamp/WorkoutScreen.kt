package com.zalu.workoutcamp

import android.content.Context
import android.app.AlarmManager
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import java.math.BigDecimal
import java.time.LocalDate

@Composable
fun ColumnScope.WorkoutScreen(
    state: AppState,
    model: WorkoutViewModel,
    onBack: () -> Unit,
    onFinished: () -> Unit,
    onExercise: (String) -> Unit,
) {
    val context = LocalContext.current
    val session = state.active ?: return
    val currentSet = session.sets[session.currentSet]
    val drafts = remember(session.id, session.day) { session.sets.map(::SetDraft) }
    session.sets.forEachIndexed { index, set ->
        val draft = drafts[index]
        LaunchedEffect(set.weight, set.reps, set.rpe, set.unit, set.edited) {
            if (!set.edited) {
                draft.weight = set.weight
                draft.reps = set.reps
                draft.rpe = set.rpe
            }
            if (draft.unit != set.unit) {
                draft.weight = set.weight
                draft.unit = set.unit
            }
        }
    }
    val focusRequester = remember(session.id) { FocusRequester() }
    LaunchedEffect(session.id) {
        if (currentSet.completedAt == null) focusRequester.requestFocus()
    }
    var showTimer by remember { mutableStateOf(false) }
    var showGuidance by remember { mutableStateOf(false) }
    var showEmptyFinish by remember { mutableStateOf(false) }
    var restExercise by remember { mutableStateOf<ExercisePlan?>(null) }
    fun duration(exercise: ExercisePlan): Int =
        state.exerciseRest[exercise.name] ?: exercise.restSeconds ?: state.restSeconds

    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Default.ArrowBack, contentDescription = "Back to train")
        }
        session.startedAt?.let {
            Surface(
                modifier = Modifier.weight(1f).height(48.dp),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Box(Modifier.fillMaxWidth().fillMaxHeight().padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                    WorkoutDurationText(it)
                }
            }
            Spacer(Modifier.width(8.dp))
        }
        OutlinedButton(onClick = { showTimer = true }, modifier = Modifier.weight(1f).height(48.dp),
            contentPadding = PaddingValues(horizontal = 4.dp)) {
            TimerText(state.timer, prefix = "Rest ")
        }
        Spacer(Modifier.width(8.dp))
        Button(onClick = {
            if (!workoutHasCompletedSet(session)) {
                showEmptyFinish = true
            } else {
                model.act {
                    model.store.update { current ->
                        val active = current.active ?: error("No active workout.")
                        current.copy(active = null, history = current.history + active.copy(finishedDate = LocalDate.now().toString()), timer = TimerState())
                    }
                    WorkoutTimerService.stop(context)
                    RestAlarm.cancel(context)
                    onFinished()
                }
            }
        }, modifier = Modifier.height(48.dp), contentPadding = PaddingValues(horizontal = 12.dp)) { Text("Finish") }
    }
    val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var permissionsChecked by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) permissionsChecked++
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val exactAlarmsAllowed = remember(permissionsChecked) {
        Build.VERSION.SDK_INT < 31 || alarmManager.canScheduleExactAlarms()
    }
    val notificationsAllowed = remember(permissionsChecked) {
        NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
    if (!exactAlarmsAllowed) {
        TextButton(onClick = {
            model.act {
                context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")))
            }
        }) { Text("Allow exact alarms for timely rest alerts") }
    }
    if (!notificationsAllowed) {
        TextButton(onClick = {
            model.act {
                context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            }
        }) { Text("Enable notifications for workout and rest timers") }
    }
    Column(
        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(state.plans.find { it.id == session.planId }?.name ?: "Workout",
            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        val guidance = state.plans.find { it.id == session.planId }?.guidance
        if (!guidance.isNullOrBlank()) {
            TextButton(onClick = { showGuidance = true }) { Text("Plan instructions") }
        }
        Text(session.title, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("${session.sets.count { it.completedAt != null }} of ${session.sets.size} sets complete",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LinearProgressIndicator(
            progress = { session.sets.count { it.completedAt != null }.toFloat() / session.sets.size },
            modifier = Modifier.fillMaxWidth(),
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )

        var offset = 0
        session.day.exercises.forEachIndexed { exerciseIndex, exercise ->
            val firstSet = offset
            offset += exercise.sets.size
            val isCurrentExercise = session.currentSet in firstSet until offset
            val allCompleted = (firstSet until offset).all { session.sets[it].completedAt != null }
            var expanded by remember(session.id, exerciseIndex) { mutableStateOf(!allCompleted) }
            LaunchedEffect(allCompleted) { expanded = !allCompleted }
            Card(
                Modifier.fillMaxWidth().then(
                    if (isCurrentExercise || allCompleted) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp))
                    else Modifier,
                ),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (allCompleted) {
                            Icon(Icons.Default.Check, contentDescription = "${exercise.name} completed",
                                tint = MaterialTheme.colorScheme.primary, modifier = Modifier.width(28.dp))
                        } else {
                            Text("${exerciseIndex + 1}", Modifier.width(28.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleMedium)
                        }
                        TextButton(onClick = { onExercise(exercise.name) }, modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(0.dp)) {
                            Text(exercise.name, color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { expanded = !expanded }, modifier = Modifier.semantics {
                            contentDescription = if (expanded) "Collapse ${exercise.name}" else "Expand ${exercise.name}"
                        }) {
                            Text(if (expanded) "−" else "+")
                        }
                    }
                    if (expanded) {
                        val previous = state.history.asSequence().flatMap { it.sets.asSequence() }
                            .filter { it.exercise == exercise.name && it.completedAt != null }
                            .maxByOrNull { it.completedAt ?: 0L }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            SetHeader("Set", Modifier.weight(0.45f))
                            SetHeader("Previous", Modifier.weight(1f))
                            SetHeader("Target", Modifier.weight(0.9f))
                            SetHeader(state.unit, Modifier.weight(0.8f))
                            SetHeader("Reps", Modifier.weight(0.75f))
                            Spacer(Modifier.width(44.dp))
                        }
                        HorizontalDivider()
                        exercise.sets.indices.forEach { localIndex ->
                            val index = firstSet + localIndex
                            WorkoutSetRow(state, model, session, index, localIndex + 1, previous, drafts[index])
                            if (localIndex != exercise.sets.lastIndex) HorizontalDivider()
                        }
                        TextButton(onClick = { restExercise = exercise }, contentPadding = PaddingValues(0.dp)) {
                            Text("Rest  ${formatTimer(duration(exercise) * 1000L)}  ·  Change")
                        }
                        TextButton(onClick = {
                            model.update { app ->
                                val active = app.active ?: error("No active workout.")
                                require(active.id == session.id) { "The active workout changed." }
                                app.copy(active = addExtraSet(active, exerciseIndex, app.history, app.unit))
                            }
                        }) { Text("Add extra set") }
                    }
                }
            }
        }
    }

    if (currentSet.completedAt == null) {
        val exerciseIndex = session.day.exercises.indices.first { index ->
            val start = session.day.exercises.take(index).sumOf { it.sets.size }
            session.currentSet in start until start + session.day.exercises[index].sets.size
        }
        val exercise = session.day.exercises[exerciseIndex]
        val firstSet = session.day.exercises.take(exerciseIndex).sumOf { it.sets.size }
        val previous = state.history.asSequence().flatMap { it.sets.asSequence() }
            .filter { it.exercise == exercise.name && it.completedAt != null }
            .maxByOrNull { it.completedAt ?: 0L }
        Surface(tonalElevation = 4.dp, modifier = Modifier.fillMaxWidth().imePadding()) {
            Column(Modifier.padding(8.dp)) {
                Text(exercise.name, style = MaterialTheme.typography.labelLarge)
                Row(Modifier.fillMaxWidth()) {
                    SetHeader("Set", Modifier.weight(0.45f))
                    SetHeader("Previous", Modifier.weight(1f))
                    SetHeader("Target", Modifier.weight(0.9f))
                    SetHeader(state.unit, Modifier.weight(0.8f))
                    SetHeader("Reps", Modifier.weight(0.75f))
                    Spacer(Modifier.width(44.dp))
                }
                WorkoutSetRow(state, model, session, session.currentSet, session.currentSet - firstSet + 1,
                    previous, drafts[session.currentSet], focusRequester, autoScroll = false)
            }
        }
    }

    if (showEmptyFinish) {
        AlertDialog(
            onDismissRequest = { showEmptyFinish = false },
            title = { Text("Discard this workout?") },
            text = { Text("No sets were completed. You can continue logging or discard the workout without saving it to history.") },
            confirmButton = {
                TextButton(onClick = {
                    model.act {
                        model.store.update { it.copy(active = null, timer = TimerState()) }
                        WorkoutTimerService.stop(context)
                        RestAlarm.cancel(context)
                        showEmptyFinish = false
                        onFinished()
                    }
                }) { Text("Discard workout") }
            },
            dismissButton = {
                TextButton(onClick = { showEmptyFinish = false }) { Text("Continue workout") }
            },
        )
    }

    if (showGuidance) {
        val guidance = state.plans.find { it.id == session.planId }?.guidance.orEmpty()
        AlertDialog(
            onDismissRequest = { showGuidance = false },
            title = { Text("Plan instructions") },
            text = { Text(guidance, Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton(onClick = { showGuidance = false }) { Text("Close") } },
        )
    }

    if (showTimer) {
        val currentExercise = session.day.exercises.first { it.name == currentSet.exercise }
        val defaultMillis = duration(currentExercise) * 1000L
        AlertDialog(
            onDismissRequest = { showTimer = false },
            title = { Text("Rest timer") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TimerText(state.timer, style = MaterialTheme.typography.headlineLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            model.act {
                                val timer = if (state.timer.running) TimerState(pausedMillis = RestAlarm.remaining(context, state.timer))
                                    else RestAlarm.start(context, state.timer.pausedMillis.takeIf { it > 0 } ?: defaultMillis)
                                model.store.update { it.copy(timer = timer) }
                                if (timer.running) RestAlarm.schedule(context, timer) else RestAlarm.cancel(context)
                            }
                        }) { Text(if (state.timer.running) "Pause" else "Start") }
                        OutlinedButton(onClick = {
                            model.act {
                                val timer = RestAlarm.start(context, defaultMillis)
                                model.store.update { it.copy(timer = timer) }
                                RestAlarm.schedule(context, timer)
                            }
                        }) { Text("Restart") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(-30, 30).forEach { adjustment ->
                            OutlinedButton(onClick = {
                                model.act {
                                    val millis = (RestAlarm.remaining(context, state.timer) + adjustment * 1000L).coerceAtLeast(1000)
                                    val timer = if (state.timer.running) RestAlarm.start(context, millis) else TimerState(pausedMillis = millis)
                                    model.store.update { it.copy(timer = timer) }
                                    if (timer.running) RestAlarm.schedule(context, timer)
                                }
                            }) { Text(if (adjustment > 0) "+30s" else "−30s") }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showTimer = false }) { Text("Done") } },
            dismissButton = {
                TextButton(onClick = {
                    model.act { model.store.update { it.copy(timer = TimerState()) }; RestAlarm.cancel(context) }
                    showTimer = false
                }) { Text("Skip") }
            },
        )
    }
    restExercise?.let { exercise ->
        var input by remember(exercise.name, state.exerciseRest[exercise.name]) { mutableStateOf(duration(exercise).toString()) }
        var invalid by remember(exercise.name) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { restExercise = null },
            title = { Text("Rest for ${exercise.name}") },
            text = {
                OutlinedTextField(input, { input = it; invalid = false }, label = { Text("Seconds") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true,
                    isError = invalid, supportingText = { if (invalid) Text("Enter a value from 1 to 3600.") })
            },
            confirmButton = {
                TextButton(onClick = {
                    val seconds = input.toIntOrNull()
                    if (seconds == null || seconds !in 1..3600) invalid = true
                    else {
                        model.update { it.copy(exerciseRest = it.exerciseRest + (exercise.name to seconds)) }
                        restExercise = null
                    }
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = {
                    model.update { it.copy(exerciseRest = it.exerciseRest - exercise.name) }
                    restExercise = null
                }) { Text("Use default") }
            },
        )
    }
}

@Composable
private fun WorkoutDurationText(startedAt: Long) {
    var now by remember(startedAt) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(startedAt) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    Text(
        "Workout ${formatWorkoutDuration(now - startedAt)}",
        style = MaterialTheme.typography.labelMedium,
        maxLines = 1,
    )
}

private class SetDraft(set: LoggedSet) {
    var weight by mutableStateOf(set.weight)
    var reps by mutableStateOf(set.reps)
    var rpe by mutableStateOf(set.rpe)
    var unit by mutableStateOf(set.unit)
}

@Composable
private fun TimerText(timer: TimerState, prefix: String = "", style: TextStyle = MaterialTheme.typography.labelLarge) {
    val context = LocalContext.current
    var tick by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(timer) {
        while (timer.running) {
            tick = SystemClock.elapsedRealtime()
            delay(1000)
        }
    }
    val remaining = remember(timer, tick) { RestAlarm.remaining(context, timer) }
    Text("$prefix${formatTimer(remaining)}", style = style)
}

@Composable
private fun SetHeader(text: String, modifier: Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WorkoutSetRow(
    state: AppState,
    model: WorkoutViewModel,
    session: Session,
    index: Int,
    number: Int,
    previous: LoggedSet?,
    draft: SetDraft,
    focusRequester: FocusRequester? = null,
    autoScroll: Boolean = true,
) {
    val context = LocalContext.current
    val set = session.sets[index]
    val current = index == session.currentSet
    var weight by draft::weight
    var reps by draft::reps
    var rpe by draft::rpe
    var showRpe by remember(session.id, index) { mutableStateOf(false) }
    val bringIntoView = remember { BringIntoViewRequester() }
    LaunchedEffect(current) {
        if (autoScroll && current && index > 0) bringIntoView.bringIntoView()
    }
    fun change(transform: (LoggedSet) -> LoggedSet) {
        model.update { app ->
            val active = app.active ?: return@update app
            if (active.id != session.id || index !in active.sets.indices || active.sets[index].completedAt != null) return@update app
            val sets = active.sets.toMutableList()
            sets[index] = transform(sets[index]).copy(edited = true)
            app.copy(active = active.copy(sets = sets))
        }
    }
    val rowBackground = if (current) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent
    val rowForeground = if (current) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    Column(
        Modifier
            .bringIntoViewRequester(bringIntoView)
            .background(rowBackground, RoundedCornerShape(10.dp))
            .padding(horizontal = 4.dp, vertical = 2.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = {
                    model.update { app ->
                        val active = app.active ?: return@update app
                        if (active.id != session.id) return@update app
                        app.copy(active = prefill(active.copy(currentSet = index), app.history, app.unit))
                    }
                },
                modifier = Modifier.weight(0.45f).semantics { contentDescription = "Select set $number" },
                contentPadding = PaddingValues(0.dp),
            ) { Text("$number", color = rowForeground) }
            Text(
                if (previous == null) "—" else "${previous.weight}${previous.unit} × ${previous.reps}",
                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = rowForeground,
            )
            Column(Modifier.weight(0.9f)) {
                Text(set.target, style = MaterialTheme.typography.bodySmall, color = rowForeground)
                if (set.intensity.isNotBlank()) Text(set.intensity, style = MaterialTheme.typography.labelSmall,
                    color = if (current) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            SetInput(weight, { value -> weight = value; change { it.copy(weight = value, unit = state.unit) } },
                "Set $number weight", KeyboardType.Decimal, set.completedAt == null,
                Modifier.weight(0.8f).then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
                current)
            Spacer(Modifier.width(4.dp))
            SetInput(reps, { value -> reps = value; change { it.copy(reps = value) } },
                "Set $number reps", KeyboardType.Number, set.completedAt == null, Modifier.weight(0.75f), current)
            IconButton(onClick = {
                if (set.completedAt != null) {
                    model.update { app ->
                        val active = app.active ?: return@update app
                        if (active.id != session.id) return@update app
                        val sets = active.sets.toMutableList()
                        sets[index] = sets[index].copy(completedAt = null)
                        app.copy(active = active.copy(sets = sets, currentSet = index))
                    }
                } else {
                    val load = weight.toBigDecimalOrNull()
                    val count = reps.toIntOrNull()
                    val effort = rpe.toBigDecimalOrNull()
                    if (load == null || load.signum() < 0 || count == null || count !in 1..1000 ||
                        (rpe.isNotEmpty() && (effort == null || effort < BigDecimal.ZERO || effort > BigDecimal.TEN))
                    ) {
                        model.error.value = "Enter a non-negative load, reps from 1 to 1000, and an optional RPE from 0 to 10."
                    } else {
                        val recordedWeight = weight
                        val recordedReps = reps
                        val recordedRpe = rpe
                        model.act {
                            var timer = TimerState()
                            model.store.update { app ->
                                val active = app.active ?: error("No active workout.")
                                require(active.id == session.id) { "The active workout changed." }
                                val sets = active.sets.toMutableList()
                                val old = sets[index]
                                if (old.completedAt != null) return@update app
                                sets[index] = old.copy(weight = recordedWeight, reps = recordedReps, rpe = recordedRpe,
                                    unit = app.unit, edited = true, completedAt = System.currentTimeMillis())
                                val next = ((index + 1 until sets.size) + (0 until index)).firstOrNull { sets[it].completedAt == null } ?: index
                                val rest = app.exerciseRest[old.exercise]
                                    ?: active.day.exercises.firstOrNull { it.name == old.exercise }?.restSeconds
                                    ?: app.restSeconds
                                timer = RestAlarm.start(context, rest * 1000L)
                                app.copy(active = prefill(active.copy(sets = sets, currentSet = next), app.history, app.unit), timer = timer)
                            }
                            if (timer.running) RestAlarm.schedule(context, timer)
                        }
                    }
                }
            }, modifier = Modifier.size(44.dp).semantics {
                contentDescription = if (set.completedAt == null) "Complete set $number" else "Undo set $number"
            }) {
                Box(
                    Modifier.size(28.dp).border(2.dp,
                        if (current) MaterialTheme.colorScheme.onPrimary
                        else if (set.completedAt != null) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outline,
                        RoundedCornerShape(50)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (set.completedAt != null) Icon(Icons.Default.Check, contentDescription = null,
                        tint = if (current) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp))
                }
            }
        }
        if (current && set.completedAt == null) {
            TextButton(onClick = { showRpe = true }, contentPadding = PaddingValues(0.dp)) {
                Text(
                    if (rpe.isBlank()) "Set RPE (optional)" else "RPE: $rpe",
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            }
        }
    }
    if (showRpe) {
        var input by remember { mutableStateOf(rpe) }
        var invalid by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showRpe = false },
            title = { Text("Set $number RPE") },
            text = {
                OutlinedTextField(input, { input = it; invalid = false }, label = { Text("RPE (optional)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), isError = invalid,
                    supportingText = { if (invalid) Text("Enter a value from 0 to 10, or leave it empty.") })
            },
            confirmButton = {
                TextButton(onClick = {
                    val value = input.toBigDecimalOrNull()
                    if (input.isNotEmpty() && (value == null || value < BigDecimal.ZERO || value > BigDecimal.TEN)) {
                        invalid = true
                    } else {
                        rpe = input
                        change { it.copy(rpe = input) }
                        showRpe = false
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showRpe = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SetInput(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    keyboardType: KeyboardType,
    enabled: Boolean,
    modifier: Modifier,
    highlighted: Boolean = false,
) {
    val fieldBackground = if (highlighted) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.surfaceContainerLowest
    val fieldForeground = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    val fieldCursor = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary
    BasicTextField(
        value = value, onValueChange = onChange, enabled = enabled, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        textStyle = MaterialTheme.typography.bodyMedium.copy(
            color = fieldForeground, textAlign = TextAlign.Center,
        ),
        cursorBrush = SolidColor(fieldCursor),
        modifier = modifier.heightIn(min = 40.dp).background(fieldBackground, RoundedCornerShape(6.dp))
            .padding(horizontal = 3.dp, vertical = 10.dp).semantics { contentDescription = label },
    )
}

private fun formatTimer(milliseconds: Long): String =
    "${milliseconds / 60000}:${(milliseconds / 1000 % 60).toString().padStart(2, '0')}"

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
