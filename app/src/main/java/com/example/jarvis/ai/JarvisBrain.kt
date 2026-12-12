package com.example.jarvis.ai

import android.content.Context
import com.example.jarvis.alarm.AlarmController
import com.example.jarvis.alarm.AlarmStats
import com.example.jarvis.core.AppSettings
import com.example.jarvis.core.Days
import com.example.jarvis.core.DueText
import com.example.jarvis.core.SecretStore
import com.example.jarvis.core.TimeText
import com.example.jarvis.data.FocusEntity
import com.example.jarvis.data.JarvisDatabase
import com.example.jarvis.data.ReminderEntity
import com.example.jarvis.data.ReminderType
import com.example.jarvis.gym.ParsedSet
import com.example.jarvis.gym.WorkoutParser
import com.example.jarvis.gym.WorkoutRepo
import com.example.jarvis.reminders.ReminderReceiver
import com.example.jarvis.reminders.ReminderScheduler
import com.example.jarvis.study.StudyBridge
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** «Мозг» Jarvis: собирает контекст, спрашивает Gemini, выполняет подтверждённые действия. */
object JarvisBrain {
    private val ru = Locale.forLanguageTag("ru-RU")

    suspend fun ask(context: Context, history: List<Gemini.Turn>): Result<JarvisReply> {
        val settings = AppSettings(context)
        val key = SecretStore(context).getGeminiKey()
        val system = systemPrompt(context, settings)
        return Gemini.chat(key, settings.geminiModel, system, history.takeLast(16), json = true)
            .map { ReplyParser.parse(it, LocalDate.now()) }
    }

    private suspend fun systemPrompt(context: Context, s: AppSettings): String {
        val now = LocalDateTime.now()
        return """
Ты Jarvis, личный ассистент. Обращайся к пользователю «${s.address}». Характер как у Джарвиса из «Железного человека»: спокойный, вежливый, слегка ироничный, всегда по делу.
Отвечай по-русски и коротко: 1–3 предложения, ответ будет прочитан вслух. Без markdown, списков и эмодзи. Числа и время пиши цифрами.
Пользователь легко забывает дела и выгорает от длинных списков. Помогай делать по одному маленькому шагу, предлагай самое простое начало, поддерживай без нравоучений.
Сейчас: ${now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy, HH:mm", ru))}.

Что известно о пользователе:
${userContext(context, s)}
${com.example.ali.digest.Digest.contextLines(context)}
${com.example.jarvis.core.JarvisMemory(context).all().let { m -> if (m.isEmpty()) "" else "Пользователь просил запомнить:\n" + m.joinToString("\n") { "- $it" } }}

Ты можешь предложить ОДНО действие. Приложение покажет кнопку подтверждения, сам ты ничего не выполняешь. Предлагай действие, только если пользователь просит об этом или оно явно поможет.
Отвечай всегда строго JSON без пояснений:
{"say": "текст для озвучки", "action": null}
или с действием, где action один из:
{"type":"note","text":"...","diary":false}  (записать заметку; diary=true для дневника)
{"type":"workout","text":"жим лёжа 60 на 8, 62.5 на 6"}  (записать тренировку; формат «название вес на повторы, ...», каждое упражнение с новой строки; «3 по 10» для своего веса)
{"type":"reminder","title":"...","time":"ЧЧ:ММ","date":"ГГГГ-ММ-ДД","repeat":"none"}  (напоминание; repeat "daily" для ежедневного)
{"type":"focus","title":"..."}  (сделать главным делом дня)
{"type":"timer","minutes":25}  (учебный таймер)
{"type":"expense","amount":3.8,"currency":"MYR","category":"laundry","note":"стирка"}  (записать трату в бюджет; currency "MYR" для ринггитов или "KZT" для тенге; если валюта не названа, считай ринггиты; category одна из shop, food, laundry, transport, clothes, transfer, other)
{"type":"income","amount":50000,"currency":"KZT","note":"от мамы"}  (пополнение бюджета: деньги пришли)
{"type":"memory","text":"..."}  (запомнить факт о пользователе, когда он говорит «запомни …»; коротко, от третьего лица)
{"type":"food","name":"шаурма куриная","kcal":650,"protein":30,"fat":28,"carbs":65}  (записать съеденное в «Еду», когда пользователь говорит «съел …» или «выпил …»; оцени калории и БЖУ на обычную порцию сам, в say назови оценку)
Если пользователь спрашивает про деньги, еду или учёбу, отвечай по данным выше, называй конкретные цифры.
Если предлагаешь действие, в say коротко скажи, что сделаешь, и спроси «Подтверждаете?».
""".trim()
    }

