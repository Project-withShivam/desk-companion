package com.orbit.app


import androidx.compose.ui.draw.drawBehind
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orbit.character.PuffyLines
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@Composable
fun Header(link: Link, onOpen: () -> Unit, onSettings: () -> Unit, onTheme: () -> Unit) {
    val colors = LocalPalette.current
    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CornerPuffy(42, onOpen)
        Text("Puffy", Modifier.weight(1f), style = Title, fontSize = fixed(20), color = colors.ink, maxLines = 1)
        PcPill(link)
        RoundButton(Icons.GEAR, "Settings", onSettings)
        RoundButton(if (colors.dark) Icons.SUN else Icons.MOON, "Switch light and dark theme", onTheme)
    }
}

@Composable
fun PcPill(link: Link, small: Boolean = false) {
    val colors = LocalPalette.current
    val state by link.state.collectAsStateWithLifecycle()
    val (label, back, front, dot) = when (state.status) {
        Status.CONNECTED -> Pill("PC Live", Brand.mint, Color(0xFF0C3B28), Brand.green)
        Status.SEARCHING -> Pill("Looking", Brand.amberBadge, Brand.ink, Brand.amber)
        Status.PAIRING -> Pill("Pairing", Brand.amberBadge, Brand.ink, Brand.amber)
        Status.NOT_PAIRED -> Pill("No PC", colors.cont, colors.ink, colors.soft)
        Status.REFUSED -> Pill("Removed", Brand.crimson, Color.White, Color.White)
    }
    Row(Modifier.height(28.dp).background(back, CircleShape).padding(horizontal = if (small) 6.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (small) 4.dp else 6.dp)) {
        Box(Modifier.size(if (small) 6.dp else 8.dp).background(dot, CircleShape))
        Text(label, style = Body, fontSize = fixed(if (small) 11 else 13), fontWeight = FontWeight.SemiBold, color = front, maxLines = 1)
    }
}

private data class Pill(val label: String, val back: Color, val front: Color, val dot: Color)

@Composable
fun RoundButton(icon: String, label: String, onTap: () -> Unit, size: Int = 48) {
    val colors = LocalPalette.current
    Box(Modifier.size(size.dp).pressable(label, onTap = onTap).background(colors.card, CircleShape).border(1.dp, colors.line, CircleShape),
        contentAlignment = Alignment.Center) { Icon(icon, colors.ink, Modifier.size(20.dp)) }
}

/** Clock card grows to fill the space the later cards will use. */
@Composable
fun Home(link: Link, discover: Discover, weather: Weather, planner: Planner, now: Calendar, name: String, onSettings: () -> Unit, onScan: () -> Unit, onWeather: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val state by link.state.collectAsStateWithLifecycle()
        val paired = state.status == Status.CONNECTED || state.status == Status.SEARCHING
        // Everything fits without scrolling; the clock card takes whatever height is left.
        if (isWide()) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(0.85f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ClockCard(weather, now, onSettings, onWeather, Modifier.fillMaxWidth().weight(1f))
                PlanCards(planner, now.timeInMillis, cards = false)
            }
            // Paired, the meeting and task cards take the height that is left; pairing needs to scroll.
            Column(Modifier.weight(1f).fillMaxHeight().then(if (paired) Modifier else Modifier.verticalScroll(rememberScrollState())),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (paired) OrbitCard(link, discover, now, name) else PairCard(link, onScan, name)
                PlanCards(planner, now.timeInMillis, water = false, cardsSize = if (paired) Modifier.weight(1f) else Modifier.height(112.dp))
            }
        } else if (paired && maxHeight >= 440.dp) Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ClockCard(weather, now, onSettings, onWeather, Modifier.fillMaxWidth().weight(1f))
            OrbitCard(link, discover, now, name)
            PlanCards(planner, now.timeInMillis)
        } else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ClockCard(weather, now, onSettings, onWeather, Modifier.fillMaxWidth().height(180.dp))
            if (paired) OrbitCard(link, discover, now, name) else PairCard(link, onScan, name)
            PlanCards(planner, now.timeInMillis)
        }
    }
}

