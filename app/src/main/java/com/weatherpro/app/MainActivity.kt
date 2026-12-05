package com.weatherpro.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.launch
import kotlin.math.*

enum class Sky { SUN, CLOUD, RAIN, STORM, NIGHT }
fun sky(type: String, day: Boolean) = when { !day -> Sky.NIGHT; "THUNDER" in type -> Sky.STORM; "RAIN" in type || "SHOWER" in type || "DRIZZLE" in type -> Sky.RAIN; "CLOUD" in type || "OVERCAST" in type || "FOG" in type -> Sky.CLOUD; else -> Sky.SUN }
fun glyph(type: String) = when { "THUNDER" in type -> "⛈"; "RAIN" in type || "SHOWER" in type -> "🌧"; "CLOUD" in type || "OVERCAST" in type -> "☁️"; "SNOW" in type -> "❄️"; else -> "☀️" }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent { WeatherScreen(this) } }
}

@Composable fun WeatherScreen(activity: ComponentActivity) {
    var current by remember { mutableStateOf<CurrentWeather?>(null) }
    var hourly by remember { mutableStateOf(emptyList<HourForecast>()) }
    var daily by remember { mutableStateOf(emptyList<DayForecast>()) }
    var status by remember { mutableStateOf("اضغط تحديث الطقس للسماح بتحديد موقعك") }
    var loading by remember { mutableStateOf(false) }
    val api = remember { WeatherApi(BuildConfig.WEATHER_API_KEY) }
    val client = remember { LocationServices.getFusedLocationProviderClient(activity) }
    val scope = rememberCoroutineScope()
    fun refresh() {
        val fine = ContextCompat.checkSelfPermission(activity, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(activity, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) { status = "يرجى السماح بصلاحية الموقع"; return }
        loading = true
        status = if (fine) "جارٍ تحديد موقعك بدقة عالية…" else "الموقع التقريبي مفعّل؛ اختر الموقع الدقيق من إعدادات الصلاحيات"
        try {
            val token = CancellationTokenSource()
            client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, token.token)
                .addOnSuccessListener { loc ->
                    if (loc == null) {
                        loading = false
                        status = "لم يصل GPS إلى موقع حديث. فعّل الموقع الدقيق وجرّب بالخارج أو قرب نافذة."
                    } else {
                        scope.launch {
                            try {
                                current = api.current(loc.latitude, loc.longitude)
                                hourly = api.hourly(loc.latitude, loc.longitude)
                                daily = api.daily(loc.latitude, loc.longitude)
                                val accuracy = loc.accuracy.toInt()
                                status = "تم تحديد الموقع بدقة تقريبية ±${accuracy} متر"
                            } catch (e: Exception) {
                                status = e.message ?: "تعذر جلب بيانات الطقس"
                            } finally { loading = false }
                        }
                    }
                }
                .addOnFailureListener {
                    loading = false
                    status = it.message ?: "تعذر الحصول على موقع GPS"
                }
        } catch (_: SecurityException) {
            loading = false
            status = "تحقق من صلاحيات الموقع الدقيق"
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { if (it.values.any { ok -> ok }) refresh() else status = "لم تمنح صلاحية الموقع" }
    val mode = current?.let { sky(it.type, it.daytime) } ?: Sky.SUN
    val palette = when (mode) { Sky.SUN -> listOf(Color(0xFF0D477D),Color(0xFF4AADD1),Color(0xFFF2B76C)); Sky.CLOUD -> listOf(Color(0xFF30485F),Color(0xFF718A9D),Color(0xFFB7C4CC)); Sky.RAIN -> listOf(Color(0xFF091B35),Color(0xFF244D72),Color(0xFF607B91)); Sky.STORM -> listOf(Color(0xFF070D1D),Color(0xFF28344E),Color(0xFF52627A)); Sky.NIGHT -> listOf(Color(0xFF03091D),Color(0xFF13284D),Color(0xFF34496A)) }
    MaterialTheme(colorScheme = darkColorScheme()) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(palette))) {
            Atmosphere(mode)
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(18.dp), horizontalAlignment = Alignment.End) {
                Text("WEATHER PRO", color=Color.White.copy(0.7f), fontSize=12.sp, fontWeight=FontWeight.Bold)
                Spacer(Modifier.height(22.dp)); Text("موقعي الحالي", color=Color.White.copy(0.85f), fontSize=17.sp)
                Text("${current?.temp ?: "--"}°", color=Color.White, fontSize=88.sp, fontWeight=FontWeight.ExtraLight)
                Text(current?.description ?: "الطقس السينمائي", color=Color.White, fontSize=23.sp, fontWeight=FontWeight.SemiBold)
                Text("الحرارة المحسوسة ${current?.feels?.toString() ?: "--"}°", color=Color.White.copy(0.8f))
                Spacer(Modifier.height(12.dp)); Text(status, color=Color.White.copy(0.7f), fontSize=11.sp)
                Button(onClick={ val ok = ContextCompat.checkSelfPermission(activity,Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED || ContextCompat.checkSelfPermission(activity,Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED; if(ok) refresh() else permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION)) }, colors=ButtonDefaults.buttonColors(containerColor=Color.White.copy(0.18f),contentColor=Color.White)) { Text(if(loading) "جارٍ التحديث…" else "تحديث الطقس") }
                Spacer(Modifier.height(22.dp)); Panel { Text("توقعات الساعات",color=Color.White,fontSize=17.sp,fontWeight=FontWeight.Bold); Spacer(Modifier.height(12.dp)); LazyRow(horizontalArrangement=Arrangement.spacedBy(18.dp)) { items(hourly.take(12)) { h -> Column(horizontalAlignment=Alignment.CenterHorizontally) { Text(h.time,color=Color.White.copy(0.8f),fontSize=11.sp); Text(glyph(h.type),fontSize=23.sp); Text("${h.temp}°",color=Color.White); Text("${h.rain}%",color=Color(0xFF9BD8FF),fontSize=11.sp) } } } }
                Spacer(Modifier.height(12.dp)); Panel { Text("توقعات الأيام",color=Color.White,fontSize=17.sp,fontWeight=FontWeight.Bold); daily.take(7).forEach { d -> Row(Modifier.fillMaxWidth().padding(vertical=7.dp),verticalAlignment=Alignment.CenterVertically) { Text("${d.rain}%",color=Color(0xFF9BD8FF),modifier=Modifier.weight(1f)); Text("${d.low}° / ${d.high}°",color=Color.White,modifier=Modifier.weight(1.4f)); Text(glyph(d.type),fontSize=20.sp,modifier=Modifier.weight(0.6f)); Text(d.date,color=Color.White,modifier=Modifier.weight(1.2f)) }; HorizontalDivider(color=Color.White.copy(0.12f)) } }
                Spacer(Modifier.height(12.dp)); Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { Metric("الرطوبة","${current?.humidity ?: "--"}%",Modifier.weight(1f)); Metric("الرياح","${current?.windKph ?: "--"} كم/س",Modifier.weight(1f)); Metric("UV","${current?.uv ?: "--"}",Modifier.weight(1f)) }
                Spacer(Modifier.height(8.dp)); Text("المصدر: Google Weather API",color=Color.White.copy(0.5f),fontSize=10.sp)
            }
        }
    }
}
@Composable fun Panel(content:@Composable ColumnScope.()->Unit) { Column(Modifier.fillMaxWidth().background(Color.White.copy(0.13f),RoundedCornerShape(22.dp)).padding(15.dp),content=content) }
@Composable fun Metric(label:String,value:String,modifier:Modifier) { Column(modifier.background(Color.White.copy(0.13f),RoundedCornerShape(16.dp)).padding(10.dp),horizontalAlignment=Alignment.CenterHorizontally) { Text(label,color=Color.White.copy(0.7f),fontSize=11.sp); Text(value,color=Color.White,fontWeight=FontWeight.Bold,fontSize=14.sp) } }

