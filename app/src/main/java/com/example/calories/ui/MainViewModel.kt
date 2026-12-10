package com.example.calories.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ali.AliApp
import com.example.calories.ai.EstimateItem
import com.example.calories.ai.FoodEstimate
import com.example.calories.ai.FoodEstimator
import com.example.calories.ai.GeminiClient
import com.example.calories.ai.MealPlan
import com.example.calories.ai.MealPlanner
import com.example.calories.ai.PlannerContext
import com.example.calories.ai.ProductLookup
import com.example.calories.ai.Recipe
import com.example.calories.ai.Suggestion
import com.example.calories.data.Kitchen
import com.example.calories.data.DayTotal
import com.example.calories.data.FoodEntry
import com.example.calories.data.WeightEntry
import com.example.calories.domain.GoalCalculator
import com.example.calories.domain.Goals
import com.example.calories.domain.Profile
import com.example.calories.reminders.ReminderWorker
import com.example.calories.util.ImageUtils
import com.example.calories.widget.CaloriesWidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.math.roundToInt

/** Черновик записи в редакторе (значения на 1 порцию). */
data class EditorDraft(
    val id: Long? = null,
    val day: Long? = null,
    val createdAt: Long? = null,
    val name: String = "",
    val grams: Double? = null,
    val kcal: Int = 0,
    val protein: Double = 0.0,
    val fat: Double = 0.0,
    val carbs: Double = 0.0,
    val isDrink: Boolean = false,
    val confidence: String? = null,
    val comment: String? = null,
    val items: List<EstimateItem> = emptyList(),
    val allergyWarning: String? = null,
    /** Данные с упаковки: при изменении веса КБЖУ пересчитывается пропорционально */
    val scalesWithGrams: Boolean = false
) {
    companion object {
        fun fromEstimate(e: FoodEstimate) = EditorDraft(
            name = e.name, grams = e.grams, kcal = e.kcal, protein = e.protein, fat = e.fat,
            carbs = e.carbs, isDrink = e.isDrink, confidence = e.confidence,
            comment = e.comment.ifBlank { null }, items = e.items,
            allergyWarning = e.allergyWarning.ifBlank { null }
        )

        fun fromEntry(e: FoodEntry) = EditorDraft(
            id = e.id, day = e.day, createdAt = e.createdAt, name = e.name, grams = e.grams,
            kcal = e.kcal, protein = e.protein, fat = e.fat, carbs = e.carbs,
            isDrink = e.isDrink, comment = e.note
        )
    }
}

sealed interface PlanStatus {
    data object Idle : PlanStatus
    data object Loading : PlanStatus
    data class Failed(val message: String) : PlanStatus
}

sealed interface SuggestState {
    data object Idle : SuggestState
    data object Loading : SuggestState
    data class Ready(val options: List<Suggestion>) : SuggestState
    data class Failed(val message: String) : SuggestState
}

sealed interface EstimateState {
    data object Idle : EstimateState
    data class Loading(val preview: Bitmap?) : EstimateState
    data class Ready(val draft: EditorDraft, val preview: Bitmap?) : EstimateState
    data class Failed(val message: String, val preview: Bitmap?, val text: String) : EstimateState
    /** Ручной ввод без ИИ */
    data class Manual(val draft: EditorDraft) : EstimateState
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val container = (app as AliApp).caloriesContainer
    private val repo = container.repository
    private val settings = container.settings

    private val _day = MutableStateFlow(LocalDate.now())
    val day: StateFlow<LocalDate> = _day.asStateFlow()

    val goals: StateFlow<Goals> = settings.goals
    val profile: StateFlow<Profile> = settings.profile
    val model: StateFlow<String> = settings.model
    val region: StateFlow<String> = settings.region

