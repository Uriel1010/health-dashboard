package com.uriel.healthconnecttest.health

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

data class HealthHubDay(
    val date: LocalDate,
    val metrics: MutableMap<String, Double?> = linkedMapOf(),
    val sources: MutableSet<String> = sortedSetOf(),
    val errors: MutableList<String> = mutableListOf()
)

data class HealthHubData(
    val capturedAt: String,
    val days: List<HealthHubDay>,
    val permissions: Map<String, String>
) {
    fun toJson(): JSONObject = JSONObject().put("version", 1).put("capturedAt", capturedAt)
        .put("permissions", JSONObject(permissions))
        .put("days", JSONArray(days.map { day ->
            JSONObject().put("date", day.date.toString())
                .put("metrics", JSONObject().apply { day.metrics.forEach { (key, value) -> put(key, value ?: JSONObject.NULL) } })
                .put("sources", JSONArray(day.sources.toList())).put("errors", JSONArray(day.errors))
        }))
}

object HealthHubMetrics {
    // Stable wire keys, also used for the local history selector.
    val labels = linkedMapOf(
        "steps" to "Steps", "distanceKm" to "Distance (km)",
        "activeCaloriesKcal" to "Active calories (kcal)", "totalCaloriesKcal" to "Total calories (kcal)",
        "heartRateAvgBpm" to "Average heart rate (bpm)", "heartRateMinBpm" to "Minimum heart rate (bpm)",
        "heartRateMaxBpm" to "Maximum heart rate (bpm)", "restingHeartRateBpm" to "Resting heart rate (bpm)",
        "weightKg" to "Last weight of day (kg)", "sleepMinutes" to "Sleep sessions (min, calendar day)",
        "bodyFatPercent" to "Body fat (%)", "leanBodyMassKg" to "Lean body mass (kg)",
        "oxygenSaturationPercent" to "Last oxygen saturation (%)", "respiratoryRate" to "Last respiratory rate (/min)",
        "hrvRmssdMillis" to "Last HRV RMSSD (ms)", "hydrationLiters" to "Water intake (L)"
    )
}
