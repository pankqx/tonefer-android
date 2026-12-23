package com.pankqx.tonefer.nearby

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import com.pankqx.tonefer.R
import com.pankqx.tonefer.ToneferApp
import com.pankqx.tonefer.net.Conn
import com.pankqx.tonefer.ui.components.Avatar
import com.pankqx.tonefer.ui.components.Brand
import com.pankqx.tonefer.ui.components.Label
import com.pankqx.tonefer.ui.components.MiniIcon
import com.pankqx.tonefer.ui.components.RetroButton
import com.pankqx.tonefer.ui.components.RetroWindow
import com.pankqx.tonefer.ui.components.backdrop
import com.pankqx.tonefer.ui.components.clickableNoRipple
import com.pankqx.tonefer.ui.screens.MenuRow
import com.pankqx.tonefer.ui.screens.RetroMenu
import com.pankqx.tonefer.ui.theme.LocalTone
import com.pankqx.tonefer.ui.theme.ts
import com.pankqx.tonefer.util.Files
import com.pankqx.tonefer.util.Hotspot
import kotlinx.coroutines.launch

/** Where the menu on the first screen can go. */
class HomeLinks(
    val gallery: () -> Unit = {}, val pairLaptop: () -> Unit = {}, val qr: () -> Unit = {},
    val give: () -> Unit = {}, val settings: () -> Unit = {}, val help: () -> Unit = {}, val about: () -> Unit = {},
)

