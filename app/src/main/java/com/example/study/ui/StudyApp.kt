package com.example.study.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import com.example.ali.ui.AliSubTabs
import com.example.ali.ui.SubTab
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import com.example.study.data.local.DeadlineEntity
import com.example.study.data.local.ScheduleItemEntity
import com.example.study.data.local.TaskStatus
import com.example.study.data.local.TaskType
import com.example.study.ui.screens.DeadlineImportScreen
import com.example.study.ui.screens.ExamPrepScreen
import com.example.study.ui.screens.FocusScreen
import com.example.study.ui.screens.GradesScreen
import com.example.study.ui.screens.DeadlinesScreen
import com.example.study.ui.screens.LecturesScreen
import com.example.study.ui.screens.MailChangesScreen
import com.example.study.ui.screens.ScheduleImportScreen
import com.example.study.ui.screens.ScheduleScreen
import com.example.study.ui.screens.SettingsScreen
import com.example.study.ui.screens.TodayScreen
import com.example.study.ui.theme.StudyTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudyApp(viewModel: StudyViewModel) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsState()
    var currentTab by rememberSaveable { mutableStateOf(StudyTab.TODAY) }
    var editingDeadline by remember { mutableStateOf<DeadlineEntity?>(null) }
    var editingSchedule by remember { mutableStateOf<ScheduleItemEntity?>(null) }
    val snackbar = remember { SnackbarHostState() }
    var showMail by rememberSaveable { mutableStateOf(false) }
    var tool by rememberSaveable { mutableStateOf<String?>(null) }

    val inSubScreen = state.showScheduleImport || state.outline.visible || showMail || tool != null

    val courseOptions = (state.scheduleItems.map { it.courseName } +
        state.deadlines.map { it.courseName } +
        state.lectures.map { it.courseName })
        .map { it.trim() }
        .filter { it.isNotEmpty() && it != "Общее" && it != "Без предмета" && it != "Moodle" }
        .distinct()
        .sorted()

    LaunchedEffect(state.statusBanner) {
        if (state.statusBanner.isNotBlank()) {
            snackbar.showSnackbar(state.statusBanner)
            viewModel.clearBanner()
        }
    }

    BackHandler(enabled = inSubScreen) {
        viewModel.closeScheduleImport()
        viewModel.closeOutlineImport()
        showMail = false
        tool = null
    }

    fun newDeadline() = DeadlineEntity(
        title = "",
        courseName = "",
        dueAtEpochMs = System.currentTimeMillis() + 86_400_000L,
        status = TaskStatus.NOT_STARTED,
        importance = 2,
        taskType = TaskType.LAB,
        notes = ""
    )

    StudyTheme(darkTheme = state.settings.darkTheme) {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                if (inSubScreen) {
                    val titleText = when {
                        state.showScheduleImport -> "Импорт расписания"
                        state.outline.visible -> "Импорт из outline"
                        showMail -> "Письма Outlook"
                        tool == "focus" -> "Фокус"
                        tool == "grades" -> "Оценки"
                        tool == "exam" -> "Подготовка к экзамену"
                        else -> currentTab.labelRu
                    }
                    TopAppBar(
                        title = { Text(titleText, fontWeight = FontWeight.Bold) },
                        navigationIcon = {
                            IconButton(onClick = {
                                viewModel.closeScheduleImport()
                                viewModel.closeOutlineImport()
                                showMail = false
                                tool = null
                            }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = Color.Transparent
                        )
                    )
                } else {
                    AliSubTabs(
                        tabs = StudyTab.entries.map { tab ->
                            val icon: ImageVector = when (tab) {
                                StudyTab.TODAY -> Icons.Filled.Home
                                StudyTab.DEADLINES -> Icons.AutoMirrored.Filled.FormatListBulleted
                                StudyTab.SCHEDULE -> Icons.Filled.CalendarMonth
                                StudyTab.LECTURES -> Icons.Filled.Mic
                                StudyTab.SETTINGS -> Icons.Filled.Settings
                            }
                            SubTab(tab, tab.labelRu, icon)
                        },
                        selected = currentTab,
                        onSelect = { currentTab = it }
                    )
                }
            },
            floatingActionButton = {
                if (!inSubScreen) {
                    when (currentTab) {
                        StudyTab.TODAY, StudyTab.DEADLINES -> ExtendedFloatingActionButton(
                            onClick = {
                                currentTab = StudyTab.DEADLINES
                                editingDeadline = newDeadline()
                            },
                            icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                            text = { Text("Дедлайн") },
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )

                        StudyTab.SCHEDULE -> ExtendedFloatingActionButton(
                            onClick = {
                                editingSchedule = ScheduleItemEntity(
                                    title = "",
                                    courseName = "",
                                    dayOfWeek = state.todayDayOfWeek,
                                    startMinutes = 9 * 60,
                                    endMinutes = 10 * 60 + 30,
                                    weekParity = null,
                                    location = ""
                                )
                            },
                            icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                            text = { Text("Пара") },
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )

                        StudyTab.LECTURES, StudyTab.SETTINGS -> Unit
                    }
                }
            }
        ) { innerPadding ->
            val mod = Modifier.padding(innerPadding)
            when {
                state.outline.visible -> DeadlineImportScreen(
                    document = state.outline.document,
                    drafts = state.outline.drafts,
                    isAnalyzing = state.isSyncing,
                    errorMessage = state.outline.error,
                    courseHint = state.outline.courseHint,
                    semesterStart = state.outline.semesterStart,
                    onCourseHintChange = viewModel::setOutlineCourseHint,
                    onSemesterStartChange = viewModel::setSemesterStart,
                    onFileSelected = { uri -> viewModel.onOutlineFileSelected(context, uri) },
                    onAnalyze = viewModel::analyzeOutline,
                    onUpdateDraft = viewModel::updateOutlineDraft,
                    onRemoveDraft = viewModel::removeOutlineDraft,
                    onSaveDrafts = {
                        viewModel.saveOutlineDrafts()
                        currentTab = StudyTab.DEADLINES
                    },
                    onBack = viewModel::closeOutlineImport,
                    modifier = mod
                )

                tool == "focus" -> FocusScreen(
                    focus = state.tools.focus,
                    sessions = state.tools.focusSessions,
                    courseOptions = courseOptions,
                    onStart = viewModel::startFocus,
                    onBreak = viewModel::startBreak,
                    onStop = viewModel::stopFocus,
                    modifier = mod
                )

                tool == "grades" -> GradesScreen(
                    items = state.tools.gradeItems,
                    courseOptions = courseOptions,
                    onSave = viewModel::saveGradeItem,
                    onDelete = viewModel::deleteGradeItem,
                    modifier = mod
                )

                tool == "exam" -> ExamPrepScreen(
                    state = state.tools.exam,
                    courseOptions = courseOptions,
                    onSelectCourse = viewModel::selectExamCourse,
                    onGenerate = viewModel::generateExamSummary,
                    modifier = mod
                )

                showMail -> MailChangesScreen(
                    items = state.pendingEmails,
                    isSyncing = state.isSyncing,
                    onAnalyze = viewModel::analyzePendingEmail,
                    onApply = viewModel::applyPendingEmail,
                    onReject = viewModel::rejectPendingEmail,
                    modifier = mod
                )

                state.showScheduleImport -> ScheduleImportScreen(
                    base64Preview = state.scheduleImageBase64,
                    drafts = state.draftScheduleSlots,
                    isAnalyzing = state.isSyncing,
                    errorMessage = state.scheduleImportError,
                    onImageSelected = { uri -> viewModel.onScheduleImageSelected(context, uri) },
                    onAnalyzeImage = viewModel::analyzeScheduleImage,
                    onUpdateDraft = viewModel::updateDraftSlot,
                    onRemoveDraft = viewModel::removeDraftSlot,
                    onApplyDrafts = viewModel::applyDraftScheduleSlots,
                    onBack = viewModel::closeScheduleImport,
                    modifier = mod
                )

                else -> Column(mod) {
                    when (currentTab) {
                        StudyTab.TODAY -> TodayScreen(
                            state = state,
                            onToggleDone = { deadline, checked ->
                                viewModel.setDeadlineStatus(
                                    deadline,
                                    if (checked) TaskStatus.DONE else TaskStatus.NOT_STARTED
                                )
                            },
                            onOpenDeadline = {
                                currentTab = StudyTab.DEADLINES
                                editingDeadline = it
                            },
                            onOpenTool = { tool = it }
                        )

                        StudyTab.DEADLINES -> DeadlinesScreen(
                            deadlines = state.deadlines,
                            nowEpochMs = state.nowEpochMs,
                            onSaveDeadline = { existing, title, course, dueMs, status, importance, type, notes ->
                                if (existing == null) {
                                    viewModel.addDeadline(title, course, dueMs, status, importance, type, notes)
                                } else {
                                    viewModel.updateDeadline(
                                        existing.copy(
                                            title = title,
                                            courseName = course,
                                            dueAtEpochMs = dueMs,
                                            status = status,
                                            importance = importance,
                                            taskType = type,
                                            notes = notes
                                        )
                                    )
                                }
                            },
                            onToggleDone = { deadline, checked ->
                                viewModel.setDeadlineStatus(
                                    deadline,
                                    if (checked) TaskStatus.DONE else TaskStatus.NOT_STARTED
                                )
                            },
                            onDeleteDeadline = viewModel::deleteDeadline,
                            onOpenOutlineImport = viewModel::openOutlineImport,
                            editingDeadline = editingDeadline,
                            onDismissEditor = { editingDeadline = null },
                            onOpenEditor = { editingDeadline = it }
                        )

                        StudyTab.SCHEDULE -> ScheduleScreen(
                            items = state.scheduleItems,
                            activeWeekParity = state.activeWeekParity,
                            onSaveScheduleItem = { existing, title, course, day, startMin, endMin, parity, location ->
                                if (existing == null) {
                                    viewModel.addScheduleItem(title, course, day, startMin, endMin, parity, location)
                                } else {
                                    viewModel.updateScheduleItem(
                                        existing.copy(
                                            title = title,
                                            courseName = course,
                                            dayOfWeek = day,
                                            startMinutes = startMin,
                                            endMinutes = endMin,
                                            weekParity = parity,
                                            location = location
                                        )
                                    )
                                }
                            },
                            onDeleteScheduleItem = viewModel::deleteScheduleItem,
                            onOpenImageImport = viewModel::openScheduleImport,
                            editingItem = editingSchedule,
                            onDismissEditor = { editingSchedule = null },
                            onOpenEditor = { editingSchedule = it }
                        )

                        StudyTab.LECTURES -> {
                            val nowMin = java.time.LocalTime.now().let { it.hour * 60 + it.minute }
                            val currentClass = state.todaySchedule.firstOrNull { nowMin in (it.startMinutes - 15)..it.endMinutes }
                            val options = (state.scheduleItems.map { it.courseName } +
                                state.deadlines.map { it.courseName } +
                                state.lectures.map { it.courseName })
                                .map { it.trim() }
                                .filter { it.isNotEmpty() && it != "Общее" && it != "Без предмета" }
                                .distinct()
                                .sorted()
                            LecturesScreen(
                                lectures = state.lectures,
                                recording = state.recording,
                                courseOptions = options,
                                suggestedCourse = state.recording.courseName.ifBlank { currentClass?.courseName.orEmpty() },
                                onStart = { course -> viewModel.startLectureRecording(context, course) },
                                onStop = { viewModel.stopLectureRecording(context) },
                                onReprocess = viewModel::reprocessLecture,
                                onRename = viewModel::renameLecture,
                                onDelete = viewModel::deleteLecture
                            )
                        }

                        StudyTab.SETTINGS -> SettingsScreen(
                            settings = state.settings,
                            initialGeminiApiKey = state.geminiApiKey,
                            isSyncing = state.isSyncing,
                            statusBanner = "",
                            onToggleDarkTheme = viewModel::setDarkTheme,
                            onSelectWeekParity = viewModel::setCurrentWeekParity,
                            onSaveIcalUrl = viewModel::saveIcalUrl,
                            onSyncIcalNow = viewModel::syncIcalNow,
                            onSaveGeminiConfig = viewModel::saveGeminiConfig,
                            onOpenScheduleImport = viewModel::openScheduleImport,
                            onExportBackupJson = viewModel::exportBackupJson,
                            onImportBackupJson = viewModel::importBackupJson,
                            onOpenMail = { showMail = true },
                            onOpenTool = { tool = it },
                            pendingMailCount = state.pendingEmails.count { it.status == com.example.study.data.local.PendingEmailStatus.PENDING }
                        )
                    }
                }
            }
        }
    }
}
