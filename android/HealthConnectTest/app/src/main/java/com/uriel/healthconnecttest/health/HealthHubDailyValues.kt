package com.uriel.healthconnecttest.health

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Measurements belong to their local calendar date; a missing day is never carried forward. */
internal fun <T> latestDailyValues(
    records: List<T>, zone: ZoneId, time: (T) -> Instant,
    modifiedAt: (T) -> Instant, id: (T) -> String
): Map<LocalDate, T> = records.groupBy { time(it).atZone(zone).toLocalDate() }
    .mapValues { (_, values) ->
        values.maxWithOrNull(compareBy<T> { time(it) }.thenBy { modifiedAt(it) }.thenBy { id(it) })!!
    }
