package com.example.jarvis.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.jarvis.alarm.AlarmController
import com.example.jarvis.core.Exact
import com.example.jarvis.data.AlarmEntity
import com.example.jarvis.data.FocusEntity
import com.example.jarvis.data.stepList
import com.example.jarvis.data.JarvisDatabase
import com.example.jarvis.data.NoteEntity
import com.example.jarvis.data.ReminderEntity
import com.example.jarvis.data.WorkoutSetEntity
import com.example.jarvis.data.ReminderType
import com.example.jarvis.core.DayLog
import com.example.jarvis.core.SecretStore
import com.example.jarvis.ai.Gemini
import com.example.jarvis.ai.JarvisAction
import com.example.jarvis.ai.JarvisBrain
import com.example.jarvis.ai.ReplyParser
import com.example.jarvis.core.AppSettings
import com.example.jarvis.summary.Speaker
import com.example.jarvis.voice.VoiceListener
import kotlinx.coroutines.withContext
import com.example.jarvis.gym.ParsedExercise
import com.example.jarvis.gym.WorkoutRepo
import com.example.jarvis.reminders.ReminderReceiver
import com.example.jarvis.reminders.ReminderScheduler
import com.example.jarvis.summary.MorningSummary
import com.example.jarvis.summary.SummaryBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class JarvisViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx = app
    private val dao = JarvisDatabase.get(app).dao()
    private fun <T> kotlinx.coroutines.flow.Flow<T>.state(initial: T): StateFlow<T> =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    private fun io(block: suspend () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) { block() }
    }

    val reminders = dao.observeReminders().state(emptyList())
    val alarms = dao.observeAlarms().state(emptyList())
    val exercises = dao.observeExercises().state(emptyList())
    val recentSets = dao.observeSetsSince(LocalDate.now().minusDays(60).toEpochDay()).state(emptyList())
    val notes = dao.observeNotes().state(emptyList())

    private val today = MutableStateFlow(LocalDate.now().toEpochDay())
    val focus: StateFlow<FocusEntity?> = today.flatMapLatest { dao.observeFocus(it) }.state(null)

    val selectedExercise = MutableStateFlow<Long?>(null)
    val exerciseSets: StateFlow<List<WorkoutSetEntity>> = selectedExercise
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else dao.observeSetsForExercise(id) }
        .state(emptyList())

    val summary = MutableStateFlow<MorningSummary?>(null)
    val hub = MutableStateFlow<com.example.ali.hub.HubSnapshot?>(null)

    init {
        // Дедлайны поменялись (синхронизация Moodle, галочка в Учёбе): «Коротко» пересчитывается сразу.
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                (ctx.applicationContext as com.example.ali.AliApp).container.studyRepository.deadlines
                    .collect { hub.value = runCatching { com.example.ali.hub.Hub.snapshot(ctx) }.getOrNull() ?: hub.value }
            }
        }
    }

    /** Почему Jarvis сейчас молчит (null = говорит вслух). */
    val quiet = MutableStateFlow<String?>(null)

    fun refresh() {
        today.value = LocalDate.now().toEpochDay()
        io {
            hub.value = runCatching { com.example.ali.hub.Hub.snapshot(ctx) }.getOrNull()
            summary.value = SummaryBuilder.build(ctx)
            hasKey.value = SecretStore(ctx).hasGeminiKey()
            com.example.jarvis.core.QuietMode.updateClasses(ctx)
            quiet.value = com.example.jarvis.core.QuietMode.reason(ctx)
        }
    }
    fun setQuiet(minutes: Int) {
        com.example.jarvis.core.QuietMode.set(ctx, minutes)
        if (minutes != 0) speaker.stop()
        quiet.value = com.example.jarvis.core.QuietMode.reason(ctx)
    }

    /** Приложение ушло в фон: замолчать и перестать слушать. */
    fun goQuietForBackground() {
        speaker.stop()
        if (coreState.value == CoreState.LISTENING) stopListening()
    }

    // ---------- Напоминания ----------
    fun saveReminder(r: ReminderEntity) = io {
        val newId = dao.upsertReminder(r)
        val saved = dao.getReminder(if (r.id == 0L) newId else r.id) ?: return@io
        if (saved.enabled) ReminderScheduler.schedule(ctx, saved) else ReminderScheduler.cancel(ctx, saved)
        summary.value = SummaryBuilder.build(ctx)
    }

    fun deleteReminder(r: ReminderEntity) = io {
        ReminderScheduler.cancel(ctx, r)
        dao.deleteReminder(r)
    }

    /** Показать напоминание через 5 секунд, чтобы проверить, как оно выглядит. */
    fun testReminder(r: ReminderEntity) {
        Exact.set(ctx, System.currentTimeMillis() + 5_000, ReminderScheduler.pi(ctx, ReminderScheduler.ACTION_SNOOZED_FIRE, r.id))
    }

    // ---------- Будильники ----------
    fun saveAlarm(a: AlarmEntity) = io {
        val newId = dao.upsertAlarm(a)
        val saved = dao.getAlarm(if (a.id == 0L) newId else a.id) ?: return@io
        AlarmController.schedule(ctx, saved)
        summary.value = SummaryBuilder.build(ctx)
    }

    fun deleteAlarm(a: AlarmEntity) = io {
        AlarmController.cancel(ctx, a)
        dao.deleteAlarm(a)
    }

    fun testAlarm() = AlarmController.test(ctx)

    // ---------- Зал ----------
    fun saveWorkout(parsed: List<ParsedExercise>, day: Long) = io {
        val first = WorkoutRepo.save(dao, parsed, day)
        if (selectedExercise.value == null) selectedExercise.value = first
    }

    fun deleteSets(day: Long, exerciseId: Long) = io { dao.deleteSetsOf(day, exerciseId) }

    fun selectExercise(id: Long) {
        selectedExercise.value = id
    }

    // ---------- Заметки ----------
    fun addNote(text: String, diary: Boolean) = io {
        if (text.isNotBlank()) dao.insertNote(NoteEntity(text = text.trim(), isDiary = diary))
    }

    fun deleteNote(n: NoteEntity) = io { dao.deleteNote(n) }

    // ---------- Главное дело дня ----------
    fun setFocus(title: String) = io {
        if (title.isNotBlank()) dao.upsertFocus(FocusEntity(epochDay = today.value, title = title.trim()))
        summary.value = SummaryBuilder.build(ctx)
    }

    fun addStep(f: FocusEntity, step: String) = io {
        if (step.isNotBlank() && f.stepList.size < 3) {
            dao.upsertFocus(f.copy(steps = (f.stepList + step.trim()).joinToString("\n")))
        }
    }

    fun toggleStep(f: FocusEntity, i: Int) = io { dao.upsertFocus(f.copy(stepsDoneMask = f.stepsDoneMask xor (1 shl i))) }

    fun toggleFocusDone(f: FocusEntity) = io {
        dao.upsertFocus(f.copy(done = !f.done))
        summary.value = SummaryBuilder.build(ctx)
    }

    fun clearFocus() = io {
        dao.deleteFocus(today.value)
        summary.value = SummaryBuilder.build(ctx)
    }

    fun startFocusTimer(title: String) = ReminderReceiver.startFocus(ctx, 0L, title)

    // ---------- Кольца дня ----------
    /** Меняется, когда отмечаем воду/витамины, чтобы экран перерисовался. */
    val dayTick = MutableStateFlow(0)

    fun markDone(type: ReminderType) {
        DayLog(ctx).add(type)
        dayTick.value++
    }

    // ---------- Разговор с Jarvis ----------
    data class ChatLine(val fromUser: Boolean, val text: String, val isError: Boolean = false)

    val chat = MutableStateFlow(ChatStore.load(app))
    /** Текст, который надо положить в поле ввода (из «Изменить» или «Поделиться»). */
    val draft = MutableStateFlow<String?>(null)
    /** Последнее сообщение было голосом: тогда отвечаем вслух. */
    private var lastByVoice = false
    val memory = MutableStateFlow(com.example.jarvis.core.JarvisMemory(app).all())

    fun forget(fact: String) {
        com.example.jarvis.core.JarvisMemory(ctx).remove(fact)
        memory.value = com.example.jarvis.core.JarvisMemory(ctx).all()
    }
    val pendingAction = MutableStateFlow<JarvisAction?>(null)
    val coreState = MutableStateFlow(CoreState.IDLE)
    val partial = MutableStateFlow("")
    val level = MutableStateFlow(0f)
    val hasKey = MutableStateFlow(SecretStore(app).hasGeminiKey())
    /** Запрос «начать слушать» из плитки в шторке или ярлыка на значке. */
    val listenRequest = MutableStateFlow(false)

    private val settings = AppSettings(app)
    val speaker = Speaker(app).also { sp ->
        sp.onSpeakingChanged = { speaking ->
            if (speaking) {
                coreState.value = CoreState.SPEAKING
            } else if (coreState.value == CoreState.SPEAKING) {
                coreState.value = CoreState.IDLE
            }
        }
    }

    private val voice = VoiceListener(
        app,
        onPartial = { partial.value = it },
        onLevel = { level.value = it },
        onResult = { text ->
            partial.value = ""
            level.value = 0f
            coreState.value = CoreState.IDLE
            send(text, byVoice = true)
        },
        onError = { msg ->
            partial.value = ""
            level.value = 0f
            coreState.value = CoreState.IDLE
            if (msg != "Не расслышал.") add(ChatLine(false, msg, isError = true))
        }
    )

    fun saveGeminiKey(key: String) {
        SecretStore(ctx).setGeminiKey(key)
        hasKey.value = SecretStore(ctx).hasGeminiKey()
    }

    private fun add(line: ChatLine) {
        chat.value = (chat.value + line).takeLast(100)
        // Пишем всегда самое свежее состояние и по очереди, чтобы старая копия не затёрла новую
        viewModelScope.launch(Dispatchers.IO) { ChatStore.save(ctx) { chat.value } }
    }

    fun listen() {
        speaker.stop()
        if (!voice.available) {
            add(ChatLine(false, "На телефоне нет службы распознавания речи. Установи приложение Google.", isError = true))
            return
        }
        partial.value = ""
        coreState.value = CoreState.LISTENING
        voice.start()
    }

    fun stopListening() {
        voice.stop()
        partial.value = ""
        level.value = 0f
        coreState.value = CoreState.IDLE
    }

    fun speak(text: String) = speaker.speak(text)

    fun send(text: String, byVoice: Boolean = false) {
        val t = text.trim()
        if (t.isEmpty()) return
        lastByVoice = byVoice
        add(ChatLine(true, t))

        // «Мне скучно», «что поделать»: одно дело без Gemini, кнопки на главном
        if (com.example.ali.todo.TaskPicker.isTrigger(t)) {
            pendingAction.value = null
            viewModelScope.launch {
                val first = withContext(Dispatchers.IO) { com.example.ali.todo.WhatToDo.queue(ctx, emptySet()).firstOrNull() }
                reply(first?.let { "Давайте одно небольшое дело: ${it.title}, около ${it.minutes} минут. Кнопки на главном экране." }
                    ?: "Список дел пуст. Добавьте дела в настройках.")
                com.example.ali.todo.WhatToDo.open.value = true
            }
            return
        }

        // Ответ «да» или «нет» на предложенное действие
        val pending = pendingAction.value
        if (pending != null) {
            when (ReplyParser.yesNo(t)) {
                true -> { confirmAction(); return }
                false -> { cancelAction(); return }
                null -> pendingAction.value = null
            }
        }

        if (!hasKey.value) {
            reply("Чтобы я мог отвечать, вставьте ключ Gemini в настройках (шестерёнка на вкладке «Сегодня»). Это бесплатно.", isError = true)
            return
        }
        coreState.value = CoreState.THINKING
        viewModelScope.launch {
            val history = chat.value.filter { !it.isError }.map { Gemini.Turn(it.fromUser, it.text) }
            val res = withContext(Dispatchers.IO) { JarvisBrain.ask(ctx, history) }
            coreState.value = CoreState.IDLE
            res.onSuccess { r ->
                pendingAction.value = r.action
                reply(r.say)
            }.onFailure { e ->
                reply(e.message ?: "Что-то пошло не так.", isError = true)
            }
        }
    }

    private fun reply(text: String, isError: Boolean = false) {
        add(ChatLine(false, text, isError))
        // На напечатанное отвечаем текстом, на голос голосом
        if (!lastByVoice || !settings.speakReplies) return
        speaker.speak(text) {
            // Режим разговора: после ответа сразу снова слушаем
            if (!isError && settings.conversationMode && coreState.value == CoreState.IDLE) listen()
        }
    }

    fun confirmAction() {
        val a = pendingAction.value ?: return
        pendingAction.value = null
        viewModelScope.launch {
            val msg = withContext(Dispatchers.IO) {
                runCatching { JarvisBrain.execute(ctx, a) }.getOrElse { "Не получилось: ${it.message}" }
            }
            refresh()
            memory.value = com.example.jarvis.core.JarvisMemory(ctx).all()
            add(ChatLine(false, msg))
            if (lastByVoice) speaker.speak(msg)
        }
    }

    fun cancelAction() {
        pendingAction.value = null
        add(ChatLine(false, "Хорошо, отменил."))
        if (lastByVoice) speaker.speak("Хорошо, отменил.")
    }

    fun clearChat() {
        chat.value = emptyList()
        viewModelScope.launch(Dispatchers.IO) { ChatStore.save(ctx) { chat.value } }
        pendingAction.value = null
    }

    override fun onCleared() {
        voice.stop()
        speaker.shutdown()
        super.onCleared()
    }
}

/** Последние 100 сообщений чата лежат в файле на телефоне, чтобы не пропадали. */
internal object ChatStore {
    private fun file(c: android.content.Context) = java.io.File(c.filesDir, "jarvis_chat.json")

    fun load(c: android.content.Context): List<JarvisViewModel.ChatLine> = runCatching {
        val arr = org.json.JSONArray(file(c).readText())
        (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            JarvisViewModel.ChatLine(o.getBoolean("u"), o.getString("t"), o.optBoolean("e", false))
        }
    }.getOrDefault(emptyList())

    /** latest читается внутри блокировки: последняя запись всегда самая свежая. */
    @Synchronized
    fun save(c: android.content.Context, latest: () -> List<JarvisViewModel.ChatLine>) {
        val list = latest()
        runCatching {
            val arr = org.json.JSONArray()
            list.takeLast(100).forEach { arr.put(org.json.JSONObject().put("u", it.fromUser).put("t", it.text).put("e", it.isError)) }
            val tmp = java.io.File(c.filesDir, "jarvis_chat.json.tmp")
            tmp.writeText(arr.toString())
            tmp.renameTo(file(c))
        }
    }
}
