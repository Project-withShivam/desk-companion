package com.orbit.app

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Pale = Color(0xFFF7F5FF)
private val Dim = Color(0xFFC6BCEB)
private val Well = Color(0xFF2C2060)
private val Cyan = Color(0xFF5CE6E6)
private val Rose = Color(0xFFFF8CA8)

private fun clock(at: Long) = SimpleDateFormat("h:mm a", Locale.ENGLISH).format(Date(at * 1000)).lowercase()

private fun what(card: CcCard) = when (card.kind) {
    "command" -> "Claude wants to run a command"
    "edit" -> "Claude wants to change a file"
    "question" -> "Claude has a question"
    "plan" -> "Claude has a plan"
    else -> "Claude wants to use ${card.tool}"
}

@Composable
fun ClaudeScreen(link: Link, idle: Boolean, open: String, onSession: (String) -> Unit) {
    val board by link.board.collectAsStateWithLifecycle()
    val cards by link.cards.collectAsStateWithLifecycle()
    var aside by remember { mutableStateOf(setOf<String>()) }
    val card = cards.values.filter { it.id !in aside }.minByOrNull { it.deadline }
    val session = board.sessions.firstOrNull { it.id == open }
    LaunchedEffect(open) { link.watch(open) }

    when {
        card != null -> {
            BackHandler { aside = aside + card.id }
            key(card.id) { CardView(link, card, board.pinSet, onAside = { aside = aside + card.id }) }
        }
        session != null -> {
            BackHandler { onSession("") }
            SessionPage(link, session, idle, onBack = { onSession("") },
                waiting = cards.values.firstOrNull { it.session == session.id }, onWaiting = { aside = aside - it })
        }
        else -> Sessions(link, board, cards.values.toList(), onSession, onCard = { aside = aside - it })
    }
}