    val dayFoods: StateFlow<List<FoodEntry>> = _day
        .flatMapLatest { repo.foodsForDay(it.toEpochDay()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val dayWater: StateFlow<Int> = _day
        .flatMapLatest { repo.waterForDay(it.toEpochDay()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val recentFoods: StateFlow<List<FoodEntry>> = repo.recentFoods(12)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val weights: StateFlow<List<WeightEntry>> = repo.weights()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val dailyTotals: StateFlow<List<DayTotal>> = repo.dailyTotals(LocalDate.now().minusDays(90).toEpochDay())
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // ---------- Ключ Gemini ----------
    private val _hasApiKey = MutableStateFlow(false)
    val hasApiKey: StateFlow<Boolean> = _hasApiKey.asStateFlow()

    private val _apiKeyTail = MutableStateFlow("")
    val apiKeyTail: StateFlow<String> = _apiKeyTail.asStateFlow()

    init {
        viewModelScope.launch { refreshKeyState() }
    }

    private suspend fun refreshKeyState() {
        val key = withContext(Dispatchers.IO) { runCatching { container.secrets.getGeminiApiKey() }.getOrDefault("") }
        _hasApiKey.value = key.isNotBlank()
        _apiKeyTail.value = key.takeLast(4)
    }

    fun saveAiSettings(newKey: String, model: String, region: String) {
        settings.saveAi(model, region)
        if (newKey.isNotBlank()) {
            viewModelScope.launch {
                withContext(Dispatchers.IO) { container.secrets.setGeminiApiKey(newKey) }
                refreshKeyState()
            }
        }
    }

    // ---------- День ----------
    fun shiftDay(delta: Long) {
        val next = _day.value.plusDays(delta)
        if (!next.isAfter(LocalDate.now())) _day.value = next
    }

    fun goToday() {
        _day.value = LocalDate.now()
    }

    // ---------- Оценка еды ----------
    private val _estimate = MutableStateFlow<EstimateState>(EstimateState.Idle)
    val estimate: StateFlow<EstimateState> = _estimate.asStateFlow()

    /** Текст из поля «Что съел?» (сохраняется, пока открыт лист добавления). */
    val inputText = MutableStateFlow("")

    private var lastPhotoB64: String? = null
    private var lastPreview: Bitmap? = null
    private var lastText: String = ""
    private var job: Job? = null

    fun estimateFromText(text: String) {
        lastPhotoB64 = null
        lastPreview = null
        lastText = text.trim()
        runEstimate(hint = null)
    }

    fun estimateFromPhoto(uri: Uri) {
        lastText = inputText.value.trim()
        job?.cancel()
        _estimate.value = EstimateState.Loading(null)
        job = viewModelScope.launch {
            val ctx = getApplication<Application>()
            val bmp = withContext(Dispatchers.IO) { ImageUtils.loadScaled(ctx, uri, 1024) }
            if (bmp == null) {
                _estimate.value = EstimateState.Failed("Не получилось открыть фото. Попробуй ещё раз.", null, lastText)
                return@launch
            }
            lastPreview = bmp
            lastPhotoB64 = withContext(Dispatchers.Default) { ImageUtils.toJpegBase64(bmp, 85) }
            runEstimate(hint = null)
        }
    }

    /** Повторная оценка с уточнением («порция маленькая», «без риса»). */
    fun refine(hint: String) {
        if (lastPhotoB64 == null && lastText.isBlank()) return
        runEstimate(hint)
    }

    /** Повторить последний запрос (после ошибки сети или перегрузки). */
    fun retry() {
        if (lastPhotoB64 == null && lastText.isBlank()) {
            _estimate.value = EstimateState.Idle
            return
        }
        runEstimate(hint = null)
    }

    private fun runEstimate(hint: String?) {
        val preview = lastPreview
        val photo = lastPhotoB64
        val text = lastText
        job?.cancel()
        _estimate.value = EstimateState.Loading(preview)
        job = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val key = runCatching { container.secrets.getGeminiApiKey() }.getOrDefault("")
                FoodEstimator.estimate(key, settings.model.value, settings.region.value, text, photo, hint, settings.kitchen.value.allergies)
            }
            _estimate.value = result.fold(
                onSuccess = { EstimateState.Ready(EditorDraft.fromEstimate(it), preview) },
                onFailure = { EstimateState.Failed(it.message ?: "Не получилось оценить", preview, text) }
            )
        }
    }

    /** Продукт по штрихкоду из открытой базы Open Food Facts. */
    fun estimateFromBarcode(code: String) {
        job?.cancel()
        lastPhotoB64 = null
        lastPreview = null
        lastText = ""
        _estimate.value = EstimateState.Loading(null)
        job = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { ProductLookup.find(code, settings.kitchen.value.allergies) }
            _estimate.value = result.fold(
                onSuccess = { p ->
                    if (p == null) {
                        EstimateState.Failed(
                            "Этого продукта ($code) нет в базе. Сфоткай таблицу КБЖУ на упаковке кнопкой «Сфоткать», и я прочитаю цифры.",
                            null, ""
                        )
                    } else {
                        EstimateState.Ready(
                            EditorDraft(
                                name = p.name, grams = p.grams, kcal = p.kcal.roundToInt(), protein = p.protein,
                                fat = p.fat, carbs = p.carbs,
                                comment = (if (p.perServing) "КБЖУ с упаковки на 1 порцию." else "КБЖУ с упаковки на 100 г.") +
                                    " Впиши, сколько граммов съел, и цифры пересчитаются.",
                                allergyWarning = p.allergyWarning,
                                scalesWithGrams = true
                            ),
                            null
                        )
                    }
                },
                onFailure = { EstimateState.Failed(it.message ?: "Не получилось найти продукт", null, "") }
            )
        }
    }

    fun startManual(name: String = "") {
        job?.cancel()
        _estimate.value = EstimateState.Manual(EditorDraft(name = name))
    }

    fun resetEstimate() {
        job?.cancel()
        _estimate.value = EstimateState.Idle
        inputText.value = ""
        lastPhotoB64 = null
        lastPreview = null
        lastText = ""
    }

    // ---------- Сохранение ----------
    /** Сохраняет черновик, умножая значения на коэффициент порции. */
    fun saveDraft(draft: EditorDraft, portion: Double) {
        val entry = FoodEntry(
            id = draft.id ?: 0,
            day = draft.day ?: _day.value.toEpochDay(),
            createdAt = draft.createdAt ?: System.currentTimeMillis(),
            name = draft.name.trim().ifEmpty { "Без названия" },
            grams = draft.grams?.let { it * portion },
            kcal = (draft.kcal * portion).roundToInt(),
            protein = draft.protein * portion,
            fat = draft.fat * portion,
            carbs = draft.carbs * portion,
            isDrink = draft.isDrink,
            note = draft.comment
        )
        viewModelScope.launch {
            if (draft.id != null) repo.updateFood(entry) else repo.addFood(entry)
            refreshWidget()
        }
    }

    /** Повтор записи в одно нажатие. onAdded получает id для «Отменить». */
    fun repeatFood(food: FoodEntry, onAdded: (Long) -> Unit) {
        viewModelScope.launch {
            val id = repo.addFood(
                food.copy(id = 0, day = _day.value.toEpochDay(), createdAt = System.currentTimeMillis())
            )
            refreshWidget()
            onAdded(id)
        }
    }

    fun deleteFood(id: Long) {
        viewModelScope.launch { repo.deleteFood(id); refreshWidget() }
    }

    fun restoreFood(entry: FoodEntry) {
        viewModelScope.launch { repo.addFood(entry.copy(id = 0)); refreshWidget() }
    }

    private fun refreshWidget() = CaloriesWidgetUpdater.refreshAll(getApplication())

    // ---------- Вода ----------
    fun addWater(ml: Int) {
        viewModelScope.launch { repo.addWater(_day.value.toEpochDay(), ml); refreshWidget() }
    }

    fun undoWater() {
        viewModelScope.launch { repo.removeLastWater(_day.value.toEpochDay()); refreshWidget() }
    }

    // ---------- Вес ----------
    fun setWeight(kg: Double) {
        viewModelScope.launch { repo.setWeight(LocalDate.now().toEpochDay(), kg) }
        // Держим профиль в курсе текущего веса
        settings.saveProfile(settings.profile.value.copy(weightKg = kg))
    }

    fun deleteWeight(day: Long) {
        viewModelScope.launch { repo.deleteWeight(day) }
    }

    // ---------- Профиль и цели ----------
    fun saveProfile(p: Profile) = settings.saveProfile(p)
    fun saveGoals(g: Goals) {
        settings.saveGoals(g)
        refreshWidget()
    }
    fun calculateGoals(p: Profile): Goals = GoalCalculator.calculate(p)

    // ---------- Кухня ----------
    val kitchen: StateFlow<Kitchen> = settings.kitchen
    fun saveKitchen(k: Kitchen) = settings.saveKitchen(k)

    private fun plannerContext(): PlannerContext {
        val g = settings.goals.value
        val k = settings.kitchen.value
        return PlannerContext(
            kcalGoal = g.kcal, proteinGoal = g.protein, fatGoal = g.fat, carbsGoal = g.carbs,
            allergies = k.allergies, region = settings.region.value, store = k.store,
            equipment = k.equipment, budgetRm = k.budgetRm, gym = settings.profile.value.gym
        )
    }

    // ---------- План на неделю ----------
    private val _plan = MutableStateFlow<MealPlan?>(null)
    val plan: StateFlow<MealPlan?> = _plan.asStateFlow()

    private val _planStatus = MutableStateFlow<PlanStatus>(PlanStatus.Idle)
    val planStatus: StateFlow<PlanStatus> = _planStatus.asStateFlow()

    private val _checked = MutableStateFlow(settings.loadChecked())
    val checked: StateFlow<Set<String>> = _checked.asStateFlow()

    init {
        viewModelScope.launch {
            _plan.value = withContext(Dispatchers.Default) {
                settings.loadPlanJson()?.let { runCatching { MealPlanner.parsePlan(it) }.getOrNull() }
            }
        }
    }

    fun generatePlan() {
        if (_planStatus.value == PlanStatus.Loading) return
        _planStatus.value = PlanStatus.Loading
        viewModelScope.launch {
            val ctx = plannerContext()
            val result = withContext(Dispatchers.IO) {
                val key = runCatching { container.secrets.getGeminiApiKey() }.getOrDefault("")
                MealPlanner.weekPlan(key, settings.model.value, ctx)
            }
            result.fold(
                onSuccess = { json ->
                    settings.savePlanJson(json)
                    _checked.value = emptySet()
                    _plan.value = MealPlanner.parsePlan(json)
                    _planStatus.value = PlanStatus.Idle
                },
                onFailure = { _planStatus.value = PlanStatus.Failed(it.message ?: "Не получилось составить план") }
            )
        }
    }

    fun toggleChecked(item: String) {
        val next = _checked.value.toMutableSet().apply { if (!add(item)) remove(item) }
        _checked.value = next
        settings.saveChecked(next)
    }

    // ---------- Что съесть сейчас ----------
    private val _suggest = MutableStateFlow<SuggestState>(SuggestState.Idle)
    val suggest: StateFlow<SuggestState> = _suggest.asStateFlow()

    fun suggestNow() {
        _suggest.value = SuggestState.Loading
        viewModelScope.launch {
            val ctx = plannerContext()
            // Всегда считаем по сегодняшнему дню
            val foods = repo.foodsForDay(LocalDate.now().toEpochDay()).first()
            val eatenKcal = foods.sumOf { it.kcal }
            val eatenProtein = foods.sumOf { it.protein }
            val hour = java.time.LocalTime.now().hour
            val recipes = _plan.value?.recipes?.map { it.name }.orEmpty()
            val result = withContext(Dispatchers.IO) {
                val key = runCatching { container.secrets.getGeminiApiKey() }.getOrDefault("")
                MealPlanner.suggestNow(key, settings.model.value, ctx, eatenKcal, eatenProtein, hour, recipes)
            }
            _suggest.value = result.fold(
                onSuccess = { if (it.isEmpty()) SuggestState.Failed("Gemini не предложил вариантов, попробуй ещё раз") else SuggestState.Ready(it) },
                onFailure = { SuggestState.Failed(it.message ?: "Не получилось") }
            )
        }
    }

    // ---------- Напоминания ----------
    val remindersEnabled: StateFlow<Boolean> = settings.remindersEnabled

    fun setReminders(enabled: Boolean) {
        settings.setReminders(enabled)
        ReminderWorker.schedule(getApplication(), enabled)
    }

    // ---------- Разбор недели ----------
    val weeklyAi: StateFlow<String?> = settings.weeklyAi
    private val _weeklyStatus = MutableStateFlow<PlanStatus>(PlanStatus.Idle)
    val weeklyStatus: StateFlow<PlanStatus> = _weeklyStatus.asStateFlow()

    fun reviewWeek() {
        if (_weeklyStatus.value == PlanStatus.Loading) return
        _weeklyStatus.value = PlanStatus.Loading
        viewModelScope.launch {
            val today = LocalDate.now().toEpochDay()
            val totals = repo.dailyTotals(today - 6).first()
            val weights = repo.weights().first().filter { it.day >= today - 28 }
            val g = settings.goals.value
            val prompt = buildString {
                appendLine("You are a friendly, practical nutrition coach. The user is a male student losing fat" + (if (settings.profile.value.gym) ", goes to the gym." else "."))
                appendLine("Goals per day: ${g.kcal} kcal, protein ${g.protein} g, fat ${g.fat} g, carbs ${g.carbs} g.")
                appendLine("Last 7 days (date: kcal / protein / fat / carbs), missing days = not logged:")
                for (d in (today - 6)..today) {
                    val t = totals.firstOrNull { it.day == d }
                    val date = LocalDate.ofEpochDay(d)
                    appendLine("$date ${date.dayOfWeek}: " + (t?.let { "${it.kcal} / ${it.protein.roundToInt()} / ${it.fat.roundToInt()} / ${it.carbs.roundToInt()}" } ?: "not logged"))
                }
                if (weights.isNotEmpty()) appendLine("Weights (last 4 weeks): " + weights.joinToString { "${LocalDate.ofEpochDay(it.day)}: ${it.kg} kg" })
                appendLine("Write in Russian, plain text without markdown: 3 to 4 short bullet points starting with \"• \": what went well, the main thing to fix next week, one concrete easy action. Be encouraging and specific, no medical advice. Max 80 words.")
            }
            val result = withContext(Dispatchers.IO) {
                val key = runCatching { container.secrets.getGeminiApiKey() }.getOrDefault("")
                GeminiClient.generate(key, settings.model.value, listOf(GeminiClient.textPart(prompt)), jsonResponse = false)
            }
            result.fold(
                onSuccess = {
                    settings.saveWeeklyAi(it.trim())
                    _weeklyStatus.value = PlanStatus.Idle
                },
                onFailure = { _weeklyStatus.value = PlanStatus.Failed(it.message ?: "Не получилось") }
            )
        }
    }

    /** Записать в дневник (на выбранный день) порцию рецепта или вариант из подсказок. */
    fun logQuick(name: String, kcal: Int, protein: Double, fat: Double, carbs: Double, onAdded: (Long) -> Unit) {
        viewModelScope.launch {
            val id = repo.addFood(
                FoodEntry(
                    day = _day.value.toEpochDay(), createdAt = System.currentTimeMillis(), name = name,
                    grams = null, kcal = kcal, protein = protein, fat = fat, carbs = carbs
                )
            )
            refreshWidget()
            onAdded(id)
        }
    }

    fun logRecipe(r: Recipe, onAdded: (Long) -> Unit) = logQuick(r.name, r.kcal, r.protein, r.fat, r.carbs, onAdded)
}