/** The first screen: everyone you can send to, the laptop included. Tap one to start. */
@Composable
fun PeopleScreen(app: ToneferApp, onChat: (String) -> Unit, onLaptop: () -> Unit, onSend: () -> Unit, links: HomeLinks) {
    val tone = LocalTone.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by app.settings.state.collectAsState()
    val near by app.nearby.near.collectAsState()
    val contacts by app.nearby.contacts.collectAsState()
    val chats by app.nearby.chats.collectAsState()
    val unread by app.nearby.unread.collectAsState()
    val moves by app.nearby.moves.collectAsState()
    val tray by app.nearby.tray.collectAsState()
    val conn by app.client.conn.collectAsState()
    var menu by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }

    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && Build.FINGERPRINT != "robolectric" &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notify.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    fun person(id: String) {
        if (tray != null) app.nearby.sendTray(id)
        onChat(id)
    }
    fun laptop() {
        val t = tray
        if (t != null) {
            app.nearby.tray.value = null
            app.scope.launch {
                if (t.text != null) app.client.sendText(t.text)
                else if (t.zip) app.client.sendZip(Pick.describe(t.picks).substringBeforeLast('.'), t.picks.map { it.outgoing() })
                else app.client.sendFiles(t.picks.map { it.outgoing() })
            }
        }
        onLaptop()
    }

    val saved = contacts.map { it.id }.toSet()
    val people = near.filter { !it.laptop }.sortedByDescending { it.id in saved }
    val paired = settings.pairing
    val laptops = near.filter { it.laptop && (paired == null || conn is Conn.Unpaired || (it.host != paired.host && it.name != paired.laptop)) }
    val away = contacts.filter { c -> near.none { it.id == c.id } }.sortedByDescending { c -> chats[c.id]?.lastOrNull()?.time ?: c.added }

    Column(Modifier.fillMaxSize().backdrop()) {
        Column(Modifier.background(tone.paper)) {
            Row(Modifier.statusBarsPadding().fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Brand()
                Spacer(Modifier.weight(1f))
                Row(Modifier.clickableNoRipple { naming = true }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(settings.myName.ifBlank { "You" }, fontSize = ts(13f), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 130.dp))
                    Spacer(Modifier.width(8.dp))
                    Avatar(settings.myName, app.client.device, 28)
                }
                Spacer(Modifier.width(4.dp))
                Box {
                    MiniIcon(R.drawable.ic_more, "Menu", tone.ink) { menu = true }
                    RetroMenu(menu, onDismiss = { menu = false }) {
                        MenuRow("Gallery") { menu = false; links.gallery() }
                        MenuRow("Send with a QR code") { menu = false; links.qr() }
                        MenuRow("Give Tonefer to a friend") { menu = false; links.give() }
                        MenuRow("Pair a laptop with its code") { menu = false; links.pairLaptop() }
                        MenuRow("Turn on hotspot") { menu = false; Hotspot.open(context) }
                        MenuRow("Settings") { menu = false; links.settings() }
                        MenuRow("Instructions") { menu = false; links.help() }
                        MenuRow("About Tonefer") { menu = false; links.about() }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(tone.line))
        }

        tray?.let { t ->
            Row(Modifier.fillMaxWidth().background(tone.accent).padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Tap who gets it", color = tone.accentInk, fontWeight = FontWeight.SemiBold, fontSize = ts(15f))
                    Text(t.label + (if (t.bytes > 0) " · ${Files.humanSize(t.bytes)}" else "") + if (t.zip) " · as one zip" else "",
                        color = tone.accentInk, fontSize = ts(12.5f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                MiniIcon(R.drawable.ic_close, "Don't send", tone.accentInk) { app.nearby.tray.value = null }
            }
        }

        val upd by app.updater.state.collectAsState()
        if (upd.available) Row(Modifier.fillMaxWidth().background(tone.accentSoft).padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(upd.progress?.let { "Downloading update… ${(it * 100).toInt()}%" } ?: upd.message ?: "Tonefer ${upd.latest} is available", fontSize = ts(12.5f), modifier = Modifier.weight(1f))
            if (upd.progress == null) Text("UPDATE", color = tone.accent, fontWeight = FontWeight.SemiBold, fontSize = ts(12.5f),
                modifier = Modifier.clickableNoRipple { app.scope.launch { app.updater.update() } }.padding(start = 12.dp))
        }

        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!settings.visible) item("hidden") {
                Row(Modifier.fillMaxWidth().background(tone.accentSoft).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("You're hidden from people nearby.", fontSize = ts(12.5f), modifier = Modifier.weight(1f))
                    Text("SHOW ME", color = tone.accent, fontWeight = FontWeight.SemiBold, fontSize = ts(12.5f),
                        modifier = Modifier.clickableNoRipple { scope.launch { app.settings.update { it.copy(visible = true) } } }.padding(start = 12.dp))
                }
            }
            item("near") {
                Row(Modifier.padding(start = 4.dp, top = 4.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Label("Nearby")
                    Spacer(Modifier.width(10.dp))
                    Looking()
                }
            }
            if (paired != null && conn !is Conn.Unpaired) item("laptop") {
                val online = conn is Conn.Online
                PersonRow(paired.laptop.ifBlank { "Laptop" }, "laptop", online, if (online) "Your laptop · connected" else "Your laptop · open Tonefer on it", laptop = true) { laptop() }
            }
            items(laptops, key = { it.id }) { n ->
                PersonRow(n.name, n.id, true, "Laptop · tap to connect", laptop = true, isNew = true) { app.nearby.connect(n) { laptop() } }
            }
            items(people, key = { it.id }) { n ->
                val move = moves.firstOrNull { it.person == n.id }
                val known = n.id in saved
                val status = when {
                    move != null -> (if (move.sending) "Sending " else "Receiving ") + "${move.percent}%"
                    known -> last(chats[n.id]) ?: "Connected before · here now"
                    else -> "New · tap to connect"
                }
                PersonRow(n.name, n.id, true, status, unread = unread[n.id] ?: 0, isNew = !known, time = chats[n.id]?.lastOrNull()?.time?.takeIf { known }) {
                    if (known) person(n.id) else app.nearby.connect(n) { person(n.id) }
                }
            }
            if (people.isEmpty()) item("none") {
                Column(Modifier.fillMaxWidth().background(tone.paper).border(1.dp, tone.line).padding(16.dp)) {
                    Text("No phones here yet", fontWeight = FontWeight.SemiBold, fontSize = ts(15f))
                    Spacer(Modifier.height(4.dp))
                    Text("1. Put both phones on the same Wi‑Fi. No Wi‑Fi? Turn on one phone's hotspot and join it from the other.\n2. Open Tonefer on both. Names show up here by themselves.",
                        color = tone.muted, fontSize = ts(13f), lineHeight = ts(20f))
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RetroButton("Hotspot", modifier = Modifier.weight(1f), onClick = { if (!Hotspot.open(context)) Toast.makeText(context, "Open Settings → Hotspot", Toast.LENGTH_SHORT).show() })
                        RetroButton("Wi‑Fi", modifier = Modifier.weight(1f), onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) } })
                    }
                }
            }
            if (away.isNotEmpty()) {
                item("saved") { Label("Not nearby right now", Modifier.padding(start = 4.dp, top = 14.dp, bottom = 2.dp)) }
                items(away, key = { "a" + it.id }) { c ->
                    PersonRow(c.name, c.id, false, last(chats[c.id]) ?: "Saved", unread = unread[c.id] ?: 0, time = chats[c.id]?.lastOrNull()?.time) {
                        if (tray != null) Toast.makeText(context, "${c.name} isn't nearby right now", Toast.LENGTH_SHORT).show() else onChat(c.id)
                    }
                }
            }
            item("qr") {
                Row(Modifier.fillMaxWidth().clickableNoRipple(links.qr).padding(horizontal = 4.dp, vertical = 16.dp)) {
                    Text("iPhone, or no Tonefer on their phone? ", color = tone.muted, fontSize = ts(12.5f))
                    Text("Use a QR code", color = tone.accent, fontSize = ts(12.5f), fontWeight = FontWeight.Medium)
                }
            }
        }

        if (tray == null) Box(Modifier.fillMaxWidth().background(tone.paper).navigationBarsPadding().padding(12.dp)) {
            RetroButton("Send", primary = true, icon = R.drawable.ic_send, modifier = Modifier.fillMaxWidth(), onClick = onSend)
        }
    }

    if (naming) Dialog(onDismissRequest = { naming = false }) {
        RetroWindow("Your username", onClose = { naming = false }) {
            NameField(settings.myName, "Save") { n ->
                naming = false
                scope.launch { app.settings.update { it.copy(myName = n) }; app.client.announceName() }
            }
        }
    }
}

