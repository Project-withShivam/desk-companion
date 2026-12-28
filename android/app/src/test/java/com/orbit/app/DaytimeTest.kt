package com.orbit.app

import org.junit.Assert.*
import org.junit.Test

class DaytimeTest {
    @Test fun dayFollowsSunriseAndSunset() {
        assertTrue(Daytime.isDay(9 * 60 + 15, 420, 1050))
        assertFalse(Daytime.isDay(19 * 60 + 40, 420, 1050))
        assertTrue(Daytime.isDay(12 * 60, null, null))
    }

    @Test fun dimsWhenIdleAndAtNight() {
        assertEquals(-1f, Daytime.brightness(idle = false, night = false), 0f)
        assertTrue(Daytime.brightness(idle = true, night = true) < Daytime.brightness(idle = true, night = false))
        assertTrue(Daytime.isNight(23 * 60) && Daytime.isNight(3 * 60) && !Daytime.isNight(12 * 60))
    }

    @Test fun pictureMatchesTheWeather() {
        assertEquals(Picture.CLEAR, Daytime.picture(0))
        assertEquals(Picture.CLOUDY, Daytime.picture(3))
        assertEquals(Picture.RAIN, Daytime.picture(81))
        assertEquals(Picture.STORM, Daytime.picture(95))
        assertEquals(Picture.UNKNOWN, Daytime.picture(null))
    }

    @Test fun noStarsByDayOrUnderCloud() {
        Picture.entries.forEach { assertFalse(Daytime.stars(true, it)) }
        assertTrue(Daytime.stars(false, Picture.CLEAR))
        assertFalse(Daytime.stars(false, Picture.RAIN))
    }

    @Test fun fourGreetings() {
        assertEquals(4, listOf(9, 14, 19, 23).map { Daytime.greeting(it * 60) }.distinct().size)
        assertEquals(Daytime.greeting(23 * 60), Daytime.greeting(2 * 60))
    }

    @Test fun shiftStaysSmallAndMoves() {
        val all = (0 until 60).map(Daytime::shift)
        assertTrue(all.all { it.first in -3..3 && it.second in -3..3 })
        assertNotEquals(all[0], all[1])
    }

    @Test
    fun fourPartsOfTheDayFollowTheSun() {
        fun at(hour: Int, minute: Int = 0) = Daytime.phase(hour * 60 + minute, 7 * 60, 18 * 60)
        assertEquals(Phase.NIGHT, at(6))
        assertEquals(Phase.MORNING, at(8))
        assertEquals(Phase.AFTERNOON, at(14))
        assertEquals(Phase.EVENING, at(17, 15))
        assertEquals(Phase.NIGHT, at(19))
    }

    @Test
    fun greetingUsesTheName() {
        assertEquals("Good morning, Sam!", Daytime.greeting(8 * 60, "Sam").title)
        assertEquals("Up late, Sam?", Daytime.greeting(2 * 60, "Sam").title)
        assertEquals("Good evening!", Daytime.greeting(19 * 60, "").title)
    }
}
