package com.orbit.app

import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

private val pages = listOf("code" to "Code", "web" to "Web", "games" to "Games", "pc" to "PC")

internal class Tint(val back: Color, val icon: Color, val edge: Color)

private val tints = mapOf(
    "c" to Tint(Color(0xFFA9E9F2), Color(0xFF007B8A), Color(0xFF4FB0BD)),
    "v" to Tint(Color(0xFFCDC3FF), Color(0xFF5B3DF5), Color(0xFF8B7BFF)),
    "m" to Tint(Color(0xFFA5F0D3), Color(0xFF007A4D), Color(0xFF4FB38C)),
    "a" to Tint(Color(0xFFFBDDB3), Color(0xFFA65200), Color(0xFFD09A55)),
    "p" to Tint(Color(0xFFF8C3DA), Color(0xFFC82352), Color(0xFFDD6D92)),
)

internal fun tint(color: String) = tints[color] ?: tints.getValue("v")

@Composable
private fun Chip(text: String, selected: Boolean, modifier: Modifier, onTap: () -> Unit) {
    val colors = LocalPalette.current
    Box(modifier.height(44.dp).pressable(onTap = onTap).background(if (selected) Brand.primary else Color.Transparent, CircleShape),
        contentAlignment = Alignment.Center) {
        Text(text, style = Body, fontSize = fixed(14), fontWeight = FontWeight.SemiBold,
            color = if (selected) Color.White else colors.soft, maxLines = 1)
    }
}

@Composable
private fun Tabs(names: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    val colors = LocalPalette.current
    Row(Modifier.fillMaxWidth().background(colors.cont, CircleShape).border(1.dp, colors.line, CircleShape).padding(3.dp)) {
        names.forEach { (id, label) -> Chip(label, id == selected, Modifier.weight(1f)) { onSelect(id) } }
    }
}

@Composable
fun DeckScreen(link: Link, onAdd: (String) -> Unit, onEdit: (String) -> Unit, page: String, onPage: (String) -> Unit) {
    val colors = LocalPalette.current
    val deck by link.deck.collectAsStateWithLifecycle()
    val state by link.state.collectAsStateWithLifecycle()
    val notice by link.notice.collectAsStateWithLifecycle()
    val connected = state.status == Status.CONNECTED
    val undoUntil by link.undoUntil.collectAsStateWithLifecycle()
    LaunchedEffect(undoUntil) {
        if (undoUntil > 0) {
            delay((undoUntil - SystemClock.elapsedRealtime()).coerceAtLeast(0))
            link.undoUntil.value = 0
        }
    }
    val keys = deck.page(page)
    val art by link.art.collectAsStateWithLifecycle()
    val macro = keys.firstOrNull { it.kind == "macro" }
    val tiles = keys.filter { it.id != macro?.id }
    val reorder = remember(page) { Reorder() }

    val head: @Composable ColumnScope.() -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Stream Deck", style = Title, fontSize = fixed(24), color = colors.ink, maxLines = 1)
                Text(notice.ifEmpty {
                    if (!connected) "PC not connected" else if (deck.locked) "PC is locked" else "Hold to edit or move"
                }, fontFamily = Poppins, fontSize = 12.sp, color = colors.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.height(48.dp).pressable { onAdd(page) }.background(colors.card, CircleShape)
                .border(1.dp, colors.line, CircleShape).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                Text("+  Add", style = Body, fontSize = fixed(14), fontWeight = FontWeight.SemiBold, color = colors.ink)
            }
        }
        Tabs(pages, page, onPage)
        if (macro != null) MacroCard(macro, onTap = { link.pressKey(macro) }, onEdit = { onEdit(macro.id) })

    }
    val grid: @Composable ColumnScope.() -> Unit = {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (deck.loaded && deck.keys.isEmpty()) Text("No keys yet. On your PC, open Puffy, then Deck keys, then Set up starter keys.",
                Modifier.align(Alignment.Center), style = Body, color = colors.soft, textAlign = TextAlign.Center)
            else BoxWithConstraints(Modifier.fillMaxSize()) {
                // Three rows fill the space; more keys scroll.
                val row = ((maxHeight - 20.dp) / 3).coerceIn(84.dp, 110.dp)
                LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(tiles, key = { it.id }) { key ->
                        KeyTile(key, art[key.art], Modifier.lifted(reorder, key.id).height(row), onTap = { link.pressKey(key) },
                            drag = Modifier.draggedToMove(reorder, key.id, tiles.map { it.id }, onStill = { onEdit(key.id) },
                                onDrop = { link.move(key.id, it) }))
                    }
                    item(key = "add") { AddTile(Modifier.height(row)) { onAdd(page) } }
                }
            }
        }
    }
    val undo: @Composable ColumnScope.() -> Unit = {
        if (deck.canUndo && connected && undoUntil > SystemClock.elapsedRealtime()) Row(Modifier.fillMaxWidth().background(Brand.deep, CircleShape).padding(start = 16.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("Key removed", Modifier.weight(1f), style = Body, fontSize = 14.sp, color = Color.White)
            TextButton(onClick = { link.edit("undo") }, Modifier.height(48.dp)) { Text("Undo", color = Brand.mint, style = Body, fontWeight = FontWeight.SemiBold) }
        }
    }

    if (isWide()) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(0.8f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            head()
            Controls(link, deck)
        }
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            grid()
            undo()
        }
    } else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        head()
        grid()
        undo()
        Controls(link, deck)
    }
}