private fun last(chat: List<Msg>?): String? = chat?.lastOrNull()?.let { m -> (if (m.mine) "You: " else "") + (m.text?.replace('\n', ' ') ?: m.label) }

/** Three small squares taking turns: still looking. */
@Composable
private fun Looking() {
    val tone = LocalTone.current
    val t by rememberInfiniteTransition(label = "look").animateFloat(0f, 3f, infiniteRepeatable(tween(1500, easing = LinearEasing)), label = "look")
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (i in 0..2) Box(Modifier.size(5.dp).alpha(if (t.toInt() == i) 1f else .25f).background(tone.accent))
    }
}

@Composable
private fun PersonRow(name: String, id: String, online: Boolean, status: String, laptop: Boolean = false, unread: Int = 0, isNew: Boolean = false, time: Long? = null, onClick: () -> Unit) {
    val tone = LocalTone.current
    Row(
        Modifier.fillMaxWidth().background(tone.paper).border(1.dp, if (isNew) tone.accent else tone.line).clickableNoRipple(onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(name, id, 42, online, if (laptop) R.drawable.ic_arrows else null)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(name, fontWeight = FontWeight.SemiBold, fontSize = ts(15.5f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(status, color = if (isNew) tone.accent else tone.muted, fontSize = ts(12.5f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End) {
        if (time != null) Text(android.text.format.DateUtils.formatSameDayTime(time, System.currentTimeMillis(), java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).toString(),
            color = tone.muted, fontSize = ts(11f), modifier = Modifier.padding(start = 8.dp, bottom = 4.dp))
        if (unread > 0) Box(Modifier.background(tone.accent).padding(horizontal = 7.dp, vertical = 2.dp)) {
            Text(if (unread > 99) "99+" else "$unread", color = tone.accentInk, fontSize = ts(11.5f), fontWeight = FontWeight.SemiBold)
        }
        }
    }
}

@Composable
private fun NameField(start: String, button: String, onDone: (String) -> Unit) {
    val tone = LocalTone.current
    var name by remember { mutableStateOf(start) }
    Text("People nearby see this name. It stays on your phone: there's no account.", color = tone.muted, fontSize = ts(13f), lineHeight = ts(19f))
    Spacer(Modifier.height(14.dp))
    BasicTextField(
        value = name, onValueChange = { name = it.take(24) }, singleLine = true,
        textStyle = TextStyle(fontFamily = tone.family, fontSize = ts(17f), color = tone.ink), cursorBrush = SolidColor(tone.accent),
        modifier = Modifier.fillMaxWidth().border(1.dp, tone.line).padding(13.dp),
        decorationBox = { inner -> if (name.isEmpty()) Text("Username", color = tone.muted, fontSize = ts(17f)); inner() },
    )
    Spacer(Modifier.height(14.dp))
    RetroButton(button, primary = true, enabled = name.isNotBlank(), modifier = Modifier.fillMaxWidth(), onClick = { onDone(name.trim()) })
}

/** The very first screen of a new install. */
@Composable
fun NameScreen(app: ToneferApp) {
    val tone = LocalTone.current
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().backdrop().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.Center) {
        Brand()
        Spacer(Modifier.height(22.dp))
        Text("Pick a username", fontSize = ts(25f), fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        NameField("", "Continue") { n ->
            scope.launch { app.settings.update { it.copy(myName = n) }; app.client.announceName() }
        }
        Spacer(Modifier.height(22.dp))
        Text("Phone to phone and phone to laptop. No internet, no cloud, no ads.", color = tone.muted, fontSize = ts(12.5f))
    }
}

/** "Asha wants to connect" on the other person's phone, and "Waiting for Ben" on yours. Shown over any screen. */
@Composable
fun ConnectDialogs(app: ToneferApp, onAccepted: (String) -> Unit = {}) {
    val tone = LocalTone.current
    val asks by app.nearby.asks.collectAsState()
    val asking by app.nearby.asking.collectAsState()
    asks.firstOrNull()?.let { a ->
        Dialog(onDismissRequest = { app.nearby.answer(a, false) }) {
            RetroWindow("Someone nearby", dot = tone.accent) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(a.name, a.id, 44)
                    Spacer(Modifier.width(14.dp))
                    Text("${a.name} wants to connect", fontWeight = FontWeight.SemiBold, fontSize = ts(16f), lineHeight = ts(22f))
                }
                Code(a.code, "Accept only if ${a.name}'s phone shows the same number. After this, what they send arrives without asking.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RetroButton("Decline", modifier = Modifier.weight(1f), onClick = { app.nearby.answer(a, false) })
                    RetroButton("Accept", primary = true, modifier = Modifier.weight(1f), onClick = { app.nearby.answer(a, true); onAccepted(a.id) })
                }
            }
        }
        return
    }
    asking?.let { a ->
        Dialog(onDismissRequest = { }) {
            RetroWindow("Connecting", dot = tone.sun) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(a.name, a.id, 44)
                    Spacer(Modifier.width(14.dp))
                    Text(if (a.code == null) "Reaching ${a.name}…" else "Waiting for ${a.name} to accept", fontWeight = FontWeight.SemiBold, fontSize = ts(16f), lineHeight = ts(22f))
                }
                Code(a.code ?: "····", "They should see the same number. You only do this once.")
                RetroButton("Cancel", modifier = Modifier.fillMaxWidth(), onClick = { app.nearby.stopAsking() })
            }
        }
    }
}

@Composable
private fun Code(code: String, text: String) {
    val tone = LocalTone.current
    Spacer(Modifier.height(16.dp))
    Text(code, fontSize = ts(34f), letterSpacing = 8.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().background(tone.soft).padding(vertical = 12.dp))
    Spacer(Modifier.height(10.dp))
    Text(text, color = tone.muted, fontSize = ts(12.5f), lineHeight = ts(18f))
    Spacer(Modifier.height(16.dp))
}
