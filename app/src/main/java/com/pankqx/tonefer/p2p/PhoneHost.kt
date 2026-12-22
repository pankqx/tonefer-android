package com.pankqx.tonefer.p2p

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import com.pankqx.tonefer.ToneferApp
import com.pankqx.tonefer.data.AppSettings
import com.pankqx.tonefer.data.Item
import com.pankqx.tonefer.service.Notifications
import com.pankqx.tonefer.util.Files
import com.pankqx.tonefer.util.Folders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Phone to phone. This phone becomes the "laptop": it shows a QR code, and other phones
 * (iPhone or Android, no app needed) scan it with the camera, open the Tonefer page served from
 * here and swap notes, photos, files and folders over this phone's hotspot. Same encryption as
 * with the laptop: the key travels only inside the QR code.
 *
 * Many phones can join the room. Each picks a name; anyone can send to everyone or privately to
 * one person. A guest code gives one person a private chat with this phone only. The room code
 * and the history are kept, so phones reconnect by themselves next time.
 */
class PhoneHost(private val app: ToneferApp) {

    data class State(
        val running: Boolean = false,
        val port: Int = 0,
        /** IPv4 addresses the other phone can reach, best first (hotspot before Wi‑Fi). */
        val addresses: List<String> = emptyList(),
        val chosen: String? = null,
        val key: String = "",
        val guests: Int = 0,
        val error: String? = null,
        val name: String = "",
    ) {
        val address get() = chosen?.takeIf { it in addresses } ?: addresses.firstOrNull()
        /** What the QR code holds. p=phone tells the page the other side is a phone. */
        val url get() = address?.let { "http://$it:$port/#k=$key&p=phone" }
        fun urlFor(guestKey: String) = address?.let { "http://$it:$port/#k=$guestKey&p=phone" }
    }

    data class Transfer(val id: String, val label: String, val name: String, val progress: Float, val bps: Double)

    /** A connected phone. [session] is a guest code id, or null for the room. */
    data class Person(val id: String, val name: String, val session: String?, val sessionName: String?)

    data class GuestCode(val id: String, val name: String, val key: String, val expires: Long, val online: Boolean)

    /** Who a message goes to: everyone in the room, one person, or a guest code. */
    data class Target(val session: String? = null, val to: String? = null, val label: String = "Everyone") {
        companion object { val EVERYONE = Target() }
    }

    /** A remembered person: their name, when they were last here, what they sent. */
    data class Contact(val id: String, val name: String, val session: String?, val last: Long, val online: Boolean)

    data class Usage(val received: Long, val receivedFiles: Int, val packed: Long, val history: Long, val messages: Int, val cache: Long)

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private val _items = MutableStateFlow<List<Item>>(emptyList())
    val items: StateFlow<List<Item>> = _items.asStateFlow()
    private val _transfers = MutableStateFlow<List<Transfer>>(emptyList())
    val transfers: StateFlow<List<Transfer>> = _transfers.asStateFlow()
    private val _people = MutableStateFlow<List<Person>>(emptyList())
    val people: StateFlow<List<Person>> = _people.asStateFlow()
    private val _codes = MutableStateFlow<List<GuestCode>>(emptyList())
    val codes: StateFlow<List<GuestCode>> = _codes.asStateFlow()
    private val _contacts = MutableStateFlow<List<Contact>>(emptyList())
    val contacts: StateFlow<List<Contact>> = _contacts.asStateFlow()
    private val _messages = MutableStateFlow<String?>(null)
    /** One-off messages for a toast (cleared by the screen after showing). */
    val messages: StateFlow<String?> = _messages.asStateFlow()