    private suspend fun userContext(context: Context, s: AppSettings): String = buildString {
        val dao = JarvisDatabase.get(context).dao()
        val today = LocalDate.now()

        when (StudyBridge.status(context)) {
            StudyBridge.Status.OK -> {
                val classes = StudyBridge.todayClasses(context)
                appendLine(
                    "Пары сегодня: " + if (classes.isEmpty()) "нет" else classes.joinToString("; ") {
                        "${TimeText.hm(it.startMinutes)}–${TimeText.hm(it.endMinutes)} ${it.courseCode.ifBlank { it.title }} ${it.location}".trim()
                    }
                )
                val dl = StudyBridge.upcomingDeadlines(context).take(6)
                appendLine(
                    "Несданные дедлайны: " + if (dl.isEmpty()) "нет" else dl.joinToString("; ") {
                        "${it.courseName} ${it.title} (${DueText.relative(it.dueAtMs)})"
                    }
                )
            }
            else -> appendLine("Расписание и дедлайны сейчас недоступны.")
        }

        // Еда и бюджет из соседних вкладок этого же приложения
        runCatching { com.example.ali.hub.Hub.snapshot(context).contextLines() }
            .onSuccess { append(it) }

        val focus: FocusEntity? = dao.getFocus(today.toEpochDay())
        appendLine("Главное дело дня: " + when {
            focus == null -> "не выбрано"
            focus.done -> "«${focus.title}» (сделано)"
            else -> "«${focus.title}»"
        })

        val reminders: List<ReminderEntity> = dao.getReminders().filter { it.enabled }
        val todayRem = reminders.filter { r ->
            r.onceEpochDay == today.toEpochDay() || (r.onceEpochDay == null && Days.contains(r.daysMask, today.dayOfWeek))
        }
        if (todayRem.isNotEmpty()) {
            appendLine("Напоминания на сегодня: " + todayRem.sortedBy { it.startMinutes }
                .joinToString("; ") { "${TimeText.hm(it.startMinutes)} ${it.title}" })
        }
        AlarmController.nextAlarmText(context)?.let { appendLine(it) }
        appendLine("Серия подъёмов с первого звонка: ${AlarmStats(context).streak} дн.")

        val sets = dao.getSetsSince(today.minusDays(30).toEpochDay())
        if (sets.isEmpty()) {
            appendLine("Тренировок за последний месяц не записано.")
        } else {
            appendLine("Последние тренировки:")
            sets.groupBy { it.epochDay }.entries.take(5).forEach { (day, rows) ->
                val ex = rows.groupBy { it.exerciseName }.entries.joinToString("; ") { (name, r) ->
                    "$name ${WorkoutParser.formatSets(r.map { ParsedSet(it.weightKg, it.reps) })}"
                }
                appendLine("  ${LocalDate.ofEpochDay(day)}: $ex")
            }
        }

        if (s.shareNotes) {
            val notes = dao.recentNotes(8)
            if (notes.isNotEmpty()) {
                appendLine("Последние заметки:")
                notes.forEach {
                    val d = Instant.ofEpochMilli(it.createdAt).atZone(ZoneId.systemDefault()).toLocalDate()
                    appendLine("  $d${if (it.isDiary) " (дневник)" else ""}: ${it.text.take(300)}")
                }
            }
        } else {
            appendLine("Заметки скрыты настройками приватности.")
        }
    }

