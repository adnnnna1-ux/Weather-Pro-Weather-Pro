package com.weatherpro.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class CurrentWeather(val temp: Int, val feels: Int, val humidity: Int, val windKph: Int, val uv: Int, val description: String, val type: String, val daytime: Boolean, val rainChance: Int)
data class HourForecast(val time: String, val temp: Int, val rain: Int, val type: String)
data class DayForecast(val date: String, val high: Int, val low: Int, val rain: Int, val type: String)

/** Open-Meteo public forecast endpoint; no API key or payment card required. */
class WeatherApi {
    private suspend fun request(lat: Double, lon: Double): JSONObject = withContext(Dispatchers.IO) {
        val query = "latitude=$lat&longitude=$lon&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,precipitation,weather_code,wind_speed_10m,uv_index&hourly=temperature_2m,precipitation_probability,weather_code&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max&forecast_days=10&timezone=auto"
        val conn = URL("https://api.open-meteo.com/v1/forecast?$query").openConnection() as HttpURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 15000
        conn.setRequestProperty("Accept", "application/json")
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream.bufferedReader().use { it.readText() }
            if (code !in 200..299) error("تعذر جلب بيانات الطقس ($code)")
            JSONObject(body)
        } finally { conn.disconnect() }
    }

    suspend fun current(lat: Double, lon: Double): CurrentWeather {
        val j = request(lat, lon).getJSONObject("current")
        val code = j.optInt("weather_code")
        return CurrentWeather(
            j.optDouble("temperature_2m").toInt(),
            j.optDouble("apparent_temperature").toInt(),
            j.optInt("relative_humidity_2m"),
            j.optDouble("wind_speed_10m").toInt(),
            j.optDouble("uv_index").toInt(),
            description(code),
            type(code),
            j.optInt("is_day") == 1,
            j.optInt("precipitation").coerceIn(0, 100)
        )
    }

    suspend fun hourly(lat: Double, lon: Double): List<HourForecast> {
        val j = request(lat, lon).getJSONObject("hourly")
        val times = j.getJSONArray("time")
        val temps = j.getJSONArray("temperature_2m")
        val rain = j.getJSONArray("precipitation_probability")
        val codes = j.getJSONArray("weather_code")
        val start = (0 until times.length()).firstOrNull { times.getString(it).substringAfter("T", "") >= java.time.LocalTime.now().toString().take(5) } ?: 0
        return (start until minOf(start + 24, times.length())).map { i ->
            HourForecast(times.getString(i).substringAfter("T").take(5), temps.getDouble(i).toInt(), rain.optInt(i), type(codes.optInt(i)))
        }
    }

    suspend fun daily(lat: Double, lon: Double): List<DayForecast> {
        val j = request(lat, lon).getJSONObject("daily")
        val dates = j.getJSONArray("time")
        val highs = j.getJSONArray("temperature_2m_max")
        val lows = j.getJSONArray("temperature_2m_min")
        val rain = j.getJSONArray("precipitation_probability_max")
        val codes = j.getJSONArray("weather_code")
        return (0 until dates.length()).map { i ->
            DayForecast(dates.getString(i), highs.getDouble(i).toInt(), lows.getDouble(i).toInt(), rain.optInt(i), type(codes.optInt(i)))
        }
    }

    private fun type(code: Int): String = when (code) {
        0 -> "SUNNY"
        1, 2, 3, 45, 48 -> "CLOUDY"
        51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> "RAIN"
        95, 96, 99 -> "THUNDER"
        71, 73, 75, 77, 85, 86 -> "SNOW"
        else -> "CLOUDY"
    }
    private fun description(code: Int): String = when (code) {
        0 -> "سماء صافية"
        1 -> "غائم جزئياً بشكل خفيف"
        2 -> "غائم جزئياً"
        3 -> "غائم"
        45, 48 -> "ضباب"
        in 51..57 -> "رذاذ"
        in 61..67, in 80..82 -> "أمطار"
        95, 96, 99 -> "عواصف رعدية"
        in 71..77, 85, 86 -> "تساقط ثلوج"
        else -> "حالة جوية متغيرة"
    }
}
