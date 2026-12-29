package com.familywardrobe.app.data.repo

import com.familywardrobe.app.domain.weather.City
import com.familywardrobe.app.domain.weather.DailyForecast
import com.familywardrobe.app.domain.weather.WeatherSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.serialization.decodeFromString

class WeatherRepository(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build(),
    private val endpoint: String = DEFAULT_ENDPOINT
) {
    suspend fun fetch(city: City, now: Long = System.currentTimeMillis()): WeatherSnapshot =
        withContext(Dispatchers.IO) {
            val url = endpoint.toHttpUrl().newBuilder()
                .addQueryParameter("latitude", city.latitude.toString())
                .addQueryParameter("longitude", city.longitude.toString())
                .addQueryParameter("current", "temperature_2m,apparent_temperature,weather_code")
                .addQueryParameter("daily", "weather_code,temperature_2m_max,temperature_2m_min")
                .addQueryParameter("timezone", "auto")
                .addQueryParameter("forecast_days", "7")
                .build()
            val request = Request.Builder().url(url).get().build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("天气服务返回 ${response.code}")
                val body = response.body?.string() ?: throw IOException("天气服务没有返回内容")
                parseWeatherResponse(body, city, now)
            }
        }

    companion object {
        const val DEFAULT_ENDPOINT = "https://api.open-meteo.com/v1/forecast"

        fun parseWeatherResponse(body: String, city: City, now: Long): WeatherSnapshot {
            val root = Json.parseToJsonElement(body).jsonObject
            val current = root["current"]?.jsonObject ?: throw IOException("天气数据缺少 current")
            val currentTemp = current.number("temperature_2m")
            val feelsLike = current.number("apparent_temperature")
            val currentCode = current.int("weather_code")
            val daily = root["daily"]?.jsonObject
            val days = mutableListOf<DailyForecast>()
            if (daily != null) {
                val times = daily.strings("time")
                val codes = daily.ints("weather_code")
                val mins = daily.doubles("temperature_2m_min")
                val maxs = daily.doubles("temperature_2m_max")
                val count = minOf(times.size, codes.size, mins.size, maxs.size)
                for (i in 0 until count) {
                    days += DailyForecast(times[i], codes[i], mins[i], maxs[i])
                }
            }
            return WeatherSnapshot(
                city = city,
                currentTempC = currentTemp,
                feelsLikeC = feelsLike,
                weatherCode = currentCode,
                daily = days,
                fetchedAt = now
            )
        }

        private fun JsonObject.number(key: String): Double =
            this[key]?.jsonPrimitive?.double ?: throw IOException("天气数据缺少 $key")

        private fun JsonObject.int(key: String): Int =
            this[key]?.jsonPrimitive?.int ?: throw IOException("天气数据缺少 $key")

        private fun JsonObject.strings(key: String): List<String> =
            (this[key] as? JsonArray)?.mapNotNull { it.jsonPrimitive.content } ?: emptyList()

        private fun JsonObject.ints(key: String): List<Int> =
            (this[key] as? JsonArray)?.mapNotNull { runCatching { it.jsonPrimitive.int }.getOrNull() } ?: emptyList()

        private fun JsonObject.doubles(key: String): List<Double> =
            (this[key] as? JsonArray)?.mapNotNull { runCatching { it.jsonPrimitive.double }.getOrNull() } ?: emptyList()
    }
}
