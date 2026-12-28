package com.orbit.app

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The in-app log. Callers never pass keys or codes; [redact] is a second net. */
object AppLog {
    private const val KEEP = 300
    private val link = Regex("""orbit://\S+""")
    private val secret = Regex("""[A-Za-z0-9_\-+/=]{20,}""")
    private val state = MutableStateFlow<List<String>>(emptyList())
    private var file: File? = null

    val lines = state.asStateFlow()

    fun redact(text: String) = secret.replace(link.replace(text, "[pairing text]"), "[hidden]")

    fun open(target: File) {
        if (file != null) return
        file = target
        state.value = runCatching { target.readLines().takeLast(KEEP) }.getOrDefault(emptyList())
    }

    @Synchronized
    fun add(text: String) {
        val line = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(Date()) + " " + redact(text)
        runCatching { Log.i("ORBIT", line) }
        val next = (state.value + line).takeLast(KEEP)
        state.value = next
        runCatching { file?.writeText(next.joinToString("\n")) }
    }
}
