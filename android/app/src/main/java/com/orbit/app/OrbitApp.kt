package com.orbit.app

import android.app.Application
import android.os.SystemClock
import com.orbit.character.Mood

class OrbitApp : Application() {
    /** Orbit's mood, fed by the events below and by the screen. */
    val mind = Mind()
    private fun happened(mood: Mood, task: Boolean = false) = mind.happened(mood, SystemClock.elapsedRealtime(), task)

    val link by lazy {
        Link(Vault(this)).also { link ->
            // The shortcut on the Games page is Gaming setup, whatever it has been renamed to.
            link.onRan = { key -> if (key.kind == "macro" && key.page == "games") mind.gamingTapped(SystemClock.elapsedRealtime()) }
        }
    }
    val weather by lazy { Weather(this) }
    val look by lazy { Look(this) }
    val planner by lazy {
        Planner(this).also {
            it.onTaskDone = { happened(Mood.DONE, task = true) }
            it.onGlass = { reachedGoal -> happened(Mood.WATER); if (reachedGoal) happened(Mood.LOVE) }
        }
    }
    val discover by lazy { Discover(this).also { store -> link.onDiscover = store::accept } }
}
