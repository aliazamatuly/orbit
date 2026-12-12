package com.example.study.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.study.data.StudyRepository
import com.example.study.data.local.AppSettingsEntity
import com.example.study.data.FocusState
import com.example.study.data.local.DeadlineEntity
import com.example.study.data.local.FocusSessionEntity
import com.example.study.data.local.GradeItemEntity
import com.example.study.data.local.LectureEntity
import com.example.study.lectures.LectureRecording
import com.example.study.lectures.RecordingState
import com.example.study.data.local.PendingEmailChangeEntity
import com.example.study.data.local.ScheduleItemEntity
import com.example.study.data.local.TaskStatus
import com.example.study.data.local.TaskType
import com.example.study.data.local.WeekParity
import com.example.study.deadlines.DeadlineDocImporter
import com.example.study.deadlines.DraftDeadline
import com.example.study.deadlines.PreparedDocument
import com.example.study.schedule.DraftScheduleSlot
import com.example.study.schedule.ScheduleImageImporter
import com.example.study.util.DateTimeFormatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class ExamSummaryState(
    val courseName: String = "",
    val text: String = "",
    val loading: Boolean = false,
    val error: String = ""
)

data class ToolsState(
    val gradeItems: List<GradeItemEntity> = emptyList(),
    val focusSessions: List<FocusSessionEntity> = emptyList(),
    val focus: FocusState = FocusState(),
    val exam: ExamSummaryState = ExamSummaryState()
)

data class OutlineImportState(
    val visible: Boolean = false,
    val document: PreparedDocument? = null,
    val drafts: List<DraftDeadline> = emptyList(),
    val error: String = "",
    val courseHint: String = "",
    val semesterStart: java.time.LocalDate? = null
)

enum class StudyTab(val labelRu: String) {
    TODAY("Сегодня"),
    DEADLINES("Дедлайны"),
    SCHEDULE("Расписание"),
    LECTURES("Лекции"),
    SETTINGS("Ещё")
}

data class StudyUiState(
    val settings: AppSettingsEntity = AppSettingsEntity(),
    val geminiApiKey: String = "",
    val deadlines: List<DeadlineEntity> = emptyList(),
    val scheduleItems: List<ScheduleItemEntity> = emptyList(),
    val pendingEmails: List<PendingEmailChangeEntity> = emptyList(),
    val nowEpochMs: Long = System.currentTimeMillis(),
    val isSyncing: Boolean = false,
    val statusBanner: String = "",
    val showScheduleImport: Boolean = false,
    val scheduleImageBase64: String? = null,
    val draftScheduleSlots: List<DraftScheduleSlot> = emptyList(),
    val scheduleImportError: String = "",
    val outline: OutlineImportState = OutlineImportState(),
    val lectures: List<LectureEntity> = emptyList(),
    val recording: RecordingState = RecordingState(),
    val tools: ToolsState = ToolsState()
) {
    private val zone: ZoneId = ZoneId.systemDefault()
    private val todayDate: LocalDate = Instant.ofEpochMilli(nowEpochMs).atZone(zone).toLocalDate()

    val todayDayOfWeek: Int = todayDate.dayOfWeek.value

    val activeWeekParity: WeekParity = DateTimeFormatters.weekParityForDate(
        targetDate = todayDate,
        configuredCurrentWeekParity = settings.currentWeekParity,
        referenceMondayEpochMs = settings.referenceMondayEpochMs,
        nowEpochMs = nowEpochMs
    )

    /** Срок уже прошёл, а не сдано. Самые свежие сверху. */
    val overdueDeadlines: List<DeadlineEntity>
        get() = deadlines
            .filter { d -> d.status != TaskStatus.DONE && d.dueAtEpochMs < nowEpochMs }
            .sortedByDescending { it.dueAtEpochMs }

    /** Срок в ближайшие 48 часов (просроченные сюда не входят). */
    val urgentDeadlines: List<DeadlineEntity>
        get() {
            val horizon48h = nowEpochMs + 48L * 3600_000L
            return deadlines
                .filter { d -> d.status != TaskStatus.DONE && d.dueAtEpochMs in nowEpochMs..horizon48h }
                .sortedWith(compareBy<DeadlineEntity> { it.dueAtEpochMs }.thenByDescending { it.importance })
        }

    val upcomingDeadlines: List<DeadlineEntity>
        get() {
            val horizon48h = nowEpochMs + 48L * 3600_000L
            return deadlines
                .filter { d -> d.status != TaskStatus.DONE && d.dueAtEpochMs > horizon48h }
                .sortedWith(compareByDescending<DeadlineEntity> { it.importance }.thenBy { it.dueAtEpochMs })
        }

    val doneTodayDeadlines: List<DeadlineEntity>
        get() = deadlines.filter { d ->
            d.status == TaskStatus.DONE && DateTimeFormatters.isSameDay(d.completedAtEpochMs, todayDate)
        }

    val todaySchedule: List<ScheduleItemEntity>
        get() = scheduleItems.filter { item ->
            item.dayOfWeek == todayDayOfWeek &&
                (item.weekParity == null || item.weekParity == activeWeekParity)
        }
}

