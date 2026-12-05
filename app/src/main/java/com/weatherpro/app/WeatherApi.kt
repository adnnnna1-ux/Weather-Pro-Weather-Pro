package com.weatherpro.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class CurrentWeather(val temp: Int, val feels: Int, val humidity: Int, val windKph: Int, val uv: Int, val description: String, val type: String, val daytime: Boolean, val rainChance: Int)
data class HourForecast(val time: String, val temp: Int, val rain: Int, val type: String)
data class DayForecast(val date: String, val high: Int, val low: Int, val rain: Int, val type: String)

class WeatherApi(private val key: String) {
    private suspend fun request(endpoint: String, lat: Double, lon: Double, extra: String = ""): JSONObject = withContext(Dispatchers.IO) {
        require(key.isNotBlank()) { "أضف مفتاح Google Weather API في local.properties أولاً" }
        val query = "key=${enc(key)}&location.latitude=$lat&location.longitude=$lon&languageCode=ar&unitsSystem=METRIC$extra"
        val conn = URL("https://weather.googleapis.com/v1/$endpoint?$query").openConnection() as HttpURLConnection
        conn.connectTimeout = 15000; conn.readTimeout = 15000; conn.requestMethod = "GET"
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream.bufferedReader().use { it.readText() }
            if (code !in 200..299) error("Google Weather API ($code): $body")
            JSONObject(body)
        } finally { conn.disconnect() }
    }
    suspend fun current(lat: Double, lon: Double): CurrentWeather {
        val j = request("currentConditions:lookup", lat, lon)
        val c = j.optJSONObject("weatherCondition")
        val p = j.optJSONObject("precipitation")
        val w = j.optJSONObject("wind")
        return CurrentWeather(
            j.optJSONObject("temperature")?.optDouble("degrees", 0.0)?.toInt() ?: 0,
            j.optJSONObject("feelsLikeTemperature")?.optDouble("degrees", 0.0)?.toInt() ?: 0,
            j.optInt("relativeHumidity"),
            ((w?.optJSONObject("speed")?.optDouble("value", 0.0) ?: 0.0) * 3.6).toInt(),
            j.optDouble("uvIndex", 0.0).toInt(),
            c?.optJSONObject("description")?.optString("text", "حالة جوية") ?: "حالة جوية",
            c?.optString("type", "CLOUDY") ?: "CLOUDY",
            j.optBoolean("isDaytime", true),
            p?.optJSONObject("probability")?.optInt("percent", 0) ?: 0
        )
    }
    suspend fun hourly(lat: Double, lon: Double): List<HourForecast> {
        val j = request("forecast/hours:lookup", lat, lon, "&pageSize=24")
        val a = j.optJSONArray("forecastHours") ?: return emptyList()
        return (0 until minOf(a.length(), 24)).map { i ->
            val x = a.getJSONObject(i); val c = x.optJSONObject("weatherCondition")
            HourForecast(x.optString("displayDateTime", x.optString("forecastTime")).substringAfter("T").take(5), x.optJSONObject("temperature")?.optDouble("degrees", 0.0)?.toInt() ?: 0, x.optJSONObject("precipitation")?.optJSONObject("probability")?.optInt("percent", 0) ?: 0, c?.optString("type", "CLOUDY") ?: "CLOUDY")
        }
    }
    suspend fun daily(lat: Double, lon: Double): List<DayForecast> {
        val j = request("forecast/days:lookup", lat, lon, "&pageSize=10")
        val a = j.optJSONArray("forecastDays") ?: return emptyList()
        return (0 until minOf(a.length(), 10)).map { i ->
            val x = a.getJSONObject(i); val d = x.optJSONObject("daytimeForecast") ?: x; val c = d.optJSONObject("weatherCondition")
            DayForecast(x.optString("displayDate", "اليوم ${i+1}"), x.optJSONObject("maxTemperature")?.optDouble("degrees", 0.0)?.toInt() ?: 0, x.optJSONObject("minTemperature")?.optDouble("degrees", 0.0)?.toInt() ?: 0, d.optJSONObject("precipitation")?.optJSONObject("probability")?.optInt("percent", 0) ?: 0, c?.optString("type", "SUNNY") ?: "SUNNY")
        }
    }
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
}
