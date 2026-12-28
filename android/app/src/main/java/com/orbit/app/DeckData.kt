package com.orbit.app

import org.json.JSONObject

/** A key as the phone knows it: no paths and no commands. */
data class DeckKey(val id: String, val page: String, val name: String, val color: String, val icon: String, val kind: String, val sub: String, val art: String = "", val steps: List<MacroStep> = emptyList())

/** One thing a shortcut does: open a key, set the volume, or open the most played game. */
data class MacroStep(val keyId: String = "", val volume: Int = -1, val top: String = "")

data class Deck(
    val keys: List<DeckKey> = emptyList(), val volume: Int = 0, val muted: Boolean = false,
    val locked: Boolean = false, val canUndo: Boolean = false, val loaded: Boolean = false,
) {
    fun page(name: String) = keys.filter { it.page == name }

    companion object {
        fun from(o: JSONObject): Deck {
            val list = o.optJSONArray("keys")
            val keys = (0 until (list?.length() ?: 0)).map { list!!.getJSONObject(it) }.map {
                DeckKey(it.getString("id"), it.getString("page"), it.getString("name"), it.getString("color"),
                    it.getString("icon"), it.getString("kind"), it.optString("sub"), it.optString("art"), it.optJSONArray("steps")?.let { a ->
                    (0 until a.length()).map(a::getJSONObject).map { s -> MacroStep(s.optString("keyId"), s.optInt("volume", -1), s.optString("top")) }
                } ?: emptyList())
            }
            return Deck(keys, o.optInt("volume"), o.optBoolean("muted"), o.optBoolean("locked"), o.optBoolean("canUndo"), true)
        }
    }
}

data class CatalogItem(val cid: String, val name: String, val kind: String) {
    companion object {
        fun list(o: JSONObject): List<CatalogItem> {
            val items = o.optJSONArray("items") ?: return emptyList()
            return (0 until items.length()).map { items.getJSONObject(it) }
                .map { CatalogItem(it.getString("cid"), it.getString("name"), it.getString("kind")) }
        }
    }
}

/** [token] is empty once the PC has accepted and is counting down until [until]. */
data class Power(val name: String, val kind: String, val token: String, val until: Long = 0)

object Words {
    /** A short sentence for each way the PC can say no. */
    fun reason(code: String) = when {
        code == "locked" -> "PC is locked"
        code == "bad_picture" -> "That picture could not be used."
        code == "denied" -> "Not added: denied on the PC."
        code == "busy" -> "Your PC already has a question open."
        code == "not_installed" -> "That app is not installed on your PC."
        code == "expired" -> "Too slow. Tap the key again."
        code == "unknown_key" || code == "unknown_item" -> "Your PC no longer has that."
        code.startsWith("failed:") -> "Some steps did not run: ${code.removePrefix("failed:").trim()}"
        code == "gone" -> "That story is no longer in the list."
        code == "no_audio" -> "Your PC has no sound device."
        else -> "Your PC could not do that."
    }
}
