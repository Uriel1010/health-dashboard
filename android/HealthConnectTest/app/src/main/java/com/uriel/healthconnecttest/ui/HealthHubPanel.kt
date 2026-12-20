package com.uriel.healthconnecttest.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import com.uriel.healthconnecttest.data.HealthHubPreferences
import com.uriel.healthconnecttest.health.*
import kotlinx.coroutines.CancellationException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Composable
internal fun HealthHubSettings() {
    val context = LocalContext.current.applicationContext
    var enabled by remember { mutableStateOf(HealthHubPreferences.enabled(context)) }
    var permissionMessage by remember { mutableStateOf("") }
    val manager = remember { HealthConnectManager(context) }
    val launcher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted ->
        permissionMessage = "${granted.size} permissions granted in this request. Missing types stay empty."
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Health hub", style = MaterialTheme.typography.titleMedium)
                Text("Daily history and additional health readings", style = MaterialTheme.typography.bodySmall)
            }
            Switch(checked = enabled, onCheckedChange = {
                HealthHubPreferences.setEnabled(context, it)
                enabled = it
            })
        }
        Text("When enabled, manual and background health sync also upload 30 calendar days of available readings to your configured server. Includes activity, sleep-session duration, daily heart rate, weight, body composition, oxygen, breathing, HRV and water. Meals remain in your food diary.", style = MaterialTheme.typography.bodySmall)
        Text("Turn off to return to the original snapshot sync. Existing server history is retained. This switch does not revoke permissions.", style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = { launcher.launch(manager.allRequiredPermissions + HealthHubReader.optionalPermissions) },
            enabled = enabled && manager.getAvailability() == HealthConnectAvailability.Available) {
            Text("Choose health hub permissions")
        }
        if (permissionMessage.isNotBlank()) Text(permissionMessage, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun HealthHubPanel() {
    val context = LocalContext.current.applicationContext
    if (!HealthHubPreferences.enabled(context)) {
        ReferenceCard {
            Text("Health hub", style = MaterialTheme.typography.titleMedium)
            Text("Enable Health hub in Settings to view and sync additional daily health history. Meals are available in Food.")
        }
        return
    }
    var data by remember { mutableStateOf<HealthHubData?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var metric by rememberSaveable { mutableStateOf("steps") }
    var period by rememberSaveable { mutableIntStateOf(7) }
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(revision) {
        loading = true; error = ""; data = null
        try {
            check(HealthConnectManager(context).getAvailability() == HealthConnectAvailability.Available) { "Health Connect unavailable" }
            data = HealthHubReader(context).read()
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { error = "Could not read Health Connect history. Check access in Settings and retry." }
        finally { loading = false }
    }
    ReferenceCard {
        Text("Health hub · Daily history", style = MaterialTheme.typography.titleMedium)
        Text("Phone calendar days, including today. Today's values are partial. Food and nutrition are in your food diary.", style = MaterialTheme.typography.bodySmall)
        Box {
            TextButton(onClick = { expanded = true }) { Text(HealthHubMetrics.labels.getValue(metric)) }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                HealthHubMetrics.labels.forEach { (key, label) ->
                    DropdownMenuItem(text = { Text(label) }, onClick = { metric = key; expanded = false })
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(7, 14, 30).forEach { count ->
                FilterChip(selected = period == count, onClick = { period = count }, label = { Text("$count days") })
            }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        data?.let { readings ->
            val days = readings.days.takeLast(period)
            val permission = readings.permissions[metric]
            if (permission != "granted") Text("Permission missing. Choose health hub permissions in Settings.")
            else {
                ReferenceHistoryChart(days.map { it.date to it.metrics[metric] }, HealthHubMetrics.labels.getValue(metric))
                days.asReversed().forEach { day ->
                    Row(Modifier.fillMaxWidth()) {
                        Text(day.date.toString(), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        val value = day.metrics[metric]
                        Text(value?.let { statisticAmount(it) } ?: "No data", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (days.any { it.errors.isNotEmpty() }) Text("Some data could not be read. Missing values are not zero.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            val sources = days.flatMap { it.sources }.distinct()
            Text("Sources across this period: ${sources.joinToString().ifBlank { "No recorded sources" }}", style = MaterialTheme.typography.bodySmall)
            Text("Read at ${Instant.parse(readings.capturedAt).atZone(ZoneId.systemDefault()).toLocalDateTime()}", style = MaterialTheme.typography.bodySmall)
            if (metric == "sleepMinutes") Text("Sleep-session duration is split at midnight. It includes time within sessions and is not a sleep-stage analysis.", style = MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick = { revision++ }, enabled = !loading) { Text("Refresh health history") }
    }
}
