package com.orbit.app

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import com.orbit.character.Mood
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Calendar

private enum class Screen { HOME, DECK, DISCOVER, CLAUDE, COCKPIT, SETTINGS, SCAN, LOG, ADD, EDIT, PUFFY, WEATHER }

/** The first screens are the tabs. */
private const val TABS = 5

private const val IDLE_AFTER_MS = 2 * 60_000L

@Composable
fun OrbitScreen(link: Link, weather: Weather, look: Look, planner: Planner, discover: Discover, mind: Mind, lastTouch: () -> Long,
    setBrightness: (Float) -> Unit) {
    var now by remember { mutableStateOf(Calendar.getInstance()) }
    var idle by remember { mutableStateOf(false) }
    // The full screen opened on purpose, or being played with: it stays until a tap on empty space.
    var opened by remember { mutableStateOf(false) }
    var screen by remember { mutableStateOf(Screen.HOME) }
    val context = LocalContext.current
    val countdown = remember { CountdownStore(context) }
    LaunchedEffect(Unit) {
        while (true) {
            val fresh = Calendar.getInstance()
            if (fresh.get(Calendar.MINUTE) != now.get(Calendar.MINUTE) || fresh.timeInMillis - now.timeInMillis !in 0..60_000) now = fresh
            val untouched = android.os.SystemClock.elapsedRealtime() - lastTouch() > IDLE_AFTER_MS
            // A waiting card lights the screen by day. At night it stays dim, and Orbit wakes on the idle screen instead.
            val at = fresh.get(Calendar.HOUR_OF_DAY) * 60 + fresh.get(Calendar.MINUTE)
            idle = untouched && screen != Screen.PUFFY && screen != Screen.SCAN && look.name.value != null &&
                // A countdown being watched stays on screen.
                !(screen == Screen.COCKPIT && countdown.value.running(fresh.timeInMillis)) &&
                (link.cards.value.isEmpty() || Daytime.isNight(at)) && !opened
            delay(500)
        }
    }
    val reading by weather.reading.collectAsState()
    LaunchedEffect(reading.city, now.get(Calendar.MINUTE) / 5) { weather.refresh() }

    val minute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
    val night = Daytime.isNight(minute)
    val full = idle || opened
    LaunchedEffect(idle, night) { setBrightness(Daytime.brightness(idle, night)) }

    val choice by look.choice.collectAsState()
    val temporary by look.temporary.collectAsState()
    val day = Daytime.isDay(minute, reading.sunrise, reading.sunset)
    val phase = Daytime.phase(minute, reading.sunrise, reading.sunset)
    val flipped = temporary?.takeIf { it.day == day && System.currentTimeMillis() < it.until }
    val dark = full || flipped?.dark ?: when (choice) {
        Look.LIGHT -> false
        Look.DARK -> true
        else -> !day
    }
    val colors = if (dark) DarkPalette else LightPalette
    var page by remember { mutableStateOf("code") }
    var editing by remember { mutableStateOf("") }
    var tab by remember { mutableIntStateOf(0) }
    BackHandler(enabled = screen != Screen.HOME || opened) {
        if (opened) { opened = false; return@BackHandler }
        screen = if (screen == Screen.ADD || screen == Screen.EDIT) Screen.DECK else Screen.HOME }

    val name by look.name.collectAsState()
    var openSession by remember { mutableStateOf("") }
    val cards by link.cards.collectAsState()
    var seen by remember { mutableStateOf(setOf<String>()) }
    // Claude is waiting: bring its screen forward, unless something is being typed or set up.
    LaunchedEffect(cards.keys) {
        if ((cards.keys - seen).isNotEmpty() && screen in listOf(Screen.HOME, Screen.DECK, Screen.DISCOVER, Screen.COCKPIT)) screen = Screen.CLAUDE
        seen = seen + cards.keys
    }

    // What Orbit should be doing, from real events only.
    val coat by look.coat.collectAsState()
    val eyes by look.eyes.collectAsState()
    val still by look.still.collectAsState()
    val lights by look.lights.collectAsState()
    val board by link.board.collectAsState()
    val playing by link.playing.collectAsState()
    val cricket by discover.cricket.collectAsState()
    var feeling by remember { mutableStateOf(Feeling(Mood.IDLE)) }
    val facts by rememberUpdatedState(Facts(
        needs = cards.isNotEmpty() || board.sessions.any { it.state == "needs" || it.state == "pc" },
        // The Cockpit's focus timer counts as work too.
        working = board.sessions.any { it.state == "working" } || countdown.value.running(System.currentTimeMillis()),
        match = cricket.indiaLive(System.currentTimeMillis()),
        music = playing, night = night, dimmed = idle))
    LaunchedEffect(Unit) {
        while (true) {
            feeling = mind.feel(facts, SystemClock.elapsedRealtime())
            delay(250)
        }
    }
    // Claude finishing or failing: only a change seen on a session already known counts, never old news after connecting.
    LaunchedEffect(Unit) {
        var before = emptyMap<String, String>()
        link.board.collect { fresh ->
            for (session in fresh.sessions) {
                val was = before[session.id] ?: continue
                if (session.state == was) continue
                if (session.state == "done") mind.happened(Mood.DONE, SystemClock.elapsedRealtime())
                if (session.state == "error") mind.happened(Mood.ERROR, SystemClock.elapsedRealtime())
            }
            before = fresh.sessions.associate { it.id to it.state }
        }
    }
    // Hello: the PC connects, or someone comes back after a long while.
    LaunchedEffect(Unit) {
        var was = false
        link.state.collect {
            val connected = it.status == Status.CONNECTED
            if (connected && !was) mind.happened(Mood.HELLO, SystemClock.elapsedRealtime())
            was = connected
        }
    }
    var wasIdle by remember { mutableStateOf(false) }
    LaunchedEffect(idle) {
        if (wasIdle && !idle && cards.isEmpty()) mind.happened(Mood.HELLO, SystemClock.elapsedRealtime())
        wasIdle = idle
    }

    CompositionLocalProvider(LocalPalette provides colors, LocalPuffy provides PuffyNow(feeling, coat, eyes ?: coat.eyes, still, covered = full)) {
        val scheme = if (dark) darkColorScheme(primary = Color(0xFFCDC3FF), background = colors.top, onBackground = colors.ink,
            surface = colors.card, onSurface = colors.ink)
        else lightColorScheme(primary = Brand.primary, background = colors.top, onBackground = colors.ink,
            surface = colors.card, onSurface = colors.ink)
        MaterialTheme(colorScheme = scheme, typography = AppType) {
            val (dx, dy) = Daytime.shift(minute)
            Box(Modifier.fillMaxSize().drawBehind {
                drawRect(Brush.verticalGradient(listOf(colors.top, colors.bottom)))
                // The corner light changes with the part of the day.
                val glow = when (phase) {
                    Phase.MORNING -> Color(0xFFFFB38A)
                    Phase.AFTERNOON -> Color(0xFF7CC4FF)
                    Phase.EVENING -> Color(0xFFFF7A9C)
                    Phase.NIGHT -> Color(0xFF6B4BD8)
                }.copy(alpha = if (dark) .28f else .55f)
                drawRect(Brush.radialGradient(listOf(glow, Color.Transparent), Offset(size.width, 0f), size.width * 1.1f))
            }) {
                val wide = isWide()
                val select: (Int) -> Unit = { screen = Screen.entries[it] }
                Row(Modifier.fillMaxSize().offset(dx.dp, dy.dp).padding(horizontal = if (wide) 12.dp else 16.dp, vertical = if (wide) 8.dp else 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (wide && name != null && screen.ordinal < TABS) Rail(link, screen.ordinal, cards.isNotEmpty(), onSelect = select,
                    onOpen = { opened = true },
                    onSettings = { screen = Screen.SETTINGS }, onTheme = { look.flip(!dark, day) })
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (name == null) {
                        NameScreen(look::setName)
                        return@Column
                    }
                    val tabs = screen.ordinal < TABS
                    if (tabs && !wide) Header(link, onOpen = { opened = true }, onSettings = { screen = Screen.SETTINGS },
                        onTheme = { look.flip(!dark, day) })
                    NightPanel(screen == Screen.HOME || screen == Screen.DECK || screen == Screen.DISCOVER || screen == Screen.CLAUDE,
                        Modifier.weight(1f).fillMaxWidth()) {
                        val home = { screen = Screen.HOME }
                        when (screen) {
                            Screen.HOME -> Home(link, discover, weather, planner, now, name.orEmpty(), onSettings = { screen = Screen.SETTINGS }, onScan = { screen = Screen.SCAN }, onWeather = { screen = Screen.WEATHER })
                            Screen.DECK -> DeckScreen(link, onAdd = { page = it; screen = Screen.ADD }, onEdit = { editing = it; screen = Screen.EDIT },
                                page = page, onPage = { page = it })
                            Screen.DISCOVER -> DiscoverScreen(link, discover, tab, onTab = { tab = it })
                            Screen.CLAUDE -> ClaudeScreen(link, idle, openSession, onSession = { openSession = it })
                            Screen.COCKPIT -> CockpitScreen(link, countdown)
                            Screen.SETTINGS -> SettingsScreen(link, weather, look, onBack = home, onLog = { screen = Screen.LOG }, onPuffy = { screen = Screen.PUFFY })
                            Screen.PUFFY -> PuffyTestScreen(onBack = { screen = Screen.SETTINGS })
                            Screen.SCAN -> ScanScreen(onText = { home(); link.pair(it) }, onBack = home)
                            Screen.WEATHER -> WeatherScreen(weather, now, onBack = home, onSettings = { screen = Screen.SETTINGS })
                            Screen.LOG -> LogScreen(onBack = { screen = Screen.SETTINGS })
                            Screen.ADD -> AddScreen(link, page, onBack = { screen = Screen.DECK })
                            Screen.EDIT -> EditScreen(link, editing, onBack = { screen = Screen.DECK })
                        }
                    }
                    if (tabs && !wide) NavBar(screen.ordinal, cards.isNotEmpty(), select)
                }
                }
                if (full) IdleScreen(now, cards.isNotEmpty(), onPlay = { opened = true }, onWake = { idle = false; opened = false })
                if (lights) EdgeLights()
            }
        }
    }
}

