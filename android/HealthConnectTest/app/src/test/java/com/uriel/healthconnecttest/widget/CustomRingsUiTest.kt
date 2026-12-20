package com.uriel.healthconnecttest.widget

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "w375dp-h812dp-port")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CustomRingsUiTest {
    @get:Rule val compose = createAndroidComposeRule<CustomRingsConfigActivity>()
    @Test fun ringSelectionUpdatesPreviewAndKeepsAtLeastOneRing() {
        compose.onNodeWithText("Your nutrition rings").assertExists()
        val screenshot = java.io.File("build/reports/custom-rings-editor.png").apply { parentFile?.mkdirs() }
        val image = compose.runOnIdle {
            val view = compose.activity.window.decorView
            android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888).also {
                view.draw(android.graphics.Canvas(it))
            }
        }
        screenshot.outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        compose.onNodeWithText("Rings · 5 of 5").performScrollTo().assertIsDisplayed()
        listOf("protein", "carbs", "fat", "fiber").forEach { nutrient ->
            compose.onNodeWithContentDescription("Show $nutrient ring").performScrollTo().performClick()
        }
        compose.onNodeWithText("Rings · 1 of 5").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Show calories ring").assertIsNotEnabled()
        compose.onNodeWithText("Add widget").performScrollTo().assertExists()
    }
    @Test
    @Config(qualifiers = "w812dp-h375dp-land")
    fun landscapeStillReachesAllSettingsAndActions() {
        compose.onNodeWithText("Text color").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Cancel").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Add widget").assertIsDisplayed()
    }
}