@Composable
private fun Sessions(link: Link, board: CcBoard, waiting: List<CcCard>, onSession: (String) -> Unit, onCard: (String) -> Unit) {
    val colors = LocalPalette.current
    val state by link.state.collectAsStateWithLifecycle()
    val notice by link.notice.collectAsStateWithLifecycle()
    var choosing by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                FitText("Claude Code", Title, 24.sp, colors.ink, Modifier.fillMaxWidth())
                Text(notice.ifEmpty {
                    if (state.status != Status.CONNECTED) "PC not connected"
                    else "${board.sessions.size} session${if (board.sessions.size == 1) "" else "s"} on your PC"
                }, style = Body, fontSize = fixed(12), color = colors.soft)
            }
            Pill("+  New", colors.card, colors.ink) { choosing = true }
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(waiting) { card ->
                Column(Modifier.fillMaxWidth().background(Brand.deep, RoundedCornerShape(24.dp))
                    .pressable { onCard(card.id) }.padding(16.dp)) {
                    Text(card.project, style = Title, fontSize = 20.sp, color = Pale)
                    Text(what(card) + ". Tap to see it.", style = Body, fontSize = 13.sp, color = Brand.amberBadge)
                }
            }
            if (board.sessions.isEmpty()) item {
                Panel { Text("No Claude Code sessions yet. After you press Install hooks on your PC, a session shows here when you give it a request.",
                    Modifier.padding(6.dp), style = Body, fontSize = 13.sp, color = colors.soft) }
            }
            items(board.sessions, key = { it.id }) { session ->
                val tile = when (session.state) {
                    "working" -> Brand.cyanTile
                    "done" -> Brand.mintTile
                    "needs", "pc" -> Color(0xFFFBDDB3)
                    "error" -> Color(0xFFF8C3DA)
                    else -> Brand.violetTile
                }
                Column(Modifier.fillMaxWidth().background(tile, RoundedCornerShape(22.dp)).pressable { onSession(session.id) }
                    .padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row {
                        Text(session.project, Modifier.weight(1f), style = Body, fontWeight = FontWeight.SemiBold, color = Brand.ink)
                        Text(clock(session.since), style = Body, fontSize = 12.sp, color = Brand.ink)
                    }
                    Text(Claude.state(session.state), style = Body, fontSize = 13.sp, color = Brand.ink)
                    if (session.request.isNotEmpty()) Text(session.request, style = Body, fontSize = 12.sp, color = Brand.ink, maxLines = 2)
                }
            }
            if (board.recent.isNotEmpty()) item {
                Panel {
                    Text("Recent", style = Body, fontWeight = FontWeight.SemiBold, color = colors.ink)
                    board.recent.take(8).forEach {
                        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(clock(it.at), style = Body, fontSize = 12.sp, color = colors.soft)
                            Text("${it.project} ${it.text}", style = Body, fontSize = 12.sp, color = colors.ink)
                        }
                    }
                }
            }
        }
    }
    if (choosing) AlertDialog(
        onDismissRequest = { choosing = false },
        title = { Text("Start Claude Code in") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (board.folders.isEmpty()) Text("Add folders on your PC first: Puffy, \"Claude folders…\".")
                board.folders.forEach { folder ->
                    Column(Modifier.fillMaxWidth().pressable { choosing = false; link.newSession(folder) }.padding(vertical = 10.dp)) {
                        Text(folder.name, fontWeight = FontWeight.SemiBold, color = Brand.primary)
                        Text(folder.path, fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = { choosing = false }) { Text("Cancel") } })
}

@Composable
private fun SessionPage(link: Link, session: CcSession, idle: Boolean, onBack: () -> Unit, waiting: CcCard?, onWaiting: (String) -> Unit) {
    val colors = LocalPalette.current
    val feed by link.feed.collectAsStateWithLifecycle()
    val full by link.fullText.collectAsStateWithLifecycle()
    var reading by remember { mutableStateOf<String?>(null) }
    val list = rememberLazyListState()
    val read = { title: String, item: Long -> reading = title; link.loadFull(session.id, item) }
    // Follows the newest line, until the reader scrolls up.
    var follow by remember { mutableStateOf(true) }
    LaunchedEffect(list.isScrollInProgress) { if (!list.isScrollInProgress) follow = !list.canScrollForward }
    LaunchedEffect(feed.items.lastOrNull()?.let { it.n to it.text.length }, session.state) {
        delay(50) // lets the new lines be laid out first
        val last = list.layoutInfo.totalItemsCount - 1
        if (follow && last >= 0) list.scrollToItem(last, 100_000)
    }
    val head: @Composable ColumnScope.() -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill("Back", colors.card, colors.ink, onBack)
            Column(Modifier.weight(1f)) {
                FitText(session.project, Title, 20.sp, colors.ink, Modifier.fillMaxWidth())
                Text("${Claude.state(session.state)} since ${clock(session.since)}", style = Body, fontSize = fixed(12), color = colors.soft)
            }
        }
        if (waiting != null) Pill("${what(waiting)}: open", Brand.amberBadge, Brand.ink) { onWaiting(waiting.id) }
        if (session.request.isNotEmpty()) Panel {
            Text("Your last request", style = Body, fontSize = 11.sp, color = colors.soft)
            Text(session.request, style = Body, fontSize = 13.sp, color = colors.ink, maxLines = 3)
        }
    }
    val lines: @Composable (Modifier) -> Unit = { modifier ->
        LazyColumn(modifier.alpha(if (idle) 0.45f else 1f), state = list, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(feed.items, key = { it.n }) { item -> Entry(item) { read(item.title, item.n) } }
            if (session.state == "done") item {
                Column(Modifier.fillMaxWidth().background(Brand.mintTile, RoundedCornerShape(22.dp))
                    .pressable { read("Claude's summary", 0) }.padding(16.dp)) {
                    Text("Finished", style = Title, fontSize = 18.sp, color = Brand.ink)
                    Text(session.final.ifEmpty { "Claude gave no final message." }, style = Body, fontSize = 13.sp, color = Brand.ink)
                    if (session.finalCut) Text("Tap to read all of it.", style = Body, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Brand.ink)
                }
            }
        }
    }
    if (isWide()) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(0.6f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) { head() }
        lines(Modifier.weight(1f).fillMaxHeight())
    } else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        head()
        lines(Modifier.weight(1f))
    }
    reading?.let { title ->
        AlertDialog(
            onDismissRequest = { reading = null; link.fullText.value = null },
            title = { Text(title) },
            text = { Text(full ?: "Asking your PC…", Modifier.heightIn(max = if (isWide()) 190.dp else 420.dp).verticalScroll(rememberScrollState()), fontSize = 13.sp) },
            confirmButton = { TextButton(onClick = { reading = null; link.fullText.value = null }) { Text("Close") } })
    }
}

