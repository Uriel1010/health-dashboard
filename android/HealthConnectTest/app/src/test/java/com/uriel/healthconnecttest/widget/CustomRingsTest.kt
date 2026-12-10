package com.uriel.healthconnecttest.widget

import android.graphics.Bitmap
import android.graphics.Color
import com.uriel.healthconnecttest.sync.NutritionMetric
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CustomRingsTest {
    private val progress = NutritionWidgetProgress(1200.0, 80.0, 20.0)
    @Test fun allSettingsRoundTripAndAreIndependentPerWidget() {
        val context = RuntimeEnvironment.getApplication()
        val config = CustomRingsSettings(rings = listOf(RingChoice(NutritionMetric.Protein, Color.RED)),
            background = RingsBackground.Transparent, cornerRadius = 1f, centerTextSize = 32f, showUnits = false)
        assertEquals(config, CustomRingsSettings.parse(config.json()))
        CustomRingsStore.save(context, 1, config)
        CustomRingsStore.save(context, 2, CustomRingsSettings())
        assertEquals(config, CustomRingsStore.read(context, 1))
        assertNotEquals(config, CustomRingsStore.read(context, 2))
        CustomRingsStore.delete(context, 1)
        assertEquals(CustomRingsSettings(), CustomRingsStore.read(context, 1))
    }
    @Test fun rejectsEmptyDuplicateAndUnsafeImagePaths() {
        assertTrue(runCatching { CustomRingsSettings(rings = emptyList()) }.isFailure)
        val ring = RingChoice(NutritionMetric.Protein, Color.BLUE)
        assertTrue(runCatching { CustomRingsSettings(rings = listOf(ring, ring)) }.isFailure)
        assertTrue(runCatching { CustomRingsSettings(imageName = "../secrets") }.isFailure)
    }
    @Test fun rendersEverySizeAndRingCountWithBoundedMemory() {
        for (count in 1..5) for (width in 1..5) for (height in 1..5) {
            val settings = CustomRingsSettings(rings = CustomRingsSettings().rings.take(count))
            val bitmap = CustomRingsRenderer.render(settings, width * 72, height * 72, progress)
            assertTrue(bitmap.width <= 700 && bitmap.height <= 700)
            bitmap.recycle()
        }
    }
    @Test fun transparentBackgroundAndRoundClipPreserveAlpha() {
        val transparent = CustomRingsRenderer.render(CustomRingsSettings(background = RingsBackground.Transparent), 100, 100, progress)
        assertEquals(0, Color.alpha(transparent.getPixel(0, 0)))
        val circle = CustomRingsRenderer.render(CustomRingsSettings(cornerRadius = 1f), 100, 100, progress)
        assertEquals(0, Color.alpha(circle.getPixel(1, 1)))
        val square = CustomRingsRenderer.render(CustomRingsSettings(cornerRadius = 0f), 100, 100, progress)
        assertEquals(255, Color.alpha(square.getPixel(1, 1)))
    }
    @Test fun customImageIsActuallyDrawn() {
        val image = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val bitmap = CustomRingsRenderer.render(CustomRingsSettings(background = RingsBackground.Image, cornerRadius = 0f), 100, 100, progress, image)
        assertTrue(Color.red(bitmap.getPixel(3, 3)) > Color.blue(bitmap.getPixel(3, 3)))
    }
    @Test fun createVisualReviewBoard() {
        val board = Bitmap.createBitmap(1400, 1000, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(board); canvas.drawColor(0xFFDDDDE6.toInt())
        val text = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 24f; color = Color.BLACK }
        val samples = listOf(
            Triple("Five rings · 1×1", CustomRingsSettings(), 72 to 72),
            Triple("One ring · transparent", CustomRingsSettings(rings = CustomRingsSettings().rings.take(1), background = RingsBackground.Transparent, textColor = Color.BLACK), 150 to 150),
            Triple("Square · no units", CustomRingsSettings(cornerRadius = 0f, showUnits = false), 150 to 150),
            Triple("Circle · three rings", CustomRingsSettings(rings = CustomRingsSettings().rings.take(3), cornerRadius = 1f), 150 to 150),
            Triple("Light · large text", CustomRingsSettings(backgroundColor = Color.WHITE, textColor = Color.BLACK, centerTextSize = 40f), 150 to 150),
            Triple("Tall · 1×5", CustomRingsSettings(), 60 to 200),
            Triple("Wide · 5×1", CustomRingsSettings(), 150 to 50),
            Triple("Custom colors", CustomRingsSettings(rings = listOf(RingChoice(NutritionMetric.Carbs, Color.RED), RingChoice(NutritionMetric.Fiber, Color.BLUE)), centerMetric = NutritionMetric.Fiber), 150 to 150)
        )
        samples.forEachIndexed { i, (label, config, size) ->
            val left = (i % 4) * 350f; val top = (i / 4) * 500f
            canvas.drawText(label, left + 12f, top + 35f, text)
            val image = CustomRingsRenderer.render(config, size.first, size.second, progress)
            canvas.drawBitmap(image, left + (350 - image.width) / 2f, top + 60f, null)
        }
        val output = java.io.File("build/reports/custom-rings-review.png").apply { parentFile.mkdirs() }
        output.outputStream().use { board.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
