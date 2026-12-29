package com.uriel.healthconnecttest.widget

import android.graphics.*
import com.uriel.healthconnecttest.sync.NutritionMetric
import kotlin.math.min
import java.text.NumberFormat

object CustomRingsRenderer {
    fun value(progress: NutritionWidgetProgress, metric: NutritionMetric): Pair<Double, Double> = when (metric) {
        NutritionMetric.Calories -> progress.caloriesKcal to progress.caloriesGoal
        NutritionMetric.Protein -> progress.proteinG to progress.proteinGoal
        NutritionMetric.Carbs -> progress.carbsG to progress.carbsGoal
        NutritionMetric.Fat -> progress.fatG to progress.fatGoal
        NutritionMetric.Fiber -> progress.fiberG to progress.fiberGoal
    }
    fun render(settings: CustomRingsSettings, width: Int, height: Int, progress: NutritionWidgetProgress, image: Bitmap? = null, caloriesOnly: Boolean = false): Bitmap {
        val w = (width.coerceIn(40, 600) * 2).coerceAtMost(700)
        val h = (height.coerceIn(40, 600) * 2).coerceAtMost(700)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap); val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val edge = min(w, h).toFloat(); val cx = w / 2f; val cy = h / 2f
        val clip = Path().apply {
            if (settings.cornerRadius == 1f) addCircle(cx, cy, edge / 2f, Path.Direction.CW)
            else addRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), edge * settings.cornerRadius / 2f, edge * settings.cornerRadius / 2f, Path.Direction.CW)
        }
        canvas.save(); canvas.clipPath(clip)
        if (settings.background != RingsBackground.Transparent) {
            canvas.drawColor(settings.backgroundColor)
            if (settings.background == RingsBackground.Image && image != null) {
                val scale = maxOf(w.toFloat() / image.width, h.toFloat() / image.height)
                val dest = RectF(cx - image.width * scale / 2, cy - image.height * scale / 2,
                    cx + image.width * scale / 2, cy + image.height * scale / 2)
                paint.isFilterBitmap = true; canvas.drawBitmap(image, null, dest, paint)
                paint.color = 0x55000000; canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
            }
        }
        val outer = edge * .435f
        val stroke = edge * .032f
        val spacing = edge * .058f
        settings.rings.forEachIndexed { i, ring ->
            val radius = outer - i * spacing
            paint.style = Paint.Style.STROKE; paint.strokeWidth = stroke; paint.strokeCap = Paint.Cap.ROUND
            paint.color = (ring.color and 0x00FFFFFF) or 0x38000000
            canvas.drawCircle(cx, cy, radius, paint)
            val (value, goal) = value(progress, ring.metric)
            val ratio = if (goal > 0 && value.isFinite() && goal.isFinite()) (value / goal).coerceIn(0.0, 1.0).toFloat() else 0f
            paint.color = ring.color
            if (ratio > 0) canvas.drawArc(cx - radius, cy - radius, cx + radius, cy + radius, -90f, ratio * 360, false, paint)
        }
        val center = when {
            caloriesOnly -> NutritionMetric.Calories
            settings.rings.any { it.metric == settings.centerMetric } -> settings.centerMetric
            else -> settings.rings.first().metric
        }
        val value = value(progress, center).first
        val text = NumberFormat.getIntegerInstance().format(value)
        val hole = outer - (settings.rings.size - 1) * spacing - stroke
        paint.style = Paint.Style.FILL; paint.color = settings.textColor
        paint.textAlign = Paint.Align.CENTER; paint.typeface = Typeface.create("sans-serif", Typeface.BOLD)
        paint.textSize = settings.centerTextSize * 2f
        val maxTextWidth = hole * (if (caloriesOnly) 1.82f else 1.6f)
        if (paint.measureText(text) > maxTextWidth) paint.textSize *= maxTextWidth / paint.measureText(text)
        val baseline = cy - (paint.ascent() + paint.descent()) / 2f - edge * .025f
        canvas.drawText(text, cx, baseline, paint)
        paint.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        paint.textSize = if (caloriesOnly) edge * .065f else min(paint.textSize * .48f, hole * .24f)
        val caption = if (caloriesOnly) center.unit else center.label + if (settings.showUnits) " · ${center.unit}" else ""
        if (paint.measureText(caption) > maxTextWidth) paint.textSize *= maxTextWidth / paint.measureText(caption)
        canvas.drawText(caption, cx, baseline + edge * .085f, paint)
        canvas.restore()
        return bitmap
    }
}