@Composable
private fun Entry(item: CcItem, onTap: () -> Unit) {
    val colors = LocalPalette.current
    val mine = item.kind == "you"
    val dark = item.kind == "command" || item.kind == "result"
    val back = if (mine) colors.cont else if (dark) Brand.deep else colors.card
    val ink = if (dark) Pale else colors.ink
    Column(Modifier.fillMaxWidth().background(back, RoundedCornerShape(18.dp))
        .border(1.dp, colors.line, RoundedCornerShape(18.dp)).pressable(onTap = onTap).padding(horizontal = 14.dp, vertical = 9.dp)) {
        Text("${item.title}  ·  ${clock(item.at)}", style = Body, fontSize = 11.sp,
            color = if (item.kind == "error") Brand.crimson else if (dark) Cyan else colors.soft)
        Text(item.text, style = Body, fontSize = 13.sp, lineHeight = 18.sp, color = ink)
        if (item.cut) Text("Tap for all of it", style = Body, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
            color = if (dark) Cyan else Brand.primary)
    }
}

@Composable
private fun CardView(link: Link, card: CcCard, pinSet: Boolean, onAside: () -> Unit) {
    val notice by link.notice.collectAsStateWithLifecycle()
    var left by remember { mutableLongStateOf(0L) }
    LaunchedEffect(card.deadline) {
        while (true) {
            left = ((card.deadline - SystemClock.elapsedRealtime()) / 1000).coerceAtLeast(0)
            delay(500)
        }
    }
    // Per question: chosen labels, and the reader's own words.
    var chosen by remember { mutableStateOf(mapOf<Int, Set<String>>()) }
    var typed by remember { mutableStateOf(mapOf<Int, String>()) }
    var noting by remember { mutableStateOf<String?>(null) }
    var pinFor by remember { mutableStateOf<Pair<String, Map<String, String>>?>(null) }

    val answers = card.questions.indices.associate { i ->
        val own = typed[i].orEmpty().trim()
        val picked = card.questions[i].options.map { it.label }.filter { it in chosen[i].orEmpty() }
        card.questions[i].text to (if (card.questions[i].multi) (picked + own).filter(String::isNotEmpty).joinToString(", ") else own.ifEmpty { picked.joinToString() })
    }
    fun yes(choice: String, given: Map<String, String> = emptyMap()) {
        if (pinSet) pinFor = choice to given else link.answer(card.id, choice, answers = given)
    }

    val wide = isWide()
    val head: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                FitText(card.project, Title, 21.sp, Pale, Modifier.fillMaxWidth())
                Text(card.folder, style = Body, fontSize = fixed(11), color = Dim)
            }
            Text("${left / 60}:${(left % 60).toString().padStart(2, '0')}", Modifier.background(Brand.amberBadge, RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 4.dp), style = Body, fontWeight = FontWeight.SemiBold, color = Brand.ink)
        }
    }
    val details: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(what(card), style = Body, fontWeight = FontWeight.SemiBold, color = Pale)
            if (card.kind != "question") {
                Block("Claude said", card.message.ifEmpty { "No message before this." })
                if (card.kind == "command" || card.kind == "tool") Block("Claude's reason", card.reason.ifEmpty { "No reason given" })
            } else if (card.message.isNotEmpty()) Block("Claude said", card.message)
            when (card.kind) {
                "command" -> Well { Text(card.text, style = Body, fontSize = 13.sp, color = Cyan) }
                "plan", "tool" -> Well { Text(card.text, style = Body, fontSize = 13.sp, color = Pale) }
                "edit" -> card.file?.let { file ->
                    Text(file.path, style = Body, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Pale)
                    Text("+${file.added} added, -${file.removed} removed. ${file.note}", style = Body, fontSize = 12.sp, color = Dim)
                    Well {
                        file.lines.forEach { line ->
                            val color = when (line.sign) { "+" -> Brand.mint; "-" -> Rose; else -> Dim }
                            Text("${line.sign} ${line.text}", style = Body, fontSize = 12.sp, lineHeight = 16.sp, color = color)
                        }
                    }
                }
                "question" -> card.questions.forEachIndexed { i, q ->
                    Text(q.text, style = Body, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Pale)
                    if (q.multi) Text("Choose any number", style = Body, fontSize = 11.sp, color = Dim)
                    q.options.forEach { option ->
                        val on = option.label in chosen[i].orEmpty()
                        Column(Modifier.fillMaxWidth()
                            .background(if (on) Brand.primary else Well, RoundedCornerShape(16.dp))
                            .border(2.dp, if (option.recommended) Brand.amberBadge else Color.Transparent, RoundedCornerShape(16.dp))
                            .pressable {
                                val now = chosen[i].orEmpty()
                                chosen = chosen + (i to if (!q.multi) setOf(option.label) else if (on) now - option.label else now + option.label)
                                if (!q.multi) typed = typed - i
                            }.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            if (option.recommended) Text("Claude recommends this", style = Body, fontSize = 11.sp, color = Brand.amberBadge)
                            Text(option.label, style = Body, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Pale)
                            if (option.description.isNotEmpty()) Text(option.description, style = Body, fontSize = 12.sp, color = Dim)
                        }
                    }
                    OutlinedTextField(typed[i].orEmpty(), {
                        typed = typed + (i to it.take(1000))
                        if (!q.multi && it.isNotBlank()) chosen = chosen - i
                    }, Modifier.fillMaxWidth(), label = { Text("Or type my own answer", color = Dim) },
                        textStyle = Body.copy(color = Pale, fontSize = 14.sp))
                }
            }
        }
    }
    val actions: @Composable ColumnScope.() -> Unit = {
        val status = notice.ifEmpty { if (card.can) "" else "${card.why} Answer it on your PC." }
        if (status.isNotEmpty()) Text(status, style = Body, fontSize = 12.sp, color = Brand.amberBadge)
        val main: @Composable (Modifier) -> Unit = { each ->
            when (card.kind) {
                "question" -> if (card.can) Big("Send answer", Brand.mint, Brand.ink, each,
                    enabled = answers.values.all(String::isNotEmpty)) { yes("answer", answers) }
                "plan" -> {
                    if (card.can) Big("Approve", Brand.mint, Brand.ink, each) { yes("approve") }
                    Big("Ask for changes", Brand.crimson, Color.White, each) { noting = "changes" }
                }
                else -> {
                    if (card.can) Big("Allow once", Brand.mint, Brand.ink, each) { yes("allow") }
                    Big("Deny", Brand.crimson, Color.White, each) { noting = "deny" }
                }
            }
        }
        val onPc: () -> Unit = { link.answer(card.id, "pc") }
        if (wide) {
            main(Modifier.fillMaxWidth())
            Big("Answer on PC", Well, Pale, Modifier.fillMaxWidth(), onTap = onPc)
            Big("Sessions", Well, Pale, Modifier.fillMaxWidth(), onTap = onAside)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { main(Modifier.weight(1f)) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Big("Answer on PC", Well, Pale, Modifier.weight(1f), onTap = onPc)
                Big("Sessions", Well, Pale, Modifier.weight(0.6f), onTap = onAside)
            }
        }
    }
    val shell = Modifier.fillMaxSize().background(Brand.deep, RoundedCornerShape(26.dp)).padding(14.dp)
    if (wide) Row(shell, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            head()
            details(Modifier.weight(1f).fillMaxWidth())
        }
        Column(Modifier.width(190.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom)) { actions() }
    } else Column(shell, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        head()
        details(Modifier.weight(1f).fillMaxWidth())
        actions()
    }

    noting?.let { choice ->
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { noting = null },
            title = { Text(if (choice == "deny") "Deny" else "Ask for changes") },
            text = {
                OutlinedTextField(note, { note = it.take(1000) }, Modifier.fillMaxWidth(),
                    label = { Text(if (choice == "deny") "Note to Claude (optional)" else "What should change?") })
            },
            confirmButton = {
                TextButton(enabled = choice == "deny" || note.isNotBlank(), onClick = { noting = null; link.answer(card.id, choice, note = note) }) {
                    Text(if (choice == "deny") "Deny" else "Send")
                }
            },
            dismissButton = { TextButton(onClick = { noting = null }) { Text("Cancel") } })
    }
    pinFor?.let { (choice, given) ->
        var pin by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { pinFor = null },
            title = { Text("Approval PIN") },
            text = { PinField(pin) { pin = it } },
            confirmButton = {
                TextButton(enabled = pin.length >= 4, onClick = { pinFor = null; link.answer(card.id, choice, answers = given, pin = pin) }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pinFor = null }) { Text("Cancel") } })
    }
}

