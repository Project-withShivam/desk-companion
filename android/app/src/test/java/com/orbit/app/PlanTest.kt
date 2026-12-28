package com.orbit.app

import org.junit.Assert.assertEquals
import org.junit.Test

class PlanTest {
    @Test
    fun closestMeetingComesFirstAndOldOnesGo() {
        val now = 10_000_000_000L
        val all = listOf(Meeting(1, "later", now + 7_200_000), Meeting(2, "soon", now + 600_000),
            Meeting(3, "over", now - 3_600_000), Meeting(4, "just started", now - 60_000))
        assertEquals(listOf("just started", "soon", "later"), Plan.upcoming(all, now).map { it.title })
    }

    @Test
    fun unfinishedTasksStayAndDoneOnesLeaveNextDay() {
        val all = listOf(Task(1, "open"), Task(2, "done today", true, 5), Task(3, "done before", true, 4))
        assertEquals(listOf("open", "done today"), Plan.today(all, 5).map { it.title })
    }

    @Test
    fun waterStartsAgainEachDayButKeepsTheGoal() {
        assertEquals(Water(6, 0, 10), Plan.water(Water(5, 7, 10), 6))
    }
}
