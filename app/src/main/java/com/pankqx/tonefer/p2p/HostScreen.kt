package com.pankqx.tonefer.p2p

import android.graphics.Bitmap
import android.media.ThumbnailUtils
import android.util.Size
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.pankqx.tonefer.ui.components.JumpToLatest
import com.pankqx.tonefer.R
import com.pankqx.tonefer.ToneferApp
import com.pankqx.tonefer.data.Item
import com.pankqx.tonefer.gallery.MediaItem
import com.pankqx.tonefer.gallery.Reels
import com.pankqx.tonefer.ui.components.DeleteDialog
import com.pankqx.tonefer.ui.components.IconSquare
import com.pankqx.tonefer.ui.components.Label
import com.pankqx.tonefer.ui.components.MiniIcon
import com.pankqx.tonefer.ui.components.PersonChip
import com.pankqx.tonefer.ui.components.RetroButton
import com.pankqx.tonefer.ui.components.RetroWindow
import com.pankqx.tonefer.ui.components.Rule
import com.pankqx.tonefer.ui.components.StatusLight
import com.pankqx.tonefer.ui.components.backdrop
import com.pankqx.tonefer.ui.components.clickableNoRipple
import com.pankqx.tonefer.ui.components.hardShadow
import com.pankqx.tonefer.ui.components.ruled
import com.pankqx.tonefer.ui.screens.MenuRow
import com.pankqx.tonefer.ui.screens.ProgressBar
import com.pankqx.tonefer.ui.screens.RetroMenu
import com.pankqx.tonefer.ui.screens.Steps
import com.pankqx.tonefer.ui.theme.LocalTone
import com.pankqx.tonefer.ui.theme.ts
import com.pankqx.tonefer.util.Files
import com.pankqx.tonefer.util.Hotspot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

private enum class Tab { CHAT, RECEIVED, PEOPLE }

