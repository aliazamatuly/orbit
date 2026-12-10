package com.example.study.data

import android.content.Context
import com.example.study.backup.BackupBundle
import com.example.study.backup.BackupManager
import com.example.study.data.local.AppSettingsEntity
import com.example.study.data.local.CourseEntity
import com.example.study.data.local.DeadlineEntity
import com.example.study.data.local.DeadlineSource
import com.example.study.data.local.FocusSessionEntity
import com.example.study.data.local.GradeItemEntity
import com.example.study.data.local.LectureEntity
import com.example.study.data.local.PendingEmailChangeEntity
import com.example.study.data.local.PendingEmailStatus
import com.example.study.data.local.ScheduleItemEntity
import com.example.study.data.local.StudyDao
import com.example.study.data.local.TaskStatus
import com.example.study.data.local.TaskType
import com.example.study.data.local.WeekParity
import com.example.study.domain.AutoImportanceClassifier
import com.example.study.ai.GeminiClient
import com.example.study.ical.IcalImporter
import com.example.study.lectures.LectureAnalyzer
import com.example.study.lectures.LectureProcessWorker
import com.example.study.outlook.GeminiEmailParser
import com.example.study.reminders.ReminderScheduler
import com.example.study.deadlines.DraftDeadline
import com.example.study.schedule.DraftScheduleSlot
import com.example.study.security.EncryptedSecretStore
import com.example.study.util.DateTimeFormatters
import com.example.study.widget.StudyWidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.Locale