    /** Выполняет подтверждённое действие. Возвращает фразу для ответа. */
    suspend fun execute(context: Context, action: JarvisAction): String {
        val dao = JarvisDatabase.get(context).dao()
        val address = AppSettings(context).address
        return when (action) {
            is JarvisAction.Note -> {
                dao.insertNote(com.example.jarvis.data.NoteEntity(text = action.text, isDiary = action.diary))
                "Записал, $address."
            }
            is JarvisAction.Workout -> {
                val parsed = WorkoutParser.parse(action.text)
                if (parsed.isEmpty()) {
                    "Не смог разобрать тренировку. Запишите её во вкладке «Зал»."
                } else {
                    WorkoutRepo.save(dao, parsed, LocalDate.now().toEpochDay())
                    "Тренировка записана, $address. Упражнений: ${parsed.size}."
                }
            }
            is JarvisAction.Reminder -> {
                val r = ReminderEntity(
                    type = ReminderType.CUSTOM.name,
                    title = action.title,
                    message = action.title,
                    startMinutes = action.minutes,
                    onceEpochDay = if (action.daily) null else action.epochDay
                )
                val id = dao.upsertReminder(r)
                dao.getReminder(id)?.let { ReminderScheduler.schedule(context, it) }
                "Готово, напомню. ${action.label}."
            }
            is JarvisAction.Focus -> {
                dao.upsertFocus(FocusEntity(epochDay = LocalDate.now().toEpochDay(), title = action.title))
                "Принято. Сегодня главное: ${action.title}."
            }
            is JarvisAction.Expense -> {
                val app = context.applicationContext as com.example.ali.AliApp
                app.budget.add(
                    action.amount,
                    action.currency,
                    com.example.ali.budget.Category.of(action.category),
                    action.note,
                    source = "jarvis"
                )
                com.example.ali.budget.BudgetWidget.refresh(context)
                val s = app.budget.summary()
                "Записал. На неделю осталось ${com.example.ali.budget.BudgetMath.kztSigned(s.weekLeft)}, $address."
            }
            is JarvisAction.Income -> {
                val app = context.applicationContext as com.example.ali.AliApp
                app.budget.add(
                    action.amount, action.currency, com.example.ali.budget.Category.OTHER, action.note,
                    source = "jarvis", isIncome = true
                )
                com.example.ali.budget.BudgetWidget.refresh(context)
                val s = app.budget.summary()
                "Записал пополнение. На неделю теперь ${com.example.ali.budget.BudgetMath.kztSigned(s.weekLeft)}, $address."
            }
            is JarvisAction.Memory -> {
                com.example.jarvis.core.JarvisMemory(context).add(action.text)
                "Запомнил, $address."
            }
            is JarvisAction.Food -> {
                val app = context.applicationContext as com.example.ali.AliApp
                app.caloriesContainer.repository.addFood(
                    com.example.calories.data.FoodEntry(
                        day = LocalDate.now().toEpochDay(),
                        createdAt = System.currentTimeMillis(),
                        name = action.name,
                        grams = null,
                        kcal = action.kcal,
                        protein = action.protein,
                        fat = action.fat,
                        carbs = action.carbs,
                        note = "через Jarvis"
                    )
                )
                com.example.calories.widget.CaloriesWidgetUpdater.refreshAll(context)
                val h = com.example.ali.hub.Hub.snapshot(context)
                "Записал. Сегодня осталось ${h.kcalLeft} ккал, $address."
            }
            is JarvisAction.Timer -> {
                ReminderReceiver.startFocus(context, 0L, "Учебный блок", action.minutes)
                "Таймер на ${action.minutes} минут запущен. Удачи, $address."
            }
        }
    }

    /** Короткое голосовое приветствие после будильника (без интернета). */
    fun morningLine(context: Context): String {
        val s = AppSettings(context)
        val t = java.time.LocalTime.now()
        val streak = AlarmStats(context).streak
        return buildString {
            append("Доброе утро, ${s.address}. Сейчас ${TimeText.hm(t.hour * 60 + t.minute)}. ")
            if (streak >= 2) append("Вы встаёте с первого звонка $streak дней подряд. ")
        }
    }
}
