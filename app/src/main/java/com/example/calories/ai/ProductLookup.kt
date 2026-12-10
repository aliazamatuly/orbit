package com.example.calories.ai

import org.json.JSONObject
import java.io.FileNotFoundException
import java.net.HttpURLConnection
import java.net.URL
import java.net.UnknownHostException

/** Продукт из базы Open Food Facts по штрихкоду. Значения на [grams] г. */
data class Product(
    val name: String,
    val grams: Double,
    val kcal: Double,
    val protein: Double,
    val fat: Double,
    val carbs: Double,
    /** Значения выше указаны на порцию с упаковки (а не на 100 г) */
    val perServing: Boolean,
    val allergyWarning: String?
)

/**
 * Бесплатная открытая база продуктов (openfoodfacts.org), ключ не нужен.
 * Вызывать из фонового потока.
 */
object ProductLookup {

    fun find(barcode: String, allergies: String): Result<Product?> = runCatching {
        val code = barcode.filter { it.isDigit() }
        require(code.isNotEmpty()) { "Не удалось прочитать штрихкод" }
        val url = URL(
            "https://world.openfoodfacts.org/api/v2/product/$code.json" +
                "?fields=product_name,product_name_en,brands,nutriments,serving_size,serving_quantity,allergens_tags,traces_tags"
        )
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("User-Agent", "KBJU-Android/0.3 (personal calorie tracker)")
        }
        val body = try {
            val c = conn.responseCode
            if (c == 404) return@runCatching null
            if (c !in 200..299) throw IllegalStateException("База продуктов не отвечает (HTTP $c). Попробуй позже.")
            conn.inputStream.bufferedReader().use { it.readText() }
        } catch (e: FileNotFoundException) {
            return@runCatching null
        } catch (e: UnknownHostException) {
            throw IllegalStateException("Нет интернета. Для поиска по штрихкоду нужен интернет.")
        } finally {
            conn.disconnect()
        }
        parse(body, allergies)
    }

    fun parse(body: String, allergies: String): Product? {
        val root = JSONObject(body)
        if (root.optInt("status", 0) != 1) return null
        val p = root.optJSONObject("product") ?: return null
        val n = p.optJSONObject("nutriments") ?: JSONObject()

        val name = listOf(p.optString("product_name"), p.optString("product_name_en"))
            .map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: "Продукт"
        val brand = p.optString("brands").split(',').firstOrNull()?.trim().orEmpty()
        val fullName = if (brand.isNotEmpty() && !name.contains(brand, ignoreCase = true)) "$name ($brand)" else name

        val servingG = p.optString("serving_quantity").replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 }
        val kcalServing = n.num("energy-kcal_serving")
        val per100 = n.num("energy-kcal_100g") ?: n.num("energy_100g")?.let { it / 4.184 }

        val product = if (servingG != null && kcalServing != null) {
            Product(
                name = fullName, grams = servingG, kcal = kcalServing,
                protein = n.num("proteins_serving") ?: 0.0,
                fat = n.num("fat_serving") ?: 0.0,
                carbs = n.num("carbohydrates_serving") ?: 0.0,
                perServing = true, allergyWarning = null
            )
        } else if (per100 != null) {
            Product(
                name = fullName, grams = 100.0, kcal = per100,
                protein = n.num("proteins_100g") ?: 0.0,
                fat = n.num("fat_100g") ?: 0.0,
                carbs = n.num("carbohydrates_100g") ?: 0.0,
                perServing = false, allergyWarning = null
            )
        } else {
            return null // продукт есть, но без КБЖУ
        }
        return product.copy(allergyWarning = allergyWarning(p, allergies))
    }

    /** Ищет арахис и орехи (и другие слова из настроек) в составе и «может содержать». */
    private fun allergyWarning(p: JSONObject, allergies: String): String? {
        if (allergies.isBlank()) return null
        val wantsNuts = allergies.contains("орех", true) || allergies.contains("nut", true)
        val wantsPeanut = allergies.contains("арахис", true) || allergies.contains("peanut", true)
        fun tags(key: String): List<String> {
            val arr = p.optJSONArray(key) ?: return emptyList()
            return (0 until arr.length()).map { arr.optString(it).lowercase() }
        }
        fun hit(list: List<String>) = list.any { t ->
            (wantsPeanut && t.contains("peanut")) || (wantsNuts && t.contains("nut") && !t.contains("nutmeg"))
        }
        return when {
            hit(tags("allergens_tags")) -> "В составе есть арахис или орехи. Не ешь это."
            hit(tags("traces_tags")) -> "На упаковке: может содержать следы арахиса или орехов."
            else -> null
        }
    }

    private fun JSONObject.num(key: String): Double? {
        if (!has(key)) return null
        val v = optDouble(key)
        return if (v.isNaN() || v < 0) null else v
    }
}
