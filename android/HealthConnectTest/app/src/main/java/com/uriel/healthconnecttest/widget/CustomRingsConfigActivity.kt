package com.uriel.healthconnecttest.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import com.uriel.healthconnecttest.sync.NutritionMetric
import com.uriel.healthconnecttest.ui.theme.HealthConnectTestTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class CustomRingsConfigActivity : ComponentActivity() {
    private var pendingImage: String? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); setResult(RESULT_CANCELED); enableEdgeToEdge()
        pendingImage = savedInstanceState?.getString("pending_ring_image")
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val original = CustomRingsStore.read(this, id)
        setContent {
            HealthConnectTestTheme {
                val scope = rememberCoroutineScope()
                var json by rememberSaveable { mutableStateOf(original.json()) }
                val settings = remember(json) { CustomRingsSettings.parse(json) }
                var notice by remember { mutableStateOf("") }
                var busy by remember { mutableStateOf(false) }
                var previewWidth by rememberSaveable { mutableIntStateOf(2) }
                var previewHeight by rememberSaveable { mutableIntStateOf(2) }
                val previewImage = remember(settings.imageName) {
                    if (settings.imageName.isNotEmpty()) BitmapFactory.decodeFile(CustomRingsStore.imageFile(this, settings.imageName).path) else null
                }
                DisposableEffect(previewImage) { onDispose { previewImage?.recycle() } }
                val preview = remember(json, previewWidth, previewHeight) {
                    CustomRingsRenderer.render(settings, previewWidth * 72, previewHeight * 72,
                        NutritionWidgetProgress(1650.0, 110.0, 24.0, 2000.0, 140.0, 30.0, 220.0, 50.0, 250.0, 70.0), previewImage)
                }
                val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    if (uri != null) scope.launch {
                        busy = true; notice = ""
                        try {
                            val name = withContext(Dispatchers.IO) { importImage(uri) }
                            pendingImage?.let { CustomRingsStore.imageFile(this@CustomRingsConfigActivity, it).delete() }
                            pendingImage = name
                            json = settings.copy(background = RingsBackground.Image, imageName = name).json()
                        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                        catch (_: Exception) { notice = "This image could not be opened. Choose a JPEG, PNG, or WebP image." }
                        finally { busy = false }
                    }
                }
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()
                        .verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Your nutrition rings", style = MaterialTheme.typography.headlineSmall)
                        Text("Choose what matters to you. Each widget has its own settings.", style = MaterialTheme.typography.bodyMedium)
                        Image(preview.asImageBitmap(), "Preview with sample nutrition data", Modifier.fillMaxWidth().height(220.dp))
                        Text("Preview uses sample data", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text("Preview width: $previewWidth cells")
                                Slider(previewWidth.toFloat(), { previewWidth = it.toInt() }, valueRange = 1f..5f, steps = 3,
                                    modifier = Modifier.semantics { contentDescription = "Preview width in cells" })
                            }
                            Column(Modifier.weight(1f)) {
                                Text("Preview height: $previewHeight cells")
                                Slider(previewHeight.toFloat(), { previewHeight = it.toInt() }, valueRange = 1f..5f, steps = 3,
                                    modifier = Modifier.semantics { contentDescription = "Preview height in cells" })
                            }
                        }
                        Text("Resize on the home screen from 1×1 to 5×5 where your launcher supports it. These sliders only change the preview.", style = MaterialTheme.typography.bodySmall)
                        HorizontalDivider()
                        Text("Rings · ${settings.rings.size} of 5", style = MaterialTheme.typography.titleMedium)
                        Text("Rings run from outside to inside in the order selected.", style = MaterialTheme.typography.bodySmall)
                        NutritionMetric.entries.forEachIndexed { index, metric ->
                            val ring = settings.rings.firstOrNull { it.metric == metric }
                            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Checkbox(checked = ring != null, enabled = ring == null || settings.rings.size > 1,
                                    modifier = Modifier.semantics { contentDescription = "Show ${metric.label.lowercase()} ring" }, onCheckedChange = { selected ->
                                    val rings = if (selected) settings.rings + RingChoice(metric, CustomRingsSettings.DEFAULT_COLORS[index])
                                        else settings.rings.filterNot { it.metric == metric }
                                    json = settings.copy(rings = rings, centerMetric = settings.centerMetric.takeIf { center -> rings.any { it.metric == center } } ?: rings.first().metric).json()
                                })
                                Text(metric.label, Modifier.weight(1f))
                            }
                            if (ring != null) HexColorField("${metric.label} ring color", ring.color) { color ->
                                json = settings.copy(rings = settings.rings.map { if (it.metric == metric) it.copy(color = color) else it }).json()
                            }
                        }
                        HorizontalDivider()
                        Text("Background", style = MaterialTheme.typography.titleMedium)
                        RingsBackground.entries.forEach { type ->
                            Row(Modifier.fillMaxWidth().selectable(selected = settings.background == type, role = androidx.compose.ui.semantics.Role.RadioButton,
                                onClick = { json = settings.copy(background = type).json() }), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                RadioButton(selected = settings.background == type, onClick = null)
                                Text(if (type == RingsBackground.Image) "Custom image" else type.name)
                            }
                        }
                        if (settings.background == RingsBackground.Solid) HexColorField("Background color", settings.backgroundColor) { json = settings.copy(backgroundColor = it).json() }
                        if (settings.background == RingsBackground.Image) {
                            OutlinedButton(enabled = !busy, onClick = { picker.launch(arrayOf("image/*")) }) { Text(if (busy) "Opening image…" else "Choose image") }
                            Text("The image is cropped to fill the widget. A private, resized copy is saved on this device.", style = MaterialTheme.typography.bodySmall)
                        }
                        Text("Corner radius: ${(settings.cornerRadius * 100).toInt()}%", style = MaterialTheme.typography.titleMedium)
                        Slider(settings.cornerRadius, { json = settings.copy(cornerRadius = it).json() }, valueRange = 0f..1f,
                            modifier = Modifier.semantics { contentDescription = "Corner radius" })
                        Text("0%: square corners · 100%: circle", style = MaterialTheme.typography.bodySmall)
                        HorizontalDivider()
                        Text("Center text", style = MaterialTheme.typography.titleMedium)
                        settings.rings.forEach { ring ->
                            Row(Modifier.fillMaxWidth().selectable(selected = settings.centerMetric == ring.metric, role = androidx.compose.ui.semantics.Role.RadioButton,
                                onClick = { json = settings.copy(centerMetric = ring.metric).json() }), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                RadioButton(selected = settings.centerMetric == ring.metric, onClick = null)
                                Text(ring.metric.label)
                            }
                        }
                        Text("Text size: ${settings.centerTextSize.toInt()}")
                        Slider(settings.centerTextSize, { json = settings.copy(centerTextSize = it).json() }, valueRange = 8f..40f, steps = 31,
                            modifier = Modifier.semantics { contentDescription = "Center text size" })
                        Text("Text scales down to fit small widgets.", style = MaterialTheme.typography.bodySmall)
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Text("Show units", Modifier.weight(1f))
                            Switch(settings.showUnits, { json = settings.copy(showUnits = it).json() }, modifier = Modifier.semantics { contentDescription = "Show units" })
                        }
                        HexColorField("Text color", settings.textColor) { json = settings.copy(textColor = it).json() }
                        if (notice.isNotBlank()) Text(notice, color = MaterialTheme.colorScheme.error)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedButton(onClick = { finish() }, enabled = !busy, modifier = Modifier.weight(1f)) { Text("Cancel") }
                            Button(enabled = !busy, modifier = Modifier.weight(1f), onClick = {
                                if (settings.background == RingsBackground.Image && settings.imageName.isEmpty()) { notice = "Choose a background image first."; return@Button }
                                val manager = AppWidgetManager.getInstance(this@CustomRingsConfigActivity)
                                if (id != AppWidgetManager.INVALID_APPWIDGET_ID) {
                                    if (manager.getAppWidgetInfo(id)?.provider != ComponentName(this@CustomRingsConfigActivity, CustomRingsWidgetProvider::class.java)) {
                                        notice = "This widget is no longer available."; return@Button
                                    }
                                    scope.launch {
                                        busy = true
                                        try {
                                            CustomRingsStore.save(applicationContext, id, settings)
                                            CustomRingsWidgetProvider.updateAll(applicationContext)
                                            (applicationContext as? WidgetExtension)?.refreshWidgets()
                                            if (original.imageName.isNotEmpty() && original.imageName != settings.imageName) CustomRingsStore.imageFile(applicationContext, original.imageName).delete()
                                            pendingImage = null
                                            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)); finish()
                                        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                                        catch (_: Exception) { notice = "Could not refresh the widget. Your settings are still here; try Apply again." }
                                        finally { busy = false }
                                    }
                                } else {
                                    if (!manager.isRequestPinAppWidgetSupported) { notice = "Long-press the home screen → Widgets → Health Companion → Custom rings."; return@Button }
                                    val callback = PendingIntent.getBroadcast(this@CustomRingsConfigActivity, UUID.randomUUID().hashCode(),
                                        Intent(this@CustomRingsConfigActivity, CustomRingsWidgetProvider::class.java)
                                            .setAction(CustomRingsWidgetProvider.PIN_CONFIGURED).putExtra("settings", settings.json()),
                                        PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                                    if (manager.requestPinAppWidget(ComponentName(this@CustomRingsConfigActivity, CustomRingsWidgetProvider::class.java), null, callback)) { pendingImage = null; finish() }
                                    else notice = "Could not add widget. Try your launcher's Widgets menu."
                                }
                            }) { Text(if (id == AppWidgetManager.INVALID_APPWIDGET_ID) "Add widget" else "Apply") }
                        }
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("pending_ring_image", pendingImage)
        super.onSaveInstanceState(outState)
    }
    override fun onDestroy() {
        if (isFinishing) pendingImage?.let { CustomRingsStore.imageFile(this, it).delete() }
        super.onDestroy()
    }

    private fun importImage(uri: Uri): String {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0)
        val options = BitmapFactory.Options()
        while (maxOf(bounds.outWidth, bounds.outHeight) / options.inSampleSize.coerceAtLeast(1) > 1000) {
            options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
        }
        val bitmap = contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, options) } ?: error("Invalid image")
        val name = "rings-${UUID.randomUUID()}.jpg"
        val file = CustomRingsStore.imageFile(this, name)
        file.parentFile?.mkdirs()
        try { file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it)) } }
        finally { bitmap.recycle() }
        return name
    }
}

