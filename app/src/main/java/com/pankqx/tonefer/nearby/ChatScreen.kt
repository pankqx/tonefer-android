package com.pankqx.tonefer.nearby

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.util.LruCache
import android.util.Size
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pankqx.tonefer.R
import com.pankqx.tonefer.ToneferApp
import com.pankqx.tonefer.ui.components.Avatar
import com.pankqx.tonefer.ui.components.ConfirmDialog
import com.pankqx.tonefer.ui.components.IconSquare
import com.pankqx.tonefer.ui.components.JumpToLatest
import com.pankqx.tonefer.ui.components.Label
import com.pankqx.tonefer.ui.components.MiniIcon
import com.pankqx.tonefer.ui.components.RetroButton
import com.pankqx.tonefer.ui.components.backdrop
import com.pankqx.tonefer.ui.components.clickableNoRipple
import com.pankqx.tonefer.ui.components.rememberChatFollow
import com.pankqx.tonefer.ui.screens.MenuRow
import com.pankqx.tonefer.ui.screens.RetroMenu
import com.pankqx.tonefer.ui.theme.LocalTone
import com.pankqx.tonefer.ui.theme.ts
import com.pankqx.tonefer.util.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun clock(t: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(t))
private fun day(t: Long): String = SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(Date(t))

/** Everything sent between you and one person. Kept until you delete it. */
@Composable
fun ChatScreen(app: ToneferApp, id: String, onBack: () -> Unit, onAttach: () -> Unit, onForward: () -> Unit) {
    val tone = LocalTone.current
    val context = LocalContext.current
    val contacts by app.nearby.contacts.collectAsState()
    val near by app.nearby.near.collectAsState()
    val chats by app.nearby.chats.collectAsState()
    val moves by app.nearby.moves.collectAsState()
    val person = contacts.firstOrNull { it.id == id }
    LaunchedEffect(person == null) { if (person == null) onBack() }
    if (person == null) return
    val online = near.any { it.id == id }
    val msgs = chats[id].orEmpty()
    var draft by rememberSaveable(id) { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<String?>(null) }
    var lost by remember { mutableStateOf(false) }
    var openBatch by rememberSaveable(id) { mutableStateOf<String?>(null) }
    val list = rememberLazyListState()
    val follow = rememberChatFollow(list, msgs.size, msgs.lastOrNull()?.mine == true)

    DisposableEffect(id) { app.nearby.openChat = id; onDispose { app.nearby.openChat = null } }
    LaunchedEffect(id, online) { lost = false; if (online) app.nearby.verify(id) { lost = true } }
    val view = LocalView.current
    val busy = moves.any { it.person == id }
    DisposableEffect(busy) { view.keepScreenOn = busy; onDispose { view.keepScreenOn = false } }

    val batch = openBatch?.let { b -> msgs.firstOrNull { it.id == b } }
    if (batch != null) {
        BatchScreen(app, id, batch, onBack = { openBatch = null }, onForward = onForward)
        return
    }

    Column(Modifier.fillMaxSize().backdrop().imePadding()) {
        Column(Modifier.background(tone.paper)) {
            Row(Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                MiniIcon(R.drawable.ic_back, "Back", tone.ink, onBack)
                Spacer(Modifier.width(6.dp))
                Avatar(person.name, id, 36, online)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(person.name, fontWeight = FontWeight.SemiBold, fontSize = ts(16f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (online) "Nearby" else "Not nearby", color = if (online) tone.accent else tone.muted, fontSize = ts(12f))
                }
                Box {
                    MiniIcon(R.drawable.ic_more, "Menu", tone.ink) { menu = true }
                    RetroMenu(menu, onDismiss = { menu = false }) {
                        MenuRow("Clear history") { menu = false; confirm = "clear" }
                        MenuRow("Forget ${person.name}") { menu = false; confirm = "forget" }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(tone.line))
        }
        if (lost) Row(Modifier.fillMaxWidth().background(tone.accentSoft).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${person.name}'s phone doesn't know you any more.", fontSize = ts(12.5f), modifier = Modifier.weight(1f))
            Text("CONNECT", color = tone.accent, fontWeight = FontWeight.SemiBold, fontSize = ts(12.5f), modifier = Modifier.clickableNoRipple {
                near.firstOrNull { it.id == id }?.let { n -> app.nearby.connect(n) { lost = false } }
            }.padding(start = 12.dp))
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(state = list, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (msgs.isEmpty()) item {
                    Column(Modifier.fillMaxWidth().padding(top = 60.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("You're connected", fontWeight = FontWeight.SemiBold, fontSize = ts(18f))
                        Spacer(Modifier.height(6.dp))
                        Text("Tap + to send photos, videos, files, apps, music or contacts. They land in ${person.name}'s gallery and folders by themselves.",
                            color = tone.muted, fontSize = ts(13.5f), lineHeight = ts(20f), textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 300.dp))
                    }
                }
                items(msgs.size, key = { msgs[it].id }) { i ->
                    val m = msgs[i]
                    Column(Modifier.fillMaxWidth()) {
                        if (i == 0 || day(msgs[i - 1].time) != day(m.time)) Label(day(m.time), Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp, bottom = 12.dp))
                        Bubble(app, id, m, moves.firstOrNull { it.id == m.id }, onOpen = {
                            val only = m.files.singleOrNull()
                            if (only != null && m.count <= 1) openShared(context, only) else if (m.files.isNotEmpty()) openBatch = m.id
                        })
                    }
                }
            }
            JumpToLatest(follow)
        }

        Row(Modifier.navigationBarsPadding().padding(12.dp).fillMaxWidth().background(tone.paper).border(1.dp, tone.line).padding(6.dp), verticalAlignment = Alignment.Bottom) {
            IconSquare(R.drawable.ic_plus, "Send photos and files", onClick = onAttach, primary = msgs.isEmpty())
            BasicTextField(
                value = draft, onValueChange = { draft = it },
                modifier = Modifier.weight(1f).heightIn(min = 44.dp, max = 150.dp).padding(horizontal = 10.dp, vertical = 11.dp),
                textStyle = TextStyle(fontFamily = tone.family, fontSize = ts(15f), lineHeight = ts(21f), color = tone.ink), cursorBrush = SolidColor(tone.accent),
                decorationBox = { inner -> if (draft.isEmpty()) Text("Message", color = tone.muted, fontSize = ts(15f)); inner() },
            )
            IconSquare(R.drawable.ic_send, "Send", primary = true, enabled = draft.isNotBlank(), onClick = { app.nearby.sendText(id, draft.trim()); draft = "" })
        }
    }

    when (confirm) {
        "clear" -> ConfirmDialog("Clear this history?", "It's removed from this phone only. Photos and files already saved stay in your gallery.", "Clear",
            { confirm = null; app.nearby.clear(id) }, { confirm = null })
        "forget" -> ConfirmDialog("Forget ${person.name}?", "The history here is cleared, and they have to ask again before they can send you anything.", "Forget",
            { confirm = null; app.nearby.forget(id) }, { confirm = null })
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Bubble(app: ToneferApp, id: String, m: Msg, move: Move?, onOpen: () -> Unit) {
    val tone = LocalTone.current
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val ink = if (m.mine) tone.mineInk else tone.ink
    val quiet = if (m.mine) tone.mineMuted else tone.muted
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (m.mine) Arrangement.End else Arrangement.Start) {
        Column(
            Modifier.widthIn(max = 300.dp).background(if (m.mine) tone.mine else tone.paper).border(1.dp, if (m.mine) tone.mine else tone.line)
                .combinedClickable(onClick = { if (m.text == null) onOpen() else { Files.copyText(context, m.text); Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show() } }, onLongClick = { menu = true })
                .padding(10.dp),
        ) {
            RetroMenu(menu, onDismiss = { menu = false }) {
                if (m.text != null) MenuRow("Copy") { menu = false; Files.copyText(context, m.text) }
                if (move == null) MenuRow("Delete from history") { menu = false; app.nearby.delete(id, m) }
            }
            if (m.text != null) Text(m.text, color = ink, fontSize = ts(15f), lineHeight = ts(21f))
            else {
                val media = m.files.filter { it.isMedia }
                if (media.size == 1 && m.count <= 1) Thumb(media[0], Modifier.fillMaxWidth().height(200.dp))
                else if (media.isNotEmpty()) {
                    val show = media.take(4)
                    show.chunked(2).forEach { two ->
                        Row(Modifier.fillMaxWidth().padding(bottom = 3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            two.forEach { f ->
                                Box(Modifier.weight(1f).aspectRatio(1.25f)) {
                                    Thumb(f, Modifier.fillMaxSize())
                                    if (f === show.last() && media.size > 4) Box(Modifier.fillMaxSize().background(Color(0x99000000)), contentAlignment = Alignment.Center) {
                                        Text("+${media.size - 4}", color = Color.White, fontSize = ts(20f), fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                            if (two.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
                val rest = m.files.filterNot { it.isMedia }
                rest.take(3).forEach { FileLine(it, ink, quiet) }
                if (rest.size > 3) Text("and ${rest.size - 3} more", color = quiet, fontSize = ts(12.5f), modifier = Modifier.padding(top = 4.dp))
                if (m.count > 1 || m.files.isEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(m.label, color = ink, fontWeight = FontWeight.SemiBold, fontSize = ts(14f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            if (move != null) {
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth().height(6.dp).background(ink.copy(alpha = .22f))) {
                    Box(Modifier.fillMaxWidth(move.progress).height(6.dp).background(if (m.mine) tone.mineInk else tone.accent))
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        (if (move.count > 1) "${minOf(move.done + 1, move.count)} of ${move.count} · " else "") + "${move.percent}%" + (if (move.bps > 0) " · %.1f MB/s".format(move.bps / 1e6) else "") + left(move),
                        color = quiet, fontSize = ts(11.5f), modifier = Modifier.weight(1f),
                    )
                    Text("STOP", color = ink, fontSize = ts(11.5f), fontWeight = FontWeight.SemiBold, modifier = Modifier.clickableNoRipple { app.nearby.stop(move) }.padding(start = 10.dp, top = 4.dp, bottom = 4.dp))
                }
            } else {
                Spacer(Modifier.height(6.dp))
                val state = when {
                    m.state == MsgState.MOVING -> "Waiting…"
                    m.state == MsgState.STOPPED -> if (m.mine) m.note ?: "Not sent" else "Didn't arrive"
                    m.state == MsgState.PARTIAL -> if (m.mine) (m.note ?: "Partly sent") else "${m.files.size} of ${m.count} arrived"
                    m.text != null -> null
                    m.mine -> Files.humanSize(m.bytes)
                    m.files.isEmpty() -> "deleted from this phone"
                    else -> Files.humanSize(m.bytes) + if (m.files.all { it.isMedia }) " · in your gallery" else " · saved"
                }
                Text(listOfNotNull(clock(m.time), state).joinToString(" · "), color = quiet, fontSize = ts(11.5f))
                if (m.state != MsgState.DONE && app.nearby.canRetry(m)) Text("SEND AGAIN", color = ink, fontSize = ts(11.5f), fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickableNoRipple { app.nearby.again(id, m) }.padding(top = 8.dp, bottom = 2.dp))
                val zip = m.files.singleOrNull()?.takeIf { !m.mine && it.uri != null && it.name.endsWith(".zip", true) }
                if (zip != null) Text("UNZIP TO GALLERY & FILES", color = tone.accent, fontSize = ts(11.5f), fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickableNoRipple { app.nearby.unzip(id, zip) }.padding(top = 8.dp, bottom = 2.dp))
            }
        }
    }
}

private fun left(m: Move): String {
    if (m.bps < 1000 || m.total <= m.bytes) return ""
    val s = ((m.total - m.bytes) / m.bps).toLong()
    return if (s < 5) "" else if (s < 60) " · $s s left" else " · ${s / 60 + 1} min left"
}

@Composable
private fun FileLine(f: Shared, ink: Color, quiet: Color) {
    val tone = LocalTone.current
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(38.dp).background(tone.soft), contentAlignment = Alignment.Center) {
            Text(f.name.substringAfterLast('.', "file").take(4).uppercase(), color = tone.accent, fontSize = ts(10f), fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(f.name, color = ink, fontSize = ts(13.5f), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (f.size > 0) Text(Files.humanSize(f.size), color = quiet, fontSize = ts(11.5f))
        }
    }
}

private val thumbs = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 10 / 1024).toInt()) {
    override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
}

/** Android's own thumbnail for a photo or video. */
@Composable
private fun Thumb(f: Shared, modifier: Modifier) {
    val tone = LocalTone.current
    val context = LocalContext.current
    val bmp by produceState(f.uri?.let { thumbs.get(it) }, f.uri) {
        if (value == null && f.uri != null) value = withContext(Dispatchers.IO) {
            try { context.contentResolver.loadThumbnail(Uri.parse(f.uri), Size(480, 480), null).also { thumbs.put(f.uri, it) } } catch (_: Exception) { null }
        }
    }
    Box(modifier.background(tone.soft), contentAlignment = Alignment.Center) {
        bmp?.let { Image(it.asImageBitmap(), f.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            ?: if (!f.mime.startsWith("video/")) Text(f.name.substringAfterLast('.', "").take(4).uppercase(), color = tone.muted, fontSize = ts(11f)) else Unit
        if (f.mime.startsWith("video/")) Text("▶", color = Color.White, fontSize = ts(16f), modifier = Modifier.background(Color(0x80000000)).padding(horizontal = 9.dp, vertical = 4.dp))
    }
}

fun openShared(context: Context, f: Shared) {
    val uri = f.uri?.let(Uri::parse) ?: return
    try {
        if (f.name.endsWith(".apks", true)) {
            if (!context.packageManager.canRequestPackageInstalls()) {
                Toast.makeText(context, "Allow Tonefer to install apps, then tap again", Toast.LENGTH_LONG).show()
                context.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
            } else {
                Toast.makeText(context, "Preparing the app…", Toast.LENGTH_SHORT).show()
                Thread {
                    try { Installer.install(context.applicationContext, uri) } catch (e: Exception) {
                        android.os.Handler(android.os.Looper.getMainLooper()).post { Toast.makeText(context, e.message ?: "Couldn't install it", Toast.LENGTH_LONG).show() }
                    }
                }.start()
            }
            return
        }
        context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, f.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    } catch (_: Exception) { Toast.makeText(context, "No app here opens ${f.name}", Toast.LENGTH_SHORT).show() }
}

/** Everything in one transfer, with Select and Select all. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BatchScreen(app: ToneferApp, id: String, m: Msg, onBack: () -> Unit, onForward: () -> Unit) {
    val tone = LocalTone.current
    val context = LocalContext.current
    var selecting by remember { mutableStateOf(false) }
    var picked by remember(m.files.size) { mutableStateOf(setOf<Int>()) }
    var deleting by remember { mutableStateOf(false) }
    LaunchedEffect(m.files.isEmpty()) { if (m.files.isEmpty()) onBack() }
    val usable = m.files.indices.filter { m.files[it].uri != null }
    fun leave() { if (selecting) { selecting = false; picked = emptySet() } else onBack() }
    BackHandler { leave() }
    Column(Modifier.fillMaxSize().backdrop()) {
        Row(Modifier.background(tone.paper).statusBarsPadding().fillMaxWidth().padding(horizontal = 6.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            MiniIcon(R.drawable.ic_back, "Back", tone.ink) { leave() }
            Text(if (selecting) "${picked.size} selected" else m.label, fontWeight = FontWeight.SemiBold, fontSize = ts(16f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
            Text(if (!selecting) "SELECT" else if (picked.size == usable.size) "SELECT NONE" else "SELECT ALL", color = tone.accent, fontWeight = FontWeight.SemiBold, fontSize = ts(12.5f),
                modifier = Modifier.clickableNoRipple {
                    if (!selecting) selecting = true else picked = if (picked.size == usable.size) emptySet() else usable.toSet()
                }.padding(10.dp))
        }
        LazyVerticalGrid(GridCells.Fixed(3), Modifier.weight(1f), contentPadding = PaddingValues(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(m.files.size, span = { GridItemSpan(if (m.files[it].isMedia) 1 else maxLineSpan) }) { i ->
                val f = m.files[i]
                val on = i in picked
                Box(Modifier.combinedClickable(
                    onClick = { if (!selecting) openShared(context, f) else if (f.uri != null) picked = if (on) picked - i else picked + i },
                    onLongClick = { selecting = true; if (f.uri != null) picked = picked + i },
                ).then(if (on) Modifier.border(3.dp, tone.accent) else Modifier)) {
                    if (f.isMedia) Thumb(f, Modifier.fillMaxWidth().aspectRatio(1f))
                    else Box(Modifier.fillMaxWidth().background(tone.paper).padding(horizontal = 10.dp, vertical = 5.dp)) { FileLine(f, tone.ink, tone.muted) }
                    if (selecting) Tick(on, Modifier.align(Alignment.TopEnd).padding(6.dp))
                }
            }
        }
        if (picked.isNotEmpty()) Row(Modifier.fillMaxWidth().background(tone.paper).navigationBarsPadding().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val chosen = picked.sorted().map { m.files[it] }
            RetroButton("Send on", primary = true, modifier = Modifier.weight(1f), onClick = {
                app.nearby.tray.value = Tray(chosen.map { f ->
                    val u = Uri.parse(f.uri)
                    Pick("s:${f.uri}", f.name, f.mime, f.size, uri = f.uri) { context.applicationContext.contentResolver.openInputStream(u) ?: throw java.io.IOException("Gone") }
                }, false)
                onForward()
            })
            RetroButton("Share", modifier = Modifier.weight(1f), onClick = { shareOut(context, chosen) })
            if (!m.mine) RetroButton("Delete", danger = true, modifier = Modifier.weight(1f), onClick = { deleting = true })
        }
        if (deleting) ConfirmDialog("Delete ${if (picked.size == 1) "this file" else "these ${picked.size} files"}?", "They're removed from this phone, your gallery included. This can't be undone.", "Delete",
            { deleting = false; app.nearby.deleteFiles(id, m, picked) }, { deleting = false })
    }
}

private fun shareOut(context: Context, files: List<Shared>) {
    val uris = ArrayList(files.mapNotNull { it.uri?.let(Uri::parse) })
    val type = files.map { it.mime }.distinct().singleOrNull() ?: files.map { it.mime.substringBefore('/') }.distinct().singleOrNull()?.let { "$it/*" } ?: "*/*"
    val i = Intent(if (uris.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).setType(type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    if (uris.size == 1) i.putExtra(Intent.EXTRA_STREAM, uris[0]) else i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
    i.clipData = ClipData.newRawUri(null, uris[0]).also { c -> uris.drop(1).forEach { c.addItem(ClipData.Item(it)) } }
    try { context.startActivity(Intent.createChooser(i, null)) } catch (_: Exception) { Toast.makeText(context, "Too many at once for another app. Pick fewer.", Toast.LENGTH_SHORT).show() }
}

/** The square check mark used wherever things are selected. */
@Composable
fun Tick(on: Boolean, modifier: Modifier = Modifier) {
    val tone = LocalTone.current
    Box(modifier.size(22.dp).background(if (on) tone.accent else tone.paper.copy(alpha = .75f)).border(1.5.dp, if (on) tone.accent else tone.ink.copy(alpha = .5f)), contentAlignment = Alignment.Center) {
        if (on) Text("✓", color = tone.accentInk, fontSize = ts(13f), fontWeight = FontWeight.Bold)
    }
}
