package com.uriel.healthconnecttest.ui

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.uriel.healthconnecttest.sync.*
import com.uriel.healthconnecttest.ui.theme.HealthConnectTestTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class MealEditorUiTest {
    @get:Rule val compose = createComposeRule()
    private val meal = ServerMeal(123, "123", "client", "2026-12-10T12:00:00Z", MealType.Lunch,
        "Rice", 650.0, 42.0, 70.0, 20.0, null, null, null)
    @Test fun detailsOfferCopyActionsAndEditorKeepsValidationOnScreen() {
        compose.setContent { HealthConnectTestTheme {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { MealManagementActions(meal, "test") {} }
        } }
        compose.onNodeWithText("Copy meal ID").assertExists()
        compose.onNodeWithText("Copy meal").assertExists()
        compose.onNodeWithText("Edit nutrition").performClick()
        compose.onNodeWithText("Calories (kcal)").performTextClearance()
        compose.onNodeWithText("Calories (kcal)").performTextInput("-1")
        compose.onNodeWithText("Save changes").performScrollTo().performClick()
        compose.onNodeWithText("Enter 0–10000").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Cancel").performScrollTo().performClick()
        compose.onNodeWithText("Edit nutrition").assertExists()
    }
    @Test
    @Config(qualifiers = "w375dp-h812dp-night")
    fun largeTextInDarkModeKeepsEditorActionsReachable() {
        compose.setContent {
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(1f, 2f)) {
                HealthConnectTestTheme {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { MealManagementActions(meal, "test") {} }
                }
            }
        }
        compose.onNodeWithText("Edit nutrition").performScrollTo().performClick()
        compose.onNodeWithText("Sodium (mg)").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Save changes").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Cancel").performScrollTo().performClick()
    }
}
