package com.example.calories.ai

import org.json.JSONArray
import org.json.JSONObject

data class Recipe(
    val name: String,
    val servings: Int,
    val minutes: Int,
    /** КБЖУ на 1 порцию */
    val kcal: Int,
    val protein: Double,
    val fat: Double,
    val carbs: Double,
    val ingredients: List<String>,
    val steps: List<String>
)

data class ShopItem(val name: String, val amount: String, val priceRm: Double?, val section: String)

data class Snack(val name: String, val kcal: Int, val protein: Double, val note: String)

data class MealPlan(
    val recipes: List<Recipe>,
    val shopping: List<ShopItem>,
    val totalRm: Double?,
    val snacks: List<Snack>,
    val tips: List<String>
)

data class Suggestion(
    val name: String,
    val kcal: Int,
    val protein: Double,
    val fat: Double,
    val carbs: Double,
    val how: String
)

/** Всё, что ИИ должен учитывать в меню. */
data class PlannerContext(
    val kcalGoal: Int,
    val proteinGoal: Int,
    val fatGoal: Int,
    val carbsGoal: Int,
    val allergies: String,
    val region: String,
    val store: String,
    val equipment: String,
    val budgetRm: Int,
    val gym: Boolean
)

/** Рецепты на неделю, список покупок и «что съесть сейчас» через Gemini. */
object MealPlanner {

    private fun contextBlock(c: PlannerContext) = buildString {
        appendLine("User: male student, wants to lose fat" + (if (c.gym) " while going to the gym (keep protein high)." else "."))
        appendLine("Daily goal: ${c.kcalGoal} kcal, protein ${c.proteinGoal} g, fat ${c.fatGoal} g, carbs ${c.carbsGoal} g.")
        appendLine("Lives in: ${c.region}. Shops at: ${c.store}. Kitchen equipment: ${c.equipment}.")
        if (c.allergies.isNotBlank()) {
            appendLine("SEVERE ALLERGY: ${c.allergies}. Never use these or products that commonly contain them or are processed with them (peanut oil, satay sauce, nut butters, granola with nuts, many chocolate bars). When a product may contain traces, say so.")
        }
        appendLine("Write all text in Russian, but keep product names as they appear in Malaysian stores (e.g. Gardenia, Ayam Brand) when helpful.")
    }

    fun weekPlan(apiKey: String, model: String, c: PlannerContext): Result<String> {
        val prompt = buildString {
            append(contextBlock(c))
            appendLine("Task: plan cheap, simple student cooking for 7 days, mostly in a rice cooker, plus a shopping list for one trip.")
            appendLine("- 5 to 6 recipes, each cooked in a batch (2 to 4 servings) so the week is covered with little effort. Most cooking should be possible in a rice cooker only.")
            appendLine("- High protein, filling, low cost: eggs, chicken (breast/thigh), canned tuna/sardines, tofu, tempeh, frozen vegetables, rice, oats, bread, milk, yogurt and similar.")
            appendLine("- Shopping list total must fit a budget of about RM ${c.budgetRm}. Give estimated Malaysian prices in RM (rough is fine), grouped by section.")
            appendLine("- Also 6 to 8 tasty but sensible snacks from the same store (treats included), each with kcal and protein per portion, that do not contain the allergens.")
            appendLine("- 3 short tips.")
            appendLine("Return ONLY JSON with this shape:")
            appendLine("""{"recipes":[{"name":"","servings":3,"minutes":30,"kcal":550,"protein":40,"fat":15,"carbs":60,"ingredients":["200 г риса"],"steps":["Шаг 1"]}],"shopping":[{"name":"","amount":"1 кг","price_rm":8.5,"section":"Мясо и рыба"}],"total_rm":110,"snacks":[{"name":"","kcal":150,"protein":10,"note":"почему хорошо"}],"tips":[""]}""")
            appendLine("kcal/protein/fat/carbs in recipes are PER ONE SERVING.")
        }
        return GeminiClient.generate(apiKey, model, listOf(GeminiClient.textPart(prompt)), jsonResponse = true, readTimeoutMs = 180_000)
            .mapCatching { json -> parsePlan(json); json }
    }