    private var core: HostCore? = null
    private val received = HashMap<String, File>()
    private var idleJob: Job? = null
    private var pruneJob: Job? = null
    private val wake by lazy {
        (app.getSystemService(android.content.Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tonefer:host").apply { setReferenceCounted(false) }
    }

    /** Kept between sessions: received files, history, guest codes. */
    val dir: File get() = File(app.filesDir, "p2p")

    init {
        // Name and history settings apply at once, also while running.
        app.scope.launch {
            app.settings.state.map { listOf(name(it), it.keepHistory, it.guestsDelete, it.byPerson) }.distinctUntilChanged().collect { v ->
                val n = v[0] as String
                core?.apply { setHostName(n); setKeepHistory(v[1] as Boolean); setGuestsMayDelete(v[2] as Boolean); setByPerson(v[3] as Boolean) }
                _state.update { it.copy(name = n) }
            }
        }
    }

    fun consumeMessage() { _messages.value = null }

    /** For screenshots and tests: show a state without opening a socket. */
    fun preview(state: State, items: List<Item> = emptyList(), transfers: List<Transfer> = emptyList(), people: List<Person> = emptyList()) {
        previewing = true
        _state.value = state
        _items.value = items
        _transfers.value = transfers
        _people.value = people
    }

    @Volatile private var previewing = false

    /** Opens the history for the screen (not in previews). */
    fun load() { if (!previewing) open() }

    /** Loads the history (without listening) so it can be read before starting. */
    @Synchronized
    fun open(): HostCore {
        core?.let { return it }
        dir.mkdirs()
        // Phone to phone used to keep its files in the cache; nothing there is worth keeping.
        File(app.cacheDir, "p2p").deleteRecursively()
        val s = app.settings.current
        val roomKey = s.roomKey.takeIf { it.isNotEmpty() }?.let { runCatching { Base64.getUrlDecoder().decode(it) }.getOrNull() }
        val c = HostCore(dir, { path -> app.assets.open("web/$path").use { it.readBytes() } }, Listener(), name(s), roomKey) { ref -> resolve(ref) }
        c.setKeepHistory(s.keepHistory)
        c.setGuestsMayDelete(s.guestsDelete)
        c.setByPerson(s.byPerson)
        if (roomKey == null) app.scope.launch { app.settings.update { it.copy(roomKey = c.keyB64Url()) } }
        core = c
        synchronized(received) { received.clear(); c.items().forEach { it.file?.let { f -> received[it.id] = f } } }
        _items.value = c.items().map(::toItem)
        _state.update { it.copy(key = c.keyB64Url(), name = name(s)) }
        refreshCodes()
        refreshContacts()
        prune()
        return c
    }

    @Synchronized
    fun start() {
        val c = open()
        if (c.isRunning) return
        try {
            val port = c.start(PORT)
            _state.value = State(running = true, port = port, addresses = addresses(), key = c.keyB64Url(), name = c.hostName())
            wake.acquire(4 * 60 * 60 * 1000L)
            HostService.start(app)
            watchIdle()
            pruneJob?.cancel()
            pruneJob = app.scope.launch { while (true) { delay(3_600_000); prune() } }
        } catch (e: Exception) {
            c.stop()
            _state.value = State(error = "Couldn't start: ${e.message}", key = c.keyB64Url(), name = c.hostName())
        }
    }

    @Synchronized
    fun stop() {
        core?.stop()
        idleJob?.cancel()
        pruneJob?.cancel()
        if (wake.isHeld) wake.release()
        _state.update { State(key = it.key, name = it.name) }
        _transfers.value = emptyList()
        _people.value = emptyList()
        HostService.stop(app)
    }

    /** A fresh room code: every phone in the room is disconnected and must scan again. */
    fun newCode() {
        val c = open()
        c.newKey()
        app.scope.launch { app.settings.update { it.copy(roomKey = c.keyB64Url()) } }
        _state.update { it.copy(key = c.keyB64Url()) }
    }

    // ---- guest codes ----
    fun startGuest(name: String, hours: Long = 12): GuestCode {
        val g = open().startGuest(name, hours)
        refreshCodes()
        return GuestCode(g.id, g.name, g.keyB64Url(), g.expires, false)
    }

    fun endGuest(id: String) {
        open().endGuest(id)
        refreshCodes()
        _items.update { list -> list.filterNot { it.session == id } }
    }

    private fun refreshContacts() {
        val c = core ?: return
        val online = c.peers().map { it.id }.toSet()
        _contacts.value = c.contacts().map { Contact(it.id, it.name, it.session, it.last, it.id in online) }
    }

    fun forget(id: String) {
        core?.forget(id)
        refreshContacts()
    }

    /** Files already copied into Phone to phone's folder (from Share → Tonefer). */
    fun sendStaged(files: List<Pair<File, String>>, target: Target = Target.EVERYONE) {
        val c = core ?: return
        for ((f, mime) in files) c.sendSource(f.name, mime, f.length(), 0, null, "file:${f.absolutePath}", target.session, target.to)
    }

    private fun refreshCodes() {
        val c = core ?: return
        val online = c.peers().mapNotNull { it.session }.toSet()
        _codes.value = c.guestSessions().map { GuestCode(it.id, it.name, it.keyB64Url(), it.expires, it.id in online) }
    }

    /** The hotspot may have been turned on after starting: look at the network again. */
    fun refreshAddresses() {
        if (core?.isRunning != true) return
        val now = addresses()
        if (now != _state.value.addresses) _state.update { it.copy(addresses = now) }
    }

    fun choose(address: String) = _state.update { it.copy(chosen = address) }

    // ---- sending ----
    fun sendText(text: String, target: Target = Target.EVERYONE) {
        val c = core ?: return
        if (text.isNotBlank()) app.scope.launch(Dispatchers.IO) { c.sendText(text, target.session, target.to) }
    }

    /** Offers picked photos and files. They are read in place, not copied. */
    fun sendUris(uris: List<Uri>, target: Target = Target.EVERYONE) {
        val c = core ?: return
        app.scope.launch(Dispatchers.IO) {
            for (uri in uris) {
                val o = app.client.outgoingFrom(uri)
                try {
                    if (o.size >= 0) {
                        // Ask to keep access, so the file can still be downloaded after a restart.
                        runCatching { app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                        c.sendSource(o.name, o.mime, o.size, 0, uriSource(uri), "uri:$uri", target.session, target.to)
                    } else {
                        val f = unique(c.outbox(), o.name)
                        o.open().use { input -> f.outputStream().use { input.copyTo(it) } }
                        c.sendSource(f.name, o.mime, f.length(), 0, null, "file:${f.absolutePath}", target.session, target.to)
                    }
                } catch (e: Exception) {
                    _messages.value = "Couldn't add ${o.name}: ${e.message}"
                }
            }
        }
    }

    /** Packs a folder into one zip (photos and videos stored as they are) and offers it. */
    fun sendFolder(tree: Uri, target: Target = Target.EVERYONE) {
        val c = core ?: return
        app.scope.launch(Dispatchers.IO) {
            val picked = try { Folders.walk(app, tree) } catch (e: Exception) { _messages.value = "Couldn't read that folder"; return@launch }
            if (picked.files.isEmpty()) { _messages.value = "That folder is empty"; return@launch }
            val id = "zip-" + System.nanoTime()
            val zip = unique(c.outbox(), picked.name + ".zip")
            try {
                var done = 0L
                val t0 = System.nanoTime()
                var shown = 0L
                ZipOutputStream(zip.outputStream().buffered(256 * 1024)).use { zos ->
                    val used = HashSet<String>()
                    for (f in picked.files) {
                        var path = HostCore.cleanPath(f.path ?: (picked.name + "/" + f.name))
                        var n = 1
                        while (!used.add(path)) path = path.substringBeforeLast('.') + " (${n++})" + (path.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" })
                        val ext = path.substringAfterLast('.', "").lowercase()
                        zos.setLevel(if (ext in STORED) 0 else 1)
                        zos.putNextEntry(ZipEntry(path))
                        val buf = ByteArray(256 * 1024)
                        f.open().use { input ->
                            while (true) {
                                val r = input.read(buf)
                                if (r < 0) break
                                zos.write(buf, 0, r)
                                done += r
                                if (System.nanoTime() - shown < 200_000_000L) continue
                                shown = System.nanoTime()
                                setTransfer(Transfer(id, "Packing", zip.name, if (picked.bytes > 0) done.toFloat() / picked.bytes else 0f,
                                    done / ((System.nanoTime() - t0) / 1e9).coerceAtLeast(.2)))
                            }
                        }
                        zos.closeEntry()
                    }
                }
                c.sendSource(zip.name, "application/zip", zip.length(), picked.files.size, null, "file:${zip.absolutePath}", target.session, target.to)
            } catch (e: Exception) {
                zip.delete()
                _messages.value = "Couldn't pack ${picked.name}: ${e.message}"
            } finally {
                clearTransfer(id)
            }
        }
    }

    // ---- history ----
    /** Deletes for everyone. Tonefer's own copy of a received file goes too when the setting says so. */
    fun delete(item: Item) {
        val c = core ?: return
        app.scope.launch(Dispatchers.IO) { c.delete(item.id, app.settings.current.deleteFiles) }
    }

    fun clearHistory(deleteFiles: Boolean) {
        val c = open()
        app.scope.launch(Dispatchers.IO) {
            c.clearHistory(deleteFiles)
            if (deleteFiles) File(dir, "sent").deleteRecursively()
        }
    }

    /** Messages older than the chosen number of days are forgotten (Settings → Phone to phone). */
    private fun prune() {
        val days = app.settings.current.keepFor.days
        val c = core ?: return
        if (days <= 0) return
        val cutoff = System.currentTimeMillis() - days * 86_400_000L
        val old = c.items().filter { it.ts < cutoff }.map { it.id }
        if (old.isNotEmpty()) app.scope.launch(Dispatchers.IO) { old.forEach { c.delete(it, false) } }
    }

    fun usage(): Usage {
        fun size(f: File): Pair<Long, Int> = if (!f.exists()) 0L to 0 else f.walkTopDown().filter { it.isFile }.fold(0L to 0) { (b, n), x -> (b + x.length()) to (n + 1) }
        val (recv, n) = size(File(dir, "received"))
        val (sent, _) = size(File(dir, "sent"))
        val hist = File(dir, "history.json").length()
        val (cache, _) = size(app.cacheDir)
        return Usage(recv, n, sent, hist, _items.value.size, cache)
    }

    // "Delete for me": hidden on this phone only.
    private val hiddenPrefs by lazy { app.getSharedPreferences("p2p_hidden", android.content.Context.MODE_PRIVATE) }
    private val _hidden by lazy { MutableStateFlow(hiddenPrefs.getStringSet("ids", emptySet())!!.toSet()) }
    val hiddenIds: StateFlow<Set<String>> get() = _hidden

    fun hide(item: Item) {
        _hidden.update { it + item.id }
        hiddenPrefs.edit().putStringSet("ids", _hidden.value.toList().takeLast(2000).toSet()).apply()
    }

    /** The saved copy of something another phone sent. */
    fun fileFor(item: Item): File? = synchronized(received) { received[item.id] }

    // ------------------------------------------------------------------ internals

    private fun name(s: AppSettings) = s.myName.ifBlank { deviceName() }

    private fun uriSource(uri: Uri) = object : HostCore.Source {
        override fun open() = app.contentResolver.openInputStream(uri) ?: throw java.io.IOException("Can't read that file any more")
        override fun available() = runCatching { app.contentResolver.openFileDescriptor(uri, "r")?.close(); true }.getOrDefault(false)
    }

    private fun resolve(ref: String): HostCore.Source? = when {
        ref.startsWith("uri:") -> uriSource(Uri.parse(ref.substring(4)))
        else -> null
    }

    private fun toItem(it: HostCore.Item) = Item(it.id, it.kind, it.origin, it.ts, it.text, it.name, it.size, it.mime, it.files,
        it.from, it.by, it.to, it.session)

    private inner class Listener : HostCore.Listener {
        override fun onItem(it: HostCore.Item) {
            val item = toItem(it)
            it.file?.let { f -> synchronized(received) { received[it.id] = f } }
            _items.update { list -> if (list.any { x -> x.id == item.id }) list else list + item }
            if (it.fromGuest()) app.scope.launch { onIncoming(item, it.file) }
        }

        override fun onDeleted(id: String) = _items.update { list -> list.filterNot { it.id == id } }

        override fun onGuests(connected: Int) {
            _state.update { it.copy(guests = connected) }
        }

        override fun onPeers(peers: List<HostCore.Peer>) {
            _people.value = peers.map { Person(it.id, it.name, it.session, it.sessionName) }
            refreshCodes()
            refreshContacts()
        }

        override fun onProgress(id: String, label: String, name: String, done: Long, total: Long, bytesPerSecond: Double) =
            setTransfer(Transfer(id, label, name, if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f, bytesPerSecond))

        override fun onProgressDone(id: String) = clearTransfer(id)
    }

    private fun setTransfer(t: Transfer) = _transfers.update { list ->
        if (list.any { it.id == t.id }) list.map { if (it.id == t.id) t else it } else list + t
    }

    private fun clearTransfer(id: String) = _transfers.update { list -> list.filterNot { it.id == id } }

    private suspend fun onIncoming(item: Item, file: File?) {
        val s = app.settings.current
        var savedTo: String? = null
        if (item.isText && s.autoCopyText) withContext(Dispatchers.Main) { Files.copyText(app, item.text.orEmpty()) }
        val wantSave = (item.isImage || item.isVideo) && s.autoSavePhotos || (!item.isText && !item.isImage && !item.isVideo && s.autoSaveFiles)
        if (wantSave && file != null) {
            try {
                savedTo = withContext(Dispatchers.IO) {
                    Files.saveToDevice(app, file, item.name ?: file.name, item.mime ?: "application/octet-stream", if (s.byPerson) item.by else null)
                }
            } catch (_: Exception) { }
        }
        if (!app.inForeground && s.notify) Notifications.incoming(app, item, item.by ?: "another phone", s.vibrate, savedTo)
    }

    /** Stops by itself after a while with nobody connected and nothing moving, to spare the battery. */
    private fun watchIdle() {
        idleJob?.cancel()
        idleJob = app.scope.launch {
            var quiet = 0
            while (true) {
                delay(60_000)
                val busy = _state.value.guests > 0 || _transfers.value.isNotEmpty() || app.inForeground
                quiet = if (busy) 0 else quiet + 1
                if (quiet >= IDLE_MINUTES) { stop(); return@launch }
            }
        }
    }

    private fun deviceName(): String {
        val name = try { Settings.Global.getString(app.contentResolver, Settings.Global.DEVICE_NAME) } catch (_: Exception) { null }
        return name?.takeIf { it.isNotBlank() } ?: Build.MODEL ?: "Phone"
    }

    companion object {
        const val PORT = 8765
        private const val IDLE_MINUTES = 15
        private val STORED = setOf("jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "avif", "mp4", "mov", "m4v", "mkv",
            "webm", "3gp", "mp3", "m4a", "aac", "ogg", "opus", "flac", "zip", "7z", "rar", "gz", "apk", "pdf")
        private val SKIP = Regex("^(lo|rmnet|ccmni|tun|ppp|dummy|ipsec|v4-|clat|ifb|sit|ip6).*")
        private val HOTSPOT = Regex("^(ap|swlan|softap|wlan[1-9]|uap|wigig|rndis|ncm|usb).*")

        /** Local IPv4 addresses, hotspot / USB tethering first. */
        fun addresses(): List<String> = try {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback && !SKIP.matches(it.name) }
                .flatMap { nif -> nif.inetAddresses.toList().filterIsInstance<Inet4Address>().filter { it.isSiteLocalAddress }.map { nif.name to it.hostAddress!! } }
                .sortedBy { (name, _) -> if (HOTSPOT.matches(name)) 0 else 1 }
                .map { it.second }
                .distinct()
        } catch (_: Exception) { emptyList() }

        private fun unique(folder: File, name: String): File {
            folder.mkdirs()
            val clean = HostCore.safeName(name)
            var f = File(folder, clean)
            var n = 1
            while (f.exists()) f = File(folder, clean.substringBeforeLast('.') + " (${n++})" + (clean.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }))
            return f
        }
    }
}
