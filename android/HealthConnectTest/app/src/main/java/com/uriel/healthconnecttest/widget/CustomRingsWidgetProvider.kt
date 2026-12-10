package com.uriel.healthconnecttest.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.widget.RemoteViews
import com.uriel.healthconnecttest.R
import kotlinx.coroutines.*

class CustomRingsWidgetProvider : AppWidgetProvider() {
    private fun refresh(context: Context) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch { try { updateAll(context) } finally { pending.finish() } }
    }
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = refresh(context)
    override fun onDeleted(context: Context, ids: IntArray) { ids.forEach { CustomRingsStore.delete(context, it) } }
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != PIN_CONFIGURED) { super.onReceive(context, intent); return }
        val manager = AppWidgetManager.getInstance(context)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (manager.getAppWidgetInfo(id)?.provider != ComponentName(context, CustomRingsWidgetProvider::class.java)) return
        val settings = runCatching { CustomRingsSettings.parse(intent.getStringExtra("settings").orEmpty()) }.getOrNull() ?: return
        CustomRingsStore.save(context, id, settings); refresh(context)
    }
    companion object {
        const val PIN_CONFIGURED = "com.uriel.healthconnecttest.PIN_CUSTOM_RINGS"
        suspend fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val progress = NutritionWidgetStore.getTodayProgress(context)
            manager.getAppWidgetIds(ComponentName(context, CustomRingsWidgetProvider::class.java)).forEach { id ->
                val settings = CustomRingsStore.read(context, id)
                val options = manager.getAppWidgetOptions(id)
                val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 150).coerceAtLeast(40)
                val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 150).coerceAtLeast(40)
                val image = if (settings.imageName.isNotEmpty()) BitmapFactory.decodeFile(CustomRingsStore.imageFile(context, settings.imageName).path) else null
                val bitmap = CustomRingsRenderer.render(settings, width, height, progress, image)
                image?.recycle()
                val views = RemoteViews(context.packageName, R.layout.widget_custom_rings)
                views.setImageViewBitmap(R.id.custom_rings_image, bitmap)
                views.setViewVisibility(R.id.custom_rings_settings, if (minOf(width, height) < 90) android.view.View.GONE else android.view.View.VISIBLE)
                views.setOnClickPendingIntent(R.id.custom_rings_image, WidgetLaunchIntent.openAppPendingIntent(context))
                views.setContentDescription(R.id.custom_rings_image, settings.rings.joinToString("; ") {
                    val (value, goal) = CustomRingsRenderer.value(progress, it.metric)
                    "${it.metric.label}: ${value.toInt()} of ${goal.toInt()} ${it.metric.unit}"
                })
                val intent = Intent(context, CustomRingsConfigActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                views.setOnClickPendingIntent(R.id.custom_rings_settings, PendingIntent.getActivity(context, id, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                manager.updateAppWidget(id, views)
            }
        }
    }
}
