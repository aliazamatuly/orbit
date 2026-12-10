package com.example.study.data.local

enum class TaskStatus(val labelRu: String) {
    NOT_STARTED("Не начато"),
    IN_PROGRESS("В процессе"),
    DONE("Сделано")
}

enum class TaskType(val labelRu: String) {
    LECTURE("Лекция"),
    LAB("Лаба"),
    EXAM("Экзамен"),
    PROJECT("Проект")
}

enum class WeekParity(val labelRu: String) {
    EVEN("Чётная"),
    ODD("Нечётная");

    fun toggled(): WeekParity = if (this == EVEN) ODD else EVEN
}

enum class DeadlineSource(val labelRu: String) {
    MANUAL("Вручную"),
    ICAL("Moodle iCal"),
    OUTLOOK("Outlook")
}

enum class PendingEmailStatus(val labelRu: String) {
    PENDING("Ожидает подтверждения"),
    APPLIED("Применено"),
    REJECTED("Отклонено")
}
