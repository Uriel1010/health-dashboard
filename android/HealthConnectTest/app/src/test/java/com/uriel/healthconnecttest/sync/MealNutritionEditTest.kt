package com.uriel.healthconnecttest.sync

import org.junit.Assert.*
import org.junit.Test

class MealNutritionEditTest {
    @Test fun keepsDecimalsAndOptionalUnknownNutrients() {
        val edit = MealNutritionEdit.parse(listOf("650.5", "42.25", "70", "20", "", "3.2", ""))
        assertEquals(42.25, edit.toJson().getDouble("proteinG"), 0.0)
        assertTrue(edit.toJson().isNull("fiberG"))
        assertTrue(edit.toJson().isNull("sodiumMg"))
    }
    @Test fun rejectsNonFiniteNegativeAndExcessiveValues() {
        listOf("NaN", "Infinity", "-1", "10001", "oops", "").forEach { invalid ->
            assertNotNull(MealNutritionEdit.errors(listOf(invalid, "0", "0", "0", "", "", ""))[0])
        }
    }
    @Test fun clipboardMealIncludesStableRecoveryIdAndMacros() {
        val meal = ServerMeal(123, "123", "client", "2026-12-10T12:00:00Z", MealType.Lunch,
            "Rice", 650.0, 42.0, 70.0, 20.0, null, null, null)
        val json = org.json.JSONObject(meal.clipboardJson())
        assertEquals(123L, json.getLong("mealId"))
        assertEquals("Rice", json.getString("title"))
        assertEquals(42.0, json.getDouble("proteinG"), 0.0)
    }
}
