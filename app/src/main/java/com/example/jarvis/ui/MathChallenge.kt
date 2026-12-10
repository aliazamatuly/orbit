package com.example.jarvis.ui

import kotlin.random.Random

/** Пример, который нельзя решить во сне, но легко решить проснувшись. */
data class MathProblem(val text: String, val answer: Int) {
    companion object {
        fun random(rnd: Random = Random.Default): MathProblem = when (rnd.nextInt(3)) {
            0 -> {
                val a = rnd.nextInt(12, 60); val b = rnd.nextInt(12, 40)
                MathProblem("$a + $b", a + b)
            }
            1 -> {
                val a = rnd.nextInt(40, 99); val b = rnd.nextInt(11, a - 5)
                MathProblem("$a − $b", a - b)
            }
            else -> {
                val a = rnd.nextInt(3, 10); val b = rnd.nextInt(3, 10); val c = rnd.nextInt(2, 20)
                MathProblem("$a × $b + $c", a * b + c)
            }
        }
    }
}
