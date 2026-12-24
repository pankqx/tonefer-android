package com.pankqx.tonefer.ui.screens

import com.pankqx.tonefer.BuildConfig
import androidx.compose.runtime.collectAsState
import com.pankqx.tonefer.ui.components.RetroButton
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pankqx.tonefer.ui.components.Brand
import com.pankqx.tonefer.ui.components.DashedDivider
import com.pankqx.tonefer.ui.components.DevicesMark
import com.pankqx.tonefer.ui.components.Label
import com.pankqx.tonefer.ui.components.RetroWindow
import com.pankqx.tonefer.ui.theme.LocalTone
import com.pankqx.tonefer.ui.theme.ts

@Composable
private fun Rows(vararg rows: Pair<String, String>) {
    val tone = LocalTone.current
    Column {
        rows.forEachIndexed { i, (title, body) ->
            if (i > 0) DashedDivider()
            Column(Modifier.padding(vertical = 10.dp)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(2.dp))
                Text(body, color = tone.muted, fontSize = ts(13f), lineHeight = ts(19f))
            }
        }
    }
}

@Composable
fun InstructionsScreen(onBack: () -> Unit) {
    SubScreen("Instructions", onBack) {
        RetroWindow("Phone to phone", Modifier.fillMaxWidth(), dot = LocalTone.current.accent) {
            Rows(
                "Be on the same network" to "Same Wi‑Fi, or turn on one phone's hotspot and join it from the other. It doesn't need internet.",
                "Open Tonefer on both" to "Their username appears under Nearby. Tap it. They tap Accept once, after checking both phones show the same number.",
                "Send" to "Pick photos, videos, files, folders, apps, music or contacts. Use Select all for a whole album. Everything goes straight into their gallery and folders.",
                "Next time" to "They're saved. Tap the name and send, no asking. The history stays until you clear it.",
                "If someone doesn't show up" to "Check both are on the same Wi‑Fi. College and café networks often stop phones from seeing each other: use a hotspot there. Names are visible while Tonefer is open, and for a minute or two after.",
                "They don't have Tonefer yet?" to "Menu ⋮ → Give Tonefer to a friend. They scan the code, download the app from your phone and install it. No internet needed.",
                "iPhone, or no app" to "Menu ⋮ → Send with a QR code. They scan it and get the files in their browser. Each code lets one phone in, and nobody sees what was sent before they joined.",
            )
        }
        RetroWindow("01  Laptop: connect", Modifier.fillMaxWidth()) {
            Rows(
                "USB tethering (fastest)" to "Plug the phone into the laptop and turn on Settings → Hotspot & tethering → USB tethering.",
                "Phone hotspot" to "Turn on your hotspot and join it from the laptop. After the one-click setup on Ubuntu, the laptop joins by itself.",
                "Same Wi‑Fi" to "Any network both devices share also works. Some college or public networks block this.",
            )
        }
        RetroWindow("02  Pair once", Modifier.fillMaxWidth()) {
            Rows(
                "The easy way" to "Open Tonefer on the laptop. It appears under Nearby on the phone: tap it, then press Accept on the laptop.",
                "Or with the code" to "The laptop's “Connect a phone” window shows a QR code. Each code connects one phone.",
                "Your own chat" to "This phone and the laptop share a private chat. Other phones that connect to the laptop never see it, and you don't see theirs.",
                "Scan it here" to "Menu ⋮ → Pair a laptop with its code → “Scan pairing code”. If the camera can't read it, copy the link from the laptop and use “Paste pairing link”.",
                "That's it" to "Tonefer finds the laptop by itself from now on, even when its address changes.",
            )
        }
        RetroWindow("03  Send & receive", Modifier.fillMaxWidth()) {
            Rows(
                "From any app" to "Share → Tonefer. It's sent instantly without opening the app.",
                "From Tonefer" to "Type a note, or tap + for photos, videos and files.",
                "Received notes" to "Tap the copy icon, use the notification's Copy button, or turn on auto-copy in Settings.",
                "Received photos & files" to "Saved automatically to Pictures/Tonefer (change this in Settings), or tap ↓ to save and the link icon to share.",
            )
        }
        RetroWindow("Gallery", Modifier.fillMaxWidth()) {
            Rows(
                "Everything on this phone" to "Menu ⋮ → Gallery. One tab each for photos, videos, PDFs, documents, music, zips, apps and the rest, from the phone and its SD card.",
                "Find and send" to "Search by name or folder, sort by newest or largest. Hold one to select, then Select all and Send.",
                "Allow it once" to "Android asks for “All files access” to list anything besides photos and videos.",
            )
        }
        RetroWindow("04  Customise", Modifier.fillMaxWidth()) {
            Rows(
                "Settings" to "Menu ⋮ → Settings: theme, text size, typeface, background, window style, auto-save, auto-copy, photo quality, notifications and background connection.",
            )
        }
        RetroWindow("05  Troubleshooting", Modifier.fillMaxWidth()) {
            Rows(
                "“Can't reach your laptop”" to "Make sure Tonefer is running on the laptop and both devices are on the same hotspot, USB link or Wi‑Fi. Then tap Retry.",
                "Still not connecting" to "On Ubuntu, open the firewall: sudo ufw allow 8765/tcp. On Windows, mark the hotspot as a Private network.",
                "“This phone was disconnected”" to "It was removed on the laptop, or the laptop was updated to 1.17, where every phone gets its own key. Scan the code the laptop shows now.",
                "Your old chat is missing" to "It is still on the laptop. There, click your phone under Phones and press “Give back earlier chat”.",
            )
        }
    }
}

