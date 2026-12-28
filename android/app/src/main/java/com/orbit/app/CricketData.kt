package com.orbit.app

import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** [state] is "live", "next" or "done"; [start] is in seconds, 0 if unknown. */
data class Match(val team1: String, val team2: String, val score1: String, val score2: String, val type: String,
    val state: String, val status: String, val start: Long, val india: Boolean)

data class Cricket(val updated: Long = 0, val needsKey: Boolean = false, val problem: String = "", val matches: List<Match> = emptyList()) {
    /** India's match to show first: the live one, else the next, else the latest result. */
    val main get() = matches.firstOrNull { it.india && it.state == "live" }
        ?: matches.firstOrNull { it.india && it.state == "next" }
        ?: matches.firstOrNull { it.india && it.state == "done" }

    /** Match day: India was live at a Refresh within the last hour. */
    fun indiaLive(nowMs: Long) = matches.any { it.india && it.state == "live" } && nowMs / 1000 - updated < 3600

    /** India's next two matches after the one shown first. */
    val after get() = matches.filter { it.india && it.state == "next" && it != main }.take(2)

    companion object {
        fun parse(text: String?): Cricket {
            val o = runCatching { JSONObject(text ?: return Cricket()) }.getOrNull() ?: return Cricket()
            val list = o.optJSONArray("matches")
            return Cricket(o.optLong("updated"), o.optBoolean("needsKey"), o.optString("problem"),
                (0 until (list?.length() ?: 0)).mapNotNull { i ->
                    list?.optJSONObject(i)?.let {
                        Match(it.optString("team1"), it.optString("team2"), it.optString("score1"), it.optString("score2"),
                            it.optString("type"), it.optString("state"), it.optString("status"), it.optLong("start"), it.optBoolean("india"))
                    }
                })
        }

        fun time(start: Long): String =
            if (start <= 0) "" else SimpleDateFormat("EEE d MMM, h:mm a", Locale.ENGLISH).format(Date(start * 1000))

        /** How old the scores are, and what went wrong if something did. */
        fun updated(cricket: Cricket, nowMs: Long): String = when {
            cricket.needsKey -> "No CricketData key yet"
            cricket.updated <= 0 -> cricket.problem.ifEmpty { "Tap Refresh for scores" }
            cricket.problem.isNotEmpty() -> "${cricket.problem} From ${Ago.short(cricket.updated, nowMs)}"
            else -> "Updated ${Ago.short(cricket.updated, nowMs)}"
        }
    }
}
