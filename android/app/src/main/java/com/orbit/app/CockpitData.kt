package com.orbit.app

import org.json.JSONObject
import java.util.Locale

/** The countdown. Times are wall-clock milliseconds, so it stays right after ORBIT closes or the phone restarts. */
data class Countdown(val total: Long = 25 * 60_000L, val endAt: Long = 0, val left: Long = total, val begun: Boolean = false) {
    fun remaining(now: Long) = if (endAt > 0) (endAt - now).coerceIn(0, total) else left
    fun running(now: Long) = endAt > 0 && now < endAt

    /** Start, or start again: from where it stopped, or from the top once it has run out. */
    fun start(now: Long): Countdown {
        val from = remaining(now).takeIf { it > 0 } ?: total
        return copy(endAt = now + from, left = from, begun = true)
    }

    fun pause(now: Long) = copy(endAt = 0, left = remaining(now))
    /** Back to the full time, waiting to be started. */
    fun reset() = copy(endAt = 0, left = total)
    /** Back to choosing a time. */
    fun cancel() = Countdown(total)

    fun choose(minutes: Int) = Countdown(minutes.coerceIn(1, MAX_MINUTES) * 60_000L)

    /** The −5, +5 and +10 buttons. Before starting they set the time; afterwards they give the running or paused timer more. */
    fun add(minutes: Int, now: Long): Countdown {
        if (!begun) {
            val now = (total / 60_000).toInt()
            // Taking time off stops at five minutes, and never makes a shorter typed time longer.
            return choose(if (minutes < 0) maxOf(now + minutes, minOf(now, 5)) else now + minutes)
        }
        val more = (total + minutes * 60_000L).coerceAtMost(MAX_MINUTES * 60_000L)
        val extra = more - total
        return if (running(now)) copy(total = more, endAt = endAt + extra, left = left + extra)
        else copy(total = more, endAt = 0, left = remaining(now) + extra)
    }

    companion object {
        const val MAX_MINUTES = 23 * 60 + 59

        /** What was typed in the hours and minutes boxes, or null if that is no time at all. */
        fun typed(hours: String, minutes: String) =
            ((hours.toIntOrNull() ?: 0) * 60 + (minutes.toIntOrNull() ?: 0)).takeIf { it in 1..MAX_MINUTES }

        /** "25 min", "2 h" or "1 h 30 min". */
        fun words(minutes: Int) = listOfNotNull((minutes / 60).takeIf { it > 0 }?.let { "$it h" },
            (minutes % 60).takeIf { it > 0 }?.let { "$it min" }).joinToString(" ")

        /** Rounded up, so it shows 00:00 only when the time really is over. */
        fun text(millis: Long): String {
            val seconds = (millis + 999) / 1000
            return if (seconds < 3600) String.format(Locale.US, "%02d:%02d", seconds / 60, seconds % 60)
            else String.format(Locale.US, "%d:%02d:%02d", seconds / 3600, seconds % 3600 / 60, seconds % 60)
        }
    }
}

/** What the PC could read about itself; null means it could not, and the card is left out. */
data class PcStats(
    val cpu: Int?, val ramUsed: Long?, val ramTotal: Long?, val gpu: Int?, val diskFree: Long?, val diskTotal: Long?,
    val down: Long?, val up: Long?, val upSeconds: Long?,
) {
    companion object {
        private fun JSONObject.number(name: String) = if (isNull(name)) null else optLong(name)

        fun parse(o: JSONObject) = PcStats(o.number("cpu")?.toInt(), o.number("ramUsed"), o.number("ramTotal"), o.number("gpu")?.toInt(),
            o.number("diskFree"), o.number("diskTotal"), o.number("down"), o.number("up"), o.number("upSeconds"))

        fun gigabytes(bytes: Long) = (bytes / 1_073_741_824.0).let { if (it >= 100) "${it.toInt()}" else String.format(Locale.US, "%.1f", it) }

        fun speed(bytes: Long) = if (bytes >= 1_048_576) String.format(Locale.US, "%.1f MB/s", bytes / 1_048_576.0) else "${bytes / 1024} KB/s"

        fun uptime(seconds: Long) = when {
            seconds >= 86_400 -> "${seconds / 86_400}d ${seconds % 86_400 / 3600}h"
            seconds >= 3600 -> "${seconds / 3600}h ${seconds % 3600 / 60}m"
            else -> "${seconds / 60}m"
        }
    }
}
