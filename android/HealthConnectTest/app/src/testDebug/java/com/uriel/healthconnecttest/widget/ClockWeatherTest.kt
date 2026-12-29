package com.uriel.healthconnecttest.widget

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.TimeUnit

class ClockWeatherTest {
    @Test
    fun cityRoundTripsWithItsTimeZoneAndCoordinates() {
        val city = ClockCity("São Paulo", "BR", "America/Sao_Paulo", -23.55, -46.63)

        assertEquals(city, ClockCity.parse(city.json()))
    }

    @Test
    fun cachedWeatherShowsFreshAndStaleValuesUntilExpiration() {
        val time = 1_000_000L
        val staleAge = TimeUnit.HOURS.toMillis(2)
        val expiryAge = TimeUnit.HOURS.toMillis(6)
        val saved = ClockWeatherSample(-3, 0, false, time)
        val restored = ClockWeatherSample.parse(saved.json())

        assertEquals("", restored.label(time - 1))
        assertEquals("🌙 -3°C", restored.label(time + staleAge - 1))
        assertEquals("🌙 ~-3°C", restored.label(time + staleAge))
        assertEquals("🌙 ~-3°C", restored.label(time + expiryAge - 1))
        assertEquals("", restored.label(time + expiryAge))
    }
}