private val navItems = listOf("Home" to Icons.HOME, "Deck" to Icons.DECK, "Discover" to Icons.DISCOVER, "Claude" to Icons.CLAUDE,
    "Cockpit" to Icons.COCKPIT)

@Composable
private fun NavItem(index: Int, selected: Int, waiting: Boolean, modifier: Modifier, onSelect: (Int) -> Unit) {
    val colors = LocalPalette.current
    val (label, icon) = navItems[index]
    val color = if (index == selected) Color.White else colors.soft
    Column(modifier.pressable { onSelect(index) }
        .background(if (index == selected) Brand.primary else Color.Transparent, RoundedCornerShape(26.dp)),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box {
            Icon(icon, color, Modifier.size(20.dp))
            if (waiting && label == "Claude") Box(Modifier.align(Alignment.TopEnd).offset(6.dp, (-2).dp).size(9.dp)
                .background(Brand.amberBadge, RoundedCornerShape(5.dp)))
        }
        Text(label, style = Body, fontSize = fixed(12), fontWeight = FontWeight.SemiBold, color = color, maxLines = 1)
    }
}

@Composable
private fun NavBar(selected: Int, waiting: Boolean, onSelect: (Int) -> Unit) {
    val colors = LocalPalette.current
    Row(Modifier.fillMaxWidth().height(64.dp).background(colors.cont, RoundedCornerShape(32.dp))
        .border(1.dp, colors.line, RoundedCornerShape(32.dp)).padding(horizontal = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        navItems.indices.forEach { NavItem(it, selected, waiting, Modifier.weight(1f).height(52.dp), onSelect) }
    }
}

/** Sideways: PC status, the four tabs, settings and theme down the left edge. */
@Composable
private fun Rail(link: Link, selected: Int, waiting: Boolean, onSelect: (Int) -> Unit, onOpen: () -> Unit, onSettings: () -> Unit, onTheme: () -> Unit) {
    val colors = LocalPalette.current
    Column(Modifier.width(76.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween) {
        CornerPuffy(40, onOpen)
        PcPill(link, small = true)
        Column(Modifier.fillMaxWidth().background(colors.cont, RoundedCornerShape(32.dp))
            .border(1.dp, colors.line, RoundedCornerShape(32.dp)).padding(4.dp)) {
            navItems.indices.forEach { NavItem(it, selected, waiting, Modifier.fillMaxWidth().height(44.dp), onSelect) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            RoundButton(Icons.GEAR, "Settings", onSettings, 37)
            RoundButton(if (colors.dark) Icons.SUN else Icons.MOON, "Switch light and dark theme", onTheme, 37)
        }
    }
}
