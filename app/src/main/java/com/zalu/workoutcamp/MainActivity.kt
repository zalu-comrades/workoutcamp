package com.zalu.workoutcamp

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URL
import java.net.HttpURLConnection
import java.io.InputStream
import java.io.ByteArrayOutputStream

import java.time.LocalDate
import java.util.UUID

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val model = ViewModelProvider(this)[WorkoutViewModel::class.java]
        setContent { WorkoutcampTheme { WorkoutApp(model) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkoutApp(model: WorkoutViewModel) {
    val context = LocalContext.current
    val state by model.state.collectAsStateWithLifecycle()
    val error by model.error.collectAsStateWithLifecycle()
    var page by rememberSaveable { mutableStateOf("Train") }
    var selectedPlan by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedWeek by rememberSaveable { mutableIntStateOf(0) }
    var selectedExercise by remember { mutableStateOf<ExercisePlan?>(null) }
    var showRestore by remember { mutableStateOf(false) }
    var catalogUrl by remember { mutableStateOf("") }
    var showCatalog by remember { mutableStateOf(false) }
    var catalog by remember { mutableStateOf<List<CatalogEntry>?>(null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    LaunchedEffect(state?.active?.id, state?.active?.startedAt) {
        if (state?.active?.startedAt != null) model.act { WorkoutTimerService.start(context) }
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && model.state.value?.active?.startedAt != null) {
                model.act { WorkoutTimerService.start(context) }
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val importPlan = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.act {
            val bytes = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { it.readLimited(5_000_000) }
                    ?: error("Unable to read the selected file.")
            }
            model.importHtml(bytes)
        }
    }
    val exportBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) model.act {
            val snapshot = model.state.value ?: error("Data is not loaded.")
            withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri)?.use { it.write(model.store.encode(snapshot).toByteArray()) }
                    ?: error("Unable to write the backup.")
            }
        }
    }
    val restoreBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.act {
            val text = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { it.readLimited(10_000_000).toString(Charsets.UTF_8) }
                    ?: error("Unable to read the backup.")
            }
            val restored = withContext(Dispatchers.Default) { model.store.decode(text) }
            val timer = if (restored.timer.running) {
                RestAlarm.start(context, (restored.timer.deadlineWall - System.currentTimeMillis()).coerceAtLeast(0))
            } else restored.timer
            model.store.update { startUntimedSession(restored.copy(timer = timer), System.currentTimeMillis()) }
            if (timer.running) RestAlarm.schedule(context, timer) else RestAlarm.cancel(context)
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) model.error.value = "Notifications are disabled. Enable them in Android settings for workout and rest timers."
        else if (model.state.value?.active?.startedAt != null) model.act { WorkoutTimerService.start(context) }
    }
    fun startWorkout(plan: Plan, week: Int, dayIndex: Int) {
        model.act {
            model.store.update { current ->
                require(current.active == null) { "Finish your current workout before starting another." }
                val day = plan.weeks[week][dayIndex]
                val session = Session(
                    UUID.randomUUID().toString(), "Week ${week + 1} · Day ${dayIndex + 1} · ${day.name}",
                    plan.id, day, expand(day).map { it.copy(unit = current.unit) },
                    startedAt = System.currentTimeMillis(),
                )
                current.copy(active = prefill(session, current.history, current.unit))
            }
            WorkoutTimerService.start(context)
            page = "Workout"
            if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    BackHandler(enabled = page == "Workout" && state?.active != null) {
        if (selectedExercise != null) selectedExercise = null else page = "Train"
    }

    if (error != null) {
        AlertDialog(
            onDismissRequest = { model.error.value = null },
            title = { Text("WorkoutCamp") },
            text = { Text(error.orEmpty()) },
            confirmButton = { TextButton(onClick = { model.error.value = null }) { Text("OK") } },
        )
    }
    if (showRestore) {
        AlertDialog(
            onDismissRequest = { showRestore = false },
            title = { Text("Replace local data?") },
            text = { Text("Restoring replaces all current plans, workouts and settings. Back up your current data first. Backup files may be readable by others.") },
            confirmButton = { TextButton(onClick = { showRestore = false; restoreBackup.launch(arrayOf("application/json", "text/plain")) }) { Text("Choose backup") } },
            dismissButton = { TextButton(onClick = { showRestore = false }) { Text("Cancel") } },
        )
    }
    if (showCatalog) {
        AlertDialog(
            onDismissRequest = { showCatalog = false },
            title = { Text("Download plan or catalog") },
            text = {
                Column {
                    Text("Enter an HTTPS URL to a WorkoutCamp plan or catalog JSON file.")
                    OutlinedTextField(catalogUrl, { catalogUrl = it }, label = { Text("Plan URL") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showCatalog = false
                    model.act {
                        val text = withContext(Dispatchers.IO) { downloadText(catalogUrl) }
                        val json = com.google.gson.JsonParser.parseString(text).asJsonObject
                        if (json.has("plans")) {
                            catalog = parseCatalog(json)
                        } else installPlan(model, text)
                    }
                }) { Text("Download") }
            },
            dismissButton = { TextButton(onClick = { showCatalog = false }) { Text("Cancel") } },
        )
    }
    if (catalog != null) {
        AlertDialog(
            onDismissRequest = { catalog = null },
            title = { Text("Available plans") },
            text = {
                Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                    catalog.orEmpty().forEach { entry ->
                        TextButton(onClick = {
                            catalog = null
                            model.act {
                                val text = withContext(Dispatchers.IO) { downloadText(entry.url) }
                                installPlan(model, text)
                            }
                        }) { Text(entry.name) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { catalog = null }) { Text("Close") } },
        )
    }

    Scaffold(
        topBar = {
            if (page != "Train" && page != "Workout") {
                TopAppBar(title = { Text("WorkoutCamp") })
            }
        },
        bottomBar = {
            if (page != "Workout") {
                NavigationBar {
                    listOf("Train", "Plans", "History", "Settings").forEach { tab ->
                        val icon = when (tab) {
                            "Train" -> Icons.Default.Home
                            "Plans" -> Icons.Default.List
                            "History" -> Icons.Default.DateRange
                            else -> Icons.Default.Settings
                        }
                        NavigationBarItem(selected = page == tab, onClick = { page = tab; selectedExercise = null },
                            icon = { Icon(icon, contentDescription = null) }, label = { Text(tab) })
                    }
                }
            }
        },
    ) { padding ->
        val current = state
        if (current == null) {
            Text("Loading workouts…", Modifier.padding(padding).padding(20.dp))
        } else if (page == "Workout" && current.active != null && selectedExercise == null) {
            Column(Modifier.padding(padding).fillMaxSize().padding(horizontal = 16.dp)) {
                WorkoutScreen(current, model, onBack = { page = "Train" }, onFinished = { page = "Train" }, onExercise = { name ->
                    selectedExercise = current.active.day.exercises.firstOrNull { it.name == name }
                })
            }
        } else {
            Column(
                Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (page) {
                    "Train" -> TrainScreen(
                        current,
                        onPlans = { selectedPlan = null; page = "Plans" },
                        onHistory = { page = "History" },
                        onContinue = { page = "Workout" },
                        onStart = ::startWorkout,
                    )
                    "Plans" -> {
                        val plan = current.plans.find { it.id == selectedPlan }
                        if (plan == null) {
                            Text("Your plans", style = MaterialTheme.typography.headlineSmall)
                            if (current.plans.isEmpty()) Text("No plans installed. Import your saved workout page or download a plan.")
                            current.plans.forEach { item ->
                                OutlinedButton(onClick = { selectedPlan = item.id; selectedWeek = 0 }, modifier = Modifier.fillMaxWidth()) {
                                    Text("${item.name} · ${item.weeks.size} weeks")
                                }
                            }
                            if (current.plans.none { it.id == "workoutcamp-demo" }) {
                                OutlinedButton(onClick = {
                                    model.update { it.copy(plans = it.plans + demoPlan()) }
                                }) { Text("Install starter demo") }
                            }
                            var downloading by remember { mutableStateOf(false) }
                            Button(
                                enabled = !downloading,
                                onClick = {
                                    downloading = true
                                    model.act {
                                        try {
                                            val text = withContext(Dispatchers.IO) { downloadText(INITIAL_PLAN_URL) }
                                            installPlan(model, text)
                                        } finally {
                                            downloading = false
                                        }
                                    }
                                },
                            ) {
                                Text(
                                    when {
                                        downloading -> "Downloading Initial Plan…"
                                        current.plans.any { it.id == "initial-plan" } -> "Update Initial Plan"
                                        else -> "Download Initial Plan"
                                    },
                                )
                            }
                            Button(onClick = { importPlan.launch(arrayOf("text/html", "text/plain", "application/octet-stream")) }) {
                                Text("Import saved plan HTML")
                            }
                            OutlinedButton(onClick = { showCatalog = true }) { Text("Download plan or catalog") }
                        } else {
                            TextButton(onClick = { selectedPlan = null }) { Text("‹ All plans") }
                            Text(plan.name, style = MaterialTheme.typography.headlineSmall)
                            if (!plan.guidance.isNullOrBlank()) {
                                var showGuidance by remember(plan.id) { mutableStateOf(false) }
                                TextButton(onClick = { showGuidance = !showGuidance }) {
                                    Text(if (showGuidance) "Hide plan instructions" else "Show plan instructions")
                                }
                                if (showGuidance) Text(plan.guidance)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { selectedWeek-- }, enabled = selectedWeek > 0) { Text("‹") }
                                Text("Week ${selectedWeek + 1}", Modifier.padding(top = 12.dp))
                                OutlinedButton(onClick = { selectedWeek++ }, enabled = selectedWeek < plan.weeks.lastIndex) { Text("›") }
                            }
                            plan.weeks[selectedWeek].forEachIndexed { index, day ->
                                Card(Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(12.dp)) {
                                        Text("Day ${index + 1} · ${day.name}", style = MaterialTheme.typography.titleMedium)
                                        Text(day.exercises.joinToString { it.name })
                                        Button(onClick = { startWorkout(plan, selectedWeek, index) }) { Text("Start workout") }
                                    }
                                }
                            }
                        }
                    }
                    "Workout" -> {
                        val active = current.active
                        if (selectedExercise != null) {
                            ExerciseDetails(selectedExercise!!, onBack = { selectedExercise = null })
                        } else if (active == null) {
                            Text("No workout in progress. Choose a day from Plans.")
                            TextButton(onClick = { page = "Train" }) { Text("Back to train") }
                        }
                    }
                    "History" -> {
                        Text("History", style = MaterialTheme.typography.headlineSmall)
                        Text("Weekly streak: ${weeklyStreak(current.history.mapNotNull { it.finishedDate }, LocalDate.now())}")
                        if (current.history.isEmpty()) Text("No completed workouts yet.")
                        current.history.asReversed().forEach { session ->
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(12.dp)) {
                                    Text("${session.finishedDate} · ${session.title}", style = MaterialTheme.typography.titleMedium)
                                    session.sets.filter { it.completedAt != null }.groupBy { it.exercise }.forEach { (name, sets) ->
                                        Text("$name: " + sets.joinToString { "${it.weight} ${it.unit} × ${it.reps}" })
                                    }
                                }
                            }
                        }
                    }
                    "Settings" -> {
                        Text("Settings", style = MaterialTheme.typography.headlineSmall)
                        var rest by remember(current.restSeconds) { mutableStateOf(current.restSeconds.toString()) }
                        OutlinedTextField(rest, { rest = it }, label = { Text("Default rest (seconds)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        Button(onClick = {
                            val seconds = rest.toIntOrNull()
                            if (seconds == null || seconds !in 1..3600) model.error.value = "Enter a rest time from 1 to 3600 seconds."
                            else model.update { it.copy(restSeconds = seconds) }
                        }) { Text("Save rest time") }
                        Row { Checkbox(current.sound, { checked -> model.update { it.copy(sound = checked) } }); Text("Chime", Modifier.padding(top = 12.dp)) }
                        Row { Checkbox(current.vibration, { checked -> model.update { it.copy(vibration = checked) } }); Text("Vibration", Modifier.padding(top = 12.dp)) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Weight unit: ${current.unit}", Modifier.padding(top = 12.dp))
                            OutlinedButton(onClick = {
                                model.update { previous ->
                                    val unit = if (previous.unit == "kg") "lb" else "kg"
                                    val active = previous.active?.let { session ->
                                        session.copy(sets = session.sets.map { set ->
                                            if (set.completedAt != null) set
                                            else set.copy(weight = convertWeight(set.weight, set.unit, unit), unit = unit)
                                        })
                                    }
                                    previous.copy(unit = unit, active = active)
                                }
                            }) { Text("Switch") }
                        }
                        Text("Android may delay alerts when notifications, exact alarms or battery restrictions prevent timely delivery.")
                        if (Build.VERSION.SDK_INT >= 31) {
                            TextButton(onClick = {
                                model.act {
                                    context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")))
                                }
                            }) { Text("Review exact alarm access") }
                        }
                        Button(onClick = { exportBackup.launch("workoutcamp-backup.json") }) { Text("Export backup") }
                        OutlinedButton(onClick = { showRestore = true }) { Text("Restore backup") }
                        Text("Backups are not encrypted; protect the file you save.")
                    }
                }
            }
        }
    }
}

