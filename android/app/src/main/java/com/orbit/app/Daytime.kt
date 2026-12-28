package com.orbit.app

/** What the sky on the clock card shows. */
enum class Picture { CLEAR, PARTLY, CLOUDY, FOG, DRIZZLE, RAIN, SNOW, STORM, UNKNOWN }

data class Greeting(val title: String, val line: String)

/** Parts of the day that look different. */
enum class Phase { MORNING, AFTERNOON, EVENING, NIGHT }

/** Plain rules for time of day, dimming and burn-in shift. Times are minutes after midnight. */
object Daytime {
    fun isDay(minute: Int, sunrise: Int?, sunset: Int?) = minute in (sunrise ?: 360) until (sunset ?: 1080)

    /** Night follows the real sun; morning ends at noon and evening starts at five or near sunset. */
    fun phase(minute: Int, sunrise: Int?, sunset: Int?) = when {
        !isDay(minute, sunrise, sunset) -> Phase.NIGHT
        minute < 12 * 60 -> Phase.MORNING
        minute >= minOf(17 * 60, (sunset ?: 1080) - 60) -> Phase.EVENING
        else -> Phase.AFTERNOON
    }

    fun isNight(minute: Int) = minute >= 22 * 60 || minute < 7 * 60

    /** Screen brightness 0..1, or -1 to leave the phone's own setting. */
    fun brightness(idle: Boolean, night: Boolean) = when {
        idle && night -> 0.02f
        idle -> 0.2f
        night -> 0.15f
        else -> -1f
    }

    private val shifts = listOf(0 to 0, 3 to 2, -3 to 2, -2 to -3, 3 to -2)

    /** A few dp of movement, changing every minute. */
    fun shift(minute: Int) = shifts[minute % shifts.size]

    /** Title and line for morning (5-12), afternoon (12-17), evening (17-22) and late night. */
    fun greeting(minute: Int) = when (minute / 60) {
        in 5..11 -> Greeting("Good morning!", "Ready to start the day?")
        in 12..16 -> Greeting("Good afternoon!", "Keep the momentum going.")
        in 17..21 -> Greeting("Good evening!", "Time to wrap up or unwind?")
        else -> Greeting("Up late?", "Don't forget to get some rest.")
    }

    /** "Good morning, Sam!" */
    fun greeting(minute: Int, name: String): Greeting = greeting(minute).let {
        if (name.isBlank()) it else it.copy(title = "${it.title.dropLast(1)}, $name${it.title.last()}")
    }

    /** Which picture to draw for a WMO weather code; null means there is no reading. */
    fun picture(code: Int?) = when (code) {
        0 -> Picture.CLEAR
        1, 2 -> Picture.PARTLY
        3 -> Picture.CLOUDY
        45, 48 -> Picture.FOG
        in 51..57 -> Picture.DRIZZLE
        in 61..67, in 80..82 -> Picture.RAIN
        in 71..77, 85, 86 -> Picture.SNOW
        in 95..99 -> Picture.STORM
        else -> Picture.UNKNOWN
    }

    /** Stars only at night, and only when the sky is not covered. */
    fun stars(day: Boolean, picture: Picture) = !day && picture in listOf(Picture.CLEAR, Picture.PARTLY, Picture.UNKNOWN)

    /** Words for a WMO weather code. */
    fun sky(code: Int, day: Boolean) = when (code) {
        0 -> if (day) "sunny" else "clear"
        1, 2 -> "partly cloudy"
        3 -> "cloudy"
        45, 48 -> "fog"
        in 51..57 -> "drizzle"
        in 61..67 -> "rain"
        in 71..77 -> "snow"
        in 80..82 -> "showers"
        85, 86 -> "snow showers"
        in 95..99 -> "thunderstorm"
        else -> "weather unknown"
    }
}
