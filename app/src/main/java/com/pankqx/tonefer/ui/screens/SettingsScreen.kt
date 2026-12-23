package com.pankqx.tonefer.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.pankqx.tonefer.R
import com.pankqx.tonefer.ToneferApp
import com.pankqx.tonefer.data.AppSettings
import com.pankqx.tonefer.data.Backdrop
import com.pankqx.tonefer.data.ImageQuality
import com.pankqx.tonefer.data.TextSize
import com.pankqx.tonefer.data.Palette
import com.pankqx.tonefer.data.ThemeMode
import com.pankqx.tonefer.data.Typeface
import com.pankqx.tonefer.data.WindowStyle
import com.pankqx.tonefer.net.Conn
import com.pankqx.tonefer.ui.components.CheckRow
import com.pankqx.tonefer.ui.components.ChoiceRow
import com.pankqx.tonefer.ui.components.DashedDivider
import com.pankqx.tonefer.ui.components.Label
import com.pankqx.tonefer.ui.components.MiniIcon
import com.pankqx.tonefer.ui.components.RetroButton
import com.pankqx.tonefer.ui.components.RetroWindow
import com.pankqx.tonefer.ui.components.Rule
import com.pankqx.tonefer.ui.components.backdrop
import com.pankqx.tonefer.ui.theme.LocalTone
import com.pankqx.tonefer.ui.theme.ts
import kotlinx.coroutines.launch

/** Shared frame for secondary screens: menu bar with a back arrow, scrolling windows below. */
@Composable
fun SubScreen(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val tone = LocalTone.current
    Column(Modifier.fillMaxSize().backdrop()) {
        Column(Modifier.background(tone.paper)) {
            Row(
                Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MiniIcon(R.drawable.ic_back, "Back", tone.ink, onBack)
                Spacer(Modifier.width(6.dp))
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = ts(16f))
            }
            Box(Modifier.fillMaxWidth().height(Rule).background(tone.line))
        }
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = 14.dp, end = 17.dp, top = 18.dp, bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(22.dp),
            content = content,
        )
    }
}

