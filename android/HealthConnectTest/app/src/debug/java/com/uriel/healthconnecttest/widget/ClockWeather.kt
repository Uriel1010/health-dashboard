package com.uriel.healthconnecttest.widget

import android.content.Context
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt

data class ClockCity(
    val name: String,
    val country: String,
    val zone: String,
    val lat: Double,
    val lon: Double,
) {
    init {
        require(name.isNotBlank())
        require(country.length == 2 && country.all { it in 'A'..'Z' })
        require(zone in ZoneId.getAvailableZoneIds())
        require(lat in -90.0..90.0 && lon in -180.0..180.0)
    }

    fun json(): String = JSONObject()
        .put("name", name)
        .put("country", country)
        .put("zone", zone)
        .put("lat", lat)
        .put("lon", lon)
        .toString()

    companion object {
        fun parse(raw: String): ClockCity = JSONObject(raw).let { json ->
            ClockCity(
                name = json.getString("name"),
                country = json.getString("country"),
                zone = json.getString("zone"),
                lat = json.getDouble("lat"),
                lon = json.getDouble("lon"),
            )
        }
    }
}

object ClockWeather {
    private const val CACHE_NAME = "clock_weather"
    private val geocoding = "https://geocoding-api.open-meteo.com/v1/search".toHttpUrl()
    private val forecast = "https://api.open-meteo.com/v1/forecast".toHttpUrl()
    private val client = OkHttpClient.Builder()
        .callTimeout(10, TimeUnit.SECONDS)
        .build()

    suspend fun search(query: String): List<ClockCity> {
        val name = query.trim()
        if (name.length < 2) return emptyList()
        val url = geocoding.newBuilder()
            .addQueryParameter("name", name)
            .addQueryParameter("count", "12")
            .build()
        val results = fetch(url).optJSONArray("results") ?: return emptyList()
        return buildList {
            for (index in 0 until results.length()) {
                val result = results.optJSONObject(index) ?: continue
                val city = runCatching {
                    ClockCity(
                        name = result.getString("name"),
                        country = result.getString("country_code"),
                        zone = result.getString("timezone"),
                        lat = result.getDouble("latitude"),
                        lon = result.getDouble("longitude"),
                    )
                }.getOrNull()
                if (city != null) add(city)
            }
        }.distinct()
    }

    suspend fun refresh(context: Context, city: ClockCity) {
        val url = forecast.newBuilder()
            .addQueryParameter("latitude", city.lat.toString())
            .addQueryParameter("longitude", city.lon.toString())
            .addQueryParameter("current", "temperature_2m,weather_code,is_day")
            .addQueryParameter("temperature_unit", "celsius")
            .build()
        val current = fetch(url).getJSONObject("current")
        val sample = ClockWeatherSample(
            celsius = current.getDouble("temperature_2m").roundToInt(),
            weatherCode = current.getInt("weather_code"),
            isDay = current.getInt("is_day") == 1,
            fetchedAtMillis = System.currentTimeMillis(),
        )
        cache(context).edit().putString(cacheKey(city), sample.json()).apply()
    }

    fun display(context: Context, city: ClockCity): String {
        val raw = cache(context).getString(cacheKey(city), null) ?: return ""
        val sample = runCatching { ClockWeatherSample.parse(raw) }.getOrNull() ?: return ""
        return sample.label(System.currentTimeMillis())
    }

    private fun cache(context: Context) = context.getSharedPreferences(CACHE_NAME, Context.MODE_PRIVATE)

    private fun cacheKey(city: ClockCity) = "${city.lat},${city.lon}"

    private suspend fun fetch(url: HttpUrl): JSONObject = suspendCancellableCoroutine { continuation ->
        val call = client.newCall(Request.Builder().url(url).build())
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                val result = runCatching {
                    response.use {
                        if (!it.isSuccessful) throw IOException("Open-Meteo HTTP ${it.code}")
                        JSONObject(it.body?.string() ?: throw IOException("Open-Meteo response is empty"))
                    }
                }
                continuation.resumeWith(result)
            }
        })
    }
}

internal data class ClockWeatherSample(
    val celsius: Int,
    val weatherCode: Int,
    val isDay: Boolean,
    val fetchedAtMillis: Long,
) {
    fun label(nowMillis: Long): String {
        val age = nowMillis - fetchedAtMillis
        if (age < 0 || age >= TimeUnit.HOURS.toMillis(6)) return ""
        val stale = if (age >= TimeUnit.HOURS.toMillis(2)) "~" else ""
        return "${icon()} $stale$celsius°C"
    }

    private fun icon(): String = when (weatherCode) {
        0 -> if (isDay) "☀️" else "🌙"
        1, 2 -> if (isDay) "⛅" else "☁️"
        3 -> "☁️"
        45, 48 -> "🌫️"
        51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> "🌧️"
        71, 73, 75, 77, 85, 86 -> "❄️"
        95, 96, 99 -> "⛈️"
        else -> "🌡️"
    }

    fun json(): String = JSONObject()
        .put("celsius", celsius)
        .put("weatherCode", weatherCode)
        .put("isDay", isDay)
        .put("fetchedAtMillis", fetchedAtMillis)
        .toString()

    companion object {
        fun parse(raw: String): ClockWeatherSample = JSONObject(raw).let { json ->
            ClockWeatherSample(
                celsius = json.getInt("celsius"),
                weatherCode = json.getInt("weatherCode"),
                isDay = json.getBoolean("isDay"),
                fetchedAtMillis = json.getLong("fetchedAtMillis"),
            )
        }
    }
}
