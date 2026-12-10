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

    fun refresh() {
        today.value = LocalDate.now().toEpochDay()
        io {
            hub.value = runCatching { com.example.ali.hub.Hub.snapshot(ctx) }.getOrNull()
            summary.value = SummaryBuilder.build(ctx)
            hasKey.value = SecretStore(ctx).hasGeminiKey()
        }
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

    val chat = MutableStateFlow<List<ChatLine>>(emptyList())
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
            send(text)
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
        chat.value = (chat.value + line).takeLast(60)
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

    fun send(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        add(ChatLine(true, t))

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
            add(ChatLine(false, msg))
            speaker.speak(msg)
        }
    }

    fun cancelAction() {
        pendingAction.value = null
        add(ChatLine(false, "Хорошо, отменил."))
        speaker.speak("Хорошо, отменил.")
    }

    fun clearChat() {
        chat.value = emptyList()
        pendingAction.value = null
    }

    override fun onCleared() {
        voice.stop()
        speaker.shutdown()
        super.onCleared()
    }
}