/** Version check and one-tap update. */
@Composable
fun UpdateBlock() {
    val tone = LocalTone.current
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as com.pankqx.tonefer.ToneferApp
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val u = app.updater.state.collectAsState().value
    Spacer(Modifier.height(10.dp))
    when {
        u.progress != null -> Text("Downloading update… ${(u.progress * 100).toInt()}%", color = tone.accent, fontSize = ts(12.5f))
        u.available -> RetroButton("Update to ${u.latest}", onClick = { scope.launch { app.updater.update() } })
        else -> RetroButton(if (u.checking) "Checking…" else "Check for updates", onClick = { scope.launch { app.updater.check() } })
    }
    u.message?.let {
        Spacer(Modifier.height(6.dp))
        Text(it, color = tone.muted, fontSize = ts(12f))
    }
}

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val tone = LocalTone.current
    val version = BuildConfig.VERSION_NAME
    SubScreen("About", onBack) {
        RetroWindow("Tonefer", Modifier.fillMaxWidth()) {
            Row { DevicesMark() }
            Spacer(Modifier.height(14.dp))
            Brand()
            Spacer(Modifier.height(6.dp))
            Text("Version $version", color = tone.muted, fontSize = ts(12.5f))
            UpdateBlock()
            Spacer(Modifier.height(12.dp))
            Text("Private, offline transfer between phones and laptops.", fontSize = ts(13.5f))
            Spacer(Modifier.height(14.dp))
            Label("Developed & owned by")
            Spacer(Modifier.height(2.dp))
            Text("K S Pankaj", fontWeight = FontWeight.SemiBold, fontSize = ts(15f))
        }
        RetroWindow("Privacy", Modifier.fillMaxWidth()) {
            Rows(
                "No cloud, no account" to "Everything moves directly between your devices over your own hotspot, cable or Wi‑Fi. Tonefer has no servers.",
                "End-to-end encrypted" to "Each note and file is sealed with XSalsa20‑Poly1305 using a 256‑bit key that only this phone and the other side have.",
                "No tracking" to "No analytics, ads or crash reporters. The pairing key is excluded from backups.",
            )
        }
        RetroWindow("Credits", Modifier.fillMaxWidth()) {
            Label("Open-source components")
            Spacer(Modifier.height(6.dp))
            Text(
                "IBM Plex Mono — SIL Open Font License 1.1\nOkHttp — Apache 2.0\nCoil — Apache 2.0\nZXing Android Embedded — Apache 2.0\nAndroidX & Jetpack Compose — Apache 2.0",
                color = tone.muted, fontSize = ts(12.5f), lineHeight = ts(19f),
            )
            Spacer(Modifier.height(14.dp))
            Row {
                Text("© 2026 K S Pankaj. All rights reserved.", color = tone.muted, fontSize = ts(12f))
                Spacer(Modifier.width(4.dp))
            }
        }
    }
}