/**
 * Phone to phone: a QR code for other phones' cameras, then a chat everyone in the room shares.
 * A code lets one phone in, and a phone that joins later never sees what was sent before. Tap a
 * person at the top to send privately; guest codes give one person a private chat only.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HostScreen(app: ToneferApp, onBack: () -> Unit, onSettings: () -> Unit = {}) {
    val tone = LocalTone.current
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val host = app.host
    val state by host.state.collectAsState()
    val allItems by host.items.collectAsState()
    val hidden by host.hiddenIds.collectAsState()
    val items = remember(allItems, hidden) { allItems.filterNot { it.id in hidden } }
    val transfers by host.transfers.collectAsState()
    val people by host.people.collectAsState()
    val contacts by host.contacts.collectAsState()
    var person by remember { mutableStateOf<PhoneHost.Contact?>(null) }
    val codes by host.codes.collectAsState()
    val message by host.messages.collectAsState()
    var showCode by rememberSaveable { mutableStateOf(false) }
    var guestPanel by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf("") }
    var tab by rememberSaveable { mutableStateOf(Tab.CHAT) }
    var target by remember { mutableStateOf(PhoneHost.Target.EVERYONE) }
    var attachMenu by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Item?>(null) }
    var viewing by remember { mutableStateOf<Int?>(null) }
    val list = rememberLazyListState()

    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { host.load() } }
    // The hotspot is often switched on after opening this screen: keep the address fresh.
    LaunchedEffect(state.running) {
        while (state.running) { host.refreshAddresses(); delay(2500) }
    }
    LaunchedEffect(message) {
        message?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show(); host.consumeMessage() }
    }
    // One person's page: just what they sent you, or what you sent only them.
    val shown = remember(items, person) { person?.let { p -> items.filter { it.from == p.id || it.to == p.id } } ?: items }
    // Opens at the newest message and follows new ones, like a messenger.
    val follow = com.pankqx.tonefer.ui.components.rememberChatFollow(list, shown.size, shown.lastOrNull()?.from == "host")
    // As soon as someone connects, swap the big code for the conversation.
    LaunchedEffect(state.guests) { if (state.guests > 0) showCode = false }
    // Someone you were writing to left. A private note must never turn into one for everyone, so it
    // stays addressed to them; only a person or guest code that is gone for good is dropped.
    var saidLeft by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(people, contacts, codes, target) {
        val to = target.to
        if (to == null || to == "host" || people.any { it.id == to }) { saidLeft = null; return@LaunchedEffect }
        val name = target.label
        if (if (target.session != null) codes.none { it.id == target.session } else contacts.none { it.id == to }) {
            draft = ""
            target = PhoneHost.Target.EVERYONE
            Toast.makeText(context, "$name is disconnected", Toast.LENGTH_SHORT).show()
        } else if (saidLeft != to) {
            saidLeft = to
            Toast.makeText(context, "$name left. They get it when they come back.", Toast.LENGTH_SHORT).show()
        }
    }
    val view = LocalView.current
    val awake = state.running && state.guests == 0 || transfers.isNotEmpty()
    DisposableEffect(awake) {
        view.keepScreenOn = awake
        onDispose { view.keepScreenOn = false }
    }

    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { host.sendUris(it, target) }
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { host.sendUris(it, target) }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) {
            Toast.makeText(context, "Packing the folder…", Toast.LENGTH_SHORT).show()
            host.sendFolder(tree, target)
        }
    }
    fun hotspot() { if (!Hotspot.open(context)) Toast.makeText(context, "Open Settings → Hotspot", Toast.LENGTH_SHORT).show() }
    fun start() { app.scope.launch(Dispatchers.IO) { host.start() } }

    // Photos and videos other phones sent, for the Received tab and the viewer.
    val media = remember(items) {
        items.filter { (it.isImage || it.isVideo) && !it.isText }.mapNotNull { item -> host.fileFor(item)?.let { item to it } }
    }

    BackHandler(enabled = viewing != null || showCode || tab != Tab.CHAT || person != null) {
        when {
            viewing != null -> viewing = null
            showCode -> showCode = false
            person != null -> person = null
            else -> tab = Tab.CHAT
        }
    }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().backdrop().imePadding()) {
        // ---- bar ----
        Column(Modifier.background(tone.paper)) {
            Row(
                Modifier.statusBarsPadding().fillMaxWidth().padding(start = 4.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MiniIcon(R.drawable.ic_back, "Back", tone.ink, onBack)
                Column(Modifier.padding(start = 4.dp).weight(1f)) {
                    Text("Send with a QR code", fontWeight = FontWeight.SemiBold, fontSize = ts(15f), maxLines = 1)
                    if (state.name.isNotEmpty()) Text("You are ${state.name}", color = tone.muted, fontSize = ts(11f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (state.running) StatusLight(
                    people.isNotEmpty(),
                    when (val n = people.size) { 0 -> "Waiting"; 1 -> "1 phone"; else -> "$n phones" },
                    Modifier.widthIn(max = 120.dp),
                )
                Box {
                    MiniIcon(R.drawable.ic_more, "Menu", tone.ink) { menu = true }
                    RetroMenu(menu, onDismiss = { menu = false }) {
                        if (state.running) {
                            MenuRow("Add another phone") { menu = false; showCode = true }
                            MenuRow("Guest codes") { menu = false; guestPanel = true }
                            MenuRow("Disconnect everyone") { menu = false; host.disconnectAll(); showCode = true }
                            MenuRow("Turn on hotspot") { menu = false; hotspot() }
                        } else MenuRow("Start") { menu = false; start() }
                        MenuRow("Settings") { menu = false; onSettings() }
                        if (state.running) MenuRow("Stop phone to phone") { menu = false; host.stop() }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(Rule).background(tone.line))
        }

        val mode = when {
            !state.running && items.isEmpty() -> "intro"
            state.running && (showCode || (people.isEmpty() && items.isEmpty())) -> "code"
            else -> "chat"
        }
        AnimatedContent(
            mode, modifier = Modifier.weight(1f), label = "mode",
            transitionSpec = { (fadeIn(tween(220)) + scaleIn(initialScale = .96f)) togetherWith fadeOut(tween(150)) },
        ) { m ->
            when (m) {
                "intro" -> Intro(state.error, onStart = ::start, onHotspot = ::hotspot)
                "code" -> CodePanel(state, onHotspot = ::hotspot, onChoose = host::choose,
                    onDone = if (items.isNotEmpty() || people.isNotEmpty()) ({ showCode = false }) else null)
                else -> Column(Modifier.fillMaxSize()) {
                    if (!state.running) Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).background(tone.accentSoft).padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("The code is off. This is your history.", fontSize = ts(12.5f), modifier = Modifier.weight(1f))
                        RetroButton("Start", primary = true, onClick = ::start)
                    }
                    // ---- people ----
                    AnimatedVisibility(state.running && people.isNotEmpty(), enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            PersonChip("Everyone", "everyone", target == PhoneHost.Target.EVERYONE, null, R.drawable.ic_users) {
                                target = PhoneHost.Target.EVERYONE
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            people.forEach { p ->
                                val label = if (p.session != null) "${p.name} · guest" else p.name
                                PersonChip(label, p.id, target.to == p.id, true) {
                                    target = PhoneHost.Target(p.session, p.id, p.name)
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        }
                    }
                    // ---- tabs ----
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TabChip("Chat", items.size, tab == Tab.CHAT) { tab = Tab.CHAT }
                        TabChip("Received", media.size, tab == Tab.RECEIVED) { tab = Tab.RECEIVED }
                        TabChip("People", contacts.size, tab == Tab.PEOPLE) { tab = Tab.PEOPLE }
                    }
                    if (tab == Tab.CHAT) person?.let { p ->
                        PersonBar(p, onSend = if (people.any { it.id == p.id }) {
                            { target = PhoneHost.Target(p.session, p.id, p.name) }
                        } else null, onClose = { person = null })
                    }
                    if (tab == Tab.CHAT) Box(Modifier.weight(1f).fillMaxWidth()) {
                    LazyColumn(
                        state = list,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (shown.isEmpty() && person != null) item {
                            Text("Nothing from ${person?.name} yet.", color = tone.muted, fontSize = ts(13f), textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(top = 48.dp))
                        }
                        if (items.isEmpty()) item {
                            Column(Modifier.fillMaxWidth().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Connected", fontWeight = FontWeight.SemiBold, fontSize = ts(17f))
                                Spacer(Modifier.height(6.dp))
                                Text("Send a note, photos, files or a whole folder. Tap a name at the top to send to just that person.",
                                    color = tone.muted, fontSize = ts(13f), textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 300.dp))
                            }
                        }
                        items(shown, key = { it.id }) {
                            Box(Modifier.animateItem(fadeInSpec = tween(260), placementSpec = spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow))) {
                                HostSlip(app, it, contacts, onDelete = { deleting = it }, onOpen = { item ->
                                    val i = media.indexOfFirst { m -> m.first.id == item.id }
                                    if (i >= 0) viewing = i
                                })
                            }
                        }
                    }
                    JumpToLatest(follow)
                    } else if (tab == Tab.RECEIVED) ReceivedGrid(media, Modifier.weight(1f)) { viewing = it }
                    else PeopleList(contacts, items, Modifier.weight(1f),
                        onOpen = { person = it; tab = Tab.CHAT },
                        onRemove = { host.remove(it.id) })
                }
            }
        }

        // ---- transfers ----
        transfers.forEach { t ->
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${t.label} ${t.name}", fontSize = ts(11.5f), color = tone.muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (t.bps > 0) Text("%.1f MB/s".format(t.bps / 1e6), fontSize = ts(11.5f), color = tone.accent, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.height(4.dp))
                ProgressBar(t.progress)
            }
        }

        // ---- who it goes to ----
        AnimatedVisibility(state.running && target != PhoneHost.Target.EVERYONE, enter = slideInVertically { it } + fadeIn(), exit = fadeOut()) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_lock), null, tint = tone.sun, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(6.dp))
                Text("ONLY ${target.label.uppercase()} WILL SEE THIS", fontSize = ts(10.5f), color = tone.muted, letterSpacing = 1.sp, modifier = Modifier.weight(1f))
                Text("EVERYONE", fontSize = ts(10.5f), color = tone.accent, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickableNoRipple { target = PhoneHost.Target.EVERYONE })
            }
        }

        // ---- composer ----
        if (state.running) Row(
            Modifier.navigationBarsPadding().padding(12.dp).fillMaxWidth().hardShadow().background(tone.paper).ruled().padding(6.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Box {
                IconSquare(R.drawable.ic_plus, "Attach", onClick = { attachMenu = true })
                RetroMenu(attachMenu, onDismiss = { attachMenu = false }) {
                    MenuRow("Photos & videos") {
                        attachMenu = false
                        pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                    }
                    MenuRow("Files") { attachMenu = false; pickFiles.launch(arrayOf("*/*")) }
                    MenuRow("Folder as zip") { attachMenu = false; pickFolder.launch(null) }
                }
            }
            BasicTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.weight(1f).heightIn(min = 44.dp, max = 150.dp).padding(horizontal = 10.dp, vertical = 11.dp),
                textStyle = TextStyle(fontFamily = tone.family, fontSize = ts(15f), lineHeight = ts(21f), color = tone.ink),
                cursorBrush = SolidColor(tone.accent),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                decorationBox = { inner ->
                    if (draft.isEmpty()) Text(
                        if (target == PhoneHost.Target.EVERYONE) "Note to everyone…" else "Private note to ${target.label}…",
                        color = tone.muted, fontSize = ts(15f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    inner()
                },
            )
            IconSquare(R.drawable.ic_send, "Send", primary = true, enabled = draft.isNotBlank(), onClick = {
                host.sendText(draft, target)
                draft = ""
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            })
        } else Spacer(Modifier.navigationBarsPadding())
    }

    // ---- viewer ----
    viewing?.let { start ->
        val reel = remember(media) {
            media.map { (item, file) ->
                MediaItem(item.id.hashCode().toLong(), Files.uriFor(context, file), item.name ?: file.name, item.ts, item.size,
                    item.isVideo, 0, item.by ?: "Another phone")
            }
        }
        if (reel.isEmpty()) viewing = null
        else Reels(
            reel, start.coerceIn(0, reel.size - 1), onClose = { viewing = null },
            onSend = { m ->
                val (item, file) = media.firstOrNull { it.first.id.hashCode().toLong() == m.id } ?: return@Reels
                app.scope.launch {
                    val msg = try {
                        "Saved to " + withContext(Dispatchers.IO) { Files.saveToDevice(context, file, item.name ?: file.name, item.mime ?: "application/octet-stream", if (app.settings.current.byPerson) item.by else null) }
                    } catch (e: Exception) { "Couldn't save: ${e.message}" }
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            },
            onDelete = { m -> media.firstOrNull { it.first.id.hashCode().toLong() == m.id }?.let { deleting = it.first } },
            sendLabel = "Save",
        )
    }
    }

    deleting?.let { item ->
        DeleteDialog(
            title = if (item.isText) "Delete this note?" else "Delete ${item.name}?",
            canEveryone = true,
            everyoneNote = "Delete for everyone removes it from every connected phone and from this one. Delete for me only hides it here.",
            onEveryone = { deleting = null; host.delete(item) },
            onMe = { deleting = null; host.hide(item) },
            onDismiss = { deleting = null },
        )
    }

    if (guestPanel) GuestCodes(state, codes, onDismiss = { guestPanel = false }, onCreate = { host.startGuest(it) }, onEnd = host::endGuest)
}

