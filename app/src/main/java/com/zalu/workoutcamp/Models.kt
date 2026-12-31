package com.zalu.workoutcamp

import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.time.DayOfWeek
import java.math.BigDecimal
import java.math.RoundingMode
import org.jsoup.Jsoup
import java.net.URL

data class Prescription(val reps: String, val intensity: String = "")
data class ExercisePlan(
    val name: String,
    val sets: List<Prescription>,
    val instructions: String = "",
    val videoId: String? = null,
    val restSeconds: Int? = null,
)
data class WorkoutDay(val name: String, val exercises: List<ExercisePlan>)
data class Plan(
    val id: String,
    val version: Int = 1,
    val name: String,
    val weeks: List<List<WorkoutDay>>,
    val guidance: String? = null,
)
data class LoggedSet(
    val exercise: String,
    val target: String,
    val intensity: String,
    val weight: String = "",
    val reps: String = "",
    val rpe: String = "",
    val unit: String = "kg",
    val completedAt: Long? = null,
    val edited: Boolean = false,
)
data class Session(
    val id: String,
    val title: String,
    val planId: String,
    val day: WorkoutDay,
    val sets: List<LoggedSet>,
    val finishedDate: String? = null,
    val currentSet: Int = 0,
    val startedAt: Long? = null,
)
data class TimerState(
    val deadlineWall: Long = 0,
    val deadlineElapsed: Long = 0,
    val bootCount: Int = -1,
    val pausedMillis: Long = 0,
    val running: Boolean = false,
)
data class AppState(
    val schema: Int = 1,
    val plans: List<Plan> = emptyList(),
    val active: Session? = null,
    val history: List<Session> = emptyList(),
    val restSeconds: Int = 180,
    val exerciseRest: Map<String, Int> = emptyMap(),
    val sound: Boolean = true,
    val vibration: Boolean = true,
    val unit: String = "kg",
    val timer: TimerState = TimerState(),
)
data class CatalogEntry(val name: String, val url: String)

fun startUntimedSession(state: AppState, now: Long): AppState {
    val active = state.active ?: return state
    return if (active.startedAt == null) state.copy(active = active.copy(startedAt = now)) else state
}

fun formatWorkoutDuration(milliseconds: Long): String {
    val seconds = milliseconds.coerceAtLeast(0) / 1000
    val minutes = seconds / 60
    val remainder = (seconds % 60).toString().padStart(2, '0')
    return if (minutes >= 60) "${minutes / 60}:${(minutes % 60).toString().padStart(2, '0')}:$remainder"
    else "$minutes:$remainder"
}

fun workoutHasCompletedSet(session: Session): Boolean =
    session.sets.any { it.completedAt != null }

data class PlanProgress(val completed: Int, val total: Int, val nextWeek: Int?, val nextDay: Int?)
private val workoutTitlePattern = Regex("^Week (\\d+) · Day (\\d+) · ")

fun planProgress(plan: Plan, history: List<Session>): PlanProgress {
    val completed = history.asSequence()
        .filter { it.planId == plan.id && it.finishedDate != null }
        .mapNotNull { session ->
            val match = workoutTitlePattern.find(session.title) ?: return@mapNotNull null
            val week = match.groupValues[1].toIntOrNull()?.minus(1) ?: return@mapNotNull null
            val day = match.groupValues[2].toIntOrNull()?.minus(1) ?: return@mapNotNull null
            if (week in plan.weeks.indices && day in plan.weeks[week].indices) week to day else null
        }.toSet()
    val days = plan.weeks.flatMapIndexed { week, workouts ->
        workouts.indices.map { day -> week to day }
    }
    val next = days.firstOrNull { it !in completed }
    return PlanProgress(completed.size, days.size, next?.first, next?.second)
}

fun parseCatalog(json: com.google.gson.JsonObject): List<CatalogEntry> {
    require(json.get("schema")?.asInt == 1) { "Unsupported catalog version." }
    val entries = json.getAsJsonArray("plans").map {
        val entry = it.asJsonObject
        CatalogEntry(entry.get("name").asString, entry.get("url").asString)
    }
    require(entries.isNotEmpty() && entries.size <= 100) { "Catalog must contain 1 to 100 plans." }
    require(entries.all {
        val url = URL(it.url)
        it.name.isNotBlank() && url.protocol == "https" && url.host.isNotBlank() && url.userInfo == null
    }) { "Every catalog entry needs a name and HTTPS URL." }
    return entries
}