private fun InputStream.readLimited(limit: Int): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = read(buffer)
        if (count == -1) return output.toByteArray()
        require(output.size() + count <= limit) { "File is too large." }
        output.write(buffer, 0, count)
    }
}

private fun downloadText(address: String): String {
    val url = URL(address)
    require(url.protocol == "https" && url.host.isNotBlank() && url.userInfo == null) { "Use an HTTPS URL without embedded credentials." }
    val connection = (url.openConnection() as HttpURLConnection).apply {
        connectTimeout = 10000
        readTimeout = 10000
        instanceFollowRedirects = false
    }
    return try {
        require(connection.responseCode == 200) { "Download failed (HTTP ${connection.responseCode})." }
        connection.inputStream.use { it.readLimited(5_000_000).toString(Charsets.UTF_8) }
    } finally {
        connection.disconnect()
    }
}

private const val INITIAL_PLAN_URL =
    "https://raw.githubusercontent.com/zalu-comrades/workoutcamp/main/plans/initial-plan.json"

private suspend fun installPlan(model: WorkoutViewModel, json: String) {
    val plan = withContext(Dispatchers.Default) {
        com.google.gson.Gson().fromJson(json, Plan::class.java) ?: error("Invalid plan.")
    }
    withContext(Dispatchers.Default) { validateState(AppState(plans = listOf(plan))) }
    model.store.update { it.copy(plans = it.plans.filterNot { old -> old.id == plan.id } + plan) }
}