@Composable
private fun TabChip(label: String, count: Int, selected: Boolean, onClick: () -> Unit) {
    val tone = LocalTone.current
    Row(
        Modifier.background(if (selected) tone.ink else Color.Transparent).border(1.dp, if (selected) tone.ink else tone.line)
            .clickableNoRipple(onClick).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label.uppercase(), fontSize = ts(11f), letterSpacing = 1.sp, fontWeight = FontWeight.SemiBold, color = if (selected) tone.paper else tone.ink)
        if (count > 0) {
            Spacer(Modifier.width(6.dp))
            Text("$count", fontSize = ts(11f), color = if (selected) tone.paper.copy(alpha = .7f) else tone.muted)
        }
    }
}

/** Everyone who has joined this phone's room, newest first. Tap one for their page. */
@Composable
private fun PeopleList(contacts: List<PhoneHost.Contact>, items: List<Item>, modifier: Modifier, onOpen: (PhoneHost.Contact) -> Unit, onRemove: (PhoneHost.Contact) -> Unit) {
    val tone = LocalTone.current
    if (contacts.isEmpty()) {
        Column(modifier.fillMaxWidth().padding(top = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("No one yet", fontWeight = FontWeight.SemiBold, fontSize = ts(16f))
            Spacer(Modifier.height(6.dp))
            Text("Phones that join are remembered here with what they sent, so you can find it later.",
                color = tone.muted, fontSize = ts(13f), textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 280.dp))
        }
        return
    }
    var removing by remember { mutableStateOf<PhoneHost.Contact?>(null) }
    LazyColumn(modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(contacts, key = { it.id }) { c ->
            val theirs = items.filter { it.from == c.id }
            val photos = theirs.count { it.isImage || it.isVideo }
            val files = theirs.count { !it.isText && !it.isImage && !it.isVideo }
            val notes = theirs.count { it.isText }
            Row(
                Modifier.fillMaxWidth().background(tone.paper).border(1.dp, tone.line).clickableNoRipple { onOpen(c) }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                com.pankqx.tonefer.ui.components.Avatar(c.name, c.id, size = 36, online = c.online)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(c.name, fontWeight = FontWeight.SemiBold, fontSize = ts(15f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(
                            if (c.online) "Here now" else "Seen " + android.text.format.DateUtils.getRelativeTimeSpanString(c.last).toString().lowercase(),
                            photos.takeIf { it > 0 }?.let { "$it photo" + if (it == 1) "" else "s" },
                            files.takeIf { it > 0 }?.let { "$it file" + if (it == 1) "" else "s" },
                            notes.takeIf { it > 0 }?.let { "$it note" + if (it == 1) "" else "s" },
                        ).joinToString(" · "),
                        color = tone.muted, fontSize = ts(12f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Text("REMOVE", fontSize = ts(10.5f), letterSpacing = 1.sp, color = tone.muted,
                    modifier = Modifier.clickableNoRipple { removing = c }.padding(start = 8.dp, top = 6.dp, bottom = 6.dp))
            }
        }
    }
    removing?.let { c ->
        com.pankqx.tonefer.ui.components.ConfirmDialog(
            title = "Remove ${c.name}?",
            text = "Their phone is disconnected and needs a new code to come back. What they sent stays on this phone. Nobody else is affected.",
            confirm = "Remove",
            onConfirm = { removing = null; onRemove(c) },
            onDismiss = { removing = null },
        )
    }
}

/** Shown above the chat while it's filtered to one person. */
@Composable
private fun PersonBar(p: PhoneHost.Contact, onSend: (() -> Unit)?, onClose: () -> Unit) {
    val tone = LocalTone.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp).background(tone.paper).border(1.dp, tone.line).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        com.pankqx.tonefer.ui.components.Avatar(p.name, p.id, size = 24, online = p.online)
        Spacer(Modifier.width(8.dp))
        Text(p.name, fontWeight = FontWeight.SemiBold, fontSize = ts(13.5f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (onSend != null) Text("SEND PRIVATELY", fontSize = ts(10.5f), letterSpacing = 1.sp, color = tone.accent, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clickableNoRipple(onSend).padding(horizontal = 8.dp, vertical = 4.dp))
        Text("EVERYONE", fontSize = ts(10.5f), letterSpacing = 1.sp, color = tone.muted,
            modifier = Modifier.clickableNoRipple(onClose).padding(start = 8.dp, top = 4.dp, bottom = 4.dp))
    }
}

@Composable
private fun ReceivedGrid(media: List<Pair<Item, File>>, modifier: Modifier, onOpen: (Int) -> Unit) {
    val tone = LocalTone.current
    if (media.isEmpty()) {
        Column(modifier.fillMaxWidth().padding(top = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Nothing yet", fontWeight = FontWeight.SemiBold, fontSize = ts(16f))
            Spacer(Modifier.height(6.dp))
            Text("Photos and videos other phones send you show up here.", color = tone.muted, fontSize = ts(13f), textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 280.dp))
        }
        return
    }
    LazyVerticalGrid(GridCells.Adaptive(108.dp), modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        itemsIndexed(media.reversed(), key = { _, m -> m.first.id }) { i, (item, file) ->
            Box(Modifier.aspectRatio(1f).background(tone.soft).clickableNoRipple { onOpen(media.size - 1 - i) }) {
                if (item.isVideo) {
                    val thumb by produceState<Bitmap?>(null, file) {
                        value = withContext(Dispatchers.IO) { runCatching { ThumbnailUtils.createVideoThumbnail(file, Size(320, 320), null) }.getOrNull() }
                    }
                    thumb?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    Text("▶", color = Color.White, fontSize = ts(18f), modifier = Modifier.align(Alignment.Center))
                } else AsyncImage(file, item.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                item.by?.let {
                    Text(it, color = Color.White, fontSize = ts(9.5f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color(0x66000000)).padding(horizontal = 5.dp, vertical = 2.dp))
                }
            }
        }
    }
}

@Composable
private fun Intro(error: String?, onStart: () -> Unit, onHotspot: () -> Unit) {
    val tone = LocalTone.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.Center) {
        RetroWindow(title = "For phones without Tonefer", modifier = Modifier.fillMaxWidth()) {
            Text("Share with any phones. No laptop, no app on theirs.", fontSize = ts(20f), fontWeight = FontWeight.SemiBold, lineHeight = ts(26f))
            Spacer(Modifier.height(8.dp))
            Text(
                "This phone shows a code. Other phones (iPhone or Android) scan it with the camera and open Tonefer in the browser. " +
                    "What you send to everyone reaches the phones that are here, never someone who joins later. Tap a name to send privately. Encrypted, no internet.",
                color = tone.muted,
            )
            Spacer(Modifier.height(16.dp))
            Steps(
                "Turn on this phone's hotspot",
                "Join that hotspot on the other phones",
                "Press Start and scan the code with their cameras",
            )
            Spacer(Modifier.height(18.dp))
            RetroButton("Start", primary = true, icon = R.drawable.ic_qr, modifier = Modifier.fillMaxWidth(), onClick = onStart)
            Spacer(Modifier.height(10.dp))
            RetroButton("Turn on hotspot", icon = R.drawable.ic_link, modifier = Modifier.fillMaxWidth(), onClick = onHotspot)
            error?.let {
                Spacer(Modifier.height(12.dp))
                Text(it, color = tone.danger, fontSize = ts(12.5f))
            }
            Spacer(Modifier.height(12.dp))
            Text("Already on the same Wi‑Fi? That works too, no hotspot needed. A code lets one phone in, then the next code appears. Phones that joined before reconnect by themselves.",
                color = tone.muted, fontSize = ts(12f))
        }
    }
}

@Composable
private fun CodePanel(
    state: PhoneHost.State,
    onHotspot: () -> Unit,
    onChoose: (String) -> Unit,
    onDone: (() -> Unit)?,
    url: String? = state.url,
    title: String = "Scan with the other phone",
) {
    val tone = LocalTone.current
    val qr = remember(url) { url?.let { qrBitmap(it) } }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        RetroWindow(title = title, modifier = Modifier.fillMaxWidth(), onClose = onDone, dot = tone.accent) {
            if (qr == null) {
                Text("Turn on your hotspot", fontWeight = FontWeight.SemiBold, fontSize = ts(17f))
                Spacer(Modifier.height(6.dp))
                Text("The code appears here as soon as this phone is sharing a hotspot or is on Wi‑Fi.", color = tone.muted, fontSize = ts(13f))
                Spacer(Modifier.height(14.dp))
                RetroButton("Turn on hotspot", primary = true, icon = R.drawable.ic_link, modifier = Modifier.fillMaxWidth(), onClick = onHotspot)
            } else {
                // Always dark on white: every camera reads that, in light and dark theme alike.
                Box(Modifier.fillMaxWidth().aspectRatio(1f).background(Color.White).padding(14.dp)) {
                    Image(qr.asImageBitmap(), "Pairing code", Modifier.fillMaxSize(), contentScale = ContentScale.Fit, filterQuality = FilterQuality.None)
                }
                Spacer(Modifier.height(14.dp))
                Steps(
                    "On the other phone, join this phone's hotspot",
                    "Open its camera and point it at the code",
                    "Tap the link that pops up. Done.",
                )
                Spacer(Modifier.height(10.dp))
                Label("Address")
                Spacer(Modifier.height(4.dp))
                Text("${state.address}:${state.port}", fontSize = ts(13f), fontWeight = FontWeight.Medium)
                if (state.addresses.size > 1) {
                    Spacer(Modifier.height(8.dp))
                    Text("Not connecting? Try the other network:", color = tone.muted, fontSize = ts(12f))
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.addresses.forEach { a ->
                            val on = a == state.address
                            Text(a, fontSize = ts(12f), color = if (on) tone.accentInk else tone.ink,
                                modifier = Modifier.background(if (on) tone.accent else tone.soft).clickableNoRipple { onChoose(a) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp))
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text("This code lets one phone in. After it is scanned, a new one appears for the next phone. Everyone starts with an empty chat.",
                    color = tone.muted, fontSize = ts(11.5f))
            }
        }
    }
}

@Composable
private fun GuestCodes(
    state: PhoneHost.State,
    codes: List<PhoneHost.GuestCode>,
    onDismiss: () -> Unit,
    onCreate: (String) -> PhoneHost.GuestCode,
    onEnd: (String) -> Unit,
) {
    val tone = LocalTone.current
    var name by remember { mutableStateOf("") }
    var showing by remember { mutableStateOf<PhoneHost.GuestCode?>(null) }
    Dialog(onDismissRequest = onDismiss) {
        val g = showing
        if (g != null) {
            Box(Modifier.heightIn(max = 640.dp)) {
                CodePanel(state, onHotspot = {}, onChoose = {}, onDone = { showing = null }, url = state.urlFor(g.key), title = "Guest code · ${g.name}")
            }
        } else RetroWindow("Guest codes", onClose = onDismiss, dot = tone.sun) {
            Text("A guest gets their own code. They only see what you two send each other, never the room. End the code to cut them off.",
                color = tone.muted, fontSize = ts(12.5f))
            Spacer(Modifier.height(12.dp))
            codes.forEach { c ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(if (c.online) tone.accent else tone.line))
                    Spacer(Modifier.width(8.dp))
                    Text(c.name, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                    Text("CODE", color = tone.accent, fontSize = ts(11.5f), fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickableNoRipple { showing = c }.padding(horizontal = 8.dp, vertical = 4.dp))
                    Text("END", color = tone.danger, fontSize = ts(11.5f), fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickableNoRipple { onEnd(c.id) }.padding(horizontal = 8.dp, vertical = 4.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicTextField(
                    value = name, onValueChange = { name = it.take(40) }, singleLine = true,
                    textStyle = TextStyle(fontFamily = tone.family, fontSize = ts(14f), color = tone.ink),
                    cursorBrush = SolidColor(tone.accent),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.weight(1f).border(1.dp, tone.line).padding(10.dp),
                    decorationBox = { inner -> if (name.isEmpty()) Text("Their name", color = tone.muted, fontSize = ts(14f)); inner() },
                )
                Spacer(Modifier.width(8.dp))
                RetroButton("Create", primary = true, enabled = name.isNotBlank(), onClick = {
                    showing = onCreate(name)
                    name = ""
                })
            }
            if (!state.running) {
                Spacer(Modifier.height(8.dp))
                Text("Start Phone to phone so guests can connect.", color = tone.danger, fontSize = ts(11.5f))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HostSlip(app: ToneferApp, item: Item, contacts: List<PhoneHost.Contact>, onDelete: () -> Unit, onOpen: (Item) -> Unit) {
    val tone = LocalTone.current
    val context = LocalContext.current
    val mine = item.from == "host" || (item.from == null && !item.fromPhone)
    val file = remember(item.id) { app.host.fileFor(item) }
    val time = remember(item.ts) { DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(item.ts)) }
    val who = if (mine) "You" else item.by ?: "Phone"
    val toName = item.to?.let { to -> if (to == "host") "you" else contacts.firstOrNull { it.id == to }?.name ?: "one phone" }
    Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
        Column(
            Modifier.widthIn(max = 310.dp)
                .combinedClickable(interactionSource = remember { MutableInteractionSource() }, indication = null,
                    onClick = { if (item.isImage || item.isVideo) onOpen(item) }, onLongClick = onDelete)
                .background(if (mine) tone.accentSoft else tone.paper)
                .then(if (mine) Modifier else Modifier.border(Rule, tone.line))
                .then(if (item.isPrivate) Modifier.border(Rule, tone.sun) else Modifier)
                .padding(12.dp),
        ) {
            if (toName != null) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 6.dp)) {
                Icon(painterResource(R.drawable.ic_lock), null, tint = tone.sun, modifier = Modifier.size(11.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (mine) "TO ${toName.uppercase()}" else "PRIVATE · ONLY YOU", fontSize = ts(10f), color = tone.muted, letterSpacing = 1.sp)
            }
            when {
                item.isText -> Text(item.text.orEmpty(), fontSize = ts(15f), lineHeight = ts(21f))
                item.isImage && file != null -> AsyncImage(file, item.name, Modifier.widthIn(max = 280.dp).heightIn(max = 320.dp), contentScale = ContentScale.Fit)
                else -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(42.dp).background(tone.soft), contentAlignment = Alignment.Center) {
                        Text(if (item.isVideo) "▶" else if (item.files > 0) "ZIP" else item.extension, fontSize = ts(10.5f), fontWeight = FontWeight.SemiBold, color = tone.muted)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f, fill = false)) {
                        Text(item.name.orEmpty(), fontWeight = FontWeight.Medium, fontSize = ts(14f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(Files.humanSize(item.size) + if (item.files > 0) " · ${item.files} files" else "", color = tone.muted, fontSize = ts(12f))
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label("$who · $time", color = tone.muted)
                Spacer(Modifier.weight(1f))
                if (item.isText) Action("COPY") {
                    Files.copyText(context, item.text.orEmpty())
                    Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                }
                if (!mine && file != null) {
                    Action("OPEN") {
                        try { Files.open(context, file, item.mime ?: "*/*") } catch (_: Exception) {
                            Toast.makeText(context, "No app here opens this file", Toast.LENGTH_SHORT).show()
                        }
                    }
                    Action("SAVE") {
                        app.scope.launch {
                            val msg = try {
                                "Saved to " + withContext(Dispatchers.IO) { Files.saveToDevice(context, file, item.name ?: file.name, item.mime ?: "application/octet-stream", if (app.settings.current.byPerson) item.by else null) }
                            } catch (e: Exception) { "Couldn't save: ${e.message}" }
                            withContext(Dispatchers.Main) { Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }
                        }
                    }
                }
                MiniIcon(R.drawable.ic_trash, "Delete", tone.muted, onDelete)
            }
        }
    }
}

@Composable
private fun Action(text: String, onClick: () -> Unit) {
    val tone = LocalTone.current
    Text(text, color = tone.accent, fontWeight = FontWeight.SemiBold, fontSize = ts(11.5f),
        modifier = Modifier.clickableNoRipple(onClick).padding(start = 12.dp, end = 2.dp, top = 4.dp, bottom = 4.dp))
}

private fun qrBitmap(text: String): Bitmap {
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0,
        mapOf(EncodeHintType.MARGIN to 0, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M))
    val w = m.width
    val h = m.height
    val px = IntArray(w * h) { i -> if (m[i % w, i / w]) 0xFF111111.toInt() else 0xFFFFFFFF.toInt() }
    return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
}