@Composable fun Atmosphere(mode:Sky) {
    val t= rememberInfiniteTransition(label="atmosphere")
    val move by t.animateFloat(0f,1f,infiniteRepeatable(tween(18000,easing=LinearEasing)),label="cloudMove")
    val glow by t.animateFloat(0.8f,1.12f,infiniteRepeatable(tween(2600),RepeatMode.Reverse),label="glow")
    Canvas(Modifier.fillMaxSize()) {
        val w=size.width; val h=size.height
        if(mode==Sky.SUN) { drawCircle(Color(0xFFFFD77B).copy(0.22f),115f*glow,Offset(w*0.78f,h*0.19f)); drawCircle(Color(0xFFFFD36A).copy(0.9f),40f*glow,Offset(w*0.78f,h*0.19f)); for(i in 0..11){val a=i*Math.PI/6;drawLine(Color(0xFFFFE5A0).copy(0.55f),Offset(w*0.78f+cos(a).toFloat()*54,h*0.19f+sin(a).toFloat()*54),Offset(w*0.78f+cos(a).toFloat()*78,h*0.19f+sin(a).toFloat()*78),3f)} }
        if(mode==Sky.NIGHT){ for(i in 0..65){val x=(i*97f)%w;val y=(i*173f)%(h*0.55f);val alpha=(0.25f+0.6f*abs(sin(move*6.28f+i))).toFloat();drawCircle(Color.White.copy(alpha),if(i%5==0)2.2f else 1.1f,Offset(x,y))};drawCircle(Color(0xFFFFE9B5),35f,Offset(w*0.78f,h*0.18f));drawCircle(Color(0xFF17294B),32f,Offset(w*0.80f,h*0.16f)) }
        val n=if(mode==Sky.CLOUD||mode==Sky.RAIN||mode==Sky.STORM)6 else 3
        repeat(n){i->val raw=move*w*(if(i%2==0)1 else -1)+i*w/n+w;val x=(raw%(w+180f))-90f;val y=h*(0.10f+(i%3)*0.075f);val col=if(mode==Sky.STORM)Color(0xFF29364B) else Color(0xFFEAF4FA);val a=if(mode==Sky.SUN)0.22f else 0.36f;drawCircle(col.copy(a),34f,Offset(x,y));drawCircle(col.copy(a),44f,Offset(x+34,y-12));drawCircle(col.copy(a),32f,Offset(x+70,y+3));drawRoundRect(col.copy(a),Offset(x-5,y),androidx.compose.ui.geometry.Size(82f,30f),androidx.compose.ui.geometry.CornerRadius(16f))}
        if(mode==Sky.RAIN||mode==Sky.STORM){repeat(150){i->val x=(i*67f+move*190f)%w;val y=(i*113f+move*h*1.8f)%h;val len=if(i%4==0)22f else 12f;drawLine(Color(0xFFB9E6FF).copy(if(i%3==0)0.55f else 0.28f),Offset(x,y),Offset(x-5,y+len),if(i%4==0)2f else 1.1f)}}
        if(mode==Sky.STORM && move>0.47f && move<0.485f) drawRect(Color.White.copy(0.28f))
    }
}