@Composable
private fun PinField(value: String, onChange: (String) -> Unit) {
    OutlinedTextField(value, { new -> onChange(new.filter(Char::isDigit).take(12)) }, Modifier.fillMaxWidth(), singleLine = true,
        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword))
}

@Composable
private fun Block(title: String, text: String) {
    Column {
        Text(title, style = Body, fontSize = 11.sp, color = Dim)
        Text(text.trim(), style = Body, fontSize = 13.sp, lineHeight = 18.sp, color = Pale)
    }
}

@Composable
private fun Well(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(Well, RoundedCornerShape(16.dp)).padding(12.dp), content = content)
}

@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalPalette.current
    Column(Modifier.fillMaxWidth().background(colors.card, RoundedCornerShape(22.dp))
        .border(1.dp, colors.line, RoundedCornerShape(22.dp)).padding(horizontal = 14.dp, vertical = 10.dp), content = content)
}

@Composable
private fun Pill(text: String, back: Color, ink: Color, onTap: () -> Unit) {
    Text(text, Modifier.pressable(onTap = onTap).clip(RoundedCornerShape(22.dp)).background(back)
        .border(1.dp, LocalPalette.current.line, RoundedCornerShape(22.dp)).padding(horizontal = 16.dp, vertical = 10.dp),
        style = Body, fontSize = fixed(14), fontWeight = FontWeight.SemiBold, color = ink)
}

@Composable
private fun Big(text: String, back: Color, ink: Color, modifier: Modifier, enabled: Boolean = true, onTap: () -> Unit) {
    Box(modifier.height(46.dp).alpha(if (enabled) 1f else 0.4f).pressable { if (enabled) onTap() }
        .background(back, RoundedCornerShape(23.dp)), contentAlignment = Alignment.Center) {
        Text(text, style = Body, fontSize = fixed(14), fontWeight = FontWeight.SemiBold, color = ink, textAlign = TextAlign.Center, maxLines = 1)
    }
}
