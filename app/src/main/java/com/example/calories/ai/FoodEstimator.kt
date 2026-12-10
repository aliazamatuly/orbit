package com.example.calories.ai

import org.json.JSONArray
import org.json.JSONObject

data class EstimateItem(val name: String, val grams: Double?, val kcal: Int)

data class FoodEstimate(
    val name: String,
    val isDrink: Boolean,
    val grams: Double?,
    val kcal: Int,
    val protein: Double,
    val fat: Double,
    val carbs: Double,
    val confidence: String,
    val comment: String,
    val items: List<EstimateItem>,
    /** Предупреждение об аллергене (пусто, если всё ок) */
    val allergyWarning: String = ""
)

/** Оценка КБЖУ по фото и/или описанию через Gemini. */
object FoodEstimator {

    fun estimate(
        apiKey: String,
        model: String,
        region: String,
        description: String,
        photoJpegBase64: String?,
        hint: String?,
        allergies: String = ""
    ): Result<FoodEstimate> {
        if (description.isBlank() && photoJpegBase64 == null) {
            return Result.failure(IllegalArgumentException("Сфоткай еду или напиши, что съел."))
        }
        val parts = mutableListOf(GeminiClient.textPart(buildPrompt(region, description, hint, allergies)))
        if (photoJpegBase64 != null) parts.add(GeminiClient.inlinePart("image/jpeg", photoJpegBase64))
        return GeminiClient.generate(apiKey, model, parts, jsonResponse = true)
            .mapCatching { parse(it) }
    }

    fun buildPrompt(region: String, description: String, hint: String?, allergies: String = ""): String = buildString {
        appendLine("You are a careful nutritionist. Estimate the calories and macronutrients of the food or drink the user ate.")
        appendLine("Input: a photo and/or a short description (often in Russian). Usual place where the user eats: ${region.ifBlank { "unknown" }}.")
        appendLine("Rules:")
        appendLine("- If the portion size is unknown, assume a typical restaurant portion for that dish in that place (bowl/plate sizes, cooking oil, sauces, sugar in drinks).")
        appendLine("- If the description names a restaurant or brand, use what you know about its typical portions.")
        appendLine("- If several dishes or drinks are present, sum them into totals and list each in items.")
        appendLine("- If the photo shows a nutrition facts label or package, read the real numbers from it (per serving or per 100 g) and assume one serving unless the user says otherwise.")
        appendLine("- Use visual cues in the photo (plate size, utensils, hands) to judge portion size.")
        appendLine("- Be realistic, do not underestimate oil, coconut milk, fried food and sweet drinks.")
        appendLine("- If there is no food, return kcal 0 and explain in comment.")
        if (allergies.isNotBlank()) {
            appendLine("- The user is ALLERGIC to: $allergies. If the dish typically contains or is often served with these (e.g. peanuts in nasi lemak, satay sauce, rojak, kuah kacang, cendol toppings, nut-based sauces, pastries), write a short Russian warning in allergy_warning. Otherwise leave it empty.")
        }
        appendLine("Return ONLY JSON with this shape:")
        appendLine("""{"name": "short dish name in Russian", "is_drink": false, "grams": 450, "kcal": 620, "protein": 32.0, "fat": 18.0, "carbs": 80.0, "confidence": "low|medium|high", "items": [{"name": "in Russian", "grams": 300, "kcal": 400}], "comment": "one short sentence in Russian about assumptions (portion size, oil)", "allergy_warning": ""}""")
        appendLine("grams = total weight in grams (for drinks, volume in ml). protein, fat, carbs in grams for the whole portion.")
        if (description.isNotBlank()) appendLine("User description: ${description.trim()}")
        if (!hint.isNullOrBlank()) appendLine("User correction to the previous estimate, apply it: ${hint.trim()}")
    }

    fun parse(json: String): FoodEstimate {
        val trimmed = json.trim()
        val o = if (trimmed.startsWith("[")) JSONArray(trimmed).getJSONObject(0) else JSONObject(trimmed)
        val itemsJson = o.optJSONArray("items")
        val items = buildList {
            if (itemsJson != null) {
                for (i in 0 until itemsJson.length()) {
                    val item = itemsJson.optJSONObject(i) ?: continue
                    add(
                        EstimateItem(
                            name = item.optString("name", "").trim(),
                            grams = item.optDouble("grams").takeIf { g -> !g.isNaN() && g > 0 },
                            kcal = item.optDouble("kcal", 0.0).toIntSafe()
                        )
                    )
                }
            }
        }
        val protein = o.optDouble("protein", 0.0).safe()
        val fat = o.optDouble("fat", 0.0).safe()
        val carbs = o.optDouble("carbs", 0.0).safe()
        var kcal = o.optDouble("kcal", 0.0).toIntSafe()
        if (kcal == 0 && (protein + fat + carbs) > 0) kcal = (protein * 4 + fat * 9 + carbs * 4).toIntSafe()
        return FoodEstimate(
            name = o.optString("name", "").trim().ifEmpty { "Блюдо" },
            isDrink = o.optBoolean("is_drink", false),
            grams = o.optDouble("grams").takeIf { !it.isNaN() && it > 0 },
            kcal = kcal,
            protein = protein,
            fat = fat,
            carbs = carbs,
            confidence = o.optString("confidence", "medium"),
            comment = o.optString("comment", "").trim(),
            items = items,
            allergyWarning = o.optString("allergy_warning", "").trim().takeUnless { it.equals("null", true) }.orEmpty()
        )
    }

    private fun Double.safe(): Double = if (isNaN() || this < 0) 0.0 else this
    private fun Double.toIntSafe(): Int = if (isNaN() || this < 0) 0 else Math.round(this).toInt()
}
