package com.orbit.app

import androidx.compose.foundation.border
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import com.orbit.character.*
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

@Composable
private fun TopBar(title: String, onBack: () -> Unit, action: @Composable () -> Unit = { Spacer(Modifier.width(64.dp)) }) {
    val colors = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onBack, Modifier.heightIn(min = 48.dp)) { Text("Back", style = Body, color = colors.ink) }
        Text(title, Modifier.weight(1f), style = Title, fontSize = 20.sp, color = colors.ink, textAlign = TextAlign.Center)
        action()
    }
}

@Composable
private fun Heading(text: String) = Text(text, style = Title, fontSize = 17.sp, color = LocalPalette.current.ink)

/** A row of round colour choices with their names under them. */
@Composable
private fun <T> Swatches(all: List<T>, chosen: T, name: (T) -> String, fill: (T) -> Color, rim: (T) -> Color, pick: (T) -> Unit) {
    val colors = LocalPalette.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        all.forEach { one ->
            Column(Modifier.weight(1f).pressable(name(one)) { pick(one) }
                .background(if (one == chosen) Brand.primary else colors.card, RoundedCornerShape(18.dp)).padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.size(28.dp).background(fill(one), CircleShape).border(3.dp, rim(one), CircleShape))
                Text(name(one), style = Body, fontSize = fixed(11), maxLines = 1, color = if (one == chosen) Color.White else colors.ink)
            }
        }
    }
}

