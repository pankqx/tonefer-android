package com.pankqx.tonefer.nearby

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import com.pankqx.tonefer.ToneferApp
import com.pankqx.tonefer.data.Pairing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/** Someone on this network right now. */
data class Near(val id: String, val name: String, val laptop: Boolean, val host: String, val port: Int)

/** Someone this phone has connected with. [key] is shared with their phone only. */
data class Contact(val id: String, val name: String, val key: String, val added: Long)

/** One file inside a message. [uri] is where it lives on this phone, or null if it didn't make it. */
data class Shared(val name: String, val mime: String, val size: Long, val uri: String?) {
    val isMedia get() = mime.startsWith("image/") || mime.startsWith("video/")
}

enum class MsgState { MOVING, DONE, PARTIAL, STOPPED }

data class Msg(
    val id: String, val mine: Boolean, val time: Long,
    val text: String? = null,
    val label: String = "", val files: List<Shared> = emptyList(), val count: Int = 0, val bytes: Long = 0,
    val state: MsgState = MsgState.DONE, val note: String? = null,
)

/** A transfer in progress. [id] is the message it belongs to. */
data class Move(val id: String, val person: String, val name: String, val sending: Boolean, val label: String, val bytes: Long, val total: Long, val bps: Double, val done: Int, val count: Int) {
    val progress get() = if (total > 0) (bytes.toFloat() / total).coerceIn(0f, 1f) else if (count > 0) done.toFloat() / count else 0f
    val percent get() = (progress * 100).toInt()
}

/** Someone asking to connect to this phone. */
data class Ask(val id: String, val name: String, val code: String)

/** This phone asking someone. [code] appears once both sides have swapped keys. */
data class Asking(val id: String, val name: String, val code: String?)

/** Things already chosen, waiting for a tap on who gets them. */
class Tray(val picks: List<Pick>, val zip: Boolean, val text: String? = null) {
    val label get() = if (text != null) "Your note" else Pick.describe(picks)
    val bytes get() = picks.sumOf { maxOf(0L, it.size) }
}

/** People nearby, saved people, their chats and the transfers with them. Works only on the local network. */
class Nearby(private val app: ToneferApp) : NearbyCore.Listener {
    private val dir = File(app.filesDir, "nearby").apply { mkdirs() }
    private val io = Dispatchers.IO

    private val _near = MutableStateFlow<List<Near>>(emptyList())
    val near: StateFlow<List<Near>> = _near.asStateFlow()
    private val _contacts = MutableStateFlow<List<Contact>>(emptyList())
    val contacts: StateFlow<List<Contact>> = _contacts.asStateFlow()
    private val _chats = MutableStateFlow<Map<String, List<Msg>>>(emptyMap())
    val chats: StateFlow<Map<String, List<Msg>>> = _chats.asStateFlow()
    private val _asks = MutableStateFlow<List<Ask>>(emptyList())
    val asks: StateFlow<List<Ask>> = _asks.asStateFlow()
    private val _asking = MutableStateFlow<Asking?>(null)
    val asking: StateFlow<Asking?> = _asking.asStateFlow()
    private val _moves = MutableStateFlow<List<Move>>(emptyList())
    val moves: StateFlow<List<Move>> = _moves.asStateFlow()
    private val _unread = MutableStateFlow<Map<String, Int>>(emptyMap())
    val unread: StateFlow<Map<String, Int>> = _unread.asStateFlow()
    private val _notices = MutableSharedFlow<String>(extraBufferCapacity = 8)
    /** Short messages for the screen. */
    val notices = _notices.asSharedFlow()
    val tray = MutableStateFlow<Tray?>(null)

    /** The chat on screen, so its messages don't count as unread. */
    @Volatile var openChat: String? = null
        set(v) { field = v; if (v != null) _unread.update { it - v } }

    private var core: NearbyCore? = null
    private var stopping: Job? = null
    private val sendLocks = ConcurrentHashMap<String, Mutex>()
    private val retry = ConcurrentHashMap<String, List<Pick>>()
    private val speeds = ConcurrentHashMap<String, Speed>()

