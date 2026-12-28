package com.orbit.app

import org.junit.Assert.*
import org.junit.Test

class CockpitTest {
    @Test fun countsDownPausesAndStartsAgain() {
        var timer = Countdown().choose(25).start(1_000)
        assertEquals(24 * 60_000L, timer.remaining(61_000))
        timer = timer.pause(61_000)
        assertEquals(24 * 60_000L, timer.remaining(999_000))
        timer = timer.start(100_000)
        assertEquals(23 * 60_000L, timer.remaining(160_000))
    }

    @Test fun resetKeepsTheTimeAndCancelGoesBackToChoosing() {
        val timer = Countdown().choose(15).start(0)
        assertEquals(Countdown(15 * 60_000L, 0, 15 * 60_000L, true), timer.reset())
        assertFalse(timer.cancel().begun)
    }

    @Test fun stopsAtZeroAndStartsOverAfterwards() {
        val timer = Countdown().choose(1).start(0)
        assertEquals(0, timer.remaining(3_600_000))
        assertFalse(timer.running(3_600_000))
        assertEquals(60_000, timer.start(3_600_000).remaining(3_600_000))
    }

    @Test fun addsAndRemovesFiveOrTenMinutes() {
        val chosen = Countdown().add(10, 0).add(-5, 0)
        assertEquals(30 * 60_000L, chosen.total)
        assertEquals(5 * 60_000L, Countdown().choose(5).add(-5, 0).total)
        val running = chosen.start(0).add(5, 60_000)
        assertEquals(34 * 60_000L, running.remaining(60_000))
        assertTrue(running.running(60_000))
        val after = chosen.start(0).add(5, 3_600_000)
        assertEquals(5 * 60_000L, after.remaining(3_600_000))
        assertFalse(after.running(3_600_000))
    }

    @Test fun takesTypedHoursAndMinutes() {
        assertEquals(150, Countdown.typed("2", "30"))
        assertEquals(90, Countdown.typed("", "90"))
        assertNull(Countdown.typed("", "0"))
        assertNull(Countdown.typed("24", ""))
        assertEquals("2:30:00", Countdown.text(Countdown().choose(150).total))
        assertEquals("1 h 30 min", Countdown.words(90))
        assertEquals(60_000L, Countdown().choose(1).add(-5, 0).total)
    }

    @Test fun showsZeroOnlyWhenOver() {
        assertEquals("25:00", Countdown.text(25 * 60_000L))
        assertEquals("00:01", Countdown.text(1))
        assertEquals("00:00", Countdown.text(0))
    }
}