    fun suggestNow(
        apiKey: String,
        model: String,
        c: PlannerContext,
        eatenKcal: Int,
        eatenProtein: Double,
        hour: Int,
        planRecipes: List<String>
    ): Result<List<Suggestion>> {
        val prompt = buildString {
            append(contextBlock(c))
            appendLine("Already eaten today: $eatenKcal kcal, ${eatenProtein.toInt()} g protein. Current time: $hour:00.")
            appendLine("Remaining: ${c.kcalGoal - eatenKcal} kcal, ${(c.proteinGoal - eatenProtein).toInt()} g protein.")
            if (planRecipes.isNotEmpty()) appendLine("He has cooked these this week (prefer them if they fit): ${planRecipes.joinToString()}.")
            appendLine("Suggest 3 options for what to eat next that fit the remaining budget: one to cook/eat at home, one to buy at a nearby Malaysian shop or 7-Eleven, one to order at a typical local cafe (mamak/kopitiam).")
            appendLine("If little is left, suggest light high-protein options. Return ONLY JSON:")
            appendLine("""{"options":[{"name":"","kcal":400,"protein":30,"fat":10,"carbs":45,"how":"one short sentence in Russian"}]}""")
        }
        return GeminiClient.generate(apiKey, model, listOf(GeminiClient.textPart(prompt)), jsonResponse = true)
            .mapCatching { json ->
                val root = json.trim().let { if (it.startsWith("[")) JSONObject().put("options", JSONArray(it)) else JSONObject(it) }
                val arr = root.optJSONArray("options") ?: JSONArray()
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.map { o ->
                    Suggestion(
                        name = o.optString("name").trim(),
                        kcal = o.optDouble("kcal", 0.0).toIntSafe(),
                        protein = o.optDouble("protein", 0.0).safe(),
                        fat = o.optDouble("fat", 0.0).safe(),
                        carbs = o.optDouble("carbs", 0.0).safe(),
                        how = o.optString("how").trim()
                    )
                }.filter { it.name.isNotEmpty() }
            }
    }

    fun parsePlan(json: String): MealPlan {
        val o = JSONObject(json.trim())
        val recipes = o.optJSONArray("recipes").objects().map { r ->
            Recipe(
                name = r.optString("name").trim(),
                servings = r.optInt("servings", 1).coerceAtLeast(1),
                minutes = r.optInt("minutes", 0),
                kcal = r.optDouble("kcal", 0.0).toIntSafe(),
                protein = r.optDouble("protein", 0.0).safe(),
                fat = r.optDouble("fat", 0.0).safe(),
                carbs = r.optDouble("carbs", 0.0).safe(),
                ingredients = r.optJSONArray("ingredients").strings(),
                steps = r.optJSONArray("steps").strings()
            )
        }.filter { it.name.isNotEmpty() }
        val shopping = o.optJSONArray("shopping").objects().map { s ->
            ShopItem(
                name = s.optString("name").trim(),
                amount = s.optString("amount").trim(),
                priceRm = s.optDouble("price_rm").takeIf { !it.isNaN() && it >= 0 },
                section = s.optString("section").trim().ifEmpty { "Другое" }
            )
        }.filter { it.name.isNotEmpty() }
        val snacks = o.optJSONArray("snacks").objects().map { s ->
            Snack(
                name = s.optString("name").trim(),
                kcal = s.optDouble("kcal", 0.0).toIntSafe(),
                protein = s.optDouble("protein", 0.0).safe(),
                note = s.optString("note").trim()
            )
        }.filter { it.name.isNotEmpty() }
        val total = o.optDouble("total_rm").takeIf { !it.isNaN() } ?: shopping.mapNotNull { it.priceRm }.sum().takeIf { it > 0 }
        if (recipes.isEmpty() && shopping.isEmpty()) throw IllegalStateException("Gemini вернул пустой план. Попробуй ещё раз.")
        return MealPlan(recipes, shopping, total, snacks, o.optJSONArray("tips").strings())
    }

    private fun JSONArray?.objects(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

    private fun JSONArray?.strings(): List<String> =
        if (this == null) emptyList() else (0 until length()).map { optString(it).trim() }.filter { it.isNotEmpty() }

    private fun Double.safe(): Double = if (isNaN() || this < 0) 0.0 else this
    private fun Double.toIntSafe(): Int = if (isNaN() || this < 0) 0 else Math.round(this).toInt()
}
