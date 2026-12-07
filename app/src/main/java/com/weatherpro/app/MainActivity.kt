package com.weatherpro.app

import android.Manifest
import android.content.pm.PackageManager
import android.location.Geocoder
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { WeatherScreen(this) }
    }
}

@Composable
fun WeatherScreen(activity: ComponentActivity) {
    val prefs = remember { activity.getSharedPreferences("weather_cache", 0) }
    val api = remember { WeatherApi() }
    val locationClient = remember { LocationServices.getFusedLocationProviderClient(activity) }
    val scope = rememberCoroutineScope()
    var current by remember { mutableStateOf<CurrentWeather?>(null) }
    var hourly by remember { mutableStateOf(emptyList<HourForecast>()) }
    var daily by remember { mutableStateOf(emptyList<DayForecast>()) }
    var city by remember { mutableStateOf(prefs.getString("city", "موقعي الحالي") ?: "موقعي الحالي") }
    var status by remember { mutableStateOf("جارٍ استعادة البيانات المحفوظة") }
    var loading by remember { mutableStateOf(false) }
    var updated by remember { mutableStateOf(prefs.getString("updated", "—") ?: "—") }

    fun restoreCache() {
        try {
            val j = JSONObject(prefs.getString("weather", null) ?: return)
            current = CurrentWeather(j.getInt("temp"), j.getInt("feels"), j.getInt("humidity"), j.getInt("wind"),
                j.getInt("uv"), j.getString("description"), j.getString("type"), j.getBoolean("day"), j.getInt("rain"))
            val h = j.getJSONArray("hours")
            hourly = (0 until h.length()).map { i -> h.getJSONObject(i).let { HourForecast(it.getString("time"), it.getInt("temp"), it.getInt("rain"), it.getString("type")) } }
            val d = j.getJSONArray("days")
            daily = (0 until d.length()).map { i -> d.getJSONObject(i).let { DayForecast(it.getString("date"), it.getInt("high"), it.getInt("low"), it.getInt("rain"), it.getString("type")) } }
            status = "آخر بيانات محفوظة"
        } catch (_: Exception) { status = "بانتظار تحديث الطقس" }
    }

    fun fetchWeather(lat: Double, lon: Double, place: String) {
        scope.launch {
            try {
                val triple = kotlinx.coroutines.coroutineScope {
                    val c = async { api.current(lat, lon) }
                    val h = async { api.hourly(lat, lon) }
                    val d = async { api.daily(lat, lon) }
                    Triple(c.await(), h.await(), d.await())
                }
                current = triple.first
                hourly = triple.second
                daily = triple.third
                city = place
                updated = java.text.SimpleDateFormat("HH:mm", Locale("ar")).format(java.util.Date())
                status = "آخر تحديث: " + updated
                val hours = JSONArray()
                hourly.forEach { hours.put(JSONObject().put("time", it.time).put("temp", it.temp).put("rain", it.rain).put("type", it.type)) }
                val days = JSONArray()
                daily.forEach { days.put(JSONObject().put("date", it.date).put("high", it.high).put("low", it.low).put("rain", it.rain).put("type", it.type)) }
                val c = current!!
                val saved = JSONObject().put("temp", c.temp).put("feels", c.feels).put("humidity", c.humidity).put("wind", c.windKph)
                    .put("uv", c.uv).put("description", c.description).put("type", c.type).put("day", c.daytime).put("rain", c.rainChance)
                    .put("hours", hours).put("days", days)
                prefs.edit().putString("weather", saved.toString()).putFloat("lat", lat.toFloat()).putFloat("lon", lon.toFloat())
                    .putString("city", place).putString("updated", updated).apply()
            } catch (e: Exception) {
                status = if (current == null) (e.message ?: "تعذر جلب الطقس") else "انقطع الاتصال؛ نعرض البيانات المحفوظة"
            } finally { loading = false }
        }
    }

    fun acceptLocation(loc: android.location.Location) {
        loading = true
        scope.launch {
            val place = withContext(Dispatchers.IO) {
                try {
                    @Suppress("DEPRECATION")
                    Geocoder(activity, Locale("ar")).getFromLocation(loc.latitude, loc.longitude, 1)?.firstOrNull()?.locality
                } catch (_: Exception) { null }
            } ?: "موقعي الحالي"
            prefs.edit().putFloat("lat", loc.latitude.toFloat()).putFloat("lon", loc.longitude.toFloat()).putString("city", place).apply()
            fetchWeather(loc.latitude, loc.longitude, place)
        }
    }

    fun refreshLocation() {
        val permitted = ContextCompat.checkSelfPermission(activity, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(activity, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!permitted) { status = "اسمح بالوصول إلى الموقع أولاً"; return }
        loading = true
        status = "جارٍ تحديد الموقع…"
        try {
            locationClient.lastLocation.addOnSuccessListener { last ->
                if (last != null) acceptLocation(last)
                else {
                    val token = CancellationTokenSource()
                    locationClient.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, token.token)
                        .addOnSuccessListener { fresh ->
                            if (fresh != null) acceptLocation(fresh)
                            else {
                                loading = false
                                status = "تعذر تحديد الموقع؛ نستخدم آخر موقع محفوظ"
                                val lat = prefs.getFloat("lat", Float.NaN)
                                val lon = prefs.getFloat("lon", Float.NaN)
                                if (!lat.isNaN() && !lon.isNaN()) fetchWeather(lat.toDouble(), lon.toDouble(), city)
                            }
                        }.addOnFailureListener {
                            loading = false
                            status = "تعذر تحديد الموقع؛ نستخدم آخر موقع محفوظ"
                            val lat = prefs.getFloat("lat", Float.NaN)
                            val lon = prefs.getFloat("lon", Float.NaN)
                            if (!lat.isNaN() && !lon.isNaN()) fetchWeather(lat.toDouble(), lon.toDouble(), city)
                        }
                }
            }.addOnFailureListener {
                loading = false
                val lat = prefs.getFloat("lat", Float.NaN)
                val lon = prefs.getFloat("lon", Float.NaN)
                if (!lat.isNaN() && !lon.isNaN()) fetchWeather(lat.toDouble(), lon.toDouble(), city)
                else status = "فعّل GPS وحاول مجدداً"
            }
        } catch (_: SecurityException) { loading = false; status = "تحقق من صلاحية الموقع" }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (it.values.any { ok -> ok }) refreshLocation() else status = "لم تمنح صلاحية الموقع؛ البيانات القديمة محفوظة"
    }
    LaunchedEffect(Unit) {
        restoreCache()
        val allowed = ContextCompat.checkSelfPermission(activity, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(activity, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (allowed) refreshLocation()
        else if (prefs.getString("weather", null) == null) permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }

    val state = when {
        current == null -> "SUN"
        !current!!.daytime -> "NIGHT"
        current!!.type == "THUNDER" -> "STORM"
        current!!.type == "RAIN" -> "RAIN"
        current!!.type == "CLOUDY" -> "CLOUD"
        else -> "SUN"
    }
    val photo = when (state) {
        "RAIN", "STORM" -> "https://images.unsplash.com/photo-1519692933481-e162a57d6721?auto=format&fit=crop&w=3840&q=95"
        "CLOUD" -> "https://images.unsplash.com/photo-1499346030926-9a72daac6c63?auto=format&fit=crop&w=1400&q=90"
        "NIGHT" -> "https://images.unsplash.com/photo-1475274047050-1d0c0975c63e?auto=format&fit=crop&w=1400&q=90"
        else -> "https://images.unsplash.com/photo-1470252649378-9c29740c9fa8?auto=format&fit=crop&w=1400&q=90"
    }

    MaterialTheme(colorScheme = darkColorScheme()) {
        Box(Modifier.fillMaxSize().background(Color(0xFF06172B))) {
            AsyncImage(model = photo, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x33000A18), Color(0x22000A18), Color(0xF0000918)))))
            WeatherAtmosphere(state, Modifier.fillMaxSize())
            LazyColumn(
                modifier = Modifier.fillMaxSize().statusBarsPadding(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(13.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("☰", color = Color.White, fontSize = 27.sp)
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("⌖  " + city, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text(status, color = Color.White.copy(alpha = 0.75f), fontSize = 10.sp)
                        }
                        TextButton(onClick = { refreshLocation() }) { Text("⚙", color = Color.White, fontSize = 24.sp) }
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                            Text(current?.let { it.temp.toString() + "°" } ?: "--°", color = Color.White, fontSize = 96.sp, fontWeight = FontWeight.ExtraLight)
                            Text(current?.description ?: "جاري تحميل الطقس", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                            Text("محسوسة: " + (current?.let { it.feels.toString() + "°" } ?: "--"), color = Color.White.copy(alpha = 0.9f), fontSize = 16.sp)
                        }
                        Text(current?.let { weatherGlyph(it.type, it.daytime) } ?: "☀️", fontSize = 76.sp)
                    }
                }
                item {
                    GlassPanel {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                            WeatherMetric("💧", "الرطوبة", (current?.humidity?.toString() ?: "--") + "%")
                            WeatherMetric("🌬", "الرياح", (current?.windKph?.toString() ?: "--") + " كم/س")
                            WeatherMetric("☀", "الأشعة فوق البنفسجية", current?.uv?.toString() ?: "--")
                        }
                    }
                }
                item { Text("التوقعات خلال 24 ساعة  ·  ◷", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold) }
                item {
                    GlassPanel {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                            hourly.take(12).forEachIndexed { index, hour ->
                                Column(Modifier.width(67.dp).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(if (index == 0) "الآن" else hour.time, color = Color.White, fontSize = 12.sp)
                                    Text(weatherGlyph(hour.type, true), fontSize = 25.sp)
                                    Text(hour.temp.toString() + "°", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                                    Text(hour.rain.toString() + "%", color = Color(0xFFBDE8FF), fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
                item { Text("نظرة على الأيام القادمة  ·  10 أيام", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold) }
                item {
                    GlassPanel {
                        daily.take(10).forEach { day ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(day.rain.toString() + "%", color = Color(0xFFBDE8FF), modifier = Modifier.weight(0.8f), fontSize = 13.sp)
                                Text(day.low.toString() + "° / " + day.high + "°", color = Color.White, modifier = Modifier.weight(1.5f), textAlign = TextAlign.Center)
                                Text(weatherGlyph(day.type, true), modifier = Modifier.weight(0.7f), textAlign = TextAlign.Center, fontSize = 22.sp)
                                Text(day.date.takeLast(5), color = Color.White, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
                            }
                            HorizontalDivider(color = Color.White.copy(alpha = 0.16f))
                        }
                    }
                }
                item {
                    Button(onClick = { refreshLocation() }, enabled = !loading, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF087CF0))) {
                        Text(if (loading) "جارٍ التحديث…" else "⟳  تحديث الطقس", color = Color.White)
                    }
                    Text("البيانات محفوظة على جهازك • آخر تحديث: " + updated, color = Color.White.copy(alpha = 0.65f), fontSize = 10.sp, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun GlassPanel(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
        .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.24f), Color(0x55202C3C), Color(0x99405060))))
        .padding(horizontal = 16.dp, vertical = 16.dp), content = content)
}

@Composable
private fun WeatherMetric(icon: String, title: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(icon, fontSize = 23.sp)
        Text(title, color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp)
        Text(value, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}

private fun weatherGlyph(type: String, day: Boolean): String = when {
    !day -> "🌙"
    type == "THUNDER" -> "⛈️"
    type == "RAIN" -> "🌧️"
    type == "CLOUDY" -> "☁️"
    type == "SNOW" -> "❄️"
    else -> "☀️"
}

@Composable
private fun WeatherAtmosphere(state: String, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "cinematic-weather")
    val drift by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(18000, easing = androidx.compose.animation.core.LinearEasing), RepeatMode.Restart),
        label = "sky-drift"
    )
    val shimmer by transition.animateFloat(
        initialValue = 0.25f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1900), RepeatMode.Reverse),
        label = "light-shimmer"
    )
    val flash by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(7200, easing = androidx.compose.animation.core.LinearEasing), RepeatMode.Restart),
        label = "storm-cycle"
    )
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cloudTop = h * 0.12f

        fun cloud(cx: Float, cy: Float, scale: Float, alpha: Float, shade: Color) {
            drawCircle(shade.copy(alpha = alpha * 0.72f), 43f * scale, Offset(cx, cy + 13f * scale))
            drawCircle(shade.copy(alpha = alpha), 34f * scale, Offset(cx - 30f * scale, cy + 8f * scale))
            drawCircle(shade.copy(alpha = alpha), 43f * scale, Offset(cx + 2f * scale, cy - 10f * scale))
            drawCircle(shade.copy(alpha = alpha * 0.92f), 31f * scale, Offset(cx + 35f * scale, cy + 8f * scale))
        }

        when (state) {
            "SUN" -> {
                val center = Offset(w * 0.78f, h * 0.27f)
                val radius = 55f + shimmer * 5f
                drawCircle(Color(0x18FFF0B0), radius = 150f + shimmer * 18f, center = center)
                drawCircle(Color(0x28FFF2C0), radius = 105f + shimmer * 10f, center = center)
                for (i in 0 until 16) {
                    val a = i * (Math.PI / 8.0) + drift * 0.45
                    val inner = radius + 18f
                    val outer = radius + 45f + shimmer * 12f
                    val sx = center.x + kotlin.math.cos(a).toFloat() * inner
                    val sy = center.y + kotlin.math.sin(a).toFloat() * inner
                    val ex = center.x + kotlin.math.cos(a).toFloat() * outer
                    val ey = center.y + kotlin.math.sin(a).toFloat() * outer
                    drawLine(Color(0x55FFF0B5), Offset(sx, sy), Offset(ex, ey), 3f, StrokeCap.Round)
                }
                drawCircle(Color(0xFFFFE7A0), radius = radius, center = center)
                drawCircle(Color(0x44FFFFFF), radius = radius * 0.72f, center = Offset(center.x - 12f, center.y - 13f))
                cloud((w * 0.18f + drift * w * 0.22f) % (w + 180f) - 90f, h * 0.34f, 0.72f, 0.24f, Color.White)
            }
            "NIGHT" -> {
                for (i in 0..70) {
                    val x = (i * 83f + (i % 3) * 17f) % w
                    val y = (i * 137f) % (h * 0.64f)
                    val twinkle = 0.22f + ((i % 5) * 0.09f) * shimmer
                    drawCircle(Color.White.copy(alpha = twinkle), radius = if (i % 7 == 0) 2.6f else 1.35f, center = Offset(x, y))
                }
                val moon = Offset(w * 0.78f, h * 0.22f)
                drawCircle(Color(0x22C6DFFF), radius = 88f, center = moon)
                drawCircle(Color(0xFFFFF2D1), radius = 39f, center = moon)
                drawCircle(Color(0xFF14243D), radius = 35f, center = Offset(moon.x + 18f, moon.y - 12f))
                cloud((w * 0.1f + drift * w * 0.18f) % (w + 220f) - 110f, h * 0.39f, 0.82f, 0.17f, Color(0xFFB8C7DA))
            }
            "CLOUD" -> {
                cloud((w * 0.12f + drift * w * 0.34f) % (w + 260f) - 130f, cloudTop + 42f, 1.15f, 0.34f, Color(0xFFE5EDF6))
                cloud((w * 0.72f - drift * w * 0.22f + w) % (w + 260f) - 130f, cloudTop + 105f, 1.48f, 0.28f, Color(0xFFD4E0ED))
                cloud((w * 0.35f + drift * w * 0.16f) % (w + 260f) - 130f, h * 0.42f, 0.95f, 0.19f, Color(0xFFBAC9D9))
                drawRect(Color.White.copy(alpha = 0.025f + shimmer * 0.018f))
            }
            "RAIN", "STORM" -> {
                cloud((w * 0.1f + drift * w * 0.25f) % (w + 280f) - 140f, cloudTop + 40f, 1.55f, 0.36f, Color(0xFF53677D))
                cloud((w * 0.7f - drift * w * 0.19f + w) % (w + 280f) - 140f, cloudTop + 95f, 1.8f, 0.31f, Color(0xFF40546B))
                cloud((w * 0.42f + drift * w * 0.12f) % (w + 280f) - 140f, h * 0.38f, 1.15f, 0.2f, Color(0xFF6D8195))
                val count = if (state == "STORM") 155 else 105
                for (i in 0 until count) {
                    val x = ((i * 47f + drift * 210f) % (w + 60f)) - 30f
                    val y = ((i * 91f + drift * h * 1.8f) % (h + 100f)) - 50f
                    val length = if (i % 4 == 0) 34f else 23f
                    drawLine(
                        color = Color(0x99D7EEFF).copy(alpha = if (state == "STORM") 0.72f else 0.5f),
                        start = Offset(x, y), end = Offset(x - 10f, y + length),
                        strokeWidth = if (i % 4 == 0) 1.8f else 1.15f,
                        cap = StrokeCap.Round
                    )
                }
                if (state == "STORM" && (flash > 0.965f || flash in 0.978f..0.984f)) {
                    drawRect(Color.White.copy(alpha = if (flash > 0.978f) 0.28f else 0.14f))
                    val boltX = w * 0.72f
                    val boltY = h * 0.22f
                    val bolt = listOf(
                        Offset(boltX, boltY), Offset(boltX - 24f, boltY + 62f),
                        Offset(boltX + 3f, boltY + 62f), Offset(boltX - 39f, boltY + 145f)
                    )
                    for (i in 0 until bolt.lastIndex) {
                        drawLine(Color(0xFFFFF6D8), bolt[i], bolt[i + 1], 5f, StrokeCap.Round)
                        drawLine(Color(0xAA9EDCFF), bolt[i], bolt[i + 1], 13f, StrokeCap.Round)
                    }
                }
            }
        }
    }
}
