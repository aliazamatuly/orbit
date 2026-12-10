package com.example.jarvis.gym

import com.example.jarvis.data.ExerciseEntity
import com.example.jarvis.data.JarvisDao
import com.example.jarvis.data.WorkoutSetEntity

object WorkoutRepo {
    /** Сохраняет разобранную тренировку. Возвращает id первого упражнения (для графика). */
    suspend fun save(dao: JarvisDao, parsed: List<ParsedExercise>, day: Long): Long? {
        var order = dao.maxOrderInDay(day) + 1
        var firstId: Long? = null
        for (ex in parsed) {
            val exId = dao.findExercise(ex.name)?.id
                ?: dao.insertExercise(ExerciseEntity(name = ex.name)).takeIf { it > 0 }
                ?: dao.findExercise(ex.name)?.id
                ?: continue
            if (firstId == null) firstId = exId
            dao.insertSets(ex.sets.map {
                WorkoutSetEntity(exerciseId = exId, epochDay = day, weightKg = it.weightKg, reps = it.reps, orderInDay = order++)
            })
        }
        return firstId
    }
}
