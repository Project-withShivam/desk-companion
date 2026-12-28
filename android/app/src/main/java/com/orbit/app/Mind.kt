package com.orbit.app

import com.orbit.character.Mood

/** What is true right now. Every field comes from a real event, a real reading or the clock. */
data class Facts(
    val needs: Boolean = false, val working: Boolean = false, val match: Boolean = false,
    val music: Boolean = false, val night: Boolean = false, val dimmed: Boolean = false,
)

data class Feeling(val mood: Mood, val task: Boolean = false)

private const val GAMING_MS = 30 * 60_000L
/** A short mood that cannot start within this time is old news and is dropped. */
private const val STALE_MS = 15_000L
private val lengths = mapOf(Mood.HELLO to 4000L, Mood.DONE to 4400L, Mood.ERROR to 4000L, Mood.WATER to 7000L, Mood.LOVE to 4000L)

/** Chooses Orbit's one mood when several things happen at once. Times are any steadily rising milliseconds. */
class Mind {
    private class Short(val at: Long, val task: Boolean) { var started: Long? = null }

    private val shorts = mutableMapOf<Mood, Short>()
    private var gamingUntil = 0L

    /** Hello, Celebrating, Dizzy, Water break and Loved play once, then give way again. */
    @Synchronized
    fun happened(mood: Mood, now: Long, task: Boolean = false) {
        if (mood in lengths) shorts[mood] = Short(now, task)
    }

    /** Gaming setup: starts 30 minutes of gaming, or ends them when tapped again. */
    @Synchronized
    fun gamingTapped(now: Long) {
        gamingUntil = if (now < gamingUntil) 0 else now + GAMING_MS
    }

    @Synchronized
    fun feel(facts: Facts, now: Long): Feeling {
        shorts.entries.removeAll { (mood, short) ->
            val started = short.started
            if (started == null) now - short.at > STALE_MS else now - started >= lengths.getValue(mood)
        }
        // Highest first.
        val mood = when {
            facts.needs -> Mood.NEED
            Mood.ERROR in shorts -> Mood.ERROR
            Mood.DONE in shorts -> Mood.DONE
            Mood.LOVE in shorts -> Mood.LOVE
            Mood.HELLO in shorts -> Mood.HELLO
            Mood.WATER in shorts -> Mood.WATER
            facts.working -> Mood.WORK
            now < gamingUntil -> Mood.GAME
            facts.match -> Mood.CRICKET
            facts.music -> Mood.MUSIC
            facts.night || facts.dimmed -> Mood.SLEEP
            else -> Mood.IDLE
        }
        val short = shorts[mood]
        if (short != null && short.started == null) short.started = now
        return Feeling(mood, short?.task == true)
    }
}
