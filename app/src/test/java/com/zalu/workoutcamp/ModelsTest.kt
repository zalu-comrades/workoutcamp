package com.zalu.workoutcamp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

class ModelsTest {
    @Test fun existingWorkoutGetsStartTimeOnlyOnceAndOldHistoryIsUnchanged() {
        val day = WorkoutDay("Day", listOf(ExercisePlan("Squat", listOf(Prescription("5 reps")))))
        val session = Session("id", "day", "plan", day, expand(day))
        val legacy = com.google.gson.Gson().fromJson(com.google.gson.Gson().toJson(session), Session::class.java)
        val finished = session.copy(id = "finished", finishedDate = "2026-01-01")
        val upgraded = startUntimedSession(AppState(active = legacy, history = listOf(finished)), 1000)
        assertEquals(1000L, upgraded.active?.startedAt)
        assertEquals(null, upgraded.history[0].startedAt)
        assertEquals(upgraded, startUntimedSession(upgraded, 2000))
        assertEquals(AppState(), startUntimedSession(AppState(), 1000))
    }

    @Test fun workoutDurationFormatsMinutesAndHours() {
        assertEquals("0:00", formatWorkoutDuration(-1))
        assertEquals("1:05", formatWorkoutDuration(65_000))
        assertEquals("1:01:05", formatWorkoutDuration(3_665_000))
    }

    @Test fun emptyWorkoutIsNotFinishableUntilASetCompletes() {
        val day = WorkoutDay("Day", listOf(ExercisePlan("Squat", listOf(Prescription("5 reps")))))
        val session = Session("id", "day", "plan", day, expand(day), startedAt = 1000)
        assertTrue(!workoutHasCompletedSet(session))
        val completed = session.copy(
            sets = session.sets.mapIndexed { index, set ->
                if (index == 0) set.copy(weight = "20", reps = "5", completedAt = 2000) else set
            },
        )
        assertTrue(workoutHasCompletedSet(completed))
    }

    @Test fun planProgressCountsUniqueValidDaysAndFindsNextWorkout() {
        val day = WorkoutDay("Day", listOf(ExercisePlan("Squat", listOf(Prescription("5 reps")))))
        val plan = Plan("plan", name = "Plan", weeks = listOf(listOf(day, day), listOf(day)))
        fun finished(title: String, planId: String = "plan") =
            Session(title, title, planId, day, expand(day), finishedDate = "2026-01-01")
        val history = listOf(
            finished("Week 1 · Day 1 · Day"),
            finished("Week 1 · Day 1 · Day"),
            finished("Week 2 · Day 1 · Day"),
            finished("Week 8 · Day 1 · Day"),
            finished("Week 1 · Day 2 · Day", "other"),
        )
        assertEquals(PlanProgress(2, 3, 0, 1), planProgress(plan, history))
        assertEquals(PlanProgress(3, 3, null, null), planProgress(plan, history + finished("Week 1 · Day 2 · Day")))
    }

    @Test fun streakCountsWeeksAcrossYearBoundary() {
        assertEquals(2, weeklyStreak(listOf("2025-12-29", "2026-01-05"), LocalDate.parse("2026-01-07")))
        assertEquals(2, weeklyStreak(listOf("2025-12-29", "2026-01-05"), LocalDate.parse("2026-01-12")))
        assertEquals(0, weeklyStreak(listOf("2025-12-29", "2026-01-05"), LocalDate.parse("2026-01-19")))
    }

    @Test fun importsDistinctWeekPrescriptionsAndContinuationSets() {
        val tables = (0 until 60).joinToString("") { index ->
            val reps = index % 12 + 1
            """<table><thead><tr><th>Exercise</th><th>Sets</th><th>Reps</th></tr></thead>
                <tbody><tr><td>1</td><td>Squat</td><td>1</td><td>$reps reps</td><td>@8</td></tr>
                <tr><td></td><td></td><td>2</td><td>$reps reps</td><td>—</td></tr></tbody></table>"""
        }
        val plan = importSavedPlan("""<div class="description--plan"><p>First instruction.</p><p>Second instruction.</p></div>""" + tables)
        assertEquals(12, plan.weeks.size)
        assertEquals(5, plan.weeks[0].size)
        assertEquals(3, plan.weeks[0][0].exercises[0].sets.size)
        assertEquals("@8", plan.weeks[0][0].exercises[0].sets[0].intensity)
        assertEquals("2 reps", plan.weeks[1][0].exercises[0].sets[1].reps)
        assertEquals("First instruction.\n\nSecond instruction.", plan.guidance)
    }