    private class Speed { var at = 0L; var bytes = 0L; var bps = 0.0 }

    init { load() }

    // ------------------------------------------------------------------ on while the app is open

    private val multicast by lazy {
        app.applicationContext.getSystemService(WifiManager::class.java).createMulticastLock("tonefer:nearby").apply { setReferenceCounted(false) }
    }

    init {
        // Hold the CPU and Wi‑Fi awake exactly as long as something is moving.
        @Suppress("DEPRECATION")
        val wifi = app.applicationContext.getSystemService(WifiManager::class.java).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "tonefer:nearby").apply { setReferenceCounted(false) }
        val wake = app.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tonefer:nearby").apply { setReferenceCounted(false) }
        app.scope.launch {
            _moves.map { it.isNotEmpty() }.distinctUntilChanged().collect { busy ->
                try {
                    if (busy) { wake.acquire(6 * 60 * 60 * 1000L); wifi.acquire(); NearbyService.start(app) }
                    else { if (wake.isHeld) wake.release(); if (wifi.isHeld) wifi.release() }
                } catch (_: Exception) { }
            }
        }
        app.scope.launch { app.settings.state.map { it.visible }.distinctUntilChanged().collect { core?.setVisible(it) } }
        app.scope.launch { app.settings.state.map { it.myName }.distinctUntilChanged().collect {
            if (it.isBlank()) return@collect
            // The first username was just chosen: start looking now.
            if (core == null && app.inForeground) enter() else core?.setName(it)
        } }
    }

    fun enter() {
        stopping?.cancel()
        app.scope.launch(io) {
            synchronized(this@Nearby) {
                if (core != null || app.settings.current.myName.isBlank()) return@synchronized
                try {
                    // Kept before starting: people can be found within milliseconds.
                    val c = NearbyCore(app.client.device, app.settings.current.myName, this@Nearby, LanNet(app))
                    core = c
                    c.setVisible(app.settings.current.visible)
                    c.start()
                    onPeers()
                    runCatching { multicast.acquire() }
                } catch (e: Exception) { core = null; _notices.tryEmit("Couldn't start looking for people nearby") }
            }
        }
    }

    /** Leaving the app: stay a moment (a file picker counts as leaving), then go invisible. */
    fun leave() {
        stopping?.cancel()
        stopping = app.scope.launch(io) {
            delay(90_000)
            while (_moves.value.isNotEmpty()) delay(2_000)
            synchronized(this@Nearby) { core?.stop(); core = null; runCatching { multicast.release() } }
        }
    }

    // ------------------------------------------------------------------ people

    fun isNear(id: String) = _near.value.any { it.id == id }

    fun contact(id: String) = _contacts.value.firstOrNull { it.id == id }

    /** Asks someone to connect. [then] runs once they accept. For a laptop this pairs it. */
    fun connect(n: Near, then: () -> Unit) {
        if (_asking.value != null) return
        _asking.value = Asking(n.id, n.name, null)
        app.scope.launch(io) {
            try {
                val c = core ?: throw IOException("Open Tonefer again")
                val p = c.peer(n.id) ?: throw IOException("${n.name} isn't nearby any more")
                val yes = c.connect(p, object : NearbyCore.Asking {
                    override fun onCode(code: String) { _asking.update { it?.copy(code = code) } }
                    override fun stillWanted() = _asking.value?.id == n.id
                })
                if (n.laptop) {
                    val pair = Pairing.fromStored(yes.getString("pair"), p.host, p.port, n.name) ?: throw IOException("The laptop sent a bad key")
                    app.settings.update { it.copy(pairing = pair) }
                    app.client.reconnect()
                }
                _asking.value = null
                withContext(Dispatchers.Main) { then() }
            } catch (e: Exception) {
                val wanted = _asking.value != null
                _asking.value = null
                // They asked at the same moment: their question is on screen instead.
                if (wanted && e.message != NearbyCore.CROSSED) _notices.tryEmit(if (e is NearbyCore.Refused) e.message ?: "They declined" else "Couldn't connect to ${n.name}. Check you're on the same Wi‑Fi or hotspot.")
            }
        }
    }

    fun stopAsking() { _asking.value = null }

    fun answer(a: Ask, yes: Boolean) {
        _asks.update { l -> l.filterNot { it.id == a.id } }
        core?.answer(a.id, yes)    // no network here: their phone picks the answer up
    }

    /** Opening a chat: if they removed this phone (or reinstalled), offer to connect again. */
    fun verify(id: String, onLost: () -> Unit) {
        app.scope.launch(io) {
            val known = try { core?.check(id) } catch (_: IOException) { null }
            if (known == false) withContext(Dispatchers.Main) { onLost() }
        }
    }

    fun forget(id: String) {
        _contacts.update { l -> l.filterNot { it.id == id } }
        saveContacts()
        clear(id)
    }

    // ------------------------------------------------------------------ chats

    fun clear(id: String) {
        _chats.update { it - id }
        File(dir, "chat-$id.json").delete()
    }

    fun delete(id: String, msg: Msg) = edit(id) { l -> l.filterNot { it.id == msg.id } }

    private fun edit(id: String, change: (List<Msg>) -> List<Msg>) {
        _chats.update { it + (id to change(it[id].orEmpty())) }
        save(id)
    }

    private fun editMsg(id: String, msg: String, change: (Msg) -> Msg) = edit(id) { l -> l.map { if (it.id == msg) change(it) else it } }

    /** Deletes received files from the phone. The message stays, without them. */
    fun deleteFiles(id: String, m: Msg, which: Set<Int>) {
        app.scope.launch(io) {
            val gone = which.filter { i ->
                try { app.contentResolver.delete(android.net.Uri.parse(m.files[i].uri), null, null); true } catch (_: Exception) { false }
            }.toSet()
            editMsg(id, m.id) { it.copy(files = it.files.filterIndexed { i, _ -> i !in gone }) }
            if (gone.size < which.size) _notices.tryEmit("${which.size - gone.size} couldn't be deleted")
        }
    }

    fun sendText(id: String, text: String) {
        if (text.length > NearbyCore.MAX_TEXT) { _notices.tryEmit("That's too long for a message. Send it as a file."); return }
        val m = Msg(NearbyCore.newId(), true, System.currentTimeMillis(), text = text, state = MsgState.MOVING)
        edit(id) { it + m }
        app.scope.launch(io) { pushText(id, m) }
    }

    private suspend fun pushText(id: String, m: Msg) {
        var error: String? = "Not nearby"
        for (i in 0 until 3) {
            try { (core ?: break).sendText(id, m.id, m.text.orEmpty()); error = null; break }
            catch (e: NearbyCore.Refused) { error = e.message; break }
            catch (_: IOException) { delay(700) }
        }
        editMsg(id, m.id) { it.copy(state = if (error == null) MsgState.DONE else MsgState.STOPPED, note = error) }
    }

    /** Sends the tray's contents to one person and empties it. */
    fun sendTray(id: String) {
        val t = tray.value ?: return
        tray.value = null
        if (t.text != null) sendText(id, t.text) else send(id, t.picks, t.zip)
    }

    fun send(id: String, picks: List<Pick>, zip: Boolean = false) {
        if (picks.isEmpty()) return
        val label = Pick.describe(picks)
        val list = if (zip) listOf(Zips.pack(zipName(picks), picks)) else picks
        val total = picks.sumOf { maxOf(0L, it.size) }
        val m = Msg(NearbyCore.newId(), true, System.currentTimeMillis(), label = label,
            files = list.map { Shared(it.name, it.mime, if (zip) total else it.size, it.uri) }, count = list.size, bytes = total, state = MsgState.MOVING)
        edit(id) { it + m }
        run(id, m, list)
    }

    /** "Send again" for what didn't arrive. Works until Tonefer is closed; after that, pick the files again. */
    fun canRetry(m: Msg) = m.mine && m.state != MsgState.MOVING && (m.text != null || retry.containsKey(m.id))

    fun again(id: String, m: Msg) {
        if (m.text != null) {
            editMsg(id, m.id) { it.copy(state = MsgState.MOVING, note = null) }
            app.scope.launch(io) { pushText(id, m) }
            return
        }
        val left = retry.remove(m.id) ?: return
        // The rest goes as a new batch; the old message keeps what did arrive.
        if (left.size == m.count) delete(id, m) else editMsg(id, m.id) { it.copy(state = MsgState.PARTIAL, note = null) }
        send(id, left)
    }

    private fun run(id: String, m: Msg, list: List<Pick>) {
        app.scope.launch(io) {
            sendLocks.getOrPut(id) { Mutex() }.withLock {
                val name = contact(id)?.name ?: "them"
                val failed = ArrayList<Pick>()
                val reached = HashSet<Int>()
                var why: String? = null
                move(Move(m.id, id, name, true, m.label, 0, m.bytes, 0.0, 0, m.count))
                try {
                    val c = core ?: throw IOException("Not nearby")
                    c.sendFiles(id, m.id, m.label, list.map { p -> NearbyCore.FileOut(p.name, p.mime, p.path, p.size) { p.open() } }, object : NearbyCore.Sending {
                        override fun onProgress(bytes: Long) = progress(m.id, bytes)
                        override fun onFile(index: Int, ok: Boolean) {
                            if (ok) reached += index
                            _moves.update { l -> l.map { if (it.id == m.id) it.copy(done = index + 1) else it } }
                        }
                    })
                } catch (e: NearbyCore.Refused) { why = e.message }
                catch (_: Exception) { why = if (isNear(id)) "The connection dropped" else "$name isn't nearby" }
                list.forEachIndexed { i, p -> if (i !in reached) failed += p }
                _moves.update { l -> l.filterNot { it.id == m.id } }
                speeds.remove(m.id)
                if (failed.isNotEmpty()) retry[m.id] = failed
                editMsg(id, m.id) {
                    it.copy(state = if (failed.isEmpty()) MsgState.DONE else if (reached.isEmpty()) MsgState.STOPPED else MsgState.PARTIAL,
                        note = if (failed.isEmpty()) null else why ?: "${failed.size} couldn't be read")
                }
            }
        }
    }

    fun stop(m: Move) { app.scope.launch(io) { core?.cancel(m.id) } }

    fun unzip(id: String, f: Shared) {
        app.scope.launch(io) {
            _notices.tryEmit("Unzipping…")
            try {
                val out = Zips.unpack(app, android.net.Uri.parse(f.uri), folder(id))
                if (out.isEmpty()) throw IOException()
                edit(id) { it + Msg(NearbyCore.newId(), false, System.currentTimeMillis(), label = "From ${f.name}", files = out, count = out.size, bytes = out.sumOf { s -> s.size }) }
            } catch (_: Exception) { _notices.tryEmit("Couldn't unzip ${f.name}") }
        }
    }

    private fun zipName(picks: List<Pick>): String {
        val root = picks[0].path.substringBefore('/', "")
        if (root.isNotEmpty() && picks.all { it.path.startsWith("$root/") }) return "$root.zip"
        return "Tonefer " + java.text.SimpleDateFormat("yyyy-MM-dd HH.mm", java.util.Locale.US).format(java.util.Date()) + ".zip"
    }

    // ------------------------------------------------------------------ progress

    private fun move(m: Move) = _moves.update { l -> l.filterNot { it.id == m.id } + m }

    private fun progress(id: String, bytes: Long) {
        val now = System.currentTimeMillis()
        val s = speeds.getOrPut(id) { Speed().also { it.at = now; it.bytes = bytes } }
        synchronized(s) {
            val dt = now - s.at
            if (dt < 250) return
            val v = (bytes - s.bytes) * 1000.0 / dt
            s.bps = if (s.bps == 0.0) v else s.bps * .7 + v * .3
            s.at = now
            s.bytes = bytes
        }
        _moves.update { l -> l.map { if (it.id == id) it.copy(bytes = bytes, bps = s.bps.coerceAtLeast(0.0)) else it } }
    }

    // ------------------------------------------------------------------ called by NearbyCore

    override fun onPeers() {
        _near.value = core?.peers().orEmpty().map { Near(it.id, it.name, it.isLaptop, it.host, it.port) }
        // A saved person who changed their name keeps their chat.
        var changed = false
        _contacts.update { l -> l.map { c -> _near.value.firstOrNull { it.id == c.id && it.name != c.name }?.let { changed = true; c.copy(name = it.name) } ?: c } }
        if (changed) saveContacts()
    }

    override fun onRequest(id: String, name: String, code: String) { _asks.update { l -> l.filterNot { it.id == id } + Ask(id, name, code) } }
    override fun onRequestGone(id: String) { _asks.update { l -> l.filterNot { it.id == id } } }

    override fun onContact(id: String, name: String, key: ByteArray) {
        if (_near.value.any { it.id == id && it.laptop }) return    // a laptop is saved as the pairing instead
        _contacts.update { l -> l.filterNot { it.id == id } + Contact(id, name, NearbyCore.b64(key), System.currentTimeMillis()) }
        saveContacts()
    }

    override fun keyOf(id: String): ByteArray? = contact(id)?.let { NearbyCore.unb64(it.key) }
    override fun knows(id: String, messageId: String) = _chats.value[id].orEmpty().any { it.id == messageId }

    override fun onText(id: String, messageId: String, text: String) {
        edit(id) { it + Msg(messageId, false, System.currentTimeMillis(), text = text) }
        arrived(id, text)
    }

    override fun onBatch(id: String, batch: String, label: String, count: Int, total: Long): Boolean {
        val free = try { StatFs(Environment.getExternalStorageDirectory().path).availableBytes } catch (_: Exception) { Long.MAX_VALUE }
        if (total + 60L * 1024 * 1024 > free) { _notices.tryEmit("Not enough space for what ${contact(id)?.name} is sending"); return false }
        val name = NearbyCore.clean(label)
        edit(id) { it + Msg(batch, false, System.currentTimeMillis(), label = name, count = count, bytes = total, state = MsgState.MOVING) }
        move(Move(batch, id, contact(id)?.name ?: "Someone", false, name, 0, total, 0.0, 0, count))
        return true
    }

    private fun folder(id: String) = if (app.settings.current.byPerson) contact(id)?.name else null

    override fun open(id: String, batch: String, index: Int, name: String, mime: String, path: String, size: Long): NearbyCore.Sink =
        MediaSink(app, name, trueMime(name, mime), folder(id), path)

    /** The file's ending decides what it is, not what the sender says: a "photo" must not open as an app. */
    private fun trueMime(name: String, claimed: String): String {
        val own = com.pankqx.tonefer.net.ToneferClient.guessMime(name)
        return if (own != "application/octet-stream") own
        else if (claimed.substringBefore('/') in setOf("image", "video", "audio")) claimed else own
    }

    override fun onProgress(id: String, batch: String, bytes: Long) = progress(batch, bytes)

    override fun onFile(id: String, batch: String, index: Int, name: String, mime: String, size: Long, where: String) {
        editMsg(id, batch) { it.copy(files = it.files + Shared(name, trueMime(name, mime), size, where)) }
        _moves.update { l -> l.map { if (it.id == batch) it.copy(done = it.done + 1) else it } }
    }

    override fun onBatchEnd(id: String, batch: String, complete: Boolean) {
        _moves.update { l -> l.filterNot { it.id == batch } }
        speeds.remove(batch)
        var got = 0
        var label = ""
        editMsg(id, batch) {
            got = it.files.size
            label = it.label
            it.copy(state = if (complete) MsgState.DONE else if (got == 0) MsgState.STOPPED else MsgState.PARTIAL, bytes = it.files.sumOf { f -> f.size })
        }
        if (got > 0) arrived(id, if (complete) "Sent you $label" else "$got of $label arrived")
    }

    private fun arrived(id: String, text: String) {
        if (openChat != id || !app.inForeground) _unread.update { it + (id to (it[id] ?: 0) + 1) }
        if (app.inForeground) {
            if (app.settings.current.vibrate) app.buzz()
            if (openChat != id) _notices.tryEmit("${contact(id)?.name}: ${text.take(80)}")
        }
        else if (app.settings.current.notify) NearbyService.arrived(app, id, contact(id)?.name ?: "Someone nearby", text)
    }

    // ------------------------------------------------------------------ kept on this phone

    private fun load() {
        try {
            val f = File(dir, "contacts.json")
            if (f.exists()) JSONArray(f.readText()).let { a ->
                _contacts.value = (0 until a.length()).map { a.getJSONObject(it) }.map { Contact(it.getString("id"), it.getString("name"), it.getString("key"), it.optLong("added")) }
            }
        } catch (_: Exception) { }
        val all = HashMap<String, List<Msg>>()
        for (c in _contacts.value) try {
            val f = File(dir, "chat-${c.id}.json")
            if (f.exists()) JSONArray(f.readText()).let { a -> all[c.id] = (0 until a.length()).map { read(a.getJSONObject(it)) } }
        } catch (_: Exception) { }
        _chats.value = all
    }

    private fun read(o: JSONObject): Msg {
        val fs = o.optJSONArray("files")
        val files = if (fs == null) emptyList() else (0 until fs.length()).map { fs.getJSONObject(it) }
            .map { Shared(it.getString("n"), it.getString("m"), it.optLong("s"), if (it.has("u")) it.getString("u") else null) }
        val state = MsgState.entries.firstOrNull { it.name == o.optString("state") } ?: MsgState.DONE
        return Msg(o.getString("id"), o.optBoolean("mine"), o.optLong("time"), if (o.has("text")) o.getString("text") else null,
            o.optString("label"), files, o.optInt("count"), o.optLong("bytes"),
            // Tonefer was closed in the middle of this one.
            if (state == MsgState.MOVING) (if (files.isEmpty() || o.optBoolean("mine")) MsgState.STOPPED else MsgState.PARTIAL) else state,
            if (o.has("note")) o.getString("note") else null)
    }

    private fun write(m: Msg) = JSONObject().put("id", m.id).put("mine", m.mine).put("time", m.time).put("label", m.label).put("count", m.count)
        .put("bytes", m.bytes).put("state", m.state.name).also { o ->
            m.text?.let { o.put("text", it) }
            m.note?.let { o.put("note", it) }
            if (m.files.isNotEmpty()) o.put("files", JSONArray().also { a ->
                m.files.forEach { f -> a.put(JSONObject().put("n", f.name).put("m", f.mime).put("s", f.size).also { x -> f.uri?.let { u -> x.put("u", u) } }) }
            })
        }

    private val saving = ConcurrentHashMap<String, Job>()

    /** Written half a second after the last change, so 500 arriving photos aren't 500 rewrites. */
    private fun save(id: String) {
        saving[id]?.cancel()
        saving[id] = app.scope.launch(io) {
            delay(500)
            val list = _chats.value[id] ?: return@launch
            store("chat-$id.json", JSONArray().also { a -> list.forEach { a.put(write(it)) } })
        }
    }

    private fun saveContacts() = store("contacts.json", JSONArray().also { a ->
        _contacts.value.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("key", it.key).put("added", it.added)) }
    })

    @Synchronized private fun store(name: String, data: JSONArray) {
        try {
            val tmp = File(dir, "$name.tmp")
            tmp.writeText(data.toString())
            tmp.renameTo(File(dir, name))
        } catch (_: Exception) { }
    }

    /** Shows fixed data. Used by screenshot tests only. */
    @androidx.annotation.VisibleForTesting
    fun preview(near: List<Near>, contacts: List<Contact>, chats: Map<String, List<Msg>>, moves: List<Move> = emptyList(), ask: Ask? = null) {
        _near.value = near; _contacts.value = contacts; _chats.value = chats; _moves.value = moves; _asks.value = listOfNotNull(ask)
    }
}
