package com.uriel.healthconnecttest.sync

import org.json.JSONObject

data class MealNutritionEdit(val calories: Double, val protein: Double, val carbs: Double,
    val fat: Double, val fiber: Double?, val sugar: Double?, val sodium: Double?) {
    fun toJson(): JSONObject = JSONObject().apply {
        values().zip(KEYS).forEach { (value, key) -> put(key, value ?: JSONObject.NULL) }
    }
    fun values() = listOf(calories, protein, carbs, fat, fiber, sugar, sodium)
    init {
        require(values().zip(LIMITS).all { (value, limit) -> value == null || value.isFinite() && value in 0.0..limit }) {
            "Enter finite, non-negative nutrition values within the displayed limits."
        }
    }
    companion object {
        val KEYS = listOf("caloriesKcal", "proteinG", "carbsG", "fatG", "fiberG", "sugarG", "sodiumMg")
        val LABELS = listOf("Calories (kcal)", "Protein (g)", "Carbs (g)", "Fat (g)", "Fiber (g)", "Sugar (g)", "Sodium (mg)")
        val LIMITS = listOf(10000.0, 2000.0, 2000.0, 2000.0, 500.0, 1000.0, 100000.0)
        fun errors(fields: List<String>): List<String?> = fields.mapIndexed { i, text ->
            val value = text.toDoubleOrNull()
            if (i >= 4 && text.isBlank()) null
            else if (value == null || !value.isFinite() || value !in 0.0..LIMITS[i]) "Enter 0–${LIMITS[i].toInt()}" else null
        }
        fun parse(fields: List<String>): MealNutritionEdit {
            require(fields.size == 7 && errors(fields).all { it == null }) { "Check the highlighted nutrition fields." }
            val n = fields.map { it.toDoubleOrNull() }
            return MealNutritionEdit(n[0]!!, n[1]!!, n[2]!!, n[3]!!, n[4], n[5], n[6])
        }
        fun from(meal: ServerMeal) = MealNutritionEdit(meal.caloriesKcal, meal.proteinG, meal.carbsG,
            meal.fatG, meal.fiberG, meal.sugarG, meal.sodiumMg)
    }
}

fun ServerMeal.clipboardJson(): String = MealNutritionEdit.from(this).toJson()
    .put("mealId", serverId).put("id", serverId).put("title", title)
    .put("serverMealId", syncId).put("clientMealId", clientRecordId)
    .put("eatenAt", eatenAt).put("mealType", mealType.apiValue).toString(2)
