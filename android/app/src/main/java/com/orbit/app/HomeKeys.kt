package com.orbit.app

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private const val MOST = 6
private val starters = listOf("VS Code", "Chrome", "Steam")

/** The quick keys on Home: Deck keys picked on this phone. Only their IDs are stored. */
@Composable
fun HomeKeys(link: Link) {
    val colors = LocalPalette.current
    val deck by link.deck.collectAsStateWithLifecycle()
    val art by link.art.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("home", Context.MODE_PRIVATE) }
    var saved by remember { mutableStateOf(prefs.getString("keys", null)?.split(',')?.filter { it.isNotEmpty() }) }
    var editing by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    if (!deck.loaded) return

    val ids = saved ?: starters.mapNotNull { name -> deck.keys.firstOrNull { it.name == name }?.id }
    val shown = ids.mapNotNull { id -> deck.keys.firstOrNull { it.id == id } }
    fun save(keys: List<DeckKey>) {
        saved = keys.map { it.id }
        prefs.edit().putString("keys", keys.joinToString(",") { it.id }).apply()
    }

    // Hold a key and drag it to move it; hold without moving to remove or add.
    if (editing) Box(Modifier.fillMaxWidth().height(32.dp).pressable { editing = false }, contentAlignment = Alignment.CenterEnd) {
        Text("Done", style = Body, fontSize = fixed(13), fontWeight = FontWeight.SemiBold, color = colors.soft)
    }
    val slots: List<DeckKey?> = if (shown.size < MOST && (editing || shown.isEmpty())) shown + listOf(null) else shown
    val reorder = remember { Reorder() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        slots.chunked(3).forEach { row ->
            // The row with the lifted key draws above the other row.
            Row(Modifier.zIndex(if (row.any { it?.id == reorder.dragging }) 1f else 0f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { key ->
                    if (key == null) Slot("Add", null, Icons.PLUS, colors.cont, colors.ink, false, onRemove = {}) { adding = true }
                    else key(key.id) {
                        Slot(key.name, art[key.art], Icons.of(key.icon), tint(key.color).back, Brand.ink, editing,
                            onRemove = { save(shown - key) }, outside = Modifier.lifted(reorder, key.id),
                            drag = Modifier.draggedToMove(reorder, key.id, shown.map { it.id }, onStill = { editing = true }, onDrop = { target ->
                                val order = (shown - key).toMutableList()
                                order.add(shown.indexOfFirst { it.id == target }.coerceIn(0, order.size), key)
                                save(order)
                            })) { if (!editing) link.pressKey(key) }
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }

    if (adding) {
        // Shut down and restart need their confirmation, which lives on the Deck.
        val choices = deck.keys.filter { it.id !in ids && it.kind != "shutdown" && it.kind != "restart" && it.kind != "closetabs" }
        AlertDialog(onDismissRequest = { adding = false }, title = { Text("Add to Home", style = Title, fontSize = 18.sp) },
            confirmButton = { TextButton(onClick = { adding = false }) { Text("Close") } },
            text = {
                LazyColumn(Modifier.heightIn(max = if (isWide()) 190.dp else 360.dp)) {
                    items(choices, key = { it.id }) { key ->
                        Row(Modifier.fillMaxWidth().height(52.dp).pressable { save(shown + key); adding = false },
                            verticalAlignment = Alignment.CenterVertically) {
                            val logo = art[key.art]
                            if (logo != null) LogoImage(logo) else Box(Modifier.size(32.dp).background(tint(key.color).icon, RoundedCornerShape(10.dp)),
                                contentAlignment = Alignment.Center) { Icon(Icons.of(key.icon), Color.White, Modifier.size(20.dp)) }
                            Text(key.name, Modifier.padding(start = 12.dp), style = Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            })
    }
}

@Composable
private fun LogoImage(logo: ImageBitmap) {
    Image(logo, null, Modifier.size(32.dp).background(Color.White, RoundedCornerShape(10.dp)).padding(3.dp).clip(RoundedCornerShape(8.dp)))
}

@Composable
private fun RowScope.Slot(label: String, logo: ImageBitmap?, icon: String, back: Color, ink: Color, removing: Boolean,
                          onRemove: () -> Unit, outside: Modifier = Modifier, drag: Modifier = Modifier, onTap: () -> Unit) {
    Box(Modifier.weight(1f).then(outside).height(48.dp).pressable(onTap = onTap).then(drag).background(back, RoundedCornerShape(24.dp))) {
        Row(Modifier.fillMaxSize().padding(horizontal = 3.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            if (logo != null) Image(logo, null, Modifier.size(20.dp).background(Color.White, RoundedCornerShape(6.dp)).padding(1.dp).clip(RoundedCornerShape(5.dp)))
            else Icon(icon, ink, Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text(label, style = Body, fontSize = fixed(12), fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (removing) Box(Modifier.align(Alignment.TopEnd).size(34.dp).pressable("Remove $label", onTap = onRemove), contentAlignment = Alignment.Center) {
            Box(Modifier.size(22.dp).background(Brand.crimson, RoundedCornerShape(11.dp)).border(1.dp, Color.White, RoundedCornerShape(11.dp)),
                contentAlignment = Alignment.Center) { Text("×", color = Color.White, fontSize = fixed(14), fontWeight = FontWeight.SemiBold) }
        }
    }
}