fun expand(day: WorkoutDay): List<LoggedSet> =
    day.exercises.flatMap { exercise ->
        exercise.sets.map { LoggedSet(exercise.name, it.reps, it.intensity) }
    }

fun addExtraSet(session: Session, exerciseIndex: Int, history: List<Session>, unit: String): Session {
    require(exerciseIndex in session.day.exercises.indices)
    val exercise = session.day.exercises[exerciseIndex]
    require(exercise.sets.size < 100) { "An exercise can have at most 100 sets." }
    val insertion = session.day.exercises.take(exerciseIndex + 1).sumOf { it.sets.size }
    val prescription = exercise.sets.last()
    val exercises = session.day.exercises.toMutableList()
    exercises[exerciseIndex] = exercise.copy(sets = exercise.sets + prescription)
    val sets = session.sets.toMutableList()
    sets.add(insertion, LoggedSet(exercise.name, prescription.reps, prescription.intensity, unit = unit))
    return prefill(
        session.copy(day = session.day.copy(exercises = exercises), sets = sets, currentSet = insertion),
        history,
        unit,
    )
}

fun convertWeight(value: String, from: String, to: String): String {
    if (from == to) return value
    if (value.isBlank()) return value
    val number = requireNotNull(value.toBigDecimalOrNull()) { "Complete or clear the current load before changing units." }
    val converted = if (from == "kg") number.multiply(BigDecimal("2.2046226218")) else number.divide(BigDecimal("2.2046226218"), 4, RoundingMode.HALF_UP)
    return converted.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
}

fun prefill(session: Session, history: List<Session>, unit: String): Session {
    val index = session.currentSet
    if (index !in session.sets.indices) return session
    val set = session.sets[index]
    if (set.edited || set.completedAt != null) return session
    val last = (history.flatMap { it.sets } + session.sets)
        .filter { it.exercise == set.exercise && it.completedAt != null }
        .maxByOrNull { it.completedAt ?: 0 }
    if (last == null) {
        val prescribedReps = Regex("^(\\d+)\\s+reps$", RegexOption.IGNORE_CASE)
            .matchEntire(set.target.trim())?.groupValues?.get(1) ?: return session
        return session.copy(sets = session.sets.toMutableList().apply {
            this[index] = set.copy(reps = prescribedReps, unit = unit)
        })
    }
    return session.copy(sets = session.sets.toMutableList().apply {
        this[index] = set.copy(weight = convertWeight(last.weight, last.unit, unit), reps = last.reps, unit = unit)
    })
}

fun weeklyStreak(dates: List<String>, today: LocalDate): Int {
    val weeks = dates.map { LocalDate.parse(it).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }.toSet()
    var week = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    if (week !in weeks) week = week.minusWeeks(1)
    var count = 0
    while (week in weeks) {
        count++
        week = week.minusWeeks(1)
    }
    return count
}

/**
 * Imports the tabular data from the user's saved page. It never evaluates scripts
 * or loads remote page resources.
 */
