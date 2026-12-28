package com.orbit.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val Night = Brush.verticalGradient(listOf(Color(0xFF100A2C), Color(0xFF241858)))
private val Rim = Color(0xFF3A2C78)
private val Pale = Color(0xFFF7F5FF)
private val Faint = Color(0xFFC6BCEB)
private val Drop = Color(0xFF8FD8FF)

private fun Modifier.panel() = clip(RoundedCornerShape(26.dp)).background(Night).border(1.dp, Rim, RoundedCornerShape(26.dp))

private fun clockTime(minute: Int) = String.format(Locale.US, "%d:%02d", (minute / 60 + 11) % 12 + 1, minute % 60) +
    if (minute < 720) " AM" else " PM"

/** The sky as it is now, the next day hour by hour, and the week. Every number is from Open-Meteo. */
@Composable
fun WeatherScreen(weather: Weather, now: Calendar, onBack: () -> Unit, onSettings: () -> Unit) {
    val reading by weather.reading.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { weather.refresh() }
    val minute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
    val day = Daytime.isDay(minute, reading.sunrise, reading.sunset)
    val old = System.currentTimeMillis() - reading.at > 3 * 3600_000
    val picture = Daytime.picture(if (reading.temperature == null || old) null else reading.code)
    val phase = Daytime.phase(minute, reading.sunrise, reading.sunset)
    val seconds = skyClock()
    val hourNow = SimpleDateFormat("yyyy-MM-dd'T'HH", Locale.US).format(now.time)
    val today = hourNow.substring(0, 10)
    val hours = reading.hours.filter { it.time.take(13) >= hourNow }.take(24)
    val days = reading.days.filter { it.date >= today }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            Pill("Back", onBack)
            Box(Modifier.weight(1f).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                FitText(reading.city.ifEmpty { "Weather" }, Body.copy(fontWeight = FontWeight.SemiBold), 19.sp, LocalPalette.current.ink)
            }
            Pill(if (busy) "…" else "Refresh") {
                if (!busy) scope.launch { busy = true; weather.refresh(now = true); busy = false }
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.fillMaxWidth().height(250.dp).clip(RoundedCornerShape(30.dp))
                .drawBehind { weatherScene(phase, picture, day, seconds.floatValue) }) {
                if (reading.temperature == null) Text(if (reading.city.isEmpty()) "Set your city in Settings" else "No reading yet. Tap Refresh.",
                    Modifier.align(Alignment.Center).pressable(onTap = onSettings), style = Body, color = Color.White)
                else Column(Modifier.align(Alignment.CenterStart).padding(start = 20.dp)) {
                    Text("${reading.temperature}°", style = Numbers.copy(fontWeight = FontWeight(800)), fontSize = fixed(62), color = Color.White)
                    Text(Daytime.sky(reading.code, day).replaceFirstChar { it.uppercase() }, style = Body, fontSize = fixed(17),
                        fontWeight = FontWeight.SemiBold, color = Color.White)
                    val high = days.firstOrNull()?.let { "H ${it.high}°  L ${it.low}°" }
                    Text(listOfNotNull(reading.feels?.let { "Feels like $it°" }, high).joinToString("  ·  "), style = Body,
                        fontSize = fixed(13), color = Color.White)
                    Text("Updated " + Ago.short(reading.at / 1000, System.currentTimeMillis()) + if (old) " · old reading" else "",
                        style = Body, fontSize = fixed(11), color = Color(0xCCFFFFFF))
                }
            }
            if (hours.isNotEmpty()) Row(Modifier.fillMaxWidth().panel().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 10.dp)) {
                hours.forEachIndexed { i, hour ->
                    val h = hour.time.substring(11, 13).toInt()
                    Column(Modifier.width(54.dp).then(if (i == 0) Modifier.background(Color(0x335B3DF5), RoundedCornerShape(18.dp)) else Modifier)
                        .padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (i == 0) "Now" else "${(h + 11) % 12 + 1} ${if (h < 12) "am" else "pm"}", style = Body, fontSize = fixed(12),
                            color = Faint, maxLines = 1)
                        Glyph(hour.day, Daytime.picture(hour.code), Modifier.padding(vertical = 4.dp).size(34.dp))
                        Text("${hour.temperature}°", style = Body, fontSize = fixed(15), fontWeight = FontWeight.SemiBold, color = Pale)
                        Text(hour.rain?.takeIf { it >= 10 }?.let { "$it%" } ?: " ", style = Body, fontSize = fixed(11), color = Drop)
                    }
                }
            }
            if (days.isNotEmpty()) Column(Modifier.fillMaxWidth().panel().padding(horizontal = 14.dp, vertical = 8.dp)) {
                val coldest = days.minOf { it.low }
                val span = (days.maxOf { it.high } - coldest).coerceAtLeast(1)
                days.forEach { d ->
                    Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                        val name = if (d.date == today) "Today" else runCatching {
                            SimpleDateFormat("EEE", Locale.US).format(SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(d.date)!!)
                        }.getOrDefault(d.date)
                        Text(name, Modifier.width(50.dp), style = Body, fontSize = fixed(13), color = Pale, maxLines = 1)
                        Glyph(true, Daytime.picture(d.code), Modifier.size(30.dp))
                        Text(d.rain?.takeIf { it >= 10 }?.let { "$it%" } ?: "", Modifier.width(36.dp), style = Body, fontSize = fixed(11),
                            color = Drop, textAlign = TextAlign.Center, maxLines = 1)
                        Text("${d.low}°", Modifier.width(30.dp), style = Body, fontSize = fixed(13), color = Faint, textAlign = TextAlign.End)
                        Canvas(Modifier.weight(1f).height(8.dp).padding(horizontal = 8.dp)) {
                            val y = size.height / 2
                            drawLine(Color(0x33FFFFFF), Offset(0f, y), Offset(size.width, y), size.height, StrokeCap.Round)
                            val from = (d.low - coldest).toFloat() / span * size.width
                            val to = (d.high - coldest).toFloat() / span * size.width
                            drawLine(Brush.horizontalGradient(listOf(Color(0xFF5CE6E6), Color(0xFFFFD07A), Color(0xFFFF85A6)), 0f, size.width),
                                Offset(from, y), Offset(maxOf(to, from + 1f), y), size.height, StrokeCap.Round)
                        }
                        Text("${d.high}°", Modifier.width(30.dp), style = Body, fontSize = fixed(13), color = Pale, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            val first = days.firstOrNull()
            val tiles = listOfNotNull(
                first?.rain?.let { Triple("Rain chance", "$it%", it / 100f) },
                reading.humidity?.let { Triple("Humidity", "$it%", it / 100f) },
                reading.wind?.let { Triple("Wind", "$it km/h", it / 60f) },
                first?.uv?.let { Triple("UV today", "$it ${if (it < 3) "low" else if (it < 6) "medium" else if (it < 8) "high" else "very high"}", it / 11f) },
            )
            tiles.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { (label, value, level) ->
                        Column(Modifier.weight(1f).panel().drawBehind {
                            // Fills like the Cockpit's cards, with a slow wave on top.
                            val top = size.height * (1f - 0.8f * level.coerceIn(0f, 1f))
                            var x = 0f
                            while (x < size.width) {
                                val y = top + sin(x / 26.dp.toPx() + seconds.floatValue * 1.6f) * 3.dp.toPx()
                                drawRect(Color(0x665B3DF5), Offset(x, y), Size(4.dp.toPx(), size.height - y))
                                x += 4.dp.toPx()
                            }
                        }.padding(14.dp)) {
                            Text(label, style = Body, fontSize = fixed(12), color = Faint, maxLines = 1)
                            Text(value, style = Body, fontSize = fixed(18), fontWeight = FontWeight.SemiBold, color = Pale, maxLines = 1)
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            val rise = reading.sunrise
            val set = reading.sunset
            if (rise != null && set != null && set > rise) Column(Modifier.fillMaxWidth().panel().padding(14.dp)) {
                Canvas(Modifier.fillMaxWidth().height(96.dp)) {
                    val pad = 14.dp.toPx()
                    val wide = size.width - pad * 2
                    val tall = size.height - pad
                    val arc = Size(wide, tall * 2)
                    drawArc(Color(0x66FFFFFF), 180f, 180f, false, Offset(pad, pad), arc,
                        style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 14f))))
                    drawLine(Color(0x55FFFFFF), Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
                    val gone = ((minute - rise).toFloat() / (set - rise)).coerceIn(0f, 1f)
                    if (minute in rise..set) {
                        drawArc(Color(0xFFFFD07A), 180f, 180f * gone, false, Offset(pad, pad), arc, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
                        val a = PI.toFloat() * (1f + gone)
                        val sun = Offset(pad + wide / 2 + cos(a) * wide / 2, pad + tall + sin(a) * tall)
                        drawCircle(Color(0x55FFD07A), (14f + 2f * sin(seconds.floatValue * 2f)).dp.toPx(), sun)
                        drawCircle(Color(0xFFFFD07A), 8.dp.toPx(), sun)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    Text("Sunrise ${clockTime(rise)}", Modifier.weight(1f), style = Body, fontSize = fixed(12), color = Pale, maxLines = 1)
                    Text("Sunset ${clockTime(set)}", style = Body, fontSize = fixed(12), color = Pale, maxLines = 1)
                }
            }
            Text("Weather data: Open-Meteo.com (CC BY 4.0)", Modifier.fillMaxWidth().padding(vertical = 4.dp), style = Body,
                fontSize = fixed(11), color = LocalPalette.current.soft, textAlign = TextAlign.Center)
        }
    }
}

/** A small weather picture that fills its box. */
@Composable
private fun Glyph(day: Boolean, picture: Picture, modifier: Modifier) {
    Canvas(modifier) {
        val u = size.width / 30f
        fun at(x: Float, y: Float) = Offset(x * u, y * u)
        val sunny = picture == Picture.CLEAR || picture == Picture.PARTLY
        if (sunny) {
            val middle = if (picture == Picture.CLEAR) at(15f, 15f) else at(19f, 10f)
            val radius = (if (picture == Picture.CLEAR) 7f else 6f) * u
            if (day) {
                drawCircle(Color(0xFFFFD07A), radius, middle)
                repeat(8) { i ->
                    val a = i * PI.toFloat() / 4
                    val way = Offset(cos(a), sin(a))
                    drawLine(Color(0xFFFFD07A), middle + way * (radius + 2 * u), middle + way * (radius + 5 * u), 2 * u, StrokeCap.Round)
                }
            } else {
                drawCircle(Color(0xFFF3EDFF), radius + u, middle)
                drawCircle(Color(0xFF1C1248), radius, middle + at(4f, -3f))
            }
        }
        if (picture != Picture.CLEAR) {
            val low = picture == Picture.PARTLY
            val cloud = if (picture == Picture.STORM || picture == Picture.RAIN) Color(0xFFAEB8D6) else Color(0xFFF1EEFF)
            val y = if (low) 4f else 0f
            drawCircle(cloud, 5.5f * u, at(10f, 15f + y))
            drawCircle(cloud, 7f * u, at(17f, 12.5f + y))
            drawCircle(cloud, 4.5f * u, at(23f, 16f + y))
            drawRoundRect(cloud, at(4.5f, 14f + y), Size(23f * u, 7f * u), androidx.compose.ui.geometry.CornerRadius(3.5f * u))
        }
        when (picture) {
            Picture.RAIN, Picture.DRIZZLE -> for (x in listOf(10f, 16f, 22f)) drawLine(Drop, at(x, 23f), at(x - 2f, 28f), 2 * u, StrokeCap.Round)
            Picture.SNOW -> for (x in listOf(10f, 16f, 22f)) drawCircle(Color.White, 1.8f * u, at(x, if (x == 16f) 27f else 25f))
            Picture.STORM -> for ((from, to) in listOf(at(17f, 21f) to at(13f, 25f), at(13f, 25f) to at(17f, 25f), at(17f, 25f) to at(13f, 30f)))
                drawLine(Color(0xFFFFE08A), from, to, 2 * u, StrokeCap.Round)
            Picture.FOG -> for (i in 0..1) drawLine(Faint, at(6f, 24f + i * 4), at(24f, 24f + i * 4), 2 * u, StrokeCap.Round)
            else -> {}
        }
    }
}

@Composable
private fun Pill(label: String, onTap: () -> Unit) {
    val colors = LocalPalette.current
    Box(Modifier.width(84.dp).height(44.dp).pressable(label, onTap = onTap).background(colors.card, CircleShape)
        .border(1.dp, colors.line, CircleShape), contentAlignment = Alignment.Center) {
        Text(label, style = Body, fontSize = fixed(13), color = colors.ink, maxLines = 1)
    }
}