@Composable
private fun MacroCard(key: DeckKey, onTap: () -> Unit, onEdit: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(68.dp).pressable(onHold = onEdit, onTap = onTap)
        .background(Brush.horizontalGradient(.25f to Brand.primary, 1f to Brand.crimson), RoundedCornerShape(24.dp))
        .padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).background(Color(0x59170F35), RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
            Icon(Icons.of(key.icon), Color.White, Modifier.size(24.dp))
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(key.name, style = Body, fontSize = fixed(16), fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(key.sub, fontFamily = Poppins, fontSize = fixed(12), lineHeight = fixed(15), color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.size(48.dp).pressable("Edit ${key.name}", onTap = onEdit).background(Color(0x59170F35), CircleShape),
            contentAlignment = Alignment.Center) { Icon(Icons.PENCIL, Color.White, Modifier.size(22.dp)) }
    }
}

@Composable
private fun KeyTile(key: DeckKey, logo: ImageBitmap?, modifier: Modifier, onTap: () -> Unit, drag: Modifier = Modifier) {
    val t = tint(key.color)
    Column(modifier.fillMaxWidth().pressable(onTap = onTap).then(drag)
        .drawBehind { drawRoundRect(t.edge, Offset(0f, 4.dp.toPx()), Size(size.width, size.height - 4.dp.toPx()), CornerRadius(22.dp.toPx())) }
        .padding(bottom = 4.dp).background(t.back, RoundedCornerShape(22.dp)).border(1.dp, t.edge, RoundedCornerShape(22.dp)),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        if (logo != null) Image(logo, null, Modifier.size(42.dp).background(Color.White, RoundedCornerShape(13.dp)).padding(3.dp)
            .clip(RoundedCornerShape(10.dp)))
        else Box(Modifier.size(42.dp).background(t.icon, RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
            Icon(Icons.of(key.icon), Color.White, Modifier.size(24.dp))
        }
        Spacer(Modifier.height(5.dp))
        Text(key.name, Modifier.padding(horizontal = 4.dp), style = Body, fontSize = fixed(13), fontWeight = FontWeight.SemiBold,
            color = Brand.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun AddTile(modifier: Modifier, onTap: () -> Unit) {
    val colors = LocalPalette.current
    Column(modifier.fillMaxWidth().pressable(onTap = onTap).drawBehind {
        val inset = 1.dp.toPx() // keeps the whole stroke inside the tile
        drawRoundRect(Color(0xFF8B7BFF), Offset(inset, inset), Size(size.width - 2 * inset, size.height - 2 * inset),
            cornerRadius = CornerRadius(22.dp.toPx()), style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))))
    }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(42.dp).background(colors.cont, RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
            Icon(Icons.PLUS, colors.ink, Modifier.size(24.dp))
        }
        Spacer(Modifier.height(5.dp))
        Text("Add key", style = Body, fontSize = fixed(13), fontWeight = FontWeight.SemiBold, color = colors.ink)
    }
}

@Composable
private fun Controls(link: Link, deck: Deck) {
    val asked by link.power.collectAsStateWithLifecycle()
    var left by remember { mutableIntStateOf(0) }
    LaunchedEffect(asked) {
        val power = asked ?: return@LaunchedEffect
        if (power.token.isNotEmpty()) {
            delay(10_000) // the PC's confirmation runs out after ten seconds
            link.power.value = null
        } else while (true) {
            left = ((power.until - SystemClock.elapsedRealtime() + 999) / 1000).toInt()
            if (left <= 0) { link.power.value = null; break }
            delay(250)
        }
    }
    Column(Modifier.fillMaxWidth().height(100.dp).background(Brand.deep, RoundedCornerShape(24.dp))
        .border(1.dp, Color(0xFF3A2C78), RoundedCornerShape(24.dp)).padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.SpaceBetween) {
        val power = asked
        if (power == null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Quick controls", style = Body, fontSize = fixed(13), fontWeight = FontWeight.SemiBold, color = Color.White)
                Text(if (!deck.loaded) "" else if (deck.muted) "Muted" else "Volume ${deck.volume}%", fontFamily = Poppins, fontSize = fixed(12), color = Brand.mint)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Control("Vol -", Icons.VOL_DOWN, Color(0xFFA99CFF)) { link.control("volDown") }
                Control("Mute", Icons.MUTE, Color(0xFFFF85A6)) { link.control("mute") }
                Control("Vol +", Icons.VOL_UP, Color(0xFFA99CFF)) { link.control("volUp") }
                Control("Play", Icons.PLAY, Color(0xFF5CE6E6)) { link.control("playPause") }
            }
        } else {
            val tabs = power.kind == "closetabs"
            val verb = if (tabs) "Close all" else if (power.kind == "restart") "Restart" else "Shut down"
            Text(if (tabs) "Close every window on your PC?" else if (power.token.isNotEmpty()) "$verb your PC now?" else "${if (power.kind == "restart") "Restarting" else "Shutting down"} in $left s",
                style = Body, fontSize = fixed(15), fontWeight = FontWeight.SemiBold, color = Color.White)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Wide("Cancel", Color(0xFF2C2060)) { link.cancelPower() }
                if (power.token.isNotEmpty()) Wide(verb, Brand.crimson) { link.confirmPower() }
            }
        }
    }
}