    @Test fun extraSetIsInsertedInWorkoutWithoutChangingPlanAndSurvivesValidation() {
        val day = WorkoutDay("Day", listOf(
            ExercisePlan("Squat", listOf(Prescription("5 reps"))),
            ExercisePlan("Row", listOf(Prescription("8 reps"))),
        ))
        val plan = Plan("plan", name = "Plan", weeks = listOf(listOf(day)))
        val session = Session("id", "day", plan.id, day, expand(day))
        val extended = addExtraSet(session, 0, emptyList(), "kg")
        assertEquals(1, plan.weeks[0][0].exercises[0].sets.size)
        assertEquals(listOf("Squat", "Squat", "Row"), extended.sets.map { it.exercise })
        assertEquals(1, extended.currentSet)
        assertEquals("5", extended.sets[1].reps)
        validateState(AppState(plans = listOf(plan), active = extended))
        val restored = com.google.gson.Gson().fromJson(com.google.gson.Gson().toJson(extended), Session::class.java)
        assertEquals(extended, restored)
    }

    @Test fun rejectsIncompleteSavedPage() {
        assertThrows(IllegalArgumentException::class.java) { importSavedPlan("<table></table>") }
    }

    @Test fun prefillUsesLatestMatchingSetAndPreservesEdits() {
        val day = WorkoutDay("Day", listOf(ExercisePlan("Squat", List(3) { Prescription("5") })))
        val sets = expand(day).toMutableList()
        sets[0] = sets[0].copy(weight = "40", reps = "5", completedAt = 1)
        sets[1] = sets[1].copy(weight = "50", reps = "3", completedAt = 2)
        val session = Session("id", "day", "plan", day, sets, currentSet = 2)
        val filled = prefill(session, emptyList(), "kg")
        assertEquals("50", filled.sets[2].weight)
        assertEquals("3", filled.sets[2].reps)
        val edited = session.copy(sets = sets.toMutableList().apply { this[2] = this[2].copy(weight = "7", edited = true) })
        assertEquals("7", prefill(edited, emptyList(), "kg").sets[2].weight)
    }

    @Test fun prefillUsesFixedTargetWhenThereIsNoHistory() {
        val day = WorkoutDay("Day", listOf(ExercisePlan("Squat", listOf(Prescription("5 reps")))))
        val session = Session("id", "day", "plan", day, expand(day))
        val filled = prefill(session, emptyList(), "kg")
        assertEquals("", filled.sets[0].weight)
        assertEquals("5", filled.sets[0].reps)
    }

    @Test fun catalogRequiresVersionedHttpsEntries() {
        fun parse(json: String) = parseCatalog(com.google.gson.JsonParser.parseString(json).asJsonObject)
        assertEquals("Example", parse("""{"schema":1,"plans":[{"name":"Example","url":"https://example.com/plan.json"}]}""")[0].name)
        assertThrows(IllegalArgumentException::class.java) {
            parse("""{"schema":1,"plans":[{"name":"Example","url":"http://example.com/plan.json"}]}""")
        }
        assertThrows(IllegalArgumentException::class.java) {
            parse("""{"schema":2,"plans":[{"name":"Example","url":"https://example.com/plan.json"}]}""")
        }
    }

    @Test fun initialPlanContainsAllWeeksAndPrescribedSets() {
        val file = listOf(File("plans/initial-plan.json"), File("../plans/initial-plan.json"))
            .first { it.isFile }
        val plan = com.google.gson.Gson().fromJson(file.readText(), Plan::class.java)
        validateState(AppState(plans = listOf(plan)))
        assertTrue("Initial Plan must include its instructions", !plan.guidance.isNullOrBlank())
        assertEquals(12, plan.weeks.size)
        assertEquals(60, plan.weeks.sumOf { it.size })
        assertEquals(879, plan.weeks.sumOf { week ->
            week.sumOf { day -> day.exercises.sumOf { it.sets.size } }
        })
    }
}