@Composable
fun SettingsScreen(link: Link, weather: Weather, look: Look, onBack: () -> Unit, onLog: () -> Unit, onPuffy: () -> Unit) {
    val name by look.name.collectAsState()
    var newName by remember(name) { mutableStateOf(name.orEmpty()) }
    val colors = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reading by weather.reading.collectAsStateWithLifecycle()
    val state by link.state.collectAsStateWithLifecycle()
    val choice by look.choice.collectAsStateWithLifecycle()
    var text by remember { mutableStateOf("") }
    var places by remember { mutableStateOf<List<Place>>(emptyList()) }
    var message by remember { mutableStateOf("") }
    var confirmForget by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        TopBar("Settings", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Heading("Your name")
            OutlinedTextField(newName, { newName = it.take(20) }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true)
            Button(onClick = { look.setName(newName) }, enabled = newName.trim() != name, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Save name") }
            Heading("Weather city")
            if (reading.city.isNotEmpty()) Text("Now: ${reading.city}", style = Body, color = colors.soft)
            OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("City name") }, singleLine = true)
            OutlinedButton(onClick = {
                scope.launch {
                    message = "Searching…"
                    val found = weather.search(text.trim())
                    places = found.orEmpty()
                    message = if (found == null) "No internet connection." else if (found.isEmpty()) "No city found." else "Tap your city."
                }
            }, enabled = text.isNotBlank(), modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Search") }
            if (message.isNotEmpty()) Text(message, style = Body, color = colors.soft)
            places.forEach { place ->
                TextButton(onClick = { weather.choose(place); places = emptyList(); text = ""; message = "" },
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("${place.name}, ${place.region}", style = Body, color = colors.ink)
                }
            }
            Text("Weather by Open-Meteo.com. Only your city's position is sent.", style = Body, fontSize = 12.sp, color = colors.soft)

            Heading("Theme")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(Look.AUTO to "Auto", Look.LIGHT to "Light", Look.DARK to "Dark").forEach { (value, label) ->
                    FilterChip(selected = choice == value, onClick = { look.set(value) }, label = { Text(label) },
                        modifier = Modifier.weight(1f).height(48.dp))
                }
            }
            Text("Auto is light by day and dark after sunset. An idle screen is always dark.", style = Body, fontSize = 12.sp, color = colors.soft)

            Heading("Keep Puffy running")
            Text("Samsung may stop apps to save battery. In the list that opens, choose All apps, find Puffy and turn optimisation off.",
                style = Body, color = colors.soft)
            OutlinedButton(onClick = {
                runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                    .onFailure { message = "Open Settings, then Apps, Puffy, Battery." }
            }, Modifier.fillMaxWidth().height(48.dp)) { Text("Open battery settings") }

            Heading("PC")
            Text(if (state.pcName.isEmpty()) "Not paired" else state.pcName, style = Body, color = colors.soft)
            OutlinedButton(onClick = onLog, Modifier.fillMaxWidth().height(48.dp)) { Text("Log") }
            Heading("Puffy")
            val coat by look.coat.collectAsStateWithLifecycle()
            val chosenEyes by look.eyes.collectAsStateWithLifecycle()
            val still by look.still.collectAsStateWithLifecycle()
            val eyes = chosenEyes ?: coat.eyes
            var doing by remember { mutableStateOf<String?>(null) }
            Row(Modifier.fillMaxWidth().background(Color(0xFF5A46B4), RoundedCornerShape(24.dp)).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Puffy(Mood.IDLE, coat, eyes, PuffyView.CARD, Modifier.size(120.dp), still = still, onDoing = { doing = it })
                Text(PuffyLines.say(Mood.IDLE, doing), Modifier.weight(1f), style = Body, color = Color(0xFFF7F5FF))
            }
            Text("Coat", style = Body, color = colors.soft)
            Swatches(Coat.entries, coat, { it.label }, { Color(it.swatch) }, { Color(it.swatchRim) }, look::setCoat)
            Text("Eyes", style = Body, color = colors.soft)
            Swatches(Eyes.entries, eyes, { it.label }, { Color(it.light) }, { Color(it.mid) }, look::setEyes)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Reduce motion", Modifier.weight(1f), style = Body, color = colors.ink)
                Switch(still, { look.setStill(it) })
            }
            val lights by look.lights.collectAsStateWithLifecycle()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Edge lights", Modifier.weight(1f), style = Body, color = colors.ink)
                Switch(lights, { look.setLights(it) })
            }
            OutlinedButton(onClick = onPuffy, Modifier.fillMaxWidth().height(48.dp)) { Text("Puffy test") }
            Heading("Data credits")
            // GamerPower's free use asks for a credit with a working link.
            TextButton(onClick = { link.openOnPc("credit-gamerpower") }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text("Free games: GamerPower.com", color = colors.ink)
            }
            Text("News: Google News and each publisher. Papers: arXiv.", style = Body, color = colors.soft)
            if (state.pcName.isNotEmpty()) TextButton(onClick = { confirmForget = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text("Forget this PC", color = colors.soft)
            }
        }
    }
    if (confirmForget) AlertDialog(
        onDismissRequest = { confirmForget = false },
        title = { Text("Forget this PC?") },
        text = { Text("You will need to scan a new QR code.") },
        confirmButton = { TextButton(onClick = { confirmForget = false; link.forget() }) { Text("Forget") } },
        dismissButton = { TextButton(onClick = { confirmForget = false }) { Text("Keep") } },
    )
}

@Composable
fun LogScreen(onBack: () -> Unit) {
    val colors = LocalPalette.current
    val lines by AppLog.lines.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val list = rememberLazyListState()
    LaunchedEffect(lines.size) { if (lines.isNotEmpty()) list.scrollToItem(lines.size - 1) }
    Column(Modifier.fillMaxSize()) {
        TopBar("Log", onBack) {
            TextButton(onClick = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Puffy log", lines.joinToString("\n")))
            }, Modifier.heightIn(min = 48.dp)) { Text("Copy", color = colors.ink) }
        }
        LazyColumn(Modifier.fillMaxSize(), state = list) {
            items(lines) { Text(it, fontFamily = Poppins, fontSize = 12.sp, color = colors.soft, modifier = Modifier.padding(vertical = 2.dp)) }
        }
    }
}