@Composable
private fun RowScope.Control(label: String, icon: String, color: Color, onTap: () -> Unit) {
    Column(Modifier.weight(1f).height(54.dp).pressable(onTap = onTap).background(Color(0xFF2C2060), RoundedCornerShape(16.dp)),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(icon, color, Modifier.size(20.dp))
        Text(label, style = Body, fontSize = fixed(12), fontWeight = FontWeight.SemiBold, color = Color.White)
    }
}

@Composable
private fun RowScope.Wide(label: String, color: Color, onTap: () -> Unit) {
    Box(Modifier.weight(1f).height(48.dp).pressable(onTap = onTap).background(color, CircleShape), contentAlignment = Alignment.Center) {
        Text(label, style = Body, fontWeight = FontWeight.SemiBold, color = Color.White)
    }
}

@Composable
private fun BackRow(title: String, onBack: () -> Unit) {
    val colors = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onBack, Modifier.heightIn(min = 48.dp)) { Text("Back", style = Body, color = colors.ink) }
        Text(title, Modifier.weight(1f), style = Title, fontSize = 20.sp, color = colors.ink, textAlign = TextAlign.Center)
        Spacer(Modifier.width(64.dp))
    }
}

@Composable
fun AddScreen(link: Link, page: String, onBack: () -> Unit) {
    val colors = LocalPalette.current
    val items by link.catalog.collectAsStateWithLifecycle()
    var kind by remember { mutableStateOf("app") }
    var search by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { link.loadCatalog() }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BackRow("Add to ${pages.first { it.first == page }.second}", onBack)
        Tabs(listOf("app" to "Apps", "game" to "Games", "folder" to "Folders", "web" to "Website"), kind) { kind = it }
        if (kind == "web") {
            Text("Websites are chosen on your PC, from your Chrome bookmarks or by typing the address. Your bookmarks are never sent here.",
                style = Body, color = colors.soft)
            Button(onClick = { link.requestAdd(page, null); onBack() }, Modifier.fillMaxWidth().height(52.dp)) { Text("Choose on my PC") }
        } else {
            OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), label = { Text("Search") }, singleLine = true)
            val shown = items?.filter { it.kind == kind && it.name.contains(search, ignoreCase = true) }
            if (shown == null) Text("Asking your PC…", style = Body, color = colors.soft)
            else if (shown.isEmpty()) Text("Nothing found.", style = Body, color = colors.soft)
            else LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(shown, key = { it.cid }) { item ->
                    Box(Modifier.fillMaxWidth().height(52.dp).pressable { link.requestAdd(page, item); onBack() }
                        .background(colors.card, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
                        Text(item.name, style = Body, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
fun EditScreen(link: Link, keyId: String, onBack: () -> Unit) {
    val colors = LocalPalette.current
    val deck by link.deck.collectAsStateWithLifecycle()
    val notice by link.notice.collectAsStateWithLifecycle()
    val key = deck.keys.firstOrNull { it.id == keyId }
    if (key == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    var name by remember(keyId) { mutableStateOf(key.name) }
    val art by link.art.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            val png = withContext(Dispatchers.IO) { Logo.fromPhone(context, uri) }
            if (png == null) link.say("That picture could not be used.") else link.setArt(keyId, png)
        }
    }
    val place = deck.page(key.page).indexOfFirst { it.id == keyId }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BackRow("Edit key", onBack)
        Box(Modifier.align(Alignment.CenterHorizontally).width(110.dp)) { KeyTile(key, art[key.art], Modifier.height(100.dp), onTap = {}) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { pick.launch("image/*") }, Modifier.weight(1f).height(48.dp)) { Text("Logo from phone") }
            OutlinedButton(onClick = { link.setArt(keyId, null) }, Modifier.weight(1f).height(48.dp)) { Text("Normal logo") }
        }
        OutlinedTextField(name, { name = it.take(24) }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true)
        Button(onClick = { link.edit("rename", keyId, "name" to name) }, enabled = name.isNotBlank() && name != key.name,
            modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Save name") }
        Text("Colour", style = Body, color = colors.soft)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            tints.forEach { (code, t) ->
                Box(Modifier.size(52.dp).pressable("Colour $code") { link.edit("recolor", keyId, "color" to code) }.background(t.back, CircleShape)
                    .border(if (key.color == code) 4.dp else 1.dp, if (key.color == code) colors.ink else t.edge, CircleShape))
            }
        }
        Text("Position", style = Body, color = colors.soft)
        (0 until deck.page(key.page).size).chunked(5).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { i ->
                    Box(Modifier.weight(1f).height(48.dp).pressable("Position ${i + 1}") { link.edit("move", keyId, "index" to i) }
                        .background(if (i == place) Brand.primary else colors.card, CircleShape).border(1.dp, colors.line, CircleShape),
                        contentAlignment = Alignment.Center) {
                        Text("${i + 1}", style = Body, fontWeight = FontWeight.SemiBold, color = if (i == place) Color.White else colors.ink)
                    }
                }
                repeat(5 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        if (key.kind == "macro") Steps(link, deck, key)
        if (notice.isNotEmpty()) Text(notice, style = Body, color = colors.soft)
        Button(onClick = { link.edit("remove", keyId); onBack() }, Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Brand.crimson, contentColor = Color.White)) { Text("Remove key") }
    }
}

/** What a shortcut opens. Changes are sent together and need Allow on the PC. */
@Composable
private fun Steps(link: Link, deck: Deck, key: DeckKey) {
    val colors = LocalPalette.current
    var steps by remember(key.id, key.steps) { mutableStateOf(key.steps) }
    var adding by remember { mutableStateOf(false) }
    fun label(step: MacroStep) = when {
        step.volume >= 0 -> "Set volume to ${step.volume}%"
        step.top.isNotEmpty() -> "Most played game"
        else -> deck.keys.firstOrNull { it.id == step.keyId }?.name ?: "(removed key)"
    }
    Text("One tap does these, in order", style = Body, color = colors.soft)
    steps.forEachIndexed { i, step ->
        Row(Modifier.fillMaxWidth().background(colors.card, RoundedCornerShape(16.dp)).padding(start = 14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("${i + 1}. ${label(step)}", Modifier.weight(1f), style = Body, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            TextButton(onClick = { steps = steps.filterIndexed { at, _ -> at != i } }, Modifier.height(48.dp)) { Text("Remove") }
        }
    }
    OutlinedButton(onClick = { adding = true }, Modifier.fillMaxWidth().height(48.dp), enabled = steps.size < 8) { Text("Add a step") }
    Button(onClick = { link.setSteps(key.id, steps) }, Modifier.fillMaxWidth().height(48.dp),
        enabled = steps.isNotEmpty() && steps != key.steps) { Text("Save steps (Allow on PC)") }

    if (adding) {
        val choices = buildList {
            add("Most played game" to MacroStep(top = "games"))
            add("Set volume to 40%" to MacroStep(volume = 40))
            deck.keys.filter { it.kind !in listOf("macro", "shutdown", "restart", "closetabs") }
                .forEach { add("${it.name}  (${pages.first { p -> p.first == it.page }.second})" to MacroStep(keyId = it.id)) }
        }
        AlertDialog(onDismissRequest = { adding = false }, title = { Text("Add a step", style = Title, fontSize = 18.sp) },
            confirmButton = { TextButton(onClick = { adding = false }) { Text("Close") } },
            text = {
                LazyColumn(Modifier.heightIn(max = if (isWide()) 190.dp else 360.dp)) {
                    items(choices) { (name, step) ->
                        Box(Modifier.fillMaxWidth().height(48.dp).pressable { steps = steps + step; adding = false },
                            contentAlignment = Alignment.CenterStart) { Text(name, style = Body, maxLines = 1) }
                    }
                }
            })
    }
}
