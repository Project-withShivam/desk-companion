package com.orbit.app

import android.content.Context
import com.orbit.character.Coat
import com.orbit.character.Eyes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The chosen theme. */
class Look(context: Context) {
    private val prefs = context.getSharedPreferences("look", Context.MODE_PRIVATE)
    // A new key, so a Light or Dark that the old header button saved by accident is forgotten.
    private val mutable = MutableStateFlow(prefs.getString(KEY, AUTO) ?: AUTO)
    val choice = mutable.asStateFlow()

    val coat = MutableStateFlow(Coat.entries.firstOrNull { it.name == prefs.getString("coat", null) } ?: Coat.APRICOT)
    /** Null until chosen: then brown, or sky blue on a black coat. */
    val eyes = MutableStateFlow(Eyes.entries.firstOrNull { it.name == prefs.getString("eyes", null) })
    val still = MutableStateFlow(prefs.getBoolean("still", false))

    fun setCoat(value: Coat) {
        prefs.edit().putString("coat", value.name).apply()
        coat.value = value
    }

    fun setEyes(value: Eyes) {
        prefs.edit().putString("eyes", value.name).apply()
        eyes.value = value
    }

    val lights = MutableStateFlow(prefs.getBoolean("lights", true))

    fun setLights(value: Boolean) {
        prefs.edit().putBoolean("lights", value).apply()
        lights.value = value
    }

    fun setStill(value: Boolean) {
        prefs.edit().putBoolean("still", value).apply()
        still.value = value
    }

    /** Null until ORBIT has asked; empty if the person skipped. */
    val name = MutableStateFlow(prefs.getString("name", null))

    fun setName(value: String) {
        val clean = value.trim().take(20)
        prefs.edit().putString("name", clean).apply()
        name.value = clean
    }

    data class Temporary(val dark: Boolean, val day: Boolean, val until: Long)
    val temporary = MutableStateFlow<Temporary?>(null)

    /** A lasting choice, made in Settings. */
    fun set(value: String) {
        prefs.edit().putString(KEY, value).remove("until").apply()
        temporary.value = null
        mutable.value = value
    }

    /** The header button: holds only until the sun next rises or sets. */
    fun flip(dark: Boolean, day: Boolean) {
        temporary.value = Temporary(dark, day, System.currentTimeMillis() + 12 * 3600_000L)
    }

    companion object {
        private const val KEY = "mode"
        const val AUTO = "auto"
        const val LIGHT = "light"
        const val DARK = "dark"
    }
}
