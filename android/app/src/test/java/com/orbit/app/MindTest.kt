package com.orbit.app

import com.orbit.character.Mood
import org.junit.Assert.*
import org.junit.Test

class MindTest {
    private val calm = Facts()

    @Test fun needsYouBeatsEverythingAndStays() {
        val mind = Mind()
        mind.happened(Mood.ERROR, 0)
        mind.happened(Mood.DONE, 0)
        val facts = Facts(needs = true, working = true, night = true)
        assertEquals(Mood.NEED, mind.feel(facts, 0).mood)
        assertEquals(Mood.NEED, mind.feel(facts, 3_600_000).mood)
    }

    @Test fun shortMoodsPlayOnceThenReturn() {
        val mind = Mind()
        val busy = Facts(working = true)
        mind.happened(Mood.WATER, 0)
        assertEquals(Mood.WATER, mind.feel(busy, 100).mood)
        assertEquals(Mood.WATER, mind.feel(busy, 7000).mood)
        assertEquals(Mood.WORK, mind.feel(busy, 7200).mood)
    }

    @Test fun reachingTheGoalShowsLovedThenWaterBreak() {
        val mind = Mind()
        mind.happened(Mood.WATER, 0)
        mind.happened(Mood.LOVE, 0)
        assertEquals(Mood.LOVE, mind.feel(calm, 0).mood)
        assertEquals(Mood.WATER, mind.feel(calm, 4100).mood)
    }

    @Test fun aFinishedTaskIsMarkedSoItDoesNotClaimClaudeFinished() {
        val mind = Mind()
        mind.happened(Mood.DONE, 0, task = true)
        assertEquals(Feeling(Mood.DONE, task = true), mind.feel(calm, 10))
    }

    @Test fun gamingEndsAfterHalfAnHourOrOnASecondTap() {
        val mind = Mind()
        mind.gamingTapped(0)
        assertEquals(Mood.GAME, mind.feel(calm, 29 * 60_000L).mood)
        assertEquals(Mood.IDLE, mind.feel(calm, 30 * 60_000L).mood)
        mind.gamingTapped(40 * 60_000L)
        mind.gamingTapped(41 * 60_000L)
        assertEquals(Mood.IDLE, mind.feel(calm, 41 * 60_000L).mood)
    }

    @Test fun ongoingMoodsKeepTheirOrder() {
        val mind = Mind()
        assertEquals(Mood.CRICKET, mind.feel(Facts(match = true, music = true, night = true), 0).mood)
        assertEquals(Mood.MUSIC, mind.feel(Facts(music = true, night = true), 0).mood)
        assertEquals(Mood.SLEEP, mind.feel(Facts(dimmed = true), 0).mood)
        assertEquals(Mood.IDLE, mind.feel(calm, 0).mood)
    }

    @Test fun matchDayOnlyWhileIndiaWasLiveWithinTheHour() {
        fun board(state: String, india: Boolean) =
            Cricket(updated = 10_000, matches = listOf(Match("A", "B", "", "", "T20", state, "", 0, india)))
        val soon = (10_000 + 3599) * 1000L
        assertTrue(board("live", true).indiaLive(soon))
        assertFalse(board("live", true).indiaLive(soon + 1000))
        assertFalse(board("next", true).indiaLive(soon))
        assertFalse(board("live", false).indiaLive(soon))
    }

    @Test fun oldNewsIsDropped() {
        val mind = Mind()
        mind.happened(Mood.HELLO, 0)
        assertEquals(Mood.NEED, mind.feel(Facts(needs = true), 1000).mood)
        assertEquals(Mood.IDLE, mind.feel(calm, 60_000).mood)
    }
}