class StudyViewModel(private val repository: StudyRepository) : ViewModel() {

    private val tickerFlow = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(30_000L)
        }
    }

    private val syncFlag = MutableStateFlow(false)
    private val bannerMessage = MutableStateFlow("")
    private val showScheduleImport = MutableStateFlow(false)
    private val scheduleImageBase64 = MutableStateFlow<String?>(null)
    private val draftScheduleSlots = MutableStateFlow<List<DraftScheduleSlot>>(emptyList())
    private val scheduleImportError = MutableStateFlow("")
    private val examState = MutableStateFlow(ExamSummaryState())

    private val toolsFlow = combine(
        repository.gradeItems,
        repository.focusSessions,
        repository.focus,
        examState
    ) { grades, sessions, focus, exam -> ToolsState(grades, sessions, focus, exam) }

    private val outlineState = MutableStateFlow(OutlineImportState(semesterStart = repository.getSemesterStart()))

    private data class LocalUi(
        val banner: String,
        val showImport: Boolean,
        val imageBase64: String?,
        val drafts: List<DraftScheduleSlot>,
        val importError: String
    )

    private val localUiFlow = combine(
        bannerMessage,
        showScheduleImport,
        scheduleImageBase64,
        draftScheduleSlots,
        scheduleImportError
    ) { banner, showImport, image, drafts, error ->
        LocalUi(banner, showImport, image, drafts, error)
    }

    @Suppress("UNCHECKED_CAST")
    val uiState: StateFlow<StudyUiState> = combine(
        repository.settings,
        repository.deadlines,
        repository.scheduleItems,
        repository.pendingEmailChanges,
        tickerFlow,
        syncFlag,
        localUiFlow,
        outlineState,
        repository.lectures,
        LectureRecording.state,
        toolsFlow
    ) { values ->
        val settings = values[0] as AppSettingsEntity
        val deadlines = values[1] as List<DeadlineEntity>
        val scheduleItems = values[2] as List<ScheduleItemEntity>
        val pendingEmails = values[3] as List<PendingEmailChangeEntity>
        val nowMs = values[4] as Long
        val syncing = values[5] as Boolean
        val local = values[6] as LocalUi
        val outline = values[7] as OutlineImportState
        val lectures = values[8] as List<LectureEntity>
        val recording = values[9] as RecordingState
        val tools = values[10] as ToolsState
        StudyUiState(
            settings = settings,
            geminiApiKey = repository.getGeminiApiKey(),
            deadlines = deadlines,
            scheduleItems = scheduleItems,
            pendingEmails = pendingEmails,
            nowEpochMs = nowMs,
            isSyncing = syncing,
            statusBanner = local.banner,
            showScheduleImport = local.showImport,
            scheduleImageBase64 = local.imageBase64,
            draftScheduleSlots = local.drafts,
            scheduleImportError = local.importError,
            outline = outline,
            lectures = lectures,
            recording = recording,
            tools = tools
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = StudyUiState()
    )

    // ---------- Лекции ----------

    fun startLectureRecording(context: Context, courseName: String) {
        LectureRecording.start(context.applicationContext, courseName)
    }

    fun stopLectureRecording(context: Context) {
        LectureRecording.stop(context.applicationContext)
        bannerMessage.value = if (repository.getGeminiApiKey().isBlank()) {
            "Запись сохранена. Добавь ключ Gemini в Настройках, чтобы получить конспект."
        } else {
            "Запись сохранена. Gemini делает конспект — это займёт несколько минут."
        }
    }

    fun reprocessLecture(lecture: LectureEntity) {
        if (repository.getGeminiApiKey().isBlank()) {
            bannerMessage.value = "Сначала добавь ключ Gemini в Настройках"
            return
        }
        repository.reprocessLecture(lecture)
        bannerMessage.value = "Отправлено в Gemini. Конспект появится через несколько минут."
    }

    fun renameLecture(lecture: LectureEntity, title: String, course: String) {
        viewModelScope.launch { repository.renameLecture(lecture, title, course) }
    }

    fun deleteLecture(lecture: LectureEntity) {
        viewModelScope.launch { repository.deleteLecture(lecture) }
    }

    // ---------- Оценки ----------

    fun saveGradeItem(item: GradeItemEntity) {
        viewModelScope.launch { repository.saveGradeItem(item) }
    }

    fun deleteGradeItem(item: GradeItemEntity) {
        viewModelScope.launch { repository.deleteGradeItem(item) }
    }

    // ---------- Помидор ----------

    fun startFocus(course: String, focusMin: Int, breakMin: Int) {
        viewModelScope.launch { repository.startFocus(course, focusMin, breakMin) }
    }

    fun startBreak() = repository.startBreak()

    fun stopFocus() {
        viewModelScope.launch { repository.stopFocus() }
    }

    // ---------- Сводка к экзамену ----------

    fun selectExamCourse(course: String) {
        examState.value = ExamSummaryState(courseName = course, text = repository.getExamSummary(course))
    }

    fun generateExamSummary() {
        val course = examState.value.courseName
        if (course.isBlank()) return
        if (repository.getGeminiApiKey().isBlank()) {
            examState.value = examState.value.copy(error = "Сначала добавь ключ Gemini в Настройках")
            return
        }
        viewModelScope.launch {
            examState.value = examState.value.copy(loading = true, error = "")
            val res = repository.generateExamSummary(course)
            examState.value = res.fold(
                onSuccess = { examState.value.copy(loading = false, text = it) },
                onFailure = { examState.value.copy(loading = false, error = it.message ?: "Ошибка Gemini") }
            )
        }
    }

    fun clearBanner() {
        bannerMessage.value = ""
    }

    fun openScheduleImport() {
        outlineState.value = outlineState.value.copy(visible = false)
        scheduleImportError.value = ""
        showScheduleImport.value = true
    }

    fun closeScheduleImport() {
        showScheduleImport.value = false
        scheduleImportError.value = ""
    }

    fun onScheduleImageSelected(context: Context, uri: Uri) {
        viewModelScope.launch {
            scheduleImportError.value = ""
            val res = withContext(Dispatchers.IO) {
                ScheduleImageImporter.loadAndResizeBase64Jpeg(context.applicationContext, uri, 1600)
            }
            res.fold(
                onSuccess = { b64 ->
                    scheduleImageBase64.value = b64
                    draftScheduleSlots.value = emptyList()
                },
                onFailure = { err ->
                    scheduleImportError.value = err.message ?: "Ошибка обработки изображения"
                }
            )
        }
    }

    fun analyzeScheduleImage() {
        val b64 = scheduleImageBase64.value ?: return
        viewModelScope.launch {
            syncFlag.value = true
            scheduleImportError.value = ""
            val settings = repository.getSettingsOnce()
            val apiKey = repository.getGeminiApiKey()
            val res = withContext(Dispatchers.IO) {
                ScheduleImageImporter.parseScheduleFromImageBase64(
                    apiKey = apiKey,
                    modelName = settings.geminiModel,
                    base64Jpeg = b64
                )
            }
            syncFlag.value = false
            res.fold(
                onSuccess = { parsedSlots ->
                    draftScheduleSlots.value = parsedSlots
                    if (parsedSlots.isEmpty()) {
                        scheduleImportError.value = "На изображении не найдено пар. Проверьте скриншот или измените вручную."
                    }
                },
                onFailure = { err ->
                    scheduleImportError.value = err.message ?: "Ошибка распознавания через Gemini"
                }
            )
        }
    }

    // ---------- Импорт дедлайнов из course outline ----------

    fun openOutlineImport() {
        showScheduleImport.value = false
        outlineState.value = outlineState.value.copy(visible = true, error = "")
    }

    fun closeOutlineImport() {
        outlineState.value = outlineState.value.copy(visible = false, error = "")
    }

    fun setOutlineCourseHint(text: String) {
        outlineState.value = outlineState.value.copy(courseHint = text)
    }

    fun setSemesterStart(date: java.time.LocalDate) {
        repository.setSemesterStart(date)
        val monday = repository.getSemesterStart() ?: date
        val st = outlineState.value
        // Пересчитать черновики, у которых была только неделя
        val updated = st.drafts.map { d ->
            if (d.week != null && (d.dueAtEpochMs == null || d.uncertain)) {
                d.copy(dueAtEpochMs = DeadlineDocImporter.dateFromWeek(d.week, monday))
            } else d
        }
        outlineState.value = st.copy(semesterStart = monday, drafts = updated)
    }

    fun onOutlineFileSelected(context: Context, uri: Uri) {
        viewModelScope.launch {
            outlineState.value = outlineState.value.copy(error = "")
            val res = withContext(Dispatchers.IO) {
                DeadlineDocImporter.prepareDocument(context.applicationContext, uri)
            }
            res.fold(
                onSuccess = { doc -> outlineState.value = outlineState.value.copy(document = doc, drafts = emptyList()) },
                onFailure = { err -> outlineState.value = outlineState.value.copy(error = err.message ?: "Не удалось открыть файл") }
            )
        }
    }

    fun analyzeOutline() {
        val st = outlineState.value
        val doc = st.document ?: return
        viewModelScope.launch {
            syncFlag.value = true
            outlineState.value = st.copy(error = "")
            val settings = repository.getSettingsOnce()
            val apiKey = repository.getGeminiApiKey()
            val res = withContext(Dispatchers.IO) {
                DeadlineDocImporter.parseDeadlines(
                    apiKey = apiKey,
                    modelName = settings.geminiModel,
                    document = doc,
                    courseHint = st.courseHint,
                    semesterWeek1Monday = st.semesterStart
                )
            }
            syncFlag.value = false
            res.fold(
                onSuccess = { list ->
                    outlineState.value = outlineState.value.copy(
                        drafts = list,
                        error = if (list.isEmpty()) "Gemini не нашёл дат на этом файле. Попробуй другую страницу outline." else ""
                    )
                },
                onFailure = { err ->
                    outlineState.value = outlineState.value.copy(error = err.message ?: "Ошибка распознавания")
                }
            )
        }
    }

    fun updateOutlineDraft(updated: DraftDeadline) {
        val st = outlineState.value
        outlineState.value = st.copy(drafts = st.drafts.map { if (it.tempId == updated.tempId) updated else it })
    }

    fun removeOutlineDraft(tempId: Int) {
        val st = outlineState.value
        outlineState.value = st.copy(drafts = st.drafts.filterNot { it.tempId == tempId })
    }

    fun saveOutlineDrafts() {
        val drafts = outlineState.value.drafts
        if (drafts.isEmpty()) return
        viewModelScope.launch {
            val saved = repository.addDraftDeadlines(drafts)
            outlineState.value = outlineState.value.copy(visible = false, drafts = emptyList(), document = null)
            bannerMessage.value = "Добавлено дедлайнов из outline: $saved"
        }
    }

    fun updateDraftSlot(updated: DraftScheduleSlot) {
        draftScheduleSlots.value = draftScheduleSlots.value.map {
            if (it.tempId == updated.tempId) updated else it
        }
    }

    fun removeDraftSlot(tempId: Int) {
        draftScheduleSlots.value = draftScheduleSlots.value.filterNot { it.tempId == tempId }
    }

    fun applyDraftScheduleSlots(replaceAll: Boolean) {
        val currentDrafts = draftScheduleSlots.value
        if (currentDrafts.isEmpty()) return
        viewModelScope.launch {
            val savedCount = repository.applyImportedScheduleSlots(currentDrafts, replaceAll)
            draftScheduleSlots.value = emptyList()
            scheduleImageBase64.value = null
            showScheduleImport.value = false
            bannerMessage.value = if (replaceAll) {
                "Расписание заменено. Сохранено пар: $savedCount"
            } else {
                "Добавлено пар в расписание: $savedCount"
            }
        }
    }

    fun setDarkTheme(enabled: Boolean) {
        viewModelScope.launch { repository.setDarkTheme(enabled) }
    }

    fun setCurrentWeekParity(parity: WeekParity) {
        viewModelScope.launch { repository.setCurrentWeekParity(parity) }
    }

    fun saveIcalUrl(url: String) {
        viewModelScope.launch {
            repository.setIcalUrl(url)
            bannerMessage.value = "Ссылка iCal сохранена"
        }
    }

    fun saveGeminiConfig(apiKey: String, modelName: String) {
        viewModelScope.launch {
            repository.setGeminiConfig(apiKey, modelName)
            bannerMessage.value = "Настройки Gemini сохранены (ключ в защищённом хранилище)"
        }
    }

    fun syncIcalNow() {
        viewModelScope.launch {
            syncFlag.value = true
            val res = repository.syncIcalNow()
            syncFlag.value = false
            bannerMessage.value = res.fold(onSuccess = { it }, onFailure = { it.message ?: "Ошибка синхронизации" })
        }
    }

    fun addDeadline(
        title: String,
        courseName: String,
        dueAtEpochMs: Long,
        status: TaskStatus,
        importance: Int,
        taskType: TaskType,
        notes: String
    ) {
        if (title.isBlank()) return
        viewModelScope.launch {
            repository.addDeadline(title, courseName, dueAtEpochMs, status, importance, taskType, notes)
        }
    }

    fun updateDeadline(deadline: DeadlineEntity) {
        if (deadline.title.isBlank()) return
        viewModelScope.launch { repository.updateDeadline(deadline) }
    }

    fun setDeadlineStatus(deadline: DeadlineEntity, status: TaskStatus) {
        viewModelScope.launch { repository.setDeadlineStatus(deadline, status) }
    }

    fun deleteDeadline(deadline: DeadlineEntity) {
        viewModelScope.launch { repository.deleteDeadline(deadline) }
    }

    fun addScheduleItem(
        title: String,
        courseName: String,
        dayOfWeek: Int,
        startMinutes: Int,
        endMinutes: Int,
        weekParity: WeekParity?,
        location: String
    ) {
        if (title.isBlank()) return
        viewModelScope.launch {
            repository.addScheduleItem(title, courseName, dayOfWeek, startMinutes, endMinutes, weekParity, location)
        }
    }

    fun updateScheduleItem(item: ScheduleItemEntity) {
        if (item.title.isBlank()) return
        viewModelScope.launch { repository.updateScheduleItem(item) }
    }

    fun deleteScheduleItem(item: ScheduleItemEntity) {
        viewModelScope.launch { repository.deleteScheduleItem(item) }
    }

    fun analyzePendingEmail(item: PendingEmailChangeEntity) {
        viewModelScope.launch {
            syncFlag.value = true
            val res = repository.analyzePendingEmailNow(item)
            syncFlag.value = false
            bannerMessage.value = res.fold(onSuccess = { it }, onFailure = { it.message ?: "Ошибка Gemini" })
        }
    }

    fun applyPendingEmail(item: PendingEmailChangeEntity) {
        viewModelScope.launch {
            bannerMessage.value = repository.applyPendingEmailChange(item)
        }
    }

    fun rejectPendingEmail(item: PendingEmailChangeEntity) {
        viewModelScope.launch {
            repository.rejectPendingEmailChange(item)
            bannerMessage.value = "Предложение отклонено"
        }
    }

    suspend fun exportBackupJson(): String = repository.exportBackupJson()

    fun importBackupJson(jsonText: String) {
        viewModelScope.launch {
            val res = repository.importBackupJson(jsonText)
            bannerMessage.value = res.fold(onSuccess = { it }, onFailure = { "Ошибка импорта JSON: ${it.message}" })
        }
    }

    class Factory(private val repository: StudyRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(StudyViewModel::class.java)) {
                return StudyViewModel(repository) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class")
        }
    }
}
