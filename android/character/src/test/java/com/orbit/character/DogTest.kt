package com.orbit.character

import org.junit.Assert.*
import org.junit.Test

class DogTest {
    private fun run(dog: Dog, seconds: Double) = repeat((seconds * 30).toInt()) { dog.items(1.0 / 30); dog.step(1.0 / 30) }

    @Test fun everyScriptStaysSane() {
        val acts = Mood.entries.map { it.act } + listOf("pat", "boop", "belly", "earflick", "tail", "paw", "fetch", "treat", "angry",
            "kiss", "flip5", "butterfly", "howl", "dig", "sploot", "twirl", "peek", "hiccup")
        for (act in acts) {
            val dog = Dog().home()
            dog.set(act)
            run(dog, 9.0)
            assertTrue(act, dog.p.all { it.isFinite() && kotlin.math.abs(it) < 2000 })
        }
    }

    @Test fun fetchesAThrownBallAndBringsItBack() {
        val dog = Dog().home()
        val world = dog.world!!
        dog.set("free")
        world.ball.apply { x = 0.0; y = 0.0; vx = -500.0; vy = -200.0; loose = true }
        var carried = false
        repeat(300) { dog.items(1.0 / 30); dog.step(1.0 / 30); carried = carried || dog.step == "carry" }
        assertTrue(carried)
        assertFalse(world.ball.mouth)
    }

    @Test fun findsTheHeadAndNothingFarAway() {
        val dog = Dog()
        run(dog, 1.0)
        assertEquals("nose", dog.hit(dog.p[HDX] * 1.12, 15.6 + (dog.p[HDY] + 20) * 1.12))
        assertNull(dog.hit(-600.0, -600.0))
    }
}