@Composable
private fun ClockCard(weather: Weather, now: Calendar, onSettings: () -> Unit, onWeather: () -> Unit, modifier: Modifier) {
    val reading by weather.reading.collectAsStateWithLifecycle()
    val minute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
    val day = Daytime.isDay(minute, reading.sunrise, reading.sunset)
    val fresh = reading.temperature != null && System.currentTimeMillis() - reading.at < 3 * 3600_000
    val picture = Daytime.picture(if (fresh) reading.code else null)
    // The sky follows the sun and the weather, never the app's theme.
    val phase = Daytime.phase(minute, reading.sunrise, reading.sunset)
    val seconds = skyClock()
    val open = if (reading.city.isEmpty()) onSettings else onWeather
    val twentyFour = DateFormat.is24HourFormat(LocalContext.current)
    val time = SimpleDateFormat(if (twentyFour) "HH:mm" else "h:mm", Locale.US).format(now.time)
    Box(modifier.pressable("Weather", onTap = open).clip(RoundedCornerShape(30.dp))
        .drawBehind {
            weatherScene(phase, picture, day, seconds.floatValue)
        }) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val small = maxHeight < 210.dp
            Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 12.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Text(SimpleDateFormat("EEE, d MMM", Locale.US).format(now.time), style = Body, fontSize = fixed(15),
                    fontWeight = FontWeight.SemiBold, color = Color.White)
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FitText(time, Numbers.copy(fontWeight = FontWeight(800)), if (small) 54.sp else 80.sp, Color.White, Modifier.weight(1f, fill = false))
                    if (!twentyFour) Text(SimpleDateFormat("a", Locale.US).format(now.time), Modifier.padding(bottom = if (small) 8.dp else 14.dp),
                        fontFamily = Poppins, fontWeight = FontWeight.Medium, fontSize = 17.sp, color = Color.White)
                }
                val text = when {
                    reading.city.isEmpty() -> "Set your city"
                    fresh -> "${reading.temperature}°C, ${Daytime.sky(reading.code, day)}  ›"
                    else -> "Weather not available"
                }
                Box(Modifier.heightIn(min = 34.dp), contentAlignment = Alignment.CenterStart) {
                    Text(text, Modifier.background(Color(0x8C170F35), CircleShape).padding(horizontal = 12.dp, vertical = 3.dp),
                        fontFamily = Poppins, fontSize = fixed(13), color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalPalette.current
    // On the night sky the card lets the meteors show through.
    Column(Modifier.fillMaxWidth().background(colors.card.copy(alpha = if (colors.dark) 0.62f else 1f), RoundedCornerShape(26.dp))
        .border(1.dp, colors.line, RoundedCornerShape(26.dp)).padding(horizontal = 14.dp, vertical = 12.dp), content = content)
}

@Composable
private fun OrbitCard(link: Link, discover: Discover, now: Calendar, name: String) {
    val colors = LocalPalette.current
    val cricket by discover.cricket.collectAsStateWithLifecycle()
    // Only while India is playing, and only if the score is not hours old.
    val playing = cricket.matches.firstOrNull { it.india && it.state == "live" }
        ?.takeIf { now.timeInMillis / 1000 - cricket.updated < 6 * 3600 }
    val score = playing?.let {
        "${it.team1} ${it.score1} v ${it.team2} ${it.score2}".trim() + " · " + Ago.short(cricket.updated, System.currentTimeMillis())
    }
    val state by link.state.collectAsStateWithLifecycle()
    val notice by link.notice.collectAsStateWithLifecycle()
    val connected = state.status == Status.CONNECTED
    Card {
        val puffy = LocalPuffy.current
        var doing by remember { mutableStateOf<String?>(null) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            WindowPuffy(92) { doing = it }
            Column(Modifier.weight(1f)) {
                val greeting = Daytime.greeting(now.get(Calendar.HOUR_OF_DAY) * 60, name)
                FitText(greeting.title, Title, 19.sp, colors.ink, Modifier.fillMaxWidth())
                Spacer(Modifier.height(3.dp))
                Text(notice.ifEmpty {
                    if (connected) PuffyLines.say(puffy.feeling.mood, doing, puffy.feeling.task)
                    else "Looking for your PC on the Wi-Fi."
                }, style = Body, fontSize = fixed(13), color = colors.soft, maxLines = if (score == null) 3 else 2, lineHeight = 18.sp)
                if (score != null) Text(score, style = Body, fontSize = fixed(12), fontWeight = FontWeight.SemiBold, color = colors.ink,
                    maxLines = 2, lineHeight = 16.sp)
            }
        }
        Spacer(Modifier.height(8.dp))
        HomeKeys(link)
    }
}

@Composable
private fun PairCard(link: Link, onScan: () -> Unit, name: String) {
    val colors = LocalPalette.current
    val state by link.state.collectAsStateWithLifecycle()
    Card {
        Text(if (state.status == Status.REFUSED) "The PC removed this phone" else if (state.status == Status.PAIRING) "Pairing…" else if (name.isEmpty()) "Pair your PC" else "Hi $name, pair your PC",
            style = Title, fontSize = 18.sp, color = colors.ink)
        Text(state.note.ifEmpty { "On your PC, open Puffy and press \"Pair a phone\"." }, style = Body, color = colors.soft)
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().height(52.dp).pressable(onTap = onScan).background(Brand.primary, CircleShape),
            contentAlignment = Alignment.Center) {
            Text("Scan QR code", style = Body, fontWeight = FontWeight.SemiBold, color = Color.White, textAlign = TextAlign.Center)
        }
        PasteBox(onText = link::pair)
    }
}