class StudyRepository(
    private val context: Context,
    private val dao: StudyDao,
    private val secretStore: EncryptedSecretStore
) {

    val deadlines: Flow<List<DeadlineEntity>> = dao.observeDeadlines()
    val scheduleItems: Flow<List<ScheduleItemEntity>> = dao.observeScheduleItems()
    val pendingEmailChanges: Flow<List<PendingEmailChangeEntity>> = dao.observePendingEmailChanges()
    val lectures: Flow<List<LectureEntity>> = dao.observeLectures()
    val gradeItems: Flow<List<GradeItemEntity>> = dao.observeGradeItems()
    val focusSessions: Flow<List<FocusSessionEntity>> = dao.observeFocusSessions()
    val settings: Flow<AppSettingsEntity> = dao.observeSettings().map {
        it ?: AppSettingsEntity(
            id = 1,
            darkTheme = true,
            currentWeekParity = WeekParity.ODD,
            referenceMondayEpochMs = DateTimeFormatters.mondayEpochMs()
        )
    }

    suspend fun getSettingsOnce(): AppSettingsEntity {
        return dao.getSettingsOnce() ?: AppSettingsEntity(
            id = 1,
            darkTheme = true,
            currentWeekParity = WeekParity.ODD,
            referenceMondayEpochMs = DateTimeFormatters.mondayEpochMs()
        )
    }

    suspend fun getAllDeadlinesOnce(): List<DeadlineEntity> = dao.getAllDeadlinesOnce()

    suspend fun getAllScheduleItemsOnce(): List<ScheduleItemEntity> = dao.getAllScheduleItemsOnce()

    fun getGeminiApiKey(): String = secretStore.getGeminiApiKey()

    private val prefs = context.getSharedPreferences("study_prefs", Context.MODE_PRIVATE)

    /** Понедельник 1-й недели семестра (для перевода «Week N» в дату). */
    fun getSemesterStart(): java.time.LocalDate? {
        val day = prefs.getLong("semester_week1_epoch_day", Long.MIN_VALUE)
        return if (day == Long.MIN_VALUE) null else java.time.LocalDate.ofEpochDay(day)
    }

    fun setSemesterStart(date: java.time.LocalDate) {
        val monday = date.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
        prefs.edit().putLong("semester_week1_epoch_day", monday.toEpochDay()).apply()
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        val cur = getSettingsOnce()
        dao.upsertSettings(cur.copy(darkTheme = enabled))
    }

    suspend fun setCurrentWeekParity(parity: WeekParity) {
        val cur = getSettingsOnce()
        dao.upsertSettings(
            cur.copy(
                currentWeekParity = parity,
                referenceMondayEpochMs = DateTimeFormatters.mondayEpochMs()
            )
        )
    }

    suspend fun setIcalUrl(url: String) {
        val cur = getSettingsOnce()
        dao.upsertSettings(cur.copy(icalUrl = url.trim()))
    }

    suspend fun setGeminiConfig(apiKey: String, modelName: String) {
        secretStore.setGeminiApiKey(apiKey)
        val cur = getSettingsOnce()
        dao.upsertSettings(
            cur.copy(
                geminiModel = modelName.trim().ifEmpty { "gemini-flash-latest" }
            )
        )
    }

    private suspend fun resolveOrCreateCourseId(courseName: String): Long? {
        val cleaned = courseName.trim()
        if (cleaned.isEmpty()) return null
        val existing = dao.findCourseByName(cleaned)
        if (existing != null) return existing.id
        val insertedId = dao.insertCourse(CourseEntity(name = cleaned))
        return if (insertedId > 0) insertedId else dao.findCourseByName(cleaned)?.id
    }

    private suspend fun onDeadlinesChanged() {
        val all = dao.getAllDeadlinesOnce()
        ReminderScheduler.scheduleDeadlinesReminders(context, all)
        StudyWidgetUpdater.refreshAll(context)
    }

    suspend fun addDeadline(
        title: String,
        courseName: String,
        dueAtEpochMs: Long,
        status: TaskStatus,
        importance: Int,
        taskType: TaskType,
        notes: String,
        source: DeadlineSource = DeadlineSource.MANUAL
    ) {
        val normalizedCourse = courseName.trim().ifEmpty { "Общее" }
        val courseId = resolveOrCreateCourseId(normalizedCourse)
        val completedAt = if (status == TaskStatus.DONE) System.currentTimeMillis() else null
        dao.insertDeadline(
            DeadlineEntity(
                title = title.trim(),
                courseName = normalizedCourse,
                courseId = courseId,
                dueAtEpochMs = dueAtEpochMs,
                status = status,
                importance = importance.coerceIn(1, 3),
                taskType = taskType,
                notes = notes.trim(),
                completedAtEpochMs = completedAt,
                source = source
            )
        )
        onDeadlinesChanged()
    }

    suspend fun updateDeadline(deadline: DeadlineEntity) {
        ReminderScheduler.cancelDeadlinesReminders(context, listOf(deadline))
        val normalizedCourse = deadline.courseName.trim().ifEmpty { "Общее" }
        val courseId = resolveOrCreateCourseId(normalizedCourse)
        val completedAt = when (deadline.status) {
            TaskStatus.DONE -> deadline.completedAtEpochMs ?: System.currentTimeMillis()
            else -> null
        }
        dao.updateDeadline(
            deadline.copy(
                title = deadline.title.trim(),
                courseName = normalizedCourse,
                courseId = courseId,
                importance = deadline.importance.coerceIn(1, 3),
                notes = deadline.notes.trim(),
                completedAtEpochMs = completedAt
            )
        )
        onDeadlinesChanged()
    }

    suspend fun setDeadlineStatus(deadline: DeadlineEntity, status: TaskStatus) {
        if (status == TaskStatus.DONE) {
            ReminderScheduler.cancelDeadlinesReminders(context, listOf(deadline))
        }
        val completedAt = if (status == TaskStatus.DONE) System.currentTimeMillis() else null
        dao.updateDeadline(deadline.copy(status = status, completedAtEpochMs = completedAt))
        onDeadlinesChanged()
    }

    /** Сохраняет проверенные черновики из course outline. Пропускает дубликаты (то же название и дата). */
    suspend fun addDraftDeadlines(drafts: List<DraftDeadline>): Int {
        val existing = dao.getAllDeadlinesOnce()
        var saved = 0
        for (d in drafts) {
            val due = d.dueAtEpochMs ?: continue
            val title = d.title.trim()
            if (title.isEmpty()) continue
            val duplicate = existing.any {
                it.title.equals(title, ignoreCase = true) &&
                    kotlin.math.abs(it.dueAtEpochMs - due) < 12L * 3600_000L
            }
            if (duplicate) continue
            val course = d.courseName.trim().ifEmpty { "Общее" }
            val notes = listOf(
                d.weight.takeIf { it.isNotBlank() }?.let { "Вес: $it" },
                d.notes.takeIf { it.isNotBlank() }
            ).filterNotNull().joinToString("\n")
            dao.insertDeadline(
                DeadlineEntity(
                    title = title,
                    courseName = course,
                    courseId = resolveOrCreateCourseId(course),
                    dueAtEpochMs = due,
                    status = TaskStatus.NOT_STARTED,
                    importance = d.importance.coerceIn(1, 3),
                    taskType = d.taskType,
                    notes = notes,
                    source = DeadlineSource.MANUAL
                )
            )
            saved++
        }
        onDeadlinesChanged()
        return saved
    }

    suspend fun deleteDeadline(deadline: DeadlineEntity) {
        ReminderScheduler.cancelDeadlinesReminders(context, listOf(deadline))
        dao.deleteDeadline(deadline)
        onDeadlinesChanged()
    }

    suspend fun addScheduleItem(
        title: String,
        courseName: String,
        dayOfWeek: Int,
        startMinutes: Int,
        endMinutes: Int,
        weekParity: WeekParity?,
        location: String,
        courseCode: String = "",
        teacher: String = "",
        weeks: String = ""
    ) {
        val normalizedCourse = courseName.trim().ifEmpty { "Общее" }
        val courseId = resolveOrCreateCourseId(normalizedCourse)
        val safeStart = startMinutes.coerceIn(0, 23 * 60 + 59)
        val safeEnd = endMinutes.coerceIn(safeStart + 15, 23 * 60 + 59)
        dao.insertScheduleItem(
            ScheduleItemEntity(
                title = title.trim(),
                courseName = normalizedCourse,
                courseId = courseId,
                dayOfWeek = dayOfWeek.coerceIn(1, 7),
                startMinutes = safeStart,
                endMinutes = safeEnd,
                weekParity = weekParity,
                location = location.trim(),
                courseCode = courseCode.trim(),
                teacher = teacher.trim(),
                weeks = weeks.trim()
            )
        )
    }

    suspend fun applyImportedScheduleSlots(slots: List<DraftScheduleSlot>, replaceExisting: Boolean): Int {
        if (replaceExisting) {
            dao.clearScheduleItems()
        }
        var count = 0
        for (slot in slots) {
            val displayCourse = if (slot.courseCode.isNotBlank() && slot.courseCode !in slot.courseName) {
                "${slot.courseCode} ${slot.courseName}".trim()
            } else {
                slot.courseName.ifBlank { slot.courseCode.ifBlank { "Занятие" } }
            }
            val parityOrNull = slot.weekParity
            addScheduleItem(
                title = slot.courseName.ifBlank { displayCourse },
                courseName = displayCourse,
                dayOfWeek = slot.dayOfWeek,
                startMinutes = slot.startMinutes(),
                endMinutes = slot.endMinutes(),
                weekParity = parityOrNull,
                location = slot.room,
                courseCode = slot.courseCode,
                teacher = slot.teacher,
                weeks = slot.weeks
            )
            count++
        }
        return count
    }

    suspend fun updateScheduleItem(item: ScheduleItemEntity) {
        val normalizedCourse = item.courseName.trim().ifEmpty { "Общее" }
        val courseId = resolveOrCreateCourseId(normalizedCourse)
        dao.updateScheduleItem(
            item.copy(
                title = item.title.trim(),
                courseName = normalizedCourse,
                courseId = courseId,
                dayOfWeek = item.dayOfWeek.coerceIn(1, 7),
                location = item.location.trim(),
                courseCode = item.courseCode.trim(),
                teacher = item.teacher.trim(),
                weeks = item.weeks.trim()
            )
        )
    }

    suspend fun deleteScheduleItem(item: ScheduleItemEntity) {
        dao.deleteScheduleItem(item)
    }

    suspend fun ingestOutlookNotificationText(rawText: String, postedAtMs: Long) {
        val cleaned = rawText.trim()
        if (cleaned.isEmpty()) return
        val key = "${cleaned.hashCode()}_${postedAtMs / 60_000L}"
        if (dao.findEmailChangeByKey(key) != null) return

        val settings = getSettingsOnce()
        val apiKey = secretStore.getGeminiApiKey()
        val parsed = if (apiKey.isNotBlank()) {
            GeminiEmailParser.parseEmailText(
                apiKey = apiKey,
                modelName = settings.geminiModel,
                emailText = cleaned
            ).getOrNull()
        } else null

        val matchedDeadline = findMatchingDeadline(
            courseName = parsed?.courseName ?: "",
            title = parsed?.taskTitle ?: cleaned
        )

        dao.insertEmailChange(
            PendingEmailChangeEntity(
                dedupKey = key,
                rawEmailText = cleaned,
                isReschedule = parsed?.isReschedule ?: false,
                detectedCourse = parsed?.courseName ?: "Общее",
                detectedTitle = parsed?.taskTitle ?: cleaned.lines().firstOrNull().orEmpty().take(80),
                detectedNewDateEpochMs = parsed?.newDueAtEpochMs,
                summary = parsed?.summary ?: if (apiKey.isBlank()) {
                    "Сохранено из уведомления Outlook (укажите ключ Gemini API для разбора)"
                } else {
                    "Не удалось разобрать автоматически — проверьте текст письма"
                },
                targetDeadlineId = matchedDeadline?.id,
                status = PendingEmailStatus.PENDING,
                createdAtEpochMs = postedAtMs
            )
        )
    }

    suspend fun analyzePendingEmailNow(item: PendingEmailChangeEntity): Result<String> = withContext(Dispatchers.IO) {
        val settings = getSettingsOnce()
        val apiKey = secretStore.getGeminiApiKey()
        val res = GeminiEmailParser.parseEmailText(
            apiKey = apiKey,
            modelName = settings.geminiModel,
            emailText = item.rawEmailText
        )
        res.map { parsed ->
            val matched = findMatchingDeadline(parsed.courseName, parsed.taskTitle)
            dao.updateEmailChange(
                item.copy(
                    isReschedule = parsed.isReschedule,
                    detectedCourse = parsed.courseName,
                    detectedTitle = parsed.taskTitle,
                    detectedNewDateEpochMs = parsed.newDueAtEpochMs,
                    summary = parsed.summary,
                    targetDeadlineId = matched?.id ?: item.targetDeadlineId
                )
            )
            "Разобрано через Gemini"
        }
    }

    suspend fun applyPendingEmailChange(item: PendingEmailChangeEntity): String {
        val targetId = item.targetDeadlineId
        val existing = if (targetId != null) dao.getDeadlineById(targetId) else null
        val newDueMs = item.detectedNewDateEpochMs

        if (existing != null && newDueMs != null) {
            val updated = existing.copy(
                dueAtEpochMs = newDueMs,
                notes = if (existing.notes.isBlank()) item.summary else "${existing.notes}\nПеренос из Outlook: ${item.summary}",
                source = DeadlineSource.OUTLOOK
            )
            updateDeadline(updated)
            dao.updateEmailChange(item.copy(status = PendingEmailStatus.APPLIED))
            return "Обновлён дедлайн «${existing.title}» на ${DateTimeFormatters.formatDateTime(newDueMs)}"
        }

        val dueForNew = newDueMs ?: (System.currentTimeMillis() + 86_400_000L)
        val title = item.detectedTitle.ifBlank { "Задание из Outlook" }
        val course = item.detectedCourse.ifBlank { "Общее" }
        val classified = AutoImportanceClassifier.classify(
            title = title,
            notes = item.summary,
            dueAtEpochMs = dueForNew
        )
        addDeadline(
            title = title,
            courseName = course,
            dueAtEpochMs = dueForNew,
            status = TaskStatus.NOT_STARTED,
            importance = classified.importance,
            taskType = classified.taskType,
            notes = item.summary,
            source = DeadlineSource.OUTLOOK
        )
        dao.updateEmailChange(item.copy(status = PendingEmailStatus.APPLIED))
        return "Создан дедлайн «$title»"
    }

    suspend fun rejectPendingEmailChange(item: PendingEmailChangeEntity) {
        dao.updateEmailChange(item.copy(status = PendingEmailStatus.REJECTED))
    }

    private suspend fun findMatchingDeadline(courseName: String, title: String): DeadlineEntity? {
        val all = dao.getAllDeadlinesOnce().filter { it.status != TaskStatus.DONE }
        val cleanTitle = title.lowercase(Locale.ROOT).trim()
        val cleanCourse = courseName.lowercase(Locale.ROOT).trim()
        if (cleanTitle.isEmpty()) return null
        return all.firstOrNull { d ->
            val dTitle = d.title.lowercase(Locale.ROOT)
            val dCourse = d.courseName.lowercase(Locale.ROOT)
            (cleanTitle in dTitle || dTitle in cleanTitle) &&
                (cleanCourse.isEmpty() || cleanCourse == "общее" || cleanCourse in dCourse || dCourse in cleanCourse)
        } ?: all.firstOrNull { d ->
            val dTitle = d.title.lowercase(Locale.ROOT)
            cleanTitle.length >= 4 && cleanTitle in dTitle
        }
    }

    suspend fun syncIcalNow(): Result<String> = withContext(Dispatchers.IO) {
        val cur = getSettingsOnce()
        if (cur.icalUrl.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Не указана ссылка iCal"))
        }
        runCatching {
            val raw = IcalImporter.fetchIcalText(cur.icalUrl)
            val events = IcalImporter.parseEvents(raw)
            for (ev in events) {
                val existing = dao.findDeadlineByUid(ev.uid)
                val courseId = resolveOrCreateCourseId(IcalImporter.courseNameFor(ev))
                val entity = IcalImporter.toDeadlineEntity(ev, existing, courseId)
                if (existing == null) {
                    dao.insertDeadline(entity)
                } else {
                    dao.updateDeadline(entity)
                }
            }
            val now = System.currentTimeMillis()
            val msg = "Синхронизировано событий: ${events.size}"
            dao.upsertSettings(cur.copy(lastIcalSyncEpochMs = now, lastSyncMessage = msg))
            onDeadlinesChanged()
            msg
        }.onFailure { err ->
            val curAfter = getSettingsOnce()
            dao.upsertSettings(curAfter.copy(lastSyncMessage = "Ошибка iCal: ${err.message ?: "неизвестно"}"))
        }
    }

    suspend fun exportBackupJson(): String = withContext(Dispatchers.IO) {
        val bundle = BackupBundle(
            settings = dao.getSettingsOnce(),
            deadlines = dao.getAllDeadlinesOnce(),
            scheduleItems = dao.getAllScheduleItemsOnce()
        )
        BackupManager.exportToJson(bundle)
    }

    suspend fun importBackupJson(jsonText: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val bundle = BackupManager.importFromJson(jsonText)
            ReminderScheduler.cancelDeadlinesReminders(context, dao.getAllDeadlinesOnce())
            dao.clearDeadlines()
            dao.clearScheduleItems()
            bundle.deadlines.forEach { d ->
                val cid = resolveOrCreateCourseId(d.courseName)
                dao.insertDeadline(d.copy(id = 0L, courseId = cid))
            }
            bundle.scheduleItems.forEach { s ->
                val cid = resolveOrCreateCourseId(s.courseName)
                dao.insertScheduleItem(s.copy(id = 0L, courseId = cid))
            }
            if (bundle.settings != null) {
                dao.upsertSettings(bundle.settings)
            }
            onDeadlinesChanged()
            "Импортировано дедлайнов: ${bundle.deadlines.size}, занятий: ${bundle.scheduleItems.size}"
        }
    }

    // ---------- Лекции ----------

    suspend fun createLecture(courseName: String, startedAt: Long, audioPath: String): Long {
        val title = "Лекция " + DateTimeFormatters.formatDateTime(startedAt)
        return dao.insertLecture(
            LectureEntity(
                courseName = courseName.trim().ifEmpty { "Без предмета" },
                title = title,
                recordedAtEpochMs = startedAt,
                audioPath = audioPath,
                status = "RECORDING"
            )
        )
    }

    /** Запись остановлена: сохраняем длительность и сразу ставим в очередь на обработку. */
    suspend fun finishLecture(startedAt: Long, durationSec: Long) {
        val lecture = dao.getLectureByStart(startedAt) ?: return
        dao.updateLecture(lecture.copy(durationSec = durationSec, status = "RECORDED"))
        if (secretStore.getGeminiApiKey().isNotBlank()) {
            LectureProcessWorker.enqueue(context, lecture.id)
        }
    }

    fun reprocessLecture(lecture: LectureEntity) {
        LectureProcessWorker.enqueue(context, lecture.id)
    }

    suspend fun renameLecture(lecture: LectureEntity, title: String, courseName: String) {
        dao.updateLecture(lecture.copy(title = title.trim().ifEmpty { lecture.title }, courseName = courseName.trim().ifEmpty { lecture.courseName }))
    }

    suspend fun deleteLecture(lecture: LectureEntity) {
        runCatching { java.io.File(lecture.audioPath).delete() }
        dao.deleteLecture(lecture)
    }

    /** Вызывается из фоновой задачи. true — успешно. */
    suspend fun processLecture(id: Long): Boolean = withContext(Dispatchers.IO) {
        val lecture = dao.getLectureById(id) ?: return@withContext false
        dao.updateLecture(lecture.copy(status = "PROCESSING", errorMessage = ""))
        val settings = getSettingsOnce()
        val result = LectureAnalyzer.analyze(
            apiKey = secretStore.getGeminiApiKey(),
            model = settings.geminiModel,
            audio = java.io.File(lecture.audioPath),
            courseName = lecture.courseName
        )
        val fresh = dao.getLectureById(id) ?: return@withContext false
        result.fold(
            onSuccess = { a ->
                val autoTitle = fresh.title.startsWith("Лекция ") && a.title.isNotBlank()
                dao.updateLecture(
                    fresh.copy(
                        status = "DONE",
                        title = if (autoTitle) a.title else fresh.title,
                        transcript = a.transcript,
                        summary = a.summary,
                        examFocus = a.examFocus,
                        errorMessage = ""
                    )
                )
                true
            },
            onFailure = { err ->
                dao.updateLecture(fresh.copy(status = "ERROR", errorMessage = err.message ?: "Ошибка обработки"))
                false
            }
        )
    }

    // ---------- Калькулятор оценок ----------

    suspend fun saveGradeItem(item: GradeItemEntity) {
        val clean = item.copy(
            courseName = item.courseName.trim().ifEmpty { "Общее" },
            name = item.name.trim().ifEmpty { "Оценка" },
            weightPercent = item.weightPercent.coerceIn(0.0, 100.0),
            scorePercent = item.scorePercent?.coerceIn(0.0, 100.0)
        )
        if (clean.id == 0L) dao.insertGradeItem(clean) else dao.updateGradeItem(clean)
    }

    suspend fun deleteGradeItem(item: GradeItemEntity) = dao.deleteGradeItem(item)

    // ---------- Помидор ----------

    private val _focus = kotlinx.coroutines.flow.MutableStateFlow(loadFocusState())
    val focus: kotlinx.coroutines.flow.StateFlow<FocusState> = _focus

    private fun loadFocusState(): FocusState = FocusState(
        phase = prefs.getString("focus_phase", FocusState.IDLE) ?: FocusState.IDLE,
        endAtEpochMs = prefs.getLong("focus_end", 0L),
        startedAtEpochMs = prefs.getLong("focus_start", 0L),
        courseName = prefs.getString("focus_course", "") ?: "",
        sessionId = prefs.getLong("focus_session", 0L),
        focusMinutes = prefs.getInt("focus_len", 25),
        breakMinutes = prefs.getInt("break_len", 5)
    )

    private fun saveFocusState(st: FocusState) {
        prefs.edit()
            .putString("focus_phase", st.phase)
            .putLong("focus_end", st.endAtEpochMs)
            .putLong("focus_start", st.startedAtEpochMs)
            .putString("focus_course", st.courseName)
            .putLong("focus_session", st.sessionId)
            .putInt("focus_len", st.focusMinutes)
            .putInt("break_len", st.breakMinutes)
            .apply()
        _focus.value = st
    }

    suspend fun startFocus(courseName: String, focusMinutes: Int, breakMinutes: Int) {
        val now = System.currentTimeMillis()
        val course = courseName.trim().ifEmpty { "Без предмета" }
        val id = dao.insertFocusSession(FocusSessionEntity(courseName = course, startedAtEpochMs = now, minutes = focusMinutes))
        val end = now + focusMinutes * 60_000L
        saveFocusState(FocusState(FocusState.FOCUS, end, now, course, id, focusMinutes, breakMinutes))
        ReminderScheduler.cancelOneShot(context, FOCUS_ALARM)
        ReminderScheduler.scheduleOneShot(context, FOCUS_ALARM, end, "Фокус-блок закончен", "$course: $focusMinutes мин. Отдохни $breakMinutes мин.")
    }

    fun startBreak() {
        val st = _focus.value
        val now = System.currentTimeMillis()
        val end = now + st.breakMinutes * 60_000L
        saveFocusState(st.copy(phase = FocusState.BREAK, endAtEpochMs = end, startedAtEpochMs = now))
        ReminderScheduler.cancelOneShot(context, FOCUS_ALARM)
        ReminderScheduler.scheduleOneShot(context, FOCUS_ALARM, end, "Перерыв окончен", "Можно начинать следующий помидор")
    }

    /** Остановка. Если фокус прерван раньше — записываем фактические минуты. */
    suspend fun stopFocus() {
        val st = _focus.value
        if (st.phase == FocusState.FOCUS && st.sessionId != 0L) {
            val now = System.currentTimeMillis()
            if (now < st.endAtEpochMs) {
                val actual = ((now - st.startedAtEpochMs) / 60_000L).toInt()
                val session = dao.getFocusSession(st.sessionId)
                if (session != null) dao.updateFocusSession(session.copy(minutes = actual.coerceAtLeast(0)))
            }
        }
        ReminderScheduler.cancelOneShot(context, FOCUS_ALARM)
        saveFocusState(st.copy(phase = FocusState.IDLE, endAtEpochMs = 0L, sessionId = 0L))
    }

    // ---------- Сводка к экзамену ----------

    fun getExamSummary(courseName: String): String =
        prefs.getString("exam_summary_" + courseName.trim().lowercase(Locale.ROOT), "") ?: ""

    suspend fun generateExamSummary(courseName: String): Result<String> = withContext(Dispatchers.IO) {
        val course = courseName.trim()
        val key = course.lowercase(Locale.ROOT)
        fun matches(other: String): Boolean {
            val o = other.trim().lowercase(Locale.ROOT)
            return o == key || (key.length >= 4 && (o.contains(key) || key.contains(o) && o.length >= 4))
        }
        val lectures = dao.observeLecturesOnce().filter { matches(it.courseName) && it.status == "DONE" }
            .sortedBy { it.recordedAtEpochMs }
        val deadlines = dao.getAllDeadlinesOnce().filter { matches(it.courseName) }
        val grades = dao.getGradeItemsOnce().filter { matches(it.courseName) }
        if (lectures.isEmpty() && deadlines.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("По предмету «$course» пока нет ни лекций, ни дедлайнов. Запиши лекцию или импортируй outline."))
        }
        val material = buildString {
            append("ПРЕДМЕТ: ").append(course).append("\n\n")
            if (deadlines.isNotEmpty()) {
                append("ДЕДЛАЙНЫ И ЭКЗАМЕНЫ:\n")
                deadlines.sortedBy { it.dueAtEpochMs }.forEach {
                    append("- ").append(it.title).append(" — ").append(DateTimeFormatters.formatDateTime(it.dueAtEpochMs))
                        .append(" (").append(it.status.labelRu).append(")")
                    if (it.notes.isNotBlank()) append(" · ").append(it.notes.take(200))
                    append("\n")
                }
                append("\n")
            }
            if (grades.isNotEmpty()) {
                append("ОЦЕНКИ:\n")
                grades.forEach {
                    append("- ").append(it.name).append(": вес ").append(it.weightPercent).append("%, результат ")
                        .append(it.scorePercent?.let { s -> "$s%" } ?: "ещё нет").append("\n")
                }
                append("\n")
            }
            lectures.forEachIndexed { idx, l ->
                append("ЛЕКЦИЯ ").append(idx + 1).append(" (").append(DateTimeFormatters.formatDate(l.recordedAtEpochMs)).append("): ")
                    .append(l.title).append("\nКонспект:\n").append(l.summary.take(6000))
                    .append("\nАкценты преподавателя:\n").append(l.examFocus.take(4000)).append("\n\n")
            }
        }
        val prompt = """
            Ты — репетитор, который готовит студента к экзамену. Ниже все материалы по одному предмету.
            Напиши на РУССКОМ (термины в оригинале в скобках) план подготовки, простым языком, без воды:

            1. 🎯 ГЛАВНОЕ К ЭКЗАМЕНУ — темы, которые почти наверняка будут (с объяснением, почему: акценты лектора, повторы, вес в оценке).
            2. 📚 ЧТО УЧИТЬ И В КАКОМ ПОРЯДКЕ — пронумерованный список тем от самых важных, у каждой 1–2 строки «что именно уметь».
            3. ❓ ВЕРОЯТНЫЕ ВОПРОСЫ — 10–15 вопросов в стиле экзамена.
            4. 🗓 ПЛАН ПО ДНЯМ — если есть даты экзаменов/мидтермов, распредели темы по дням до них (сегодня ${java.time.LocalDate.now()}).
            5. ⚠️ ЧЕГО, СКОРЕЕ ВСЕГО, НЕ БУДЕТ — что можно пропустить, если мало времени.

            Не используй markdown-таблицы. Каждый пункт с новой строки.

            МАТЕРИАЛЫ:
            $material
        """.trimIndent()
        val settings = getSettingsOnce()
        GeminiClient.generate(
            apiKey = secretStore.getGeminiApiKey(),
            modelName = settings.geminiModel,
            parts = listOf(GeminiClient.textPart(prompt)),
            jsonResponse = false,
            readTimeoutMs = 300_000
        ).onSuccess { text ->
            prefs.edit().putString("exam_summary_$key", text).apply()
        }
    }

    companion object {
        private const val FOCUS_ALARM = 990_001
    }
}

data class FocusState(
    val phase: String = IDLE,
    val endAtEpochMs: Long = 0L,
    val startedAtEpochMs: Long = 0L,
    val courseName: String = "",
    val sessionId: Long = 0L,
    val focusMinutes: Int = 25,
    val breakMinutes: Int = 5
) {
    companion object {
        const val IDLE = "IDLE"
        const val FOCUS = "FOCUS"
        const val BREAK = "BREAK"
    }
}
