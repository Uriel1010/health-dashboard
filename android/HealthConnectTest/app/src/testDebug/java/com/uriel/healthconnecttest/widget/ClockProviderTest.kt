package com.uriel.healthconnecttest.widget

import android.view.View
import android.widget.*
import com.uriel.healthconnecttest.R
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = [28, 36], qualifiers = "he-rIL-mdpi")
class ClockProviderTest {
    @Test fun independentLiveClocksAndTransparentHebrewLayout() {
        val context = RuntimeEnvironment.getApplication()
        val tokyo = ClockCity("Tokyo", "JP", "Asia/Tokyo", 35.68, 139.69)
        context.clockPrefs().edit().putString("world2", tokyo.json()).apply()
        for ((id, city) in listOf(1 to denver, 2 to tokyo)) {
            val width = if (id == 1) 230 else 360
            val height = if (id == 1) 164 else 300
            val root = ClockProvider.views(context, id, NutritionWidgetProgress(832.0, 21.0, 7.0),
                width, height).apply(context, FrameLayout(context))
            val activity = org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).setup()
            activity.get().setContentView(root)
            root.onVisibilityAggregated(true)
            root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
            root.layout(0, 0, width, height)
            val image = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(image)
            canvas.drawColor(0xff192042.toInt())
            root.draw(canvas)
            val file = java.io.File("build/reports/clock-${android.os.Build.VERSION.SDK_INT}-$id.png")
            file.parentFile?.mkdirs()
            file.outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            assertTrue("Visible clock pixels", (height / 5..height / 2).any { y ->
                (0 until width).any { x -> android.graphics.Color.red(image.getPixel(x, y)) > 90 }
            })
            assertTrue("Visible date pixels", (0 until height / 9).any { y ->
                (0 until width).any { x -> android.graphics.Color.red(image.getPixel(x, y)) > 90 }
            })
            assertNull(root.background)
            val rings = root.findViewById<ImageView>(R.id.clock_rings)
            assertTrue(rings.right <= root.findViewById<View>(R.id.world_target).left)
            assertEquals("832 kcal", rings.contentDescription)
            assertEquals("", root.findViewById<TextView>(R.id.sky).text.toString())
            assertEquals(city.zone, root.findViewById<TextClock>(R.id.world_time).timeZone)
            val digits = root.findViewById<TextClock>(R.id.band_digits) ?: root.findViewById<TextClock>(R.id.local_time)
            assertEquals("HH:mm", digits.format12Hour)
            assertEquals("HH:mm", digits.format24Hour)
            assertNull(digits.timeZone)
            assertTrue(digits.width > 0)
            assertTrue("Empty digits", digits.text.isNotBlank())
            val date = root.findViewById<TextClock>(R.id.calendar_date)
            assertTrue("Date: ${date.text} ${date.width}x${date.height} pattern=${date.format12Hour}", date.text.isNotBlank() && date.width > 0)
            activity.pause().stop().destroy()
            assertTrue(root.findViewById<View>(R.id.local_target).isClickable)
            assertTrue(root.findViewById<View>(R.id.world_target).isClickable)
        }
    }
}
