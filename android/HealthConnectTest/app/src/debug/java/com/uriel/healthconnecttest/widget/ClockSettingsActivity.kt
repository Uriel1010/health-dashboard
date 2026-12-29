package com.uriel.healthconnecttest.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*

@Composable
internal fun ClockGallery() {
    val context = LocalContext.current
    val manager = AppWidgetManager.getInstance(context)
    val progress by produceState<NutritionWidgetProgress?>(null) {
        value = NutritionWidgetStore.getTodayProgress(context)
    }
    var notice by remember { mutableStateOf("") }
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Clock & nutrition", style = MaterialTheme.typography.titleMedium)
            Text("5 × 4 · Transparent · Tap the world clock to choose cities and rings.")
            progress?.let { today ->
                AndroidView(factory = {
                    val parent = FrameLayout(it)
                    ClockProvider.views(it, -1, today, 280, 200).apply(it, parent)
                }, modifier = Modifier.fillMaxWidth().height(200.dp).background(Color(0xFF242642)))
            }
            Button(onClick = {
                val requested = manager.isRequestPinAppWidgetSupported && runCatching {
                    manager.requestPinAppWidget(ComponentName(context, ClockProvider::class.java), null, null)
                }.getOrDefault(false)
                notice = if (requested) "Confirm on your home screen." else "Long-press your home screen and open Widgets."
            }) { Text("Add widget") }
            if (notice.isNotEmpty()) Text(notice)
        }
    }
}

class ClockSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val manager = AppWidgetManager.getInstance(this)
        if (manager.getAppWidgetInfo(id)?.provider != ComponentName(this, ClockProvider::class.java)) {
            finish()
            return
        }
        val ringIds = manager.getAppWidgetIds(ComponentName(this, CustomRingsWidgetProvider::class.java))
        setContent {
            var world by remember { mutableStateOf(city("world$id") ?: denver) }
            var sky by remember { mutableStateOf(city("sky$id")) }
            var source by remember { mutableIntStateOf(clockPrefs().getInt("rings$id", -1).takeIf { it in ringIds } ?: -1) }
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Clock & nutrition", style = MaterialTheme.typography.headlineSmall)
                        Text("World clock · ${world.name} ${world.flag()}\n${world.zone}")
                        Text("Weather · ${sky?.name ?: "Off"}")
                        Row {
                            TextButton(onClick = { world = denver }) { Text("Use Denver") }
                            TextButton(onClick = { sky = null }) { Text("Weather off") }
                        }
                        CitySearch({ world = it }, { sky = it })
                        Text("Ring colors and nutrients", style = MaterialTheme.typography.titleMedium)
                        Column {
                            (listOf(-1) + ringIds.toList()).forEachIndexed { index, widget ->
                                val title = if (index == 0) "Default rings" else "Custom rings $index"
                                TextButton(onClick = { source = widget }) {
                                    Text(if (widget == source) "✓  $title" else title)
                                }
                            }
                        }
                        Text("City search and weather by Open-Meteo. Only the selected weather coordinates are sent for forecasts. ~ marks cached weather older than two hours.",
                            style = MaterialTheme.typography.bodySmall)
                        Button(onClick = {
                            clockPrefs().edit().putString("world$id", world.json())
                                .putString("sky$id", sky?.json()).putInt("rings$id", source).apply()
                            lifecycleScope.launch {
                                ClockProvider.render(applicationContext)
                                ClockProvider.requestWeather(applicationContext)
                                setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
                                finish()
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("Save widget") }
                    }
                }
            }
        }
    }
}

@Composable
private fun CitySearch(world: (ClockCity) -> Unit, sky: (ClockCity) -> Unit) {
    var query by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(emptyList<ClockCity>()) }
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    OutlinedTextField(query, {
        job?.cancel()
        results = emptyList()
        message = ""
        query = it
    }, label = { Text("Search for a city") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedButton(enabled = query.trim().length >= 2, onClick = {
        job?.cancel()
        job = scope.launch {
            message = "Searching…"
            try {
                results = ClockWeather.search(query)
                message = if (results.isEmpty()) "No cities found." else ""
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message = "Couldn’t reach Open-Meteo. Check your connection and try again."
            }
        }
    }) { Text("Search") }
    if (message.isNotBlank()) Text(message)
    results.forEach { city ->
        Column {
            Text("${city.flag()} ${city.name} · ${city.zone}")
            Row {
                TextButton(onClick = { world(city); results = emptyList() }) { Text("Set world clock") }
                TextButton(onClick = { sky(city); results = emptyList() }) { Text("Set weather") }
            }
        }
    }
}