@Composable
fun SettingsScreen(app: ToneferApp, onBack: () -> Unit, onAbout: () -> Unit) {
    val tone = LocalTone.current
    val context = LocalContext.current
    val s by app.settings.state.collectAsState()
    val conn by app.client.conn.collectAsState()
    val scope = rememberCoroutineScope()
    var confirmUnpair by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf(s.myName) }
    var usage by remember { mutableStateOf<com.pankqx.tonefer.p2p.PhoneHost.Usage?>(null) }
    var usageTick by remember { mutableStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(usageTick) {
        usage = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { app.host.usage() }
    }
    fun set(f: (AppSettings) -> AppSettings) { scope.launch { app.settings.update(f) } }

    SubScreen("Settings", onBack) {
        RetroWindow("You", Modifier.fillMaxWidth()) {
            Text("Username", fontWeight = FontWeight.Medium)
            Text("Other phones and the laptop see it next to what you send.", color = tone.muted, fontSize = ts(12f))
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.text.BasicTextField(
                    value = name, onValueChange = { name = it.take(40) }, singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(fontFamily = tone.family, fontSize = ts(15f), color = tone.ink),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(tone.accent),
                    modifier = Modifier.weight(1f).border(1.dp, tone.line).padding(11.dp),
                    decorationBox = { inner -> if (name.isEmpty()) Text(android.os.Build.MODEL ?: "Phone", color = tone.muted, fontSize = ts(15f)); inner() },
                )
                Spacer(Modifier.width(10.dp))
                RetroButton("Save", primary = true, enabled = name.isNotBlank() && name.trim() != s.myName, onClick = {
                    val n = name.trim()
                    scope.launch {
                        app.settings.update { it.copy(myName = n) }
                        app.client.announceName()
                    }
                    Toast.makeText(context, if (n.isEmpty()) "Using the phone's name" else "You're $n", Toast.LENGTH_SHORT).show()
                })
            }
        }

        RetroWindow("Appearance", Modifier.fillMaxWidth()) {
            ChoiceRow("Theme", ThemeMode.entries.map { it to it.label }, s.theme, { v -> set { it.copy(theme = v) } })
            DashedDivider()
            ChoiceRow("Colours", Palette.entries.map { it to it.label }, s.palette, { v -> set { it.copy(palette = v) } },
                subtitle = "Moss, Klein or Dusk, in light and dark")
            DashedDivider()
            ChoiceRow("Text size", TextSize.entries.map { it to it.label }, s.textSize, { v -> set { it.copy(textSize = v) } })
            DashedDivider()
            ChoiceRow("Typeface", Typeface.entries.map { it to it.label }, s.typeface, { v -> set { it.copy(typeface = v) } },
                subtitle = "Mono is the classic typewriter look")
            DashedDivider()
            ChoiceRow("Background", Backdrop.entries.map { it to it.label }, s.backdrop, { v -> set { it.copy(backdrop = v) } })
            DashedDivider()
            ChoiceRow("Windows", WindowStyle.entries.map { it to it.label }, s.windowStyle, { v -> set { it.copy(windowStyle = v) } },
                subtitle = "Classic adds hard drop shadows and pressable buttons")
            Spacer(Modifier.height(8.dp))
            RetroButton("Reset appearance", onClick = { scope.launch { app.settings.resetAppearance() } })
        }

        RetroWindow("People nearby", Modifier.fillMaxWidth()) {
            CheckRow("Visible to people nearby", "Your username shows on phones on the same Wi‑Fi or hotspot while Tonefer is open. Turn off to hide; you can still send to others", s.visible) { v -> set { it.copy(visible = v) } }
            DashedDivider()
            CheckRow("A folder for each person", "What Asha sends is saved in Tonefer/Asha in your gallery and downloads", s.byPerson) { v -> set { it.copy(byPerson = v) } }
        }

        RetroWindow("Laptop transfers", Modifier.fillMaxWidth()) {
            CheckRow("Save received photos & videos", "Into Pictures/Tonefer and Movies/Tonefer", s.autoSavePhotos) { v -> set { it.copy(autoSavePhotos = v) } }
            DashedDivider()
            CheckRow("Save other received files", "Into Download/Tonefer", s.autoSaveFiles) { v -> set { it.copy(autoSaveFiles = v) } }
            DashedDivider()
            CheckRow("Ask where to save", "Tapping Save lets you pick the folder and name each time", s.askSave) { v -> set { it.copy(askSave = v) } }
            DashedDivider()
            CheckRow("Copy received notes automatically", "Notes from the laptop go straight to your clipboard", s.autoCopyText) { v -> set { it.copy(autoCopyText = v) } }
            DashedDivider()
            ChoiceRow(
                "Photo quality when sending", ImageQuality.entries.map { it to it.label }, s.imageQuality, { v -> set { it.copy(imageQuality = v) } },
                subtitle = when (s.imageQuality) {
                    ImageQuality.ORIGINAL -> "Sends photos untouched"
                    ImageQuality.HIGH -> "Resizes to 2560 px, about 60% smaller"
                    ImageQuality.BALANCED -> "Resizes to 1600 px. Fastest."
                },
            )
        }

        RetroWindow("Sending with a QR code", Modifier.fillMaxWidth()) {
            CheckRow("Keep the history", "Messages and files stay after you stop, and phones see them when they reconnect", s.keepHistory) { v -> set { it.copy(keepHistory = v) } }
            DashedDivider()
            ChoiceRow("Keep messages for", com.pankqx.tonefer.data.KeepFor.entries.map { it to it.label }, s.keepFor, { v -> set { it.copy(keepFor = v) } },
                subtitle = "Older messages are removed for everyone. Saved photos stay in your gallery")
            DashedDivider()
            CheckRow("Others can delete what they sent", "Lets people in the room use \"Delete for everyone\" on their own messages", s.guestsDelete) { v -> set { it.copy(guestsDelete = v) } }
            DashedDivider()
            CheckRow("Deleting also removes the file", "Deleting a received file in Tonefer also deletes Tonefer's own copy. Copies saved to your gallery stay", s.deleteFiles) { v -> set { it.copy(deleteFiles = v) } }
            Spacer(Modifier.height(10.dp))
            RetroButton("Clear QR code history", danger = true, icon = R.drawable.ic_trash, modifier = Modifier.fillMaxWidth(), onClick = { confirmClear = true })
        }

        RetroWindow("Updates", Modifier.fillMaxWidth()) {
            CheckRow("Check for updates automatically", "Looks on GitHub when you open the app. Needs internet; nothing about you is sent", s.updateCheck) { v -> set { it.copy(updateCheck = v) } }
            UpdateBlock()
        }

        RetroWindow("Folders & zip", Modifier.fillMaxWidth()) {
            CheckRow("Share several files as one zip", "When you share 2 or more things to Tonefer, the laptop gets a single zip", s.zipMultiple) { v -> set { it.copy(zipMultiple = v) } }
        }

        RetroWindow("Notifications", Modifier.fillMaxWidth()) {
            CheckRow("Notify when something arrives", "While Tonefer is in the background", s.notify) { v -> set { it.copy(notify = v) } }
            DashedDivider()
            CheckRow("Vibrate", null, s.vibrate) { v -> set { it.copy(vibrate = v) } }
        }

        if (s.pairing != null) RetroWindow("Connection", Modifier.fillMaxWidth()) {
            CheckRow(
                "Stay connected in background",
                "Receive while the app is closed and the laptop is nearby. Stops looking about a minute after the laptop leaves; sharing to Tonefer starts it again.",
                s.background,
            ) { v -> set { it.copy(background = v) } }
            DashedDivider()
            Column(Modifier.padding(vertical = 10.dp)) {
                Label("Paired laptop")
                Spacer(Modifier.height(4.dp))
                Text(s.pairing?.laptop?.ifBlank { null } ?: "Unknown", fontWeight = FontWeight.Medium)
                Text(
                    "${s.pairing?.host}:${s.pairing?.port}  ·  " + when (conn) {
                        is Conn.Online -> "connected"
                        Conn.Searching -> "searching"
                        else -> "not connected"
                    },
                    color = tone.muted, fontSize = ts(12f),
                )
            }
            Row {
                RetroButton("Find laptop", icon = R.drawable.ic_refresh, modifier = Modifier.weight(1f), onClick = {
                    app.client.reconnect()
                    Toast.makeText(context, "Searching for your laptop…", Toast.LENGTH_SHORT).show()
                })
                Spacer(Modifier.width(10.dp))
                RetroButton("Unpair", danger = true, modifier = Modifier.weight(1f), onClick = { confirmUnpair = true })
            }
        }

        RetroWindow("Storage", Modifier.fillMaxWidth()) {
            Text("What Tonefer keeps on this phone. Copies you saved to the gallery or Downloads aren't counted and aren't touched.",
                color = tone.muted, fontSize = ts(12.5f))
            Spacer(Modifier.height(10.dp))
            val u = usage
            val rows = listOf(
                "QR code files" to (u?.received ?: 0L),
                "Folders you packed" to (u?.packed ?: 0L),
                "QR code history" to (u?.history ?: 0L),
                "Cache (laptop files, previews)" to (u?.cache ?: 0L),
            )
            val max = rows.maxOf { it.second }.coerceAtLeast(1L)
            rows.forEach { (label, bytes) -> StorageRow(label, bytes, bytes.toFloat() / max, u != null) }
            if (u != null) Text("${u.receivedFiles} received file${if (u.receivedFiles == 1) "" else "s"} · ${u.messages} message${if (u.messages == 1) "" else "s"}",
                color = tone.muted, fontSize = ts(11.5f), modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(12.dp))
            Row {
                RetroButton("Clear cache", icon = R.drawable.ic_trash, modifier = Modifier.weight(1f), onClick = {
                    app.client.clearCache()
                    usageTick++
                    Toast.makeText(context, "Cache cleared", Toast.LENGTH_SHORT).show()
                })
            }
        }

        RetroButton("About Tonefer", modifier = Modifier.fillMaxWidth(), onClick = onAbout)
    }

    if (confirmClear) Dialog(onDismissRequest = { confirmClear = false }) {
        RetroWindow("Clear history", onClose = { confirmClear = false }) {
            Text("Clear the QR code history?", fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text("Every message disappears here and on connected phones. You can keep the files other phones sent, or delete them too.", color = tone.muted, fontSize = ts(13f))
            Spacer(Modifier.height(16.dp))
            RetroButton("Clear, keep files", modifier = Modifier.fillMaxWidth(), onClick = {
                confirmClear = false; app.host.clearHistory(false); usageTick++
                Toast.makeText(context, "History cleared", Toast.LENGTH_SHORT).show()
            })
            Spacer(Modifier.height(8.dp))
            RetroButton("Clear and delete files", danger = true, primary = true, modifier = Modifier.fillMaxWidth(), onClick = {
                confirmClear = false; app.host.clearHistory(true); usageTick++
                Toast.makeText(context, "History and files deleted", Toast.LENGTH_SHORT).show()
            })
            Spacer(Modifier.height(8.dp))
            RetroButton("Cancel", modifier = Modifier.fillMaxWidth(), onClick = { confirmClear = false })
        }
    }

    if (confirmUnpair) Dialog(onDismissRequest = { confirmUnpair = false }) {
        RetroWindow("Unpair", onClose = { confirmUnpair = false }) {
            Text("Unpair this phone?", fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text("You'll need to scan the laptop's code again to reconnect. History on the laptop is kept.", color = tone.muted, fontSize = ts(13f))
            Spacer(Modifier.height(16.dp))
            Row {
                RetroButton("Cancel", modifier = Modifier.weight(1f), onClick = { confirmUnpair = false })
                Spacer(Modifier.width(10.dp))
                RetroButton("Unpair", primary = true, modifier = Modifier.weight(1f), onClick = {
                    confirmUnpair = false
                    app.client.stop()
                    app.client.clearCache()
                    scope.launch { app.settings.update { it.copy(pairing = null) } }
                })
            }
        }
    }
}

@Composable
private fun StorageRow(label: String, bytes: Long, fraction: Float, ready: Boolean) {
    val tone = LocalTone.current
    val shown by androidx.compose.animation.core.animateFloatAsState(if (ready) fraction else 0f,
        androidx.compose.animation.core.tween(700), label = "storage")
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row {
            Text(label, fontSize = ts(13f), modifier = Modifier.weight(1f))
            Text(if (ready) com.pankqx.tonefer.util.Files.humanSize(bytes) else "…", fontSize = ts(13f), fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(5.dp))
        Box(Modifier.fillMaxWidth().height(4.dp).background(tone.soft)) {
            Box(Modifier.fillMaxWidth(shown).height(4.dp).background(tone.accent))
        }
    }
}
