package com.uriel.healthconnecttest.health

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class HealthHubDailyValuesTest {
    private data class Reading(val id: String, val time: Instant, val modified: Instant, val value: Double)
    private fun reading(id: String, at: String, value: Double, modified: String = at) =
        Reading(id, Instant.parse(at), Instant.parse(modified), value)
    private fun daily(rows: List<Reading>, zone: String = "UTC") =
        latestDailyValues(rows, ZoneId.of(zone), { it.time }, { it.modified }, { it.id })

    @Test fun takesLastMeasurementNotHighestOrMostRecentlyUploaded() {
        val earlier = reading("a", "2026-12-01T10:00:00Z", 80.0, "2026-12-03T10:00:00Z")
        val later = reading("b", "2026-12-01T18:00:00Z", 79.0)
        assertEquals(later, daily(listOf(later, earlier))[LocalDate.parse("2026-12-01")])
    }

    @Test fun correctionWinsAtSameMeasurementTimeAndOrderingIsStable() {
        val original = reading("a", "2026-12-01T10:00:00Z", 80.0)
        val corrected = original.copy(modified = Instant.parse("2026-12-02T10:00:00Z"), value = 79.0)
        assertEquals(corrected, daily(listOf(corrected, original)).values.single())
        assertEquals(daily(listOf(corrected, original)), daily(listOf(original, corrected)))
    }

    @Test fun usesPhoneCalendarAcrossMidnightAndDaylightSaving() {
        val row = reading("a", "2026-03-27T22:30:00Z", 0.0)
        val values = daily(listOf(row), "Asia/Jerusalem")
        assertTrue(values.containsKey(LocalDate.parse("2026-03-28")))
        assertEquals(0.0, values.values.single().value, 0.0)
        assertFalse(values.containsKey(LocalDate.parse("2026-03-27")))
    }

    @Test fun missingOrDeletedMeasurementsAreNotCarriedIntoAnotherDay() {
        val row = reading("a", "2026-12-01T10:00:00Z", 80.0)
        assertNull(daily(listOf(row))[LocalDate.parse("2026-12-02")])
        assertTrue(daily(emptyList()).isEmpty())
    }
}
