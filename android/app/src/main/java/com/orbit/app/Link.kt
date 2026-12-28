package com.orbit.app

import android.os.Build
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

enum class Status { NOT_PAIRED, PAIRING, SEARCHING, CONNECTED, REFUSED }

data class LinkState(val status: Status, val pcName: String = "", val note: String = "")

/** Keeps the one connection to the PC while ORBIT is on screen. */
class Link(private val vault: Vault) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutable = MutableStateFlow(initial())
    val state = mutable.asStateFlow()

    /** What happened to the last quick key; empty when there is nothing to say. */
    val notice = MutableStateFlow("")
    private var clearing: Job? = null

    fun say(text: String) {
        notice.value = text
        clearing?.cancel()
        clearing = scope.launch { delay(6000); notice.value = "" }
    }

    private var job: Job? = null
    private var visible = false
    private val wake = Channel<Unit>(Channel.CONFLATED)
    @Volatile private var wire: Wire? = null
    private val waiting = ConcurrentHashMap<Long, (JSONObject?) -> Unit>()
    private val ids = AtomicLong(1)

    val deck = MutableStateFlow(Deck())
    /** Logos by hash, fetched from the PC once. */
    val art = MutableStateFlow<Map<String, ImageBitmap>>(emptyMap())
    val catalog = MutableStateFlow<List<CatalogItem>?>(null)
    /** When the Undo bar goes away; 0 when there is nothing to show. */
    val undoUntil = MutableStateFlow(0L)
    /** A shut down or restart that is waiting for the second tap, or counting down on the PC. */
    val power = MutableStateFlow<Power?>(null)

    // Claude Code: in memory only.
    val board = MutableStateFlow(CcBoard())
    /** Whether something is playing on the PC. Nothing else about it is known here. */
    val playing = MutableStateFlow(false)
    /** How the PC is doing, while Cockpit asks. */
    val pc = MutableStateFlow<PcStats?>(null)

    fun loadPc() = send("pcStats")
    val cards = MutableStateFlow<Map<String, CcCard>>(emptyMap())
    val feed = MutableStateFlow(CcFeed())
    /** The full text of one feed item, while its window is open. */
    val fullText = MutableStateFlow<String?>(null)
    @Volatile private var watching = ""

    fun watch(session: String) {
        watching = session
        if (feed.value.session != session) feed.value = CcFeed(session)
        send("claudeWatch", "session" to session)
    }

    fun loadFull(session: String, item: Long) {
        fullText.value = null
        send("claudeFull", "id" to ids.incrementAndGet(), "session" to session, "item" to item)
    }

    fun answer(card: String, choice: String, note: String = "", answers: Map<String, String> = emptyMap(), pin: String = "") {
        val fields = mutableListOf<Pair<String, Any>>("card" to card, "choice" to choice)
        if (note.isNotBlank()) fields.add("note" to note)
        if (answers.isNotEmpty()) fields.add("answers" to JSONObject(answers))
        if (pin.isNotEmpty()) fields.add("pin" to pin)
        ask("claudeAnswer", *fields.toTypedArray()) { reply ->
            if (reply == null) return@ask
            say(if (!reply.optBoolean("ok")) Claude.reason(reply.optString("reason")) else if (choice == "pc") "Answer it on your PC." else "Sent to Claude.")
        }
    }

    fun newSession(folder: CcFolder) {
        say("Starting Claude Code in ${folder.name}…")
        ask("claudeNew", "folder" to folder.id, timeoutMs = 10_000) { reply ->
            if (reply != null) say(if (reply.optBoolean("ok")) "Started on your PC. It shows here after your first request." else Claude.reason(reply.optString("reason")))
        }
    }

    private fun send(type: String, vararg fields: Pair<String, Any>) {
        val w = wire ?: return
        scope.launch { runCatching { w.send(type, *fields) } }
    }

    private fun clearClaude() {
        board.value = CcBoard()
        cards.value = emptyMap()
        feed.value = CcFeed(watching)
        fullText.value = null
    }

    /** Set by the Discover store, which keeps what the PC sends. */
    var onDiscover: (JSONObject) -> Unit = {}

    /** Quiet on purpose: the first fetch can take a while, and the screen shows how old its lists are. */
    fun loadDiscover() {
        val w = wire ?: return
        scope.launch { runCatching { w.send("discover", "id" to ids.incrementAndGet()) } }
    }

    private var refreshing = 0L

    /** The Refresh button. */
    fun refreshDiscover() {
        val w = wire
        if (w == null || mutable.value.status != Status.CONNECTED) {
            say("Not sent: your PC is not connected.")
            return
        }
        say("Checking for new stories…")
        refreshing = ids.incrementAndGet()
        val id = refreshing
        scope.launch { runCatching { w.send("discover", "id" to id, "force" to true) } }
    }

    fun openOnPc(id: String) {
        say("Opening on your PC…")
        ask("openItem", "cid" to id) { reply -> if (reply != null) report(reply, "Opened on your PC") }
    }

    private fun initial() = vault.load()?.let { LinkState(Status.SEARCHING, it.pcName) } ?: LinkState(Status.NOT_PAIRED)

    fun start() {
        visible = true
        if (job?.isActive != true && vault.load() != null) job = scope.launch { run() }
    }

    fun stop() {
        visible = false
        job?.cancel()
        wire?.close()
        wire = null
    }

    /** The network changed: retry now instead of waiting. */
    fun nudge() { wake.trySend(Unit) }

    fun forget() {
        job?.cancel()
        wire?.close()
        vault.clear()
        deck.value = Deck()
        notice.value = ""
        mutable.value = LinkState(Status.NOT_PAIRED)
        AppLog.add("Pairing removed from this phone")
    }

    fun pair(text: String) {
        val info = PairingInfo.parse(text)
        if (info == null) {
            mutable.value = LinkState(Status.NOT_PAIRED, note = "That is not a Puffy pairing code.")
            AppLog.add("Scanned or pasted text was not a pairing code")
            return
        }
        job?.cancel()
        wire?.close()
        mutable.value = LinkState(Status.PAIRING, info.pcName)
        job = scope.launch {
            var note = "Could not reach the PC. Check both are on the same Wi-Fi."
            for (host in info.hosts) {
                try {
                    Wire.open(host, info.port, info.fingerprint, 4000).use { w ->
                        w.send("pair", "code" to info.code, "name" to Build.MODEL)
                        val answer = w.read()
                        if (answer.optString("t") == "paired") {
                            vault.save(Paired(info.pcId, info.pcName, info.fingerprint, info.port, info.udpPort,
                                answer.getString("deviceId"), answer.getString("key"), host))
                            AppLog.add("Paired with ${info.pcName} at $host")
                        } else note = "The PC refused the code. Make a new QR code and try again."
                    }
                    break
                } catch (e: Exception) {
                    ensureActive()
                    AppLog.add("Pairing with $host failed: ${e.javaClass.simpleName}")
                }
            }
            if (vault.load()?.pcId == info.pcId) run()
            else {
                AppLog.add("Not paired: $note")
                mutable.value = LinkState(Status.NOT_PAIRED, note = note)
            }
        }
    }

    /** Sends one request; [onReply] gets the PC's answer, or null if none came. */
    private fun ask(type: String, vararg fields: Pair<String, Any>, timeoutMs: Long = 4000, onReply: (JSONObject?) -> Unit = {}) {
        val w = wire
        if (w == null || mutable.value.status != Status.CONNECTED) {
            say("Not sent: your PC is not connected.")
            return
        }
        val id = ids.incrementAndGet()
        waiting[id] = onReply
        scope.launch {
            try {
                w.send(type, "id" to id, *fields)
                delay(timeoutMs)
                waiting.remove(id)?.let {
                    say("No answer from your PC.")
                    AppLog.add("No answer to $type")
                    it(null)
                }
            } catch (e: IOException) {
                waiting.remove(id)
                say("Not sent: the connection dropped.")
                w.close()
            }
        }
    }

    private fun report(reply: JSONObject, done: String) {
        say(if (reply.optBoolean("ok")) done else Words.reason(reply.optString("reason")))
        AppLog.add("Request: ${if (reply.optBoolean("ok")) "ok" else reply.optString("reason").substringBefore(':')}")
    }

    /** The three Home keys. */
    fun press(action: String, name: String) {
        say("Opening $name…")
        ask("action", "action" to action) { reply -> if (reply != null) report(reply, "$name is opening on your PC.") }
    }

    /** Called when the PC says a deck key ran. */
    var onRan: (DeckKey) -> Unit = {}

    fun pressKey(key: DeckKey) {
        power.value = null
        say(if (key.kind == "lock") "Locking…" else "Sent: ${key.name}")
        val started = SystemClock.elapsedRealtime()
        ask("press", "keyId" to key.id, timeoutMs = if (key.kind == "macro") 30_000 else 4000) { reply ->
            if (reply == null) return@ask
            if (reply.optString("reason") == "confirm") {
                say("Confirm below.")
                power.value = Power(key.name, key.kind, reply.optString("token"))
            } else {
                report(reply, "Done: ${key.name}")
                if (reply.optBoolean("ok")) onRan(key)
                AppLog.add("Key took ${SystemClock.elapsedRealtime() - started} ms")
            }
        }
    }

    fun confirmPower() {
        val asked = power.value ?: return
        ask("confirm", "token" to asked.token) { reply ->
            if (reply?.optBoolean("ok") == true && asked.kind == "closetabs") {
                power.value = null
                say("Closing everything on your PC.")
            } else if (reply?.optBoolean("ok") == true) {
                power.value = asked.copy(token = "", until = SystemClock.elapsedRealtime() + 10_000)
                say("Your PC is counting down.")
            } else {
                power.value = null
                if (reply != null) report(reply, "")
            }
        }
    }

    fun cancelPower() {
        val asked = power.value
        power.value = null
        if (asked != null && asked.token.isEmpty()) ask("cancelPower") { if (it != null) say("Cancelled.") } else say("Cancelled.")
    }

    fun control(action: String) = ask("control", "action" to action) { reply ->
        if (reply == null) return@ask
        if (reply.optBoolean("ok")) deck.value = deck.value.copy(volume = reply.optInt("volume"), muted = reply.optBoolean("muted"))
        else report(reply, "")
    }

    fun edit(op: String, keyId: String = "", vararg extra: Pair<String, Any>) {
        undoUntil.value = if (op == "remove") SystemClock.elapsedRealtime() + 5_000 else 0
        ask("edit", "op" to op, "keyId" to keyId, *extra) { reply -> if (reply != null && !reply.optBoolean("ok")) report(reply, "") }
    }

    /** Puts [keyId] where [targetId] is, on the same page. Shown at once; the PC then saves it. */
    fun move(keyId: String, targetId: String) {
        val keys = deck.value.keys
        val moving = keys.firstOrNull { it.id == keyId } ?: return
        val page = keys.filter { it.page == moving.page }
        val index = page.indexOfFirst { it.id == targetId }
        if (index < 0) return
        val order = (page - moving).toMutableList().apply { add(index.coerceAtMost(size), moving) }.iterator()
        deck.value = deck.value.copy(keys = keys.map { if (it.page == moving.page) order.next() else it })
        edit("move", keyId, "index" to index)
    }

    /** [png] null means go back to the normal logo. */
    fun setArt(keyId: String, png: ByteArray?) = ask("setArt", "keyId" to keyId,
        "data" to (png?.let { Base64.encodeToString(it, Base64.NO_WRAP) } ?: ""), timeoutMs = 10_000) { reply ->
        if (reply != null) report(reply, if (png == null) "Using the normal logo." else "Logo saved.")
    }

    fun loadCatalog() {
        catalog.value = null
        ask("catalog", timeoutMs = 30_000)
    }

    /** Asks for a new key. Nothing is added until someone allows it on the PC. */
    fun requestAdd(page: String, item: CatalogItem?) {
        say(if (item == null) "Choose the website on your PC." else "Waiting for Allow on your PC…")
        val fields = if (item == null) arrayOf<Pair<String, Any>>("page" to page) else arrayOf("page" to page, "cid" to item.cid)
        ask(if (item == null) "web" else "add", *fields, timeoutMs = 7 * 60_000L) { reply ->
            if (reply != null) report(reply, "Key added.")
        }
    }

    /** Asks to change what a shortcut does. The PC shows the list and waits for Allow. */
    fun setSteps(keyId: String, steps: List<MacroStep>) {
        val list = JSONArray()
        steps.forEach { s ->
            list.put(JSONObject().apply {
                if (s.keyId.isNotEmpty()) put("keyId", s.keyId)
                if (s.volume >= 0) put("volume", s.volume)
                if (s.top.isNotEmpty()) put("top", s.top)
            })
        }
        say("Waiting for Allow on your PC…")
        ask("setSteps", "keyId" to keyId, "steps" to list, timeoutMs = 90_000) { reply ->
            if (reply != null) report(reply, "Shortcut saved.")
        }
    }

    fun editMacroOnPc(keyId: String) =
        ask("editMacro", "keyId" to keyId) { reply -> if (reply != null) report(reply, "Change the steps on your PC.") }

    private suspend fun run() {
        var failures = 0
        while (currentCoroutineContext().isActive) {
            val paired = vault.load() ?: return
            mutable.value = LinkState(Status.SEARCHING, paired.pcName)
            try {
                val w = find(paired)
                if (w != null) {
                    failures = 0
                    session(w, paired)
                } else failures++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Refused) {
                AppLog.add("The PC says this phone is not paired")
                mutable.value = LinkState(Status.REFUSED, paired.pcName)
                return
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                failures++
                val problem = e.javaClass.simpleName
                if (problem != lastProblem) AppLog.add("Connection lost: $problem")
                lastProblem = problem
            }
            if (!visible) return
            mutable.value = LinkState(Status.SEARCHING, paired.pcName)
            val wait = minOf(8000L, 500L shl minOf(failures, 4))
            withTimeoutOrNull(wait) { wake.receive() }
        }
    }

    private class Refused : Exception()

    private fun tryOpen(host: String, p: Paired): Wire? =
        runCatching { Wire.open(host, p.port, p.fingerprint, 2000) }.getOrNull()

    private var searches = 0
    private var lastProblem = ""

    private suspend fun find(p: Paired): Wire? {
        tryOpen(p.lastHost, p)?.let { return it }
        Finder.broadcast(p)?.let { host ->
            tryOpen(host, p)?.let { AppLog.add("Found the PC by broadcast at $host"); moved(p, host); return it }
        }
        // A full scan is heavier, so only every third failed round.
        if (searches++ % 3 == 0) {
            for (host in Finder.scan(p)) {
                tryOpen(host, p)?.let { AppLog.add("Found the PC by searching at $host"); moved(p, host); return it }
            }
            AppLog.add("PC not found yet")
        }
        return null
    }

    private fun moved(p: Paired, host: String) = vault.save(p.copy(lastHost = host))

    private suspend fun session(w: Wire, p: Paired) {
        w.use {
            val host = vault.load()?.lastHost
            w.send("hello", "deviceId" to p.deviceId, "key" to p.key)
            val answer = w.read()
            if (answer.optString("t") != "welcome") {
                if (answer.optString("reason") == "unpaired") throw Refused()
                return
            }
            currentCoroutineContext().ensureActive()
            wire = w
            searches = 0
            lastProblem = ""
            w.readTimeout(6000)
            mutable.value = LinkState(Status.CONNECTED, p.pcName)
            AppLog.add("Connected to ${p.pcName} at $host")
            w.send("getDeck")
            w.send("claude")
            if (watching.isNotEmpty()) w.send("claudeWatch", "session" to watching)
            val pinger = scope.launch {
                while (isActive) {
                    if (runCatching { w.send("ping", "id" to SystemClock.elapsedRealtime()) }.isFailure) {
                        w.close()
                        break
                    }
                    delay(1000)
                }
            }
            val times = mutableListOf<Long>()
            try {
                while (true) {
                    val message = w.read()
                    val took = SystemClock.elapsedRealtime() - message.optLong("id")
                    when (message.optString("t")) {
                        "pong" -> {
                            playing.value = message.optBoolean("playing")
                            if (message.has("volume")) deck.value = deck.value.copy(volume = message.optInt("volume"),
                                muted = message.optBoolean("muted"), locked = message.optBoolean("locked"))
                            times.add(took)
                            if (times.size == 30) {
                                AppLog.add("Round trip ms: min ${times.min()}, avg ${times.average().toInt()}, max ${times.max()}")
                                times.clear()
                            }
                        }
                        "deck" -> {
                            deck.value = Deck.from(message)
                            deck.value.keys.map { it.art }.filter { it.isNotEmpty() && it !in art.value }.distinct()
                                .forEach { w.send("art", "art" to it) }
                        }
                        "art" -> Logo.decode(message.optString("data"))?.let { art.value = art.value + (message.optString("art") to it) }
                        "discover" -> {
                            onDiscover(message)
                            if (message.optLong("id") == refreshing) say("Checked just now")
                        }
                        "catalog" -> {
                            catalog.value = CatalogItem.list(message)
                            waiting.remove(message.optLong("id"))
                        }
                        "claudeCard" -> message.optJSONObject("ask")?.let {
                            val card = Claude.card(it)
                            cards.value = cards.value + (card.id to card)
                        }
                        "claude" -> message.optJSONObject("board")?.let {
                            val fresh = Claude.board(it)
                            board.value = fresh
                            cards.value = cards.value.filterKeys { id -> id in fresh.cards }
                        }
                        "claudeFeed" -> if (message.optString("session") == watching)
                            feed.value = CcFeed(watching, Claude.items(message.optJSONArray("feed")))
                        "pcStats" -> pc.value = message.optJSONObject("stats")?.let(PcStats::parse)
                        "claudeText" -> fullText.value = message.optString("text")
                        "result" -> waiting.remove(message.optLong("id"))?.invoke(message)
                    }
                }
            } finally {
                pinger.cancel()
                waiting.clear()
                power.value = null
                playing.value = false
                pc.value = null
                wire = null
                clearClaude()
            }
        }
    }
}
