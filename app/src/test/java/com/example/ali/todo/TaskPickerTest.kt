package com.example.ali.todo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskPickerTest {
    private val now = 1_000_000_000_000L
    private val h = 3600_000L

    @Test fun triggers() {
        assertTrue(TaskPicker.isTrigger("мне скучно"))
        assertTrue(TaskPicker.isTrigger("Скучно!"))
        assertTrue(TaskPicker.isTrigger("что поделать?"))
        assertTrue(TaskPicker.isTrigger("Чем бы заняться"))
        assertTrue(TaskPicker.isTrigger("что мне делать"))
        assertTrue(TaskPicker.isTrigger("нечего делать"))
        assertFalse(TaskPicker.isTrigger("напомни купить молоко"))
        assertFalse(TaskPicker.isTrigger("что делать если у меня завтра экзамен по математике и я ничего не знаю"))
    }

    @Test fun urgentDeadlineFirst() {
        val d = listOf(
            PickDeadline("Lab 9", "AIT201", now + 30 * h),
            PickDeadline("Essay", "BSC136", now + 5 * h),
            PickDeadline("Later", "X", now + 100 * h),
            PickDeadline("Past", "X", now - h)
        )
        val q = TaskPicker.queue(d, TaskPicker.DEFAULT_TASKS, now, 0)
        assertEquals("BSC136: Essay", q[0].title)
        assertEquals("AIT201: Lab 9", q[1].title)
        assertEquals("deadline", q[1].kind)
        assertEquals("HSK — 20 минут", q[2].title)
        assertEquals("мама", q[2].tag)
        assertEquals(2 + TaskPicker.DEFAULT_TASKS.size, q.size)
    }

    @Test fun rotationAndDone() {
        val q = TaskPicker.queue(emptyList(), TaskPicker.DEFAULT_TASKS, now, 2)
        assertEquals("Python — один урок курса", q[0].title)
        assertEquals("Религия — 15 минут (Коран/намаз, по желанию)", q.last().title)
        val q2 = TaskPicker.queue(emptyList(), TaskPicker.DEFAULT_TASKS, now, -1, setOf("t:Всемирная история — одна тема"))
        assertEquals("HSK — 20 минут", q2[0].title)
        assertEquals("мама", q2[0].tag)
        assertEquals(TaskPicker.DEFAULT_TASKS.size - 1, q2.size)
    }

    @Test fun noSameKindTwiceInARow() {
        val tasks = listOf(
            TodoTask("HSK слова", 20, "hsk"), TodoTask("HSK аудио", 20, "hsk"),
            TodoTask("Python", 25, "python"), TodoTask("Зал", 20, "gym")
        )
        val q = TaskPicker.queue(emptyList(), tasks, now, 0, lastKind = "hsk")
        assertEquals("python", q[0].kind)
        for (i in 1 until q.size) assertTrue(q[i].kind != q[i - 1].kind)
        assertEquals(4, q.size)
    }

    @Test fun noTasks() {
        assertEquals(0, TaskPicker.queue(emptyList(), emptyList(), now, 3).size)
    }

    @Test fun enoughAfterThree() {
        assertNull(TaskPicker.afterDone(2))
        assertTrue(TaskPicker.afterDone(3)!!.startsWith("На сегодня хватит"))
    }

    @Test fun streak() {
        assertEquals(3, TaskPicker.streak(setOf(10L, 9L, 8L, 6L), 10L))
        assertEquals(2, TaskPicker.streak(setOf(9L, 8L), 10L))
        assertEquals(0, TaskPicker.streak(setOf(7L), 10L))
    }

    @Test fun encodeDecode() {
        val l = listOf(TodoTask("Коран — 1 страница", 10, "custom"), TodoTask("HSK", 20, "hsk", "мама"))
        assertEquals(l, TaskPicker.decode(TaskPicker.encode(l)))
        assertEquals(listOf(TodoTask("Старый формат", 15, "gym")), TaskPicker.decode("15|gym|Старый формат"))
        assertEquals(TaskPicker.DEFAULT_TASKS, TaskPicker.decode(null))
    }
}
