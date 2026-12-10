package com.example.calories.data

import android.content.Context
import com.example.calories.ai.GeminiClient
import com.example.calories.domain.GoalCalculator
import com.example.calories.domain.Goals
import com.example.calories.domain.Profile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Обычные (не секретные) настройки: профиль, цели, модель Gemini. */
class SettingsStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("calories_settings", Context.MODE_PRIVATE)

    private val _profile = MutableStateFlow(readProfile())
    val profile: StateFlow<Profile> = _profile.asStateFlow()

    private val _goals = MutableStateFlow(readGoals())
    val goals: StateFlow<Goals> = _goals.asStateFlow()

    private val _model = MutableStateFlow(prefs.getString("model", GeminiClient.DEFAULT_MODEL) ?: GeminiClient.DEFAULT_MODEL)
    val model: StateFlow<String> = _model.asStateFlow()

    private val _region = MutableStateFlow(prefs.getString("region", DEFAULT_REGION) ?: DEFAULT_REGION)
    val region: StateFlow<String> = _region.asStateFlow()

    private fun readProfile(): Profile {
        val d = Profile()
        return Profile(
            male = prefs.getBoolean("p_male", d.male),
            age = prefs.getInt("p_age", d.age),
            heightCm = prefs.getInt("p_height", d.heightCm),
            weightKg = prefs.getFloat("p_weight", d.weightKg.toFloat()).toDouble(),
            activity = prefs.getFloat("p_activity", d.activity.toFloat()).toDouble(),
            deficit = prefs.getInt("p_deficit", d.deficit),
            gym = prefs.getBoolean("p_gym", d.gym)
        )
    }

    private fun readGoals(): Goals {
        if (!prefs.contains("g_kcal")) return GoalCalculator.calculate(readProfile())
        return Goals(
            kcal = prefs.getInt("g_kcal", 2000),
            protein = prefs.getInt("g_protein", 120),
            fat = prefs.getInt("g_fat", 65),
            carbs = prefs.getInt("g_carbs", 220),
            waterMl = prefs.getInt("g_water", 2500)
        )
    }

    fun saveProfile(p: Profile) {
        prefs.edit()
            .putBoolean("p_male", p.male)
            .putInt("p_age", p.age)
            .putInt("p_height", p.heightCm)
            .putFloat("p_weight", p.weightKg.toFloat())
            .putFloat("p_activity", p.activity.toFloat())
            .putInt("p_deficit", p.deficit)
            .putBoolean("p_gym", p.gym)
            .apply()
        _profile.value = p
    }

    fun saveGoals(g: Goals) {
        prefs.edit()
            .putInt("g_kcal", g.kcal)
            .putInt("g_protein", g.protein)
            .putInt("g_fat", g.fat)
            .putInt("g_carbs", g.carbs)
            .putInt("g_water", g.waterMl)
            .apply()
        _goals.value = g
    }

    fun saveAi(model: String, region: String) {
        val m = model.trim().ifEmpty { GeminiClient.DEFAULT_MODEL }
        val r = region.trim()
        prefs.edit().putString("model", m).putString("region", r).apply()
        _model.value = m
        _region.value = r
    }

    // ---------- Кухня: аллергии, магазин, бюджет ----------
    private val _kitchen = MutableStateFlow(
        Kitchen(
            allergies = prefs.getString("k_allergies", Kitchen().allergies) ?: Kitchen().allergies,
            store = prefs.getString("k_store", Kitchen().store) ?: Kitchen().store,
            equipment = prefs.getString("k_equipment", Kitchen().equipment) ?: Kitchen().equipment,
            budgetRm = prefs.getInt("k_budget", Kitchen().budgetRm)
        )
    )
    val kitchen: StateFlow<Kitchen> = _kitchen.asStateFlow()

    fun saveKitchen(k: Kitchen) {
        prefs.edit()
            .putString("k_allergies", k.allergies.trim())
            .putString("k_store", k.store.trim())
            .putString("k_equipment", k.equipment.trim())
            .putInt("k_budget", k.budgetRm)
            .apply()
        _kitchen.value = k
    }

    // ---------- Напоминания и итоги недели ----------
    private val _reminders = MutableStateFlow(prefs.getBoolean("reminders", true))
    val remindersEnabled: StateFlow<Boolean> = _reminders.asStateFlow()

    fun setReminders(enabled: Boolean) {
        prefs.edit().putBoolean("reminders", enabled).apply()
        _reminders.value = enabled
    }

    /** true, если напоминание типа [type] сегодня ещё не показывали (и помечает его). */
    fun markOnce(type: String, day: Long): Boolean {
        val key = "rem_$type"
        if (prefs.getLong(key, -1) == day) return false
        prefs.edit().putLong(key, day).apply()
        return true
    }

    private val _weeklyAi = MutableStateFlow(prefs.getString("weekly_ai", null))
    val weeklyAi: StateFlow<String?> = _weeklyAi.asStateFlow()

    fun saveWeeklyAi(text: String) {
        prefs.edit().putString("weekly_ai", text).apply()
        _weeklyAi.value = text
    }

    fun saveWeeklySummary(text: String) {
        prefs.edit().putString("weekly_summary", text).apply()
    }

    // ---------- Сохранённый план на неделю (JSON) и отмеченные покупки ----------
    fun loadPlanJson(): String? = prefs.getString("plan_json", null)

    fun savePlanJson(json: String) {
        prefs.edit().putString("plan_json", json).putStringSet("plan_checked", emptySet()).apply()
    }

    fun loadChecked(): Set<String> = prefs.getStringSet("plan_checked", emptySet())?.toSet() ?: emptySet()

    fun saveChecked(items: Set<String>) {
        prefs.edit().putStringSet("plan_checked", items).apply()
    }

    companion object {
        const val DEFAULT_REGION = "Малайзия (кафе, хокер-центры, ресторанные порции)"
    }
}

/** Что учитывать в рецептах и при оценке еды. */
data class Kitchen(
    val allergies: String = "арахис, орехи",
    val store: String = "Econsave (Малайзия)",
    val equipment: String = "рисоварка, чайник, микроволновка нет",
    val budgetRm: Int = 120
)
