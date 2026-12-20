package com.uriel.healthconnecttest.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.aggregate.AggregationResult
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.*
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import kotlinx.coroutines.CancellationException
import java.time.Instant
import java.time.LocalDate
import java.time.Period
import java.time.ZoneId
import kotlin.reflect.KClass

/** A complete rolling window is re-read so late writes, edits and deletions replace daily values. */
class HealthHubReader(context: Context) {
    private val client = HealthConnectClient.getOrCreate(context)

    suspend fun read(): HealthHubData {
        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val today = now.atZone(zone).toLocalDate()
        // 29 completed days + today stays inside the default historical access window.
        val first = today.minusDays(29)
        val start = first.atStartOfDay(zone).toInstant()
        val days = (0L..29L).associate { offset ->
            val date = first.plusDays(offset)
            date to HealthHubDay(date, HealthHubMetrics.labels.keys.associateWith<String, Double?> { null }.toMutableMap())
        }
        val granted = client.permissionController.getGrantedPermissions()
        val permissions = linkedMapOf<String, String>()

        suspend fun readType(type: KClass<out Record>, keys: List<String>, block: suspend () -> Unit) {
            val allowed = HealthPermission.getReadPermission(type) in granted
            keys.forEach { permissions[it] = if (allowed) "granted" else "missing" }
            if (!allowed) return
            try { block() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (exception: Exception) {
                // No exception message: provider errors can contain private record details.
                days.values.forEach { day -> keys.forEach { day.errors += "$it: ${exception.javaClass.simpleName}" } }
            }
        }

        suspend fun aggregate(type: KClass<out Record>, metrics: Set<AggregateMetric<*>>, keys: List<String>,
                              extract: (AggregationResult) -> Map<String, Double?>) {
            readType(type, keys) {
                client.aggregateGroupByPeriod(AggregateGroupByPeriodRequest(metrics,
                    TimeRangeFilter.between(first.atStartOfDay(), now.atZone(zone).toLocalDateTime()), Period.ofDays(1)))
                    .forEach { bucket -> days[bucket.startTime.toLocalDate()]?.let { day ->
                        day.metrics.putAll(extract(bucket.result))
                        day.sources += bucket.result.dataOrigins.map { it.packageName }
                    } }
            }
        }

        aggregate(StepsRecord::class, setOf(StepsRecord.COUNT_TOTAL), listOf("steps")) { mapOf("steps" to it[StepsRecord.COUNT_TOTAL]?.toDouble()) }
        aggregate(DistanceRecord::class, setOf(DistanceRecord.DISTANCE_TOTAL), listOf("distanceKm")) { mapOf("distanceKm" to it[DistanceRecord.DISTANCE_TOTAL]?.inKilometers) }
        aggregate(ActiveCaloriesBurnedRecord::class, setOf(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL), listOf("activeCaloriesKcal")) {
            mapOf("activeCaloriesKcal" to it[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories) }
        aggregate(TotalCaloriesBurnedRecord::class, setOf(TotalCaloriesBurnedRecord.ENERGY_TOTAL), listOf("totalCaloriesKcal")) {
            mapOf("totalCaloriesKcal" to it[TotalCaloriesBurnedRecord.ENERGY_TOTAL]?.inKilocalories) }
        aggregate(HeartRateRecord::class, setOf(HeartRateRecord.BPM_AVG, HeartRateRecord.BPM_MIN, HeartRateRecord.BPM_MAX), listOf("heartRateAvgBpm", "heartRateMinBpm", "heartRateMaxBpm")) {
            mapOf("heartRateAvgBpm" to it[HeartRateRecord.BPM_AVG]?.toDouble(),
                "heartRateMinBpm" to it[HeartRateRecord.BPM_MIN]?.toDouble(), "heartRateMaxBpm" to it[HeartRateRecord.BPM_MAX]?.toDouble()) }
        aggregate(SleepSessionRecord::class, setOf(SleepSessionRecord.SLEEP_DURATION_TOTAL), listOf("sleepMinutes")) {
            mapOf("sleepMinutes" to it[SleepSessionRecord.SLEEP_DURATION_TOTAL]?.toMillis()?.div(60000.0)) }
        aggregate(HydrationRecord::class, setOf(HydrationRecord.VOLUME_TOTAL), listOf("hydrationLiters")) { mapOf("hydrationLiters" to it[HydrationRecord.VOLUME_TOTAL]?.inLiters) }

        suspend fun <T : Record> latest(type: KClass<T>, key: String, time: (T) -> Instant, value: (T) -> Double) {
            readType(type, listOf(key)) {
                // Collect before modifying days: a failed page must not appear to be a complete read.
                val records = readAll(type, start, now)
                latestDailyValues(records, zone, time, { it.metadata.lastModifiedTime }, { it.metadata.id }).forEach { (date, record) ->
                    days[date]?.let { day -> day.metrics[key] = value(record); day.sources += record.metadata.dataOrigin.packageName }
                }
            }
        }
        latest(WeightRecord::class, "weightKg", { it.time }, { it.weight.inKilograms })
        latest(RestingHeartRateRecord::class, "restingHeartRateBpm", { it.time }, { it.beatsPerMinute.toDouble() })
        latest(BodyFatRecord::class, "bodyFatPercent", { it.time }, { it.percentage.value })
        latest(LeanBodyMassRecord::class, "leanBodyMassKg", { it.time }, { it.mass.inKilograms })
        latest(OxygenSaturationRecord::class, "oxygenSaturationPercent", { it.time }, { it.percentage.value })
        latest(RespiratoryRateRecord::class, "respiratoryRate", { it.time }, { it.rate })
        latest(HeartRateVariabilityRmssdRecord::class, "hrvRmssdMillis", { it.time }, { it.heartRateVariabilityMillis })
        return HealthHubData(now.toString(), days.values.toList(), permissions)
    }

    private suspend fun <T : Record> readAll(type: KClass<T>, start: Instant, end: Instant): List<T> {
        val records = mutableListOf<T>()
        var token: String? = null
        val seen = mutableSetOf<String>()
        do {
            val page = client.readRecords(ReadRecordsRequest(type, TimeRangeFilter.between(start, end),
                ascendingOrder = true, pageSize = 1000, pageToken = token))
            records += page.records
            token = page.pageToken?.takeIf { it.isNotEmpty() }
            check(token == null || seen.add(token)) { "Repeated page token" }
            check(records.size <= 100000) { "Record limit exceeded" }
        } while (token != null)
        return records
    }

    companion object {
        val optionalPermissions = setOf(HydrationRecord::class, BodyFatRecord::class, LeanBodyMassRecord::class,
            OxygenSaturationRecord::class, RespiratoryRateRecord::class, HeartRateVariabilityRmssdRecord::class)
            .map { HealthPermission.getReadPermission(it) }.toSet()
    }
}
