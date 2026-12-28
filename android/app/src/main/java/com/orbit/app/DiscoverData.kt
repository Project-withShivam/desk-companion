package com.orbit.app

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Story(val id: String, val title: String, val source: String, val time: Long, val link: String, val ends: String)

/** [updated] is in seconds; 0 means the PC never got this list. */
data class StoryList(val updated: Long = 0, val failed: Boolean = false, val items: List<Story> = emptyList())

data class DiscoverLists(val india: StoryList = StoryList(), val ai: StoryList = StoryList(), val games: StoryList = StoryList())

/** The last lists from the PC, kept for when it is off. */
class Discover(context: Context) {
    private val prefs = context.getSharedPreferences("discover", Context.MODE_PRIVATE)
    private val mutable = MutableStateFlow(parse(prefs.getString("lists", null)))
    val lists = mutable.asStateFlow()

    private val scores = MutableStateFlow(Cricket.parse(prefs.getString("cricket", null)))
    val cricket = scores.asStateFlow()

    fun accept(message: JSONObject) {
        message.optJSONObject("cricket")?.toString()?.let {
            prefs.edit().putString("cricket", it).apply()
            scores.value = Cricket.parse(it)
        }
        val json = message.optJSONArray("lists")?.toString() ?: return
        prefs.edit().putString("lists", json).apply()
        mutable.value = parse(json)
    }

    private fun parse(json: String?): DiscoverLists {
        var all = DiscoverLists()
        val lists = runCatching { JSONArray(json ?: "[]") }.getOrNull() ?: return all
        for (i in 0 until lists.length()) {
            val list = lists.optJSONObject(i) ?: continue
            val items = list.optJSONArray("items") ?: JSONArray()
            val parsed = StoryList(list.optLong("updated"), list.optBoolean("failed"), (0 until items.length()).mapNotNull { j ->
                items.optJSONObject(j)?.let {
                    Story(it.optString("id"), it.optString("title"), it.optString("source"), it.optLong("time"),
                        it.optString("link"), it.optString("ends"))
                }
            })
            all = when (list.optString("name")) {
                "india" -> all.copy(india = parsed)
                "ai" -> all.copy(ai = parsed)
                "games" -> all.copy(games = parsed)
                else -> all
            }
        }
        return all
    }
}

/** The words for ages and dates, all worked out from real times. */
object Ago {
    fun short(time: Long, nowMs: Long): String {
        if (time <= 0) return ""
        val minutes = ((nowMs / 1000 - time) / 60).coerceAtLeast(0)
        return when {
            minutes < 1 -> "now"
            minutes < 60 -> "$minutes min ago"
            minutes < 48 * 60 -> "${minutes / 60} hr ago"
            else -> "${minutes / (24 * 60)} days ago"
        }
    }

    /** The line under the title: how fresh this list is, and if something is wrong. */
    fun updated(list: StoryList, nowMs: Long): String = when {
        list.updated <= 0 -> if (list.failed) "Your PC could not get this yet" else "Nothing here yet"
        list.failed -> "Couldn't refresh. From ${short(list.updated, nowMs)}"
        nowMs / 1000 - list.updated > 3 * 3600 -> "Old: updated ${short(list.updated, nowMs)}"
        else -> "Updated ${short(list.updated, nowMs)}"
    }

    /** A free game's last day, from "2026-12-31"; empty when the source gives none. */
    fun ends(date: String, nowMs: Long): String {
        if (date.isEmpty()) return ""
        val iso = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val day = runCatching { iso.parse(date) }.getOrNull() ?: return ""
        val today = iso.format(Date(nowMs))
        return when {
            date < today -> "ended"
            date == today -> "ends today"
            else -> "ends " + SimpleDateFormat("d MMM", Locale.ENGLISH).format(day)
        }
    }
}
