package com.orbit.app

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

data class Meeting(val id: Long, val title: String, val at: Long)
data class Task(val id: Long, val title: String, val done: Boolean = false, val doneOn: Int = 0)
data class Water(val day: Int = 0, val count: Int = 0, val goal: Int = 8)

/** Plain rules for the plan of the day, kept apart so they can be tested. */
object Plan {
    private const val GRACE = 15 * 60_000L

    /** Soonest first; a meeting stays for a quarter of an hour after it starts. */
    fun upcoming(all: List<Meeting>, now: Long) = all.filter { it.at >= now - GRACE }.sortedBy { it.at }

    /** Unfinished tasks stay; finished ones go the next day. */
    fun today(all: List<Task>, day: Int) = all.filter { !it.done || it.doneOn == day }.sortedBy { it.done }

    fun water(saved: Water, day: Int) = if (saved.day == day) saved else Water(day, 0, saved.goal)

    fun day(millis: Long) = Calendar.getInstance().run { timeInMillis = millis; get(Calendar.YEAR) * 1000 + get(Calendar.DAY_OF_YEAR) }
}

/** Meetings, tasks and water, saved on this phone only. */
class Planner(context: Context) {
    private val prefs = context.getSharedPreferences("planner", Context.MODE_PRIVATE)

    val meetings = MutableStateFlow(list("meetings") { Meeting(it.getLong("id"), it.getString("title"), it.getLong("at")) })
    val tasks = MutableStateFlow(list("tasks") { Task(it.getLong("id"), it.getString("title"), it.optBoolean("done"), it.optInt("doneOn")) })
    val water = MutableStateFlow(Water(prefs.getInt("waterDay", 0), prefs.getInt("water", 0), prefs.getInt("goal", 8)))

    var onTaskDone: () -> Unit = {}
    var onGlass: (reachedGoal: Boolean) -> Unit = {}

    private fun <T> list(key: String, read: (JSONObject) -> T): List<T> {
        val array = JSONArray(prefs.getString(key, "[]"))
        return (0 until array.length()).map { read(array.getJSONObject(it)) }
    }

    private fun newId() = System.currentTimeMillis() * 1000 + (Math.random() * 1000).toLong()

    private fun saveMeetings(value: List<Meeting>) {
        // Meetings more than a day old are dropped.
        meetings.value = value.filter { it.at > System.currentTimeMillis() - 86_400_000 }
        val array = JSONArray()
        meetings.value.forEach { array.put(JSONObject().put("id", it.id).put("title", it.title).put("at", it.at)) }
        prefs.edit().putString("meetings", array.toString()).apply()
    }

    private fun saveTasks(value: List<Task>) {
        tasks.value = Plan.today(value, Plan.day(System.currentTimeMillis()))
        val array = JSONArray()
        tasks.value.forEach { array.put(JSONObject().put("id", it.id).put("title", it.title).put("done", it.done).put("doneOn", it.doneOn)) }
        prefs.edit().putString("tasks", array.toString()).apply()
    }

    fun addMeeting(title: String, at: Long) = saveMeetings(meetings.value + Meeting(newId(), title.trim().take(60), at))
    fun removeMeeting(id: Long) = saveMeetings(meetings.value.filter { it.id != id })

    fun addTasks(titles: List<String>) =
        saveTasks(tasks.value + titles.map { it.trim().take(60) }.filter { it.isNotEmpty() }.map { Task(newId(), it) })

    fun toggleTask(id: Long) {
        val finishing = tasks.value.any { it.id == id && !it.done }
        flip(id)
        if (finishing) onTaskDone()
    }

    private fun flip(id: Long) = saveTasks(tasks.value.map {
        if (it.id == id) it.copy(done = !it.done, doneOn = Plan.day(System.currentTimeMillis())) else it
    })

    fun removeTask(id: Long) = saveTasks(tasks.value.filter { it.id != id })

    fun drink(change: Int, goal: Int? = null) {
        val now = Plan.water(water.value, Plan.day(System.currentTimeMillis()))
        water.value = now.copy(count = (now.count + change).coerceIn(0, 99), goal = goal?.coerceIn(1, 20) ?: now.goal)
        prefs.edit().putInt("waterDay", water.value.day).putInt("water", water.value.count).putInt("goal", water.value.goal).apply()
        // Only a glass drunk counts, not an undo or a new goal.
        if (change > 0 && water.value.count > now.count) onGlass(water.value.count == water.value.goal)
    }
}
