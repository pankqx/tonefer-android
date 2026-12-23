package com.pankqx.tonefer

import android.app.Application
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.pankqx.tonefer.data.Item
import com.pankqx.tonefer.data.SettingsStore
import com.pankqx.tonefer.net.Conn
import com.pankqx.tonefer.net.ToneferClient
import com.pankqx.tonefer.service.ConnectionService
import com.pankqx.tonefer.service.Notifications
import com.pankqx.tonefer.util.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ToneferApp : Application() {

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    lateinit var settings: SettingsStore
        private set
    lateinit var client: ToneferClient
    val updater by lazy { com.pankqx.tonefer.util.Updater(this) }
    /** Phone to phone: this phone serving another phone directly. */
    val host by lazy { com.pankqx.tonefer.p2p.PhoneHost(this) }
    /** App to app: people on the same Wi‑Fi or hotspot. */
    val nearby by lazy { com.pankqx.tonefer.nearby.Nearby(this) }
    private var lastUpdateCheck = 0L
        private set

    /** True while any Tonefer screen is visible (including the invisible share target). */
    @Volatile var inForeground: Boolean = false
        private set

    override fun onCreate() {
        super.onCreate()
        settings = SettingsStore(this, scope)
        client = ToneferClient(this, settings, scope)
        client.onIncoming = ::onIncoming
        client.onQueueDelivered = { n ->
            val laptop = (client.conn.value as? Conn.Online)?.laptop ?: "laptop"
            Notifications.delivered(this, n, laptop)
        }
        // Search non-stop only while Tonefer is on screen. In the background the search winds
        // down by itself, so there's no endless "looking for your laptop" in the shade.
        // A long transfer must survive the screen turning off: hold the CPU awake and keep the
        // foreground service up for as long as anything is moving.
        val wake = (getSystemService(POWER_SERVICE) as android.os.PowerManager)
            .newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "tonefer:transfer").apply { setReferenceCounted(false) }
        scope.launch {
            client.uploads.map { it.isNotEmpty() }.distinctUntilChanged().collect { busy ->
                if (busy) {
                    wake.acquire(6 * 60 * 60 * 1000L)
                    ConnectionService.start(this@ToneferApp)
                } else {
                    if (wake.isHeld) wake.release()
                    if (!settings.current.background && !inForeground) ConnectionService.stop(this@ToneferApp)
                }
            }
        }
        client.keepSearching = { inForeground }
        client.onIdle = { waiting ->
            ConnectionService.stop(this)
            if (waiting > 0) Notifications.queued(this, waiting, gaveUp = true)
        }
        Notifications.createChannels(this)

        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                inForeground = true
                nearby.enter()
                // Look for a new version when the app is opened, at most twice a day.
                val now = System.currentTimeMillis()
                if (settings.current.updateCheck && now - lastUpdateCheck > 12 * 3600_000L) {
                    lastUpdateCheck = now
                    scope.launch { updater.check() }
                }
                if (settings.current.pairing != null) {
                    client.start()
                    if (settings.current.background) ConnectionService.start(this@ToneferApp)
                }
            }

            override fun onStop(owner: LifecycleOwner) {
                inForeground = false
                nearby.leave()
                if (!settings.current.background) client.stop()
            }
        })

        // React to the background setting and to unpairing.
        scope.launch {
            settings.state.map { it.background to (it.pairing != null) }.distinctUntilChanged().collect { (bg, paired) ->
                if (bg && paired && inForeground) ConnectionService.start(this@ToneferApp)
                if (!bg || !paired) ConnectionService.stop(this@ToneferApp)
            }
        }
    }

    private suspend fun onIncoming(item: Item) {
        val s = settings.current
        val laptop = (client.conn.value as? Conn.Online)?.laptop ?: s.pairing?.laptop ?: "laptop"
        var savedTo: String? = null

        if (item.isText && s.autoCopyText) {
            withContext(Dispatchers.Main) { Files.copyText(this@ToneferApp, item.text.orEmpty()) }
        }
        val wantSave = (item.isImage || item.isVideo) && s.autoSavePhotos || (!item.isText && !item.isImage && !item.isVideo && s.autoSaveFiles)
        if (wantSave) {
            try {
                val file = client.fileFor(item)
                savedTo = Files.saveToDevice(this, file, item.name ?: file.name, item.mime ?: "application/octet-stream", if (s.byPerson && item.fromPhone) item.by else null)
            } catch (_: Exception) { }
        }

        if (inForeground) {
            if (s.vibrate) buzz()
        } else if (s.notify) {
            Notifications.incoming(this, item, laptop, s.vibrate, savedTo)
        }
    }

    fun buzz() {
        try {
            getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createOneShot(25, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Exception) { }
    }
}
