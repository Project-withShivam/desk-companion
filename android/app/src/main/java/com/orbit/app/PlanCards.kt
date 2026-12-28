package com.orbit.app

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private const val CALENDAR = "M4 6h16v14H4zM4 10h16M8 3v5M16 3v5"
private const val TICK = "M5 13l4 4L19 7"
private const val DROP = "M12 3c4 5 6 8 6 11a6 6 0 0 1-12 0c0-3 2-6 6-11z"

private fun timeText(at: Long, twentyFour: Boolean) = SimpleDateFormat(if (twentyFour) "HH:mm" else "h:mm a", Locale.US).format(at).lowercase()

private fun dayText(at: Long, now: Long) = when (Plan.day(at)) {
    Plan.day(now) -> "Today"
    Plan.day(now + 86_400_000) -> "Tomorrow"
    else -> SimpleDateFormat("EEE d MMM", Locale.US).format(at)
}

/** Next meeting, today's tasks and water. */
@Composable
fun PlanCards(planner: Planner, now: Long, cards: Boolean = true, water: Boolean = true,
    cardsSize: Modifier = Modifier.height(112.dp)) {
    val showWater = water
    val meetings by planner.meetings.collectAsStateWithLifecycle()
    val tasks by planner.tasks.collectAsStateWithLifecycle()
    val saved by planner.water.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf("") }
    val twentyFour = DateFormat.is24HourFormat(LocalContext.current)

    val next = Plan.upcoming(meetings, now).firstOrNull()
    val today = Plan.today(tasks, Plan.day(now))
    val left = today.count { !it.done }

    val glasses = Plan.water(saved, Plan.day(now))

    if (cards) Row(cardsSize, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SmallCard(CALENDAR, Brand.mintTile, Color(0xFF007A4D),
            corner = next?.let { timeText(it.at, twentyFour) } ?: "",
            title = next?.title ?: "No meetings",
            line = next?.let { if (dayText(it.at, now) == "Today") "Next meeting" else dayText(it.at, now) } ?: "Tap to add one",
            modifier = Modifier.weight(1f)) { open = "meetings" }
        SmallCard(TICK, Brand.violetTile, Brand.primary,
            corner = if (today.isEmpty()) "" else "$left left",
            title = today.firstOrNull { !it.done }?.title ?: if (today.isEmpty()) "No tasks" else "All done",
            line = if (today.isEmpty()) "Tap to add one" else "Today's tasks",
            modifier = Modifier.weight(1f)) { open = "tasks" }
    }

    if (showWater) Row(Modifier.fillMaxWidth().height(68.dp).pressable { open = "water" }.background(Brand.cyanTile, RoundedCornerShape(22.dp))
        .padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(38.dp).background(Color(0xFF007B8A), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
            Icon(DROP, Color.White, Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            Row {
                Text("Water", Modifier.weight(1f), maxLines = 1, softWrap = false, style = Body, fontSize = fixed(14), fontWeight = FontWeight.SemiBold, color = Brand.ink)
                Text("${glasses.count}/${glasses.goal}", fontFamily = Poppins, fontSize = fixed(13), maxLines = 1, color = Brand.ink)
            }
            Spacer(Modifier.height(5.dp))
            Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Color.White)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth((glasses.count.toFloat() / glasses.goal).coerceIn(0f, 1f)).background(Color(0xFF007B8A)))
            }
        }
        Box(Modifier.height(48.dp).pressable { planner.drink(1) }.background(Brand.primary, CircleShape).padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center) {
            Text("Drank water", style = Body, fontSize = fixed(13), fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1)
        }
    }

    when (open) {
        "meetings" -> Meetings(planner, Plan.upcoming(meetings, now), now, twentyFour) { open = "" }
        "tasks" -> Tasks(planner, today) { open = "" }
        "water" -> Sheet("Water", { open = "" }) { WaterBox(planner, glasses) }
    }
}

/** One full-width row for each action, so no label ever wraps. */
@Composable
private fun WaterBox(planner: Planner, water: Water) {
    val colors = LocalPalette.current
    val teal = Color(0xFF007B8A)
    val glass: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().background(Brand.cyanTile, RoundedCornerShape(22.dp)).padding(horizontal = 14.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${water.count} of ${water.goal}", style = Title.copy(lineHeight = 42.sp), fontSize = fixed(30), color = Brand.ink, maxLines = 1)
            Text(if (water.count >= water.goal) "Goal reached today" else "glasses today", style = Body, fontSize = fixed(14), color = Brand.ink)
            // One drop per glass, at most ten to a line.
            (0 until water.goal).chunked(10).forEach { line ->
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    line.forEach { Icon(DROP, if (it < water.count) teal else Color.White, Modifier.size(18.dp)) }
                }
            }
        }
    }
    val buttons: @Composable ColumnScope.() -> Unit = {
        Box(Modifier.fillMaxWidth().height(52.dp).pressable { planner.drink(1) }.background(Brand.primary, CircleShape),
            contentAlignment = Alignment.Center) {
            Text("Drank water", style = Body, fontSize = fixed(15), fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1)
        }
        val canUndo = water.count > 0
        Box(Modifier.fillMaxWidth().height(48.dp).pressable { if (canUndo) planner.drink(-1) }
            .border(1.dp, colors.line, CircleShape), contentAlignment = Alignment.Center) {
            Text("Undo one glass", style = Body, fontSize = fixed(14), fontWeight = FontWeight.SemiBold,
                color = if (canUndo) colors.ink else colors.soft.copy(alpha = .5f), maxLines = 1)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Daily goal", Modifier.weight(1f), style = Body, fontSize = fixed(15), color = colors.ink, maxLines = 1)
            Step("\u2212", "Lower the daily goal") { planner.drink(0, water.goal - 1) }
            Text("${water.goal}", Modifier.width(40.dp), fontFamily = Poppins, fontSize = fixed(18), color = colors.ink,
                textAlign = TextAlign.Center, maxLines = 1)
            Step("+", "Raise the daily goal") { planner.drink(0, water.goal + 1) }
        }
    }
    if (isWide()) Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.weight(1f)) { glass() }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) { buttons() }
    } else Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        glass()
        buttons()
    }
}

