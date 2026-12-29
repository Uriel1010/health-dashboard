package com.uriel.healthconnecttest.widget

import android.app.Application
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.AlarmClock
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.work.*
import com.uriel.healthconnecttest.R
import java.util.Locale
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class ClockApplication : Application(), WidgetExtension {
    override suspend fun refreshWidgets() = ClockProvider.render(this)
    @Composable override fun GalleryEntry() = ClockGallery()
}

internal val denver = ClockCity("Denver", "US", "America/Denver", 39.74, -104.99)
internal fun Context.clockPrefs() = getSharedPreferences("clock_instances", Context.MODE_PRIVATE)
internal fun Context.city(key: String): ClockCity? =
    clockPrefs().getString(key, null)?.let { runCatching { ClockCity.parse(it) }.getOrNull() }

internal fun ClockCity.flag() = country.map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")
internal fun Context.clockIds() = AppWidgetManager.getInstance(this)
    .getAppWidgetIds(ComponentName(this, ClockProvider::class.java))

private const val WEATHER_WORK = "clock-forecast"

class ForecastWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val context = applicationContext
        val cities = context.clockIds().asList().mapNotNull { context.city("sky$it") }.distinct()
        for (city in cities) {
            try {
                ClockWeather.refresh(context, city)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep the last observation until expiry. The next widget update retries.
            }
        }
        ClockProvider.render(context)
        return Result.success()
    }
}

class ClockProvider : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
                Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_LOCALE_CHANGED,
                Intent.ACTION_DATE_CHANGED)) refresh(context)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        refresh(context, false)

    override fun onDeleted(context: Context, ids: IntArray) {
        val edit = context.clockPrefs().edit()
        ids.forEach { edit.remove("sky$it").remove("world$it").remove("rings$it") }
        edit.apply()
    }

    override fun onDisabled(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WEATHER_WORK)
    }

    private fun refresh(context: Context, forecast: Boolean = true) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                render(context)
                if (forecast) requestWeather(context)
            } finally { pending.finish() }
        }
    }

    companion object {
        private val lock = Mutex()

        fun requestWeather(context: Context) {
            if (context.clockIds().none { context.city("sky$it") != null }) return
            val work = OneTimeWorkRequestBuilder<ForecastWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(WEATHER_WORK, ExistingWorkPolicy.REPLACE, work)
        }

        suspend fun render(context: Context) = withContext(Dispatchers.IO) {
            lock.withLock {
                val manager = AppWidgetManager.getInstance(context)
                val ids = context.clockIds()
                if (ids.isEmpty()) return@withLock
                val progress = NutritionWidgetStore.getTodayProgress(context)
                for (id in ids) {
                    val opts = manager.getAppWidgetOptions(id)
                    val portrait = views(context, id, progress,
                        opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 320),
                        opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 240))
                    val landscape = views(context, id, progress,
                        opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 360),
                        opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 180))
                    manager.updateAppWidget(id, RemoteViews(landscape, portrait))
                }
            }
        }

        internal fun views(context: Context, id: Int, progress: NutritionWidgetProgress,
                           width: Int, height: Int): RemoteViews {
            val world = context.city("world$id") ?: denver
            val weather = context.city("sky$id")?.let { ClockWeather.display(context, it) }.orEmpty()
            val source = context.clockPrefs().getInt("rings$id", -1)
            val settings = CustomRingsStore.read(context, source).copy(
                background = RingsBackground.Transparent, textColor = android.graphics.Color.WHITE,
                centerTextSize = 23f)
            val locale = context.resources.configuration.locales[0]
            val date = DateFormat.getBestDateTimePattern(locale, "EEEdMMM")
            val scale = minOf(width / 320f, height / 240f).coerceIn(.55f, 1.6f)
            return RemoteViews(context.packageName, R.layout.clock_nutrition).apply {
                fun size(view: Int, dp: Float) = setTextViewTextSize(view, TypedValue.COMPLEX_UNIT_DIP, dp)
                localClock(context, width, height)
                size(R.id.world_time, 31f * scale)
                size(R.id.world_city, 13f * scale)
                size(R.id.world_zone, 12f * scale)
                size(R.id.calendar_date, 17f * scale)
                size(R.id.sky, 17f * scale)
                setCharSequence(R.id.calendar_date, "setFormat12Hour", date)
                setCharSequence(R.id.calendar_date, "setFormat24Hour", date)
                setTextViewText(R.id.sky, if (weather.isEmpty()) "" else "$weather   ")
                setString(R.id.world_time, "setTimeZone", world.zone)
                setTextViewText(R.id.world_city, world.name.uppercase(Locale.ROOT) + " " + world.flag())
                val label = java.time.ZoneId.of(world.zone).getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH)
                setTextViewText(R.id.world_zone, if (world.zone == denver.zone) "Mountain Time" else label)
                setImageViewBitmap(R.id.clock_rings, CustomRingsRenderer.render(settings, 154, 154, progress, caloriesOnly = true))
                setContentDescription(R.id.clock_rings, "${progress.caloriesKcal.toInt()} kcal")
                setOnClickPendingIntent(R.id.clock_rings, WidgetLaunchIntent.openAppPendingIntent(context))
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                setOnClickPendingIntent(R.id.local_target, PendingIntent.getActivity(context, id,
                    Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags))
                setOnClickPendingIntent(R.id.world_target, PendingIntent.getActivity(context, id,
                    Intent(context, ClockSettingsActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id), flags))
            }
        }
    }
}


// TextClock owns every tick. Android 12+ can clip identical live clocks into
// pixel-aligned strips, approximating the fade without rendering time bitmaps.
private fun RemoteViews.localClock(context: Context, width: Int, height: Int) {
    val font = minOf(width * .355f, height * .405f)
    setTextViewTextSize(R.id.local_time, TypedValue.COMPLEX_UNIT_DIP, font)
    if (Build.VERSION.SDK_INT < 31) return
    val alpha = listOf(255, 250, 226, 184, 145, 117, 108, 100)
    val px = TypedValue.COMPLEX_UNIT_PX
    val step = (font * 1.4f * context.resources.displayMetrics.density / alpha.size).toInt().coerceAtLeast(1)
    setViewVisibility(R.id.local_time, View.GONE)
    removeAllViews(R.id.bands)
    alpha.forEachIndexed { index, opacity ->
        val strip = RemoteViews(context.packageName, R.layout.clock_band).apply {
            setViewLayoutHeight(R.id.band, step.toFloat(), px)
            setViewLayoutHeight(R.id.band_digits, (step * alpha.size).toFloat(), px)
            setViewLayoutMargin(R.id.band_digits, RemoteViews.MARGIN_TOP, -index * step.toFloat(), px)
            setTextViewTextSize(R.id.band_digits, TypedValue.COMPLEX_UNIT_DIP, font)
            setTextColor(R.id.band_digits, android.graphics.Color.argb(opacity, 255, 255, 255))
        }
        addView(R.id.bands, strip)
    }
}
