package com.orbit.app

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.roundToInt

data class Place(val name: String, val region: String, val latitude: Double, val longitude: Double)

/** [temperature] is null until a real reading arrives. Sunrise and sunset are minutes after midnight. */
data class Reading(
    val city: String = "", val temperature: Int? = null, val code: Int = 0, val day: Boolean = true,
    val sunrise: Int? = null, val sunset: Int? = null, val at: Long = 0,
    val feels: Int? = null, val humidity: Int? = null, val wind: Int? = null,
    val hours: List<Hour> = emptyList(), val days: List<Day> = emptyList(),
)

/** [time] is "2026-05-01T14:00" in the city's own time. [rain] is the chance of rain in percent. */
data class Hour(val time: String, val temperature: Int, val code: Int, val rain: Int?, val day: Boolean)

data class Day(val date: String, val code: Int, val high: Int, val low: Int, val rain: Int?, val uv: Int?)

/** Open-Meteo (https://open-meteo.com, data CC BY 4.0). Only the chosen city is ever sent. */
class Weather(context: Context) {
    private val prefs = context.getSharedPreferences("weather", Context.MODE_PRIVATE)
    private val mutable = MutableStateFlow(load())
    val reading = mutable.asStateFlow()

    private fun load(): Reading {
        val city = prefs.getString("city", "") ?: ""
        val cached = prefs.getString("cached", null) ?: return Reading(city)
        return runCatching { parse(city, JSONObject(cached), prefs.getLong("at", 0)) }.getOrDefault(Reading(city))
    }

    private fun parse(city: String, json: JSONObject, at: Long): Reading {
        val current = json.getJSONObject("current")
        val daily = json.getJSONObject("daily")
        fun minutes(key: String) = daily.getJSONArray(key).getString(0).substringAfter('T').split(':')
            .let { it[0].toInt() * 60 + it[1].toInt() }
        fun JSONObject.whole(key: String) = if (isNull(key)) null else getDouble(key).roundToInt()
        fun JSONArray.whole(i: Int) = if (isNull(i)) null else getDouble(i).roundToInt()
        // An older saved reading has no hours or days; they arrive with the next fetch.
        val hourly = json.optJSONObject("hourly")
        val hours = if (hourly == null) emptyList() else hourly.getJSONArray("time").let { times ->
            (0 until times.length()).mapNotNull { i ->
                Hour(times.getString(i), hourly.getJSONArray("temperature_2m").whole(i) ?: return@mapNotNull null,
                    hourly.getJSONArray("weather_code").whole(i) ?: return@mapNotNull null,
                    hourly.getJSONArray("precipitation_probability").whole(i), hourly.getJSONArray("is_day").optInt(i) == 1)
            }
        }
        val days = if (!daily.has("temperature_2m_max")) emptyList() else daily.getJSONArray("time").let { dates ->
            (0 until dates.length()).mapNotNull { i ->
                Day(dates.getString(i), daily.getJSONArray("weather_code").whole(i) ?: return@mapNotNull null,
                    daily.getJSONArray("temperature_2m_max").whole(i) ?: return@mapNotNull null,
                    daily.getJSONArray("temperature_2m_min").whole(i) ?: return@mapNotNull null,
                    daily.getJSONArray("precipitation_probability_max").whole(i), daily.getJSONArray("uv_index_max").whole(i))
            }
        }
        return Reading(city, current.getDouble("temperature_2m").roundToInt(), current.getInt("weather_code"),
            current.getInt("is_day") == 1, minutes("sunrise"), minutes("sunset"), at, current.whole("apparent_temperature"),
            current.whole("relative_humidity_2m"), current.whole("wind_speed_10m"), hours, days)
    }

    private fun get(address: String): JSONObject {
        val connection = URL(address).openConnection() as HttpURLConnection
        connection.connectTimeout = 8000
        connection.readTimeout = 8000
        try {
            return JSONObject(connection.inputStream.bufferedReader().readText())
        } finally {
            connection.disconnect()
        }
    }

    suspend fun search(text: String): List<Place>? = withContext(Dispatchers.IO) {
        runCatching {
            val json = get("https://geocoding-api.open-meteo.com/v1/search?count=5&name=" + URLEncoder.encode(text, "UTF-8"))
            val found = json.optJSONArray("results") ?: return@runCatching emptyList<Place>()
            (0 until found.length()).map { found.getJSONObject(it) }.map {
                Place(it.getString("name"),
                    listOf(it.optString("admin2"), it.optString("admin1"), it.optString("country"))
                        .filter(String::isNotEmpty).distinct().joinToString(", "),
                    it.getDouble("latitude"), it.getDouble("longitude"))
            }
        }.getOrNull()
    }

    fun choose(place: Place) {
        prefs.edit().clear().putString("city", place.name)
            .putString("lat", place.latitude.toString()).putString("lon", place.longitude.toString()).apply()
        mutable.value = Reading(place.name)
    }

    /** Fetches when the last reading is older than 30 minutes, or [now] when asked by hand. */
    suspend fun refresh(now: Boolean = false) = withContext(Dispatchers.IO) {
        val latitude = prefs.getString("lat", null) ?: return@withContext
        val longitude = prefs.getString("lon", null) ?: return@withContext
        val fresh = System.currentTimeMillis() - mutable.value.at in 0 until 30 * 60_000
        if (!now && fresh && mutable.value.days.isNotEmpty()) return@withContext
        runCatching {
            val json = get("https://api.open-meteo.com/v1/forecast?latitude=$latitude&longitude=$longitude" +
                "&current=temperature_2m,weather_code,is_day,apparent_temperature,relative_humidity_2m,wind_speed_10m" +
                "&hourly=temperature_2m,weather_code,precipitation_probability,is_day" +
                "&daily=sunrise,sunset,weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,uv_index_max" +
                "&timezone=auto&forecast_days=7")
            val now = System.currentTimeMillis()
            mutable.value = parse(mutable.value.city, json, now)
            prefs.edit().putString("cached", json.toString()).putLong("at", now).apply()
            AppLog.add("Weather updated")
        }.onFailure { AppLog.add("Weather failed: ${it.javaClass.simpleName}") }
        Unit
    }
}