@Composable
private fun Step(sign: String, label: String, onTap: () -> Unit) {
    val colors = LocalPalette.current
    Box(Modifier.size(48.dp).pressable(label, onTap = onTap).background(colors.cont, CircleShape), contentAlignment = Alignment.Center) {
        Text(sign, style = Body, fontSize = fixed(22), fontWeight = FontWeight.SemiBold, color = colors.ink)
    }
}

@Composable
private fun SmallCard(icon: String, back: Color, iconBack: Color, corner: String, title: String, line: String, modifier: Modifier, onTap: () -> Unit) {
    Column(modifier.fillMaxHeight().pressable(onTap = onTap).background(back, RoundedCornerShape(22.dp))
        .border(1.dp, iconBack.copy(alpha = .4f), RoundedCornerShape(22.dp)).padding(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Box(Modifier.size(32.dp).background(iconBack, RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
                Icon(icon, Color.White, Modifier.size(20.dp))
            }
            Text(corner, fontFamily = Poppins, fontSize = fixed(12), color = Brand.ink, maxLines = 1)
        }
        Spacer(Modifier.weight(1f))
        Text(title, style = Body, fontSize = fixed(14), lineHeight = fixed(18), fontWeight = FontWeight.SemiBold, color = Brand.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(line, style = Body, fontSize = fixed(13), color = Brand.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Sheet(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val wide = isWide()
    AlertDialog(onDismissRequest = onClose, modifier = if (wide) Modifier.width(560.dp) else Modifier,
        properties = DialogProperties(usePlatformDefaultWidth = !wide), title = { Text(title, style = Title, fontSize = 18.sp, lineHeight = 27.sp) },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp), content = content) })
}

@Composable
private fun Meetings(planner: Planner, meetings: List<Meeting>, now: Long, twentyFour: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    var title by remember { mutableStateOf("") }

    /** Date first, then time; nothing is saved if either is cancelled. */
    fun pickWhen() {
        val time = Calendar.getInstance()
        DatePickerDialog(context, { _, year, month, day ->
            time.set(year, month, day)
            TimePickerDialog(context, { _, hour, minute ->
                time.set(Calendar.HOUR_OF_DAY, hour)
                time.set(Calendar.MINUTE, minute)
                time.set(Calendar.SECOND, 0)
                planner.addMeeting(title, time.timeInMillis)
                title = ""
            }, time.get(Calendar.HOUR_OF_DAY) + 1, 0, twentyFour).show()
        }, time.get(Calendar.YEAR), time.get(Calendar.MONTH), time.get(Calendar.DAY_OF_MONTH))
            .apply { datePicker.minDate = System.currentTimeMillis() - 1000 }.show()
    }

    Sheet("Meetings", onClose) {
        if (meetings.isEmpty()) Text("Nothing coming up.", style = Body)
        meetings.forEach { meeting ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(meeting.title, style = Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${dayText(meeting.at, now)}, ${timeText(meeting.at, twentyFour)}", fontFamily = Poppins, fontSize = 12.sp)
                }
                TextButton(onClick = { planner.removeMeeting(meeting.id) }, Modifier.height(48.dp)) { Text("Remove") }
            }
        }
        OutlinedTextField(title, { title = it.take(60) }, Modifier.fillMaxWidth(), label = { Text("New meeting") }, singleLine = true)
        Button(onClick = ::pickWhen, Modifier.fillMaxWidth().height(48.dp), enabled = title.isNotBlank()) { Text("Pick date and time") }
    }
}

@Composable
private fun Tasks(planner: Planner, tasks: List<Task>, onClose: () -> Unit) {
    val fresh = remember { mutableStateListOf("", "", "") }
    Sheet("Today's tasks", onClose) {
        tasks.forEach { task ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(task.done, { planner.toggleTask(task.id) })
                Text(task.title, Modifier.weight(1f), style = Body, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    textDecoration = if (task.done) TextDecoration.LineThrough else null)
                TextButton(onClick = { planner.removeTask(task.id) }, Modifier.height(48.dp)) { Text("Remove") }
            }
        }
        fresh.indices.forEach { i ->
            OutlinedTextField(fresh[i], { fresh[i] = it.take(60) }, Modifier.fillMaxWidth(), label = { Text("New task ${i + 1}") }, singleLine = true)
        }
        Button(onClick = {
            planner.addTasks(fresh.toList())
            fresh.indices.forEach { fresh[it] = "" }
        }, Modifier.fillMaxWidth().height(48.dp), enabled = fresh.any { it.isNotBlank() }) { Text("Add") }
    }
}