fun importSavedPlan(html: String): Plan {
    val document = Jsoup.parse(html)
    val tables = document.select("table").toList().filter {
        it.select("thead th").map { cell -> cell.text() }.containsAll(listOf("Exercise", "Sets", "Reps"))
    }
    require(tables.size == 60) { "Expected 60 workout tables (12 weeks and 5 days); found ${tables.size}." }
    val names = listOf("Lower body", "Upper body", "Lower body", "Push", "Pull")
    val weeks = (0 until 12).map { week ->
        (0 until 5).map { day ->
            val exercises = mutableListOf<ExercisePlan>()
            tables[day * 12 + week].select("tbody tr").forEach { row ->
                val cells = row.select("td")
                require(cells.size >= 4) { "Invalid exercise row in week ${week + 1}, day ${day + 1}." }
                val name = cells[1].text().trim()
                val count = cells[2].text().trim().toIntOrNull()
                require(count != null && count in 1..20) { "Invalid set count in week ${week + 1}, day ${day + 1}." }
                val target = cells[3].text().trim()
                require(target.isNotEmpty()) { "Missing rep target." }
                val intensity = cells.getOrNull(4)?.text()?.trim()?.takeUnless { it == "—" } ?: ""
                val prescriptions = List(count) { Prescription(target, intensity) }
                if (name.isNotEmpty()) {
                    exercises.add(ExercisePlan(name, prescriptions, instructions = exerciseInstructions[name].orEmpty()))
                } else {
                    require(exercises.isNotEmpty()) { "Unexpected continuation row." }
                    val previous = exercises.removeAt(exercises.lastIndex)
                    exercises.add(previous.copy(sets = previous.sets + prescriptions))
                }
            }
            require(exercises.isNotEmpty()) { "Empty workout." }
            WorkoutDay(names[day], exercises)
        }
    }
    val guidance = document.selectFirst("div[class*=description--]")?.let { description ->
        description.select("br").after("\n")
        description.select("p, li, h1, h2, h3, h4").append("\n\n")
        description.wholeText().replace('\u00a0', ' ')
            .replace(Regex("[ \\t]+"), " ")
            .replace(Regex("\\n\\s*\\n\\s*\\n+"), "\n\n")
            .trim().takeIf { it.isNotBlank() }
    }
    return Plan(id = "personal-import", name = "WorkoutCamp personal plan", weeks = weeks, guidance = guidance)
}

fun validateState(state: AppState) {
    require(state.schema == 1) { "Unsupported backup version." }
    require(state.restSeconds in 1..3600) { "Invalid rest duration." }
    require(state.exerciseRest.all { it.key.isNotBlank() && it.value in 1..3600 }) { "Invalid exercise rest duration." }
    require(state.unit == "kg" || state.unit == "lb") { "Invalid weight unit." }
    require(state.plans.size <= 100 && state.history.size <= 100000) { "Backup exceeds supported size." }
    require(state.plans.map { it.id }.distinct().size == state.plans.size) { "Duplicate plan IDs." }
    fun validateDay(day: WorkoutDay) {
        require(day.name.isNotBlank() && day.exercises.isNotEmpty() && day.exercises.size <= 100)
        day.exercises.forEach { exercise ->
            require(exercise.name.isNotBlank() && exercise.sets.isNotEmpty() && exercise.sets.size <= 100)
            require(exercise.sets.all { it.reps.isNotBlank() })
            require(exercise.restSeconds == null || exercise.restSeconds in 1..3600)
            require(exercise.videoId == null || exercise.videoId.matches(Regex("[A-Za-z0-9_-]{11}")))
        }
    }
    state.plans.forEach { plan ->
        require(plan.id.isNotBlank() && plan.name.isNotBlank() && plan.version > 0)
        require(plan.weeks.isNotEmpty() && plan.weeks.size <= 104)
        plan.weeks.forEach { week ->
            require(week.isNotEmpty() && week.size <= 14)
            week.forEach(::validateDay)
        }
    }
    require(state.history.all { it.finishedDate != null } && state.active?.finishedDate == null)
    val sessions = state.history + listOfNotNull(state.active)
    require(sessions.map { it.id }.distinct().size == sessions.size) { "Duplicate workout IDs." }
    sessions.forEach { session ->
        require(session.id.isNotBlank() && session.sets.isNotEmpty() && session.currentSet in session.sets.indices)
        require(session.startedAt == null || session.startedAt > 0) { "Invalid workout start time." }
        validateDay(session.day)
        val prescribed = expand(session.day)
        require(session.sets.size == prescribed.size)
        session.sets.zip(prescribed).forEach { (logged, target) ->
            require(logged.exercise == target.exercise && logged.target == target.target && logged.intensity == target.intensity)
            require(logged.unit == "kg" || logged.unit == "lb")
            if (logged.completedAt != null) {
                val load = logged.weight.toBigDecimalOrNull()
                val reps = logged.reps.toIntOrNull()
                val rpe = logged.rpe.toBigDecimalOrNull()
                require(load != null && load.signum() >= 0 && reps != null && reps in 1..1000)
                require(logged.rpe.isEmpty() || (rpe != null && rpe >= BigDecimal.ZERO && rpe <= BigDecimal.TEN))
            }
        }
        session.finishedDate?.let(LocalDate::parse)
    }
}