@Composable
private fun HexColorField(label: String, color: Int, onColor: (Int) -> Unit) {
    var draft by rememberSaveable(color) { mutableStateOf("#%06X".format(color and 0xFFFFFF)) }
    val valid = draft.matches(Regex("#[0-9a-fA-F]{6}"))
    OutlinedTextField(draft, { value ->
        draft = value
        if (value.matches(Regex("#[0-9a-fA-F]{6}"))) onColor(android.graphics.Color.parseColor(value))
    }, label = { Text(label) }, singleLine = true, isError = !valid,
        supportingText = { Text(if (valid) "Hex color · for example #A66BFF" else "Use # followed by 6 hex digits. The last valid color is kept.") },
        trailingIcon = { Surface(color = androidx.compose.ui.graphics.Color(color), shape = androidx.compose.foundation.shape.CircleShape, modifier = Modifier.size(24.dp)) {} },
        modifier = Modifier.fillMaxWidth())
    val palette = listOf("Violet", "Pink", "Sky", "Amber", "Green", "White", "Ink")
        .zip(CustomRingsSettings.DEFAULT_COLORS + listOf(0xFFFFFFFF.toInt(), 0xFF201A2D.toInt()))
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        palette.forEach { (name, value) ->
            FilterChip(selected = value == color, onClick = { onColor(value) }, label = { Text(name) },
                modifier = Modifier.heightIn(min = 48.dp), leadingIcon = {
                    Surface(color = androidx.compose.ui.graphics.Color(value), shape = androidx.compose.foundation.shape.CircleShape,
                        modifier = Modifier.size(16.dp)) {}
                })
        }
    }
}
