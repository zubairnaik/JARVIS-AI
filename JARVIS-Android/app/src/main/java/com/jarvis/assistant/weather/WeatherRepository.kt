package com.jarvis.assistant.weather

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.core.content.ContextCompat
import com.jarvis.assistant.data.model.WeatherSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class WeatherRepository(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun getWeatherByCity(city: String): Result<WeatherSnapshot> = withContext(Dispatchers.IO) {
        val trimmed = city.trim()
        if (trimmed.isBlank()) {
            return@withContext getWeatherForCurrentLocation()
        }
        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        val geoUrl = "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=1&language=en&format=json"

        runCatching {
            val geoJson = getJson(geoUrl)
            val results = geoJson.optJSONArray("results")
            if (results == null || results.length() == 0) {
                throw IllegalStateException("Could not find location \"$trimmed\".")
            }
            val first = results.getJSONObject(0)
            val lat = first.getDouble("latitude")
            val lon = first.getDouble("longitude")
            val resolvedName = first.optString("name", trimmed)
            val country = first.optString("country", "")
            fetchForecast(lat, lon, resolvedName, country)
        }
    }

    suspend fun getWeatherForCurrentLocation(): Result<WeatherSnapshot> = withContext(Dispatchers.IO) {
        val hasCoarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasCoarse) {
            return@withContext Result.failure(
                IllegalStateException("Location permission not granted and no city was specified.")
            )
        }

        runCatching {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val providers = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            @Suppress("MissingPermission")
            val location = providers.firstNotNullOfOrNull { p ->
                runCatching { lm.getLastKnownLocation(p) }.getOrNull()
            } ?: throw IllegalStateException("No cached device location available. Please specify a city name.")

            fetchForecast(location.latitude, location.longitude, "Current Location", "")
        }
    }

    private fun fetchForecast(lat: Double, lon: Double, city: String, country: String): WeatherSnapshot {
        val url = "https://api.open-meteo.com/v1/forecast" +
            "?latitude=$lat&longitude=$lon" +
            "&current=temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,wind_speed_10m" +
            "&daily=temperature_2m_max,temperature_2m_min" +
            "&timezone=auto&forecast_days=1"

        val root = getJson(url)
        val current = root.getJSONObject("current")
        val daily = root.optJSONObject("daily")
        val high = daily?.optJSONArray("temperature_2m_max")?.optDouble(0)
        val low = daily?.optJSONArray("temperature_2m_min")?.optDouble(0)
        val code = current.optInt("weather_code", -1)

        return WeatherSnapshot(
            city = city,
            country = country,
            temperatureC = current.optDouble("temperature_2m"),
            feelsLikeC = current.optDouble("apparent_temperature"),
            humidityPercent = current.optInt("relative_humidity_2m"),
            windKmh = current.optDouble("wind_speed_10m"),
            condition = mapWmoCode(code),
            highC = high?.takeUnless { it.isNaN() },
            lowC = low?.takeUnless { it.isNaN() }
        )
    }

    private fun getJson(url: String): JSONObject {
        val req = Request.Builder().url(url).get().build()
        client.newCall(req).execute().use { res ->
            val raw = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                throw IllegalStateException("Weather service error (HTTP ${res.code}).")
            }
            return JSONObject(raw)
        }
    }

    companion object {
        fun mapWmoCode(code: Int): String = when (code) {
            0 -> "Clear sky"
            1 -> "Mainly clear"
            2 -> "Partly cloudy"
            3 -> "Overcast"
            45, 48 -> "Foggy"
            51, 53, 55 -> "Drizzle"
            56, 57 -> "Freezing drizzle"
            61, 63, 65 -> "Rain"
            66, 67 -> "Freezing rain"
            71, 73, 75 -> "Snowfall"
            77 -> "Snow grains"
            80, 81, 82 -> "Rain showers"
            85, 86 -> "Snow showers"
            95 -> "Thunderstorm"
            96, 99 -> "Thunderstorm with hail"
            else -> "Variable conditions"
        }
    }
}
