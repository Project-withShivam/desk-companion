package com.orbit.app

import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject

/** Everything here is held in memory only: nothing about Claude Code is saved on the phone or logged. */
data class CcSession(val id: String, val project: String, val folder: String, val state: String, val since: Long,
    val request: String, val final: String, val finalCut: Boolean)

data class CcNote(val at: Long, val project: String, val text: String)
data class CcFolder(val id: String, val name: String, val path: String)
data class CcBoard(val sessions: List<CcSession> = emptyList(), val cards: List<String> = emptyList(),
    val recent: List<CcNote> = emptyList(), val folders: List<CcFolder> = emptyList(), val pinSet: Boolean = false)

data class CcItem(val n: Long, val at: Long, val kind: String, val title: String, val text: String, val cut: Boolean)
data class CcFeed(val session: String = "", val items: List<CcItem> = emptyList())

data class CcLine(val sign: String, val text: String)
data class CcDiff(val path: String, val note: String, val added: Int, val removed: Int, val lines: List<CcLine>)
data class CcOption(val label: String, val description: String, val recommended: Boolean)
data class CcQuestion(val text: String, val header: String, val multi: Boolean, val options: List<CcOption>)

/** [deadline] is on this phone's clock (elapsedRealtime). */
data class CcCard(val id: String, val session: String, val project: String, val folder: String, val kind: String,
    val tool: String, val message: String, val reason: String, val text: String, val file: CcDiff?,
    val questions: List<CcQuestion>, val can: Boolean, val why: String, val deadline: Long)

object Claude {
    private fun <T> JSONArray?.map(make: (JSONObject) -> T): List<T> =
        (0 until (this?.length() ?: 0)).mapNotNull { i -> this?.optJSONObject(i)?.let(make) }

    private fun JSONObject.text(name: String) = if (isNull(name)) "" else optString(name)

    fun board(o: JSONObject) = CcBoard(
        o.optJSONArray("sessions").map {
            CcSession(it.text("id"), it.text("project"), it.text("folder"), it.text("state"), it.optLong("since"),
                it.text("request"), it.text("final"), it.optBoolean("finalCut"))
        },
        o.optJSONArray("cards").let { a -> (0 until (a?.length() ?: 0)).map { a!!.optString(it) } },
        o.optJSONArray("recent").map { CcNote(it.optLong("at"), it.text("project"), it.text("text")) },
        o.optJSONArray("folders").map { CcFolder(it.text("id"), it.text("name"), it.text("path")) },
        o.optBoolean("pinSet"))

    fun items(a: JSONArray?) = a.map {
        CcItem(it.optLong("n"), it.optLong("at"), it.text("kind"), it.text("title"), it.text("text"), it.optBoolean("cut"))
    }

    fun card(o: JSONObject) = CcCard(o.text("id"), o.text("session"), o.text("project"), o.text("folder"), o.text("kind"),
        o.text("tool"), o.text("message"), o.text("reason"), o.text("text"),
        o.optJSONObject("file")?.let { f ->
            CcDiff(f.text("path"), f.text("note"), f.optInt("added"), f.optInt("removed"),
                f.optJSONArray("lines").map { CcLine(it.text("sign"), it.text("text")) })
        },
        o.optJSONArray("questions").map { q ->
            CcQuestion(q.text("text"), q.text("header"), q.optBoolean("multi"),
                q.optJSONArray("options").map { CcOption(it.text("label"), it.text("description"), it.optBoolean("recommended")) })
        },
        o.optBoolean("can"), o.text("why"), SystemClock.elapsedRealtime() + o.optInt("left") * 1000L)

    fun state(state: String) = when (state) {
        "working" -> "Working"
        "needs" -> "Needs you"
        "pc" -> "Waiting on PC"
        "done" -> "Done"
        "error" -> "Error"
        "stopped" -> "Stopped"
        else -> "Idle"
    }

    /** Short words for a refused answer. */
    fun reason(reason: String) = when (reason) {
        "pin" -> "That PIN is not right."
        "pinlocked" -> "Too many wrong PINs. Wait 5 minutes or answer on your PC."
        "onpc" -> "This one has to be answered on your PC."
        "gone" -> "That was already answered."
        "answerall" -> "Answer every question first."
        "noclaude" -> "Claude Code was not found on your PC."
        else -> Words.reason(reason)
    }
}
