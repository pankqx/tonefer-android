package com.pankqx.tonefer.share

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.pankqx.tonefer.R
import com.pankqx.tonefer.ui.components.RetroButton
import com.pankqx.tonefer.ui.components.RetroWindow
import com.pankqx.tonefer.ui.theme.LocalTone
import com.pankqx.tonefer.ui.theme.ToneferTheme
import com.pankqx.tonefer.ui.theme.ts
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import com.pankqx.tonefer.ToneferApp
import com.pankqx.tonefer.net.Outgoing
import com.pankqx.tonefer.net.ToneferClient
import com.pankqx.tonefer.service.ConnectionService
import com.pankqx.tonefer.service.Notifications
import com.pankqx.tonefer.ui.MainActivity
import com.pankqx.tonefer.util.Hotspot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Target for "Share → Tonefer". Asks where it goes: your laptop, or phones nearby through
 * Phone to phone (they need no app: they scan a code and open it in the browser). Copies what
 * was shared into private storage first, because shared-URI permissions end when this closes.
 */
class ShareActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as ToneferApp
        val uris = streams(intent)
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { uris.isEmpty() }
        if (uris.isEmpty() && text.isNullOrBlank()) {
            Toast.makeText(this, "Nothing to send", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        val count = if (text != null) "this note" else if (uris.size == 1) "this" else "${uris.size} items"
        setContent {
            val settings by app.settings.state.collectAsState()
            val host by app.host.state.collectAsState()
            val people by app.host.people.collectAsState()
            ToneferTheme(settings) {
                val tone = LocalTone.current
                Dialog(onDismissRequest = { finish() }) {
                    RetroWindow("Send $count to", onClose = { finish() }) {
                        val laptop = settings.pairing?.laptop?.ifBlank { null } ?: "laptop"
                        RetroButton(if (settings.pairing != null) "My laptop · $laptop" else "Laptop (pair it first)", primary = true,
                            icon = R.drawable.ic_arrows, enabled = settings.pairing != null, modifier = Modifier.fillMaxWidth(),
                            onClick = { toLaptop(app, uris, text) })
                        Spacer(Modifier.height(10.dp))
                        RetroButton(
                            when {
                                host.running && people.isNotEmpty() -> "Phones nearby · ${people.size} connected"
                                else -> "Another phone (no app needed)"
                            },
                            icon = R.drawable.ic_users, modifier = Modifier.fillMaxWidth(), onClick = { toPhones(app, uris, text) },
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            if (host.running) "Everyone in your Phone to phone room gets it."
                            else "Shows a code. The other phone scans it with the camera, opens Tonefer in its browser and gets it, iPhone included.",
                            color = tone.muted, fontSize = ts(12f),
                        )
                    }
                }
            }
        }
    }

    /** Phone to phone: offer it in the room. If the room isn't open yet, open it and show its code. */
    private fun toPhones(app: ToneferApp, uris: List<Uri>, text: String?) {
        lifecycleScope.launch {
            val wasRunning = app.host.state.value.running
            withContext(Dispatchers.IO) {
                app.host.start()
                if (text != null) app.host.sendText(text)
                else app.host.sendStaged(uris.mapNotNull { stageForHost(app, it) })
            }
            if (wasRunning) Toast.makeText(app, "Shared with the phones in Phone to phone", Toast.LENGTH_SHORT).show()
            else {
                Toast.makeText(app, "Ready. Let the other phone scan the code.", Toast.LENGTH_LONG).show()
                startActivity(Intent(this@ShareActivity, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(MainActivity.EXTRA_SCREEN, "host"))
            }
            finish()
        }
    }

    /** Copies one shared item into Phone to phone's own folder, so it stays available. */
    private fun stageForHost(app: ToneferApp, uri: Uri): Pair<File, String>? = try {
        val src = app.client.outgoingFrom(uri)
        val dir = File(app.host.dir, "sent").apply { mkdirs() }
        var f = File(dir, ToneferClient.safeName(src.name))
        var n = 1
        while (f.exists()) f = File(dir, ToneferClient.safeName(src.name).let { it.substringBeforeLast('.') + " (${n++})" + it.substringAfterLast('.', "").let { e -> if (e.isEmpty()) "" else ".$e" } })
        src.open().use { i -> f.outputStream().use { o -> i.copyTo(o, 256 * 1024) } }
        f to src.mime
    } catch (_: Exception) { null }

    private fun toLaptop(app: ToneferApp, uris: List<Uri>, text: String?) {

        val laptop = app.settings.current.pairing?.laptop?.ifBlank { null } ?: "laptop"
        app.client.start()
        if (app.settings.current.background) ConnectionService.start(this)

        lifecycleScope.launch {
            val staged = withContext(Dispatchers.IO) { stage(app.client, uris) }
            // Several things shared at once can travel as a single zip (Settings → Folders & zip).
            val zipName = if (app.settings.current.zipMultiple && staged.size > 1)
                "Tonefer " + java.text.SimpleDateFormat("yyyy-MM-dd HH.mm", java.util.Locale.US).format(java.util.Date()) else null
            // Quick check: is the laptop there? If not, keep the item and open the hotspot switch.
            if (!app.client.awaitOnline(2_500)) {
                app.client.queue(text, staged, zipName)
                cleanup()
                // With the background connection on, its notification already shows what's waiting.
                if (!app.settings.current.background) Notifications.queued(app, app.client.queued.value)
                Toast.makeText(app, "Laptop not reachable. Turn on your hotspot and it will be sent automatically.", Toast.LENGTH_LONG).show()
                Hotspot.open(this@ShareActivity)
                finish()
                return@launch
            }
            Toast.makeText(app, "Sending to $laptop…", Toast.LENGTH_SHORT).show()
            app.scope.launch {
                val ok = if (text != null) {
                    if (app.client.sendText(text)) 1 else 0
                } else if (zipName != null) {
                    (if (app.client.sendZip(zipName, staged)) 1 else 0).also { cleanup() }
                } else {
                    app.client.sendFiles(staged).also { cleanup() }
                }
                val total = if (text != null || zipName != null) 1 else staged.size
                withContext(Dispatchers.Main) {
                    val msg = when {
                        ok == total && total == 1 -> "Sent to $laptop"
                        ok == total -> "Sent $total items to $laptop"
                        ok == 0 -> "Laptop dropped out. Queued, will send when it's back."
                        else -> "Sent $ok of $total to $laptop"
                    }
                    Toast.makeText(app, msg, Toast.LENGTH_SHORT).show()
                }
            }
            finish()
        }
    }

    private fun streams(intent: Intent): List<Uri> = when (intent.action) {
        Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
        Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        else -> emptyList()
    }

    private fun outDir() = File(cacheDir, "outgoing").apply { mkdirs() }

    /** Reads every shared item into a private file while we still hold permission to read it. */
    private fun stage(client: ToneferClient, uris: List<Uri>): List<Outgoing> = uris.mapNotNull { uri ->
        try {
            val src = client.outgoingFrom(uri)
            val file = File(outDir(), "${System.nanoTime()}_${ToneferClient.safeName(src.name)}")
            src.open().use { i -> file.outputStream().use { o -> i.copyTo(o, 256 * 1024) } }
            Outgoing(src.name, src.mime, file.length(), src.name) { file.inputStream() }
        } catch (_: Exception) {
            null
        }
    }

    private fun cleanup() {
        outDir().listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > 60_000) it.delete() }
    }
}
