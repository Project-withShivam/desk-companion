package com.orbit.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

// Watch joins in step 3; an empty tab is not shown.
private val TABS = listOf("Today", "News", "Play", "Cricket")
private val TILE_COLORS = listOf(Color(0xFFFBDDB3), Color(0xFFA9E9F2), Color(0xFFCDC3FF), Color(0xFFA5F0D3), Color(0xFFF8C3DA))

/** Opens the story in the phone's browser. Only https links are followed. */
private fun openHere(context: Context, link: String): Boolean {
    val uri = Uri.parse(link)
    if (uri.scheme != "https") return false
    return runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }.isSuccess
}

@Composable
fun DiscoverScreen(link: Link, discover: Discover, tab: Int, onTab: (Int) -> Unit) {
    val colors = LocalPalette.current
    val context = LocalContext.current
    val lists by discover.lists.collectAsStateWithLifecycle()
    val state by link.state.collectAsStateWithLifecycle()
    val notice by link.notice.collectAsStateWithLifecycle()
    val cricket by discover.cricket.collectAsStateWithLifecycle()
    var held by remember { mutableStateOf<Story?>(null) }
    var newsSub by remember { mutableIntStateOf(0) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) { while (true) { delay(20_000); now = System.currentTimeMillis() } }
    // The PC decides whether anything needs fetching, so asking is cheap.
    LaunchedEffect(state.status) {
        while (state.status == Status.CONNECTED) {
            link.loadDiscover()
            delay(5 * 60_000L)
        }
    }
    LaunchedEffect(lists, cricket) { now = System.currentTimeMillis() }

    val tap: (Story) -> Unit = { link.openOnPc(it.id) }
    val hold: (Story) -> Unit = { held = it }
    val shown = when (tab) {
        0 -> lists.india
        1 -> if (newsSub == 0) lists.india else lists.ai
        else -> lists.games
    }

    val wide = isWide()
    val heading: @Composable (Modifier) -> Unit = { modifier ->
            Column(modifier) {
                Text("Discover", style = Title, fontSize = fixed(24), color = colors.ink, maxLines = 1)
                Text(notice.ifEmpty { if (tab == 3) Cricket.updated(cricket, now) else Ago.updated(shown, now) }, style = Body, fontSize = fixed(12),
                    lineHeight = fixed(15), color = colors.soft, maxLines = 2)
            }
    }
    val refresh: @Composable () -> Unit = {
            Row(Modifier.height(48.dp).pressable("Refresh") { link.refreshDiscover() }.background(colors.card, CircleShape)
                .border(1.dp, colors.line, CircleShape).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.of("restart"), colors.ink, Modifier.size(18.dp))
                Text("Refresh", style = Body, fontSize = fixed(14), fontWeight = FontWeight.SemiBold, color = colors.ink, maxLines = 1)
            }
    }
    val tabName: @Composable (Int, Modifier) -> Unit = { index, modifier ->
        Box(modifier.height(if (wide) 44.dp else 48.dp).pressable { onTab(index) }
            .background(if (index == tab) Brand.primary else Color.Transparent, RoundedCornerShape(24.dp)),
            contentAlignment = Alignment.Center) {
            Text(TABS[index], style = Body, fontSize = fixed(14), fontWeight = FontWeight.SemiBold,
                color = if (index == tab) Color.White else colors.soft)
        }
    }
    val tabBar = Modifier.fillMaxWidth().background(colors.cont, RoundedCornerShape(28.dp))
        .border(1.dp, colors.line, RoundedCornerShape(28.dp)).padding(4.dp)
    val content: @Composable ColumnScope.() -> Unit = {
        // Sideways, Today sets out its own two columns.
        val scrolls = tab == 0 && cricket.main != null && !wide
        Column(Modifier.weight(1f).fillMaxWidth().then(if (scrolls) Modifier.verticalScroll(rememberScrollState()) else Modifier),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            cricket.main?.let { if (tab == 0 && !wide) ScoreCard(cricket, it, now) }
            when (tab) {
                0 -> Today(lists, cricket, now, tap, hold)
                3 -> MatchList(cricket)
                1 -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip("India", newsSub == 0) { newsSub = 0 }
                        Chip("New in AI", newsSub == 1) { newsSub = 1 }
                    }
                    Stories(shown.items, { listOf(it.source, Ago.short(it.time, now)).filter(String::isNotEmpty).joinToString(", ") },
                        { "" }, tap, hold)
                }
                else -> {
                    Row { Chip("Free now", true) {} }
                    Stories(shown.items, { listOf(it.source, Ago.ends(it.ends, now)).filter(String::isNotEmpty).joinToString(", ") },
                        { "Free" }, tap, hold)
                }
            }
        }
    }

    if (wide) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.width(150.dp).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            heading(Modifier.fillMaxWidth())
            refresh()
            Column(tabBar) { TABS.indices.forEach { tabName(it, Modifier.fillMaxWidth()) } }
        }
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
    } else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            heading(Modifier.weight(1f))
            refresh()
        }
        Row(tabBar) { TABS.indices.forEach { tabName(it, Modifier.weight(1f)) } }
        content()
    }

    held?.let { story ->
        AlertDialog(
            onDismissRequest = { held = null },
            title = { Text(story.title, style = Body, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
            confirmButton = {
                TextButton(onClick = {
                    held = null
                    if (!openHere(context, story.link)) link.say("This phone could not open that.")
                }) { Text("Open on phone") }
            },
            dismissButton = { TextButton(onClick = { held = null }) { Text("Cancel") } },
        )
    }
}

/** The top India story, the top AI item and two free games, filling the screen between them. */
@Composable
private fun ColumnScope.Today(lists: DiscoverLists, cricket: Cricket, now: Long, tap: (Story) -> Unit, hold: (Story) -> Unit) {
    val india = lists.india.items.firstOrNull()
    val ai = lists.ai.items.firstOrNull()
    val games = lists.games.items.take(2)

    val match = cricket.main
    val wide = isWide()
    val top: @Composable ColumnScope.(Modifier) -> Unit = { hero ->
    if (india == null) {
        Box(hero.background(Brand.deep, RoundedCornerShape(30.dp)).padding(18.dp), contentAlignment = Alignment.Center) {
            Text("No India news yet. Connect to your PC.", style = Body, color = Color(0xFFF7F5FF), textAlign = TextAlign.Center)
        }
    } else {
        Column(hero.pressable(onHold = { hold(india) }) { tap(india) }
            .background(Brand.deep, RoundedCornerShape(30.dp)).border(1.dp, Color(0xFF3A2C78), RoundedCornerShape(30.dp))
            .padding(18.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.background(Brand.crimson, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 4.dp)) {
                Text("Top in India", style = Body, fontSize = fixed(13), fontWeight = FontWeight.SemiBold, color = Color.White)
            }
            // The whole headline is shown; longer ones are set a little smaller.
            val size = when { india.title.length <= 80 -> 20; india.title.length <= 120 -> 17; else -> 15 }
            Text(india.title, style = Body.copy(lineHeight = fixed(size + 8)), fontSize = fixed(size), fontWeight = FontWeight.SemiBold, color = Color(0xFFF7F5FF))
            Text("${india.source}, ${Ago.short(india.time, now)}", style = Body, fontSize = fixed(13),
                color = Color(0xFFC6BCEB), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }

    }
    val news: @Composable ColumnScope.() -> Unit = {
    if (ai != null) {
        Column(Modifier.fillMaxWidth().pressable(onHold = { hold(ai) }) { tap(ai) }
            .background(Brush.linearGradient(listOf(Brand.primary, Color(0xFF8B2FA8))), RoundedCornerShape(26.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text("New in AI · ${ai.source}", style = Body, fontSize = fixed(12), color = Color.White,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(ai.title, style = Body.copy(lineHeight = fixed(19)), fontSize = fixed(14), fontWeight = FontWeight.SemiBold, color = Color.White)
        }
    }

    }
    val free: @Composable ColumnScope.() -> Unit = {
    if (games.isNotEmpty()) {
        // One card and a plain heading, so it is clear what these are.
        Column(Modifier.fillMaxWidth().background(Brand.mintTile, RoundedCornerShape(26.dp)).padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text("Free games right now", style = Body, fontSize = fixed(15), fontWeight = FontWeight.SemiBold, color = Brand.ink, maxLines = 1)
            Text("Tap one to open it on your PC", style = Body, fontSize = fixed(12), color = Brand.ink, maxLines = 1)
            games.forEach { game ->
                Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(1.dp).background(Brand.ink.copy(alpha = .15f)))
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).pressable(onHold = { hold(game) }) { tap(game) }.padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(game.title, style = Body, fontSize = fixed(15), fontWeight = FontWeight.SemiBold, color = Brand.ink,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(listOf(game.source, Ago.ends(game.ends, now)).filter(String::isNotEmpty).joinToString(", "), style = Body,
                            fontSize = fixed(12), color = Brand.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text("FREE", Modifier.background(Brand.green, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
                        style = Body, fontSize = fixed(12), fontWeight = FontWeight.SemiBold, color = Color.White)
                }
            }
        }
    }
    }
    // Sideways: the score (or the top story) on the left, the rest on the right, without scrolling on a J6.
    if (wide) Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val side = Modifier.weight(1f).fillMaxHeight()
        val gap = Arrangement.spacedBy(10.dp)
        Column(side.verticalScroll(rememberScrollState()), verticalArrangement = gap) {
            if (match != null) {
                ScoreCard(cricket, match, now)
                free()
            } else top(Modifier.fillMaxWidth().heightIn(min = 250.dp))
        }
        Column(side.verticalScroll(rememberScrollState()), verticalArrangement = gap) {
            if (match != null) top(Modifier.fillMaxWidth().heightIn(min = 220.dp))
            news()
            if (match == null) free()
        }
    } else {
        top(if (match == null) Modifier.fillMaxWidth().weight(1f) else Modifier.fillMaxWidth().heightIn(min = 132.dp))
        news()
        free()
    }
}

@Composable
private fun Chip(name: String, on: Boolean, onTap: () -> Unit) {
    val colors = LocalPalette.current
    Box(Modifier.height(48.dp).pressable(onTap = onTap).background(if (on) Brand.primary else colors.card, CircleShape)
        .border(1.dp, colors.line, CircleShape).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
        Text(name, style = Body, fontSize = fixed(14), fontWeight = FontWeight.SemiBold, color = if (on) Color.White else colors.ink)
    }
}

@Composable
private fun ColumnScope.Stories(items: List<Story>, detail: (Story) -> String, value: (Story) -> String,
    tap: (Story) -> Unit, hold: (Story) -> Unit) {
    val colors = LocalPalette.current
    val shape = RoundedCornerShape(26.dp)
    Box(Modifier.weight(1f).fillMaxWidth().background(colors.card, shape).border(1.dp, colors.line, shape).clip(shape)) {
        if (items.isEmpty()) {
            Text("Nothing here yet. Connect to your PC.", Modifier.align(Alignment.Center).padding(20.dp),
                style = Body, color = colors.soft, textAlign = TextAlign.Center)
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
            itemsIndexed(items, key = { _, story -> story.id }) { index, story ->
                Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).pressable(onHold = { hold(story) }) { tap(story) }
                    .padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(40.dp).background(TILE_COLORS[index % 5], RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                        Text("${index + 1}", style = Title, fontSize = fixed(16), color = Brand.ink)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(story.title, style = Body.copy(lineHeight = 19.sp), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.ink)
                        Text(detail(story), style = Body, fontSize = 12.sp, color = colors.soft,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (value(story).isNotEmpty()) {
                        Text(value(story), style = Body, fontSize = fixed(13), color = colors.ink)
                    }
                }
                HorizontalDivider(color = colors.line)
            }
        }
    }
}
