package com.uriel.healthconnecttest.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.uriel.healthconnecttest.data.ServerSettingsRepository
import com.uriel.healthconnecttest.sync.*
import com.uriel.healthconnecttest.widget.NutritionWidgetStore
import com.uriel.healthconnecttest.widget.NutritionWidgetsUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal object MealChanges { val revision = kotlinx.coroutines.flow.MutableStateFlow(0) }

suspend fun openMeal(context: Context, meal: ServerMeal) {
    val settings = ServerSettingsRepository(context.applicationContext).settings.first()
    context.startActivity(Intent(context, MealNotificationActivity::class.java)
        .putExtra("meal_id", meal.serverId).putExtra("account_scope", MealPush.scope(settings)))
}

@Composable
internal fun MealManagementActions(meal: ServerMeal, accountScope: String, onSaved: (ServerMeal) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var editing by rememberSaveable(meal.serverId) { mutableStateOf(false) }
    var fields by rememberSaveable(meal.serverId) { mutableStateOf(MealNutritionEdit.from(meal).values().map { it?.toString().orEmpty() }) }
    var attempted by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    val errors = MealNutritionEdit.errors(fields)
    val fieldFocus = remember { List(7) { FocusRequester() } }
    fun copy(value: String, label: String) {
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, value))
        notice = "$label copied"
    }
    Text("Meal ID: ${meal.serverId}", style = MaterialTheme.typography.bodyMedium)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { copy(meal.serverId.toString(), "Meal ID") }, modifier = Modifier.weight(1f)) { Text("Copy meal ID") }
        OutlinedButton(onClick = { copy(meal.clipboardJson(), "Meal") }, modifier = Modifier.weight(1f)) { Text("Copy meal") }
    }
    Button(onClick = {
        fields = MealNutritionEdit.from(meal).values().map { it?.toString().orEmpty() }
        attempted = false; notice = ""; editing = true
    }, modifier = Modifier.fillMaxWidth()) { Text("Edit nutrition") }
    if (notice.isNotBlank() && !editing) Text(notice, style = MaterialTheme.typography.bodyMedium)
    if (editing) Dialog(onDismissRequest = { if (!busy) editing = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()
                .verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Edit nutrition", style = MaterialTheme.typography.headlineSmall)
                Text(meal.title, style = MaterialTheme.typography.titleMedium)
                Text("Meal ID: ${meal.serverId} · Changes are saved to your account.", style = MaterialTheme.typography.bodySmall)
                MealNutritionEdit.LABELS.forEachIndexed { i, label ->
                    OutlinedTextField(value = fields[i], onValueChange = { value -> fields = fields.toMutableList().also { it[i] = value } },
                        label = { Text(label) }, enabled = !busy, singleLine = true,
                        isError = attempted && errors[i] != null, modifier = Modifier.fillMaxWidth().focusRequester(fieldFocus[i]),
                        supportingText = { Text(if (attempted && errors[i] != null) errors[i]!! else if (i >= 4) "Optional · leave empty if unknown" else "0–${MealNutritionEdit.LIMITS[i].toInt()}") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                }
                if (notice.isNotBlank()) Text(notice, color = MaterialTheme.colorScheme.error)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = { editing = false }, enabled = !busy, modifier = Modifier.weight(1f)) { Text("Cancel") }
                    Button(enabled = !busy, modifier = Modifier.weight(1f), onClick = {
                        attempted = true
                        if (errors.any { it != null }) { fieldFocus[errors.indexOfFirst { it != null }].requestFocus(); return@Button }
                        scope.launch {
                            busy = true; notice = ""
                            try {
                                val repo = ServerSettingsRepository(context.applicationContext)
                                val settings = repo.settings.first()
                                check(MealPush.scope(settings) == accountScope) { "Account changed. Reopen the meal." }
                                val updated = HealthSyncApiClient().updateMeal(settings, meal.serverId, MealNutritionEdit.parse(fields))
                                check(MealPush.scope(repo.settings.first()) == accountScope) { "Account changed. Reopen the meal." }
                                NutritionOfflineStore.read(context, settings)?.let { saved ->
                                    val meals = saved.meals.map { if (it.serverId == updated.serverId) updated else it }
                                    NutritionOfflineStore.save(context, settings, ServerMealsFetchResult(true, false, "", meals, nutritionDay = saved.day))
                                    NutritionWidgetStore.replaceTodayMeals(context, meals, saved.day)
                                }
                                MealChanges.revision.value += 1
                                onSaved(updated); editing = false; notice = "Meal updated"
                                runCatching { NutritionWidgetsUpdater.updateAll(context.applicationContext) }
                            } catch (e: CancellationException) { throw e }
                            catch (e: Exception) { notice = e.message ?: "Could not save. Your edits are still here." }
                            finally { busy = false }
                        }
                    }) { Text(if (busy) "Saving…" else "Save changes") }
                }
            }
        }
    }
}
