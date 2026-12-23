package com.zalu.workoutcamp

fun demoPlan(): Plan {
    val squat = ExercisePlan(
        name = "Bodyweight Squat",
        instructions = "Stand with feet comfortably apart. Bend your hips and knees, then stand again with control.",
        sets = List(3) { Prescription("8–12 reps") },
    )
    val push = ExercisePlan(
        name = "Incline Push-Up",
        instructions = "Place your hands on a stable elevated surface. Lower your chest toward it, then push back.",
        sets = List(3) { Prescription("6–10 reps") },
    )
    val row = ExercisePlan(
        name = "Dumbbell Row",
        instructions = "Support yourself on a bench, pull a dumbbell toward your side, and lower it slowly.",
        sets = List(3) { Prescription("8–12 reps") },
    )
    return Plan(
        id = "workoutcamp-demo",
        name = "Workoutcamp starter demo",
        weeks = listOf(listOf(WorkoutDay("Full body", listOf(squat, push, row)))),
    )
}
