package com.pankqx.tonefer.nearby

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.pankqx.tonefer.R
import com.pankqx.tonefer.ToneferApp
import com.pankqx.tonefer.gallery.FileKind
import com.pankqx.tonefer.gallery.FilesIndex
import com.pankqx.tonefer.gallery.Media
import com.pankqx.tonefer.gallery.MediaItem
import com.pankqx.tonefer.ui.components.CheckRow
import com.pankqx.tonefer.ui.components.Label
import com.pankqx.tonefer.ui.components.MiniIcon
import com.pankqx.tonefer.ui.components.RetroButton
import com.pankqx.tonefer.ui.components.backdrop
import com.pankqx.tonefer.ui.components.clickableNoRipple
import com.pankqx.tonefer.ui.screens.MenuRow
import com.pankqx.tonefer.ui.screens.RetroMenu
import com.pankqx.tonefer.ui.theme.LocalTone
import com.pankqx.tonefer.ui.theme.ts
import com.pankqx.tonefer.util.Files
import com.pankqx.tonefer.util.Folders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class Kind(val label: String) { MEDIA("Photos & videos"), FILES("Files"), APPS("Apps"), MUSIC("Music"), CONTACTS("Contacts") }

/**
 * Pick anything to send. What you choose stays chosen while you switch between tabs.
 * [to] is the name of who gets it, or null to choose the person afterwards.
 */
@Composable
fun SendScreen(app: ToneferApp, to: String?, onBack: () -> Unit, onDone: (List<Pick>, Boolean) -> Unit) {
    val tone = LocalTone.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var kind by rememberSaveable { mutableStateOf(Kind.MEDIA) }
    var picked by remember { mutableStateOf<Map<String, Pick>>(linkedMapOf()) }
    var people by remember { mutableStateOf<Map<String, Sources.Person>>(linkedMapOf()) }
    var zip by rememberSaveable { mutableStateOf(false) }
    val count = picked.size + people.size
    BackHandler { if (count > 0) { picked = emptyMap(); people = emptyMap() } else onBack() }

    fun set(items: List<Pick>, on: Boolean) { picked = if (on) picked + items.associateBy { it.key } else picked - items.map { it.key }.toSet() }

    Column(Modifier.fillMaxSize().backdrop().imePadding()) {
        Column(Modifier.background(tone.paper)) {
            Row(Modifier.statusBarsPadding().fillMaxWidth().padding(start = 6.dp, end = 14.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                MiniIcon(R.drawable.ic_back, "Back", tone.ink, onBack)
                Text(if (to != null) "Send to $to" else "What do you want to send?", fontWeight = FontWeight.SemiBold, fontSize = ts(16f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp))
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Kind.entries.forEach { k ->
                    val on = k == kind
                    Text(k.label, color = if (on) tone.accentInk else tone.ink, fontSize = ts(13f), fontWeight = FontWeight.Medium,
                        modifier = Modifier.background(if (on) tone.accent else Color.Transparent).border(1.dp, if (on) tone.accent else tone.line).clickableNoRipple { kind = k }.padding(horizontal = 13.dp, vertical = 9.dp))
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(tone.line))
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (kind) {
                Kind.MEDIA -> MediaTab(picked.keys, ::set)
                Kind.FILES -> FilesTab(app, picked, ::set)
                Kind.APPS -> ListTab("apps", null, picked.keys, ::set) { Sources.apps(context) }
                Kind.MUSIC -> ListTab("songs", if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE, picked.keys, ::set) { Sources.music(context) }
                Kind.CONTACTS -> ContactsTab(people.keys) { list, on -> people = if (on) people + list.associateBy { it.key } else people - list.map { it.key }.toSet() }
            }
        }
        if (count > 0) Column(Modifier.fillMaxWidth().background(tone.paper)) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(tone.line))
            Column(Modifier.navigationBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("$count selected" + picked.values.sumOf { maxOf(0L, it.size) }.let { if (it > 0) " · ${Files.humanSize(it)}" else "" }, fontWeight = FontWeight.SemiBold, fontSize = ts(14f), modifier = Modifier.weight(1f))
                    Text("CLEAR", color = tone.muted, fontSize = ts(12f), fontWeight = FontWeight.Medium, modifier = Modifier.clickableNoRipple { picked = emptyMap(); people = emptyMap() }.padding(6.dp))
                }
                if (picked.size > 1) CheckRow("Pack into one zip", "They get a single file and can unzip it in Tonefer. Photos and videos won't get smaller.", zip) { zip = it }
                Spacer(Modifier.height(6.dp))
                RetroButton(if (to != null) "Send to $to" else "Choose who gets it", primary = true, icon = R.drawable.ic_send, modifier = Modifier.fillMaxWidth(), onClick = {
                    val all = picked.values.toList() + if (people.isEmpty()) emptyList() else listOf(Sources.card(context.applicationContext, people.values.toList()))
                    onDone(all, zip && picked.size > 1)
                })
            }
        } else Spacer(Modifier.navigationBarsPadding())
    }
}

private val dayFormat = SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault())

@Composable
private fun MediaTab(picked: Set<String>, set: (List<Pick>, Boolean) -> Unit) {
    val tone = LocalTone.current
    val context = LocalContext.current
    val wanted = if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO) else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    var granted by remember { mutableStateOf(wanted.any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r -> granted = r.values.any { it } }
    LaunchedEffect(Unit) { if (!granted) ask.launch(wanted) }
    if (!granted) { Notice("Tonefer needs to see your photos to send them", "Allow access") { settingsOr(context) { ask.launch(wanted) } }; return }

    val all by produceState<List<MediaItem>?>(null) { value = withContext(Dispatchers.IO) { Media.load(context) } }
    var album by rememberSaveable { mutableStateOf("") }
    var albums by remember { mutableStateOf(false) }
    val list = remember(all, album) { all.orEmpty().filter { album.isEmpty() || it.folder == album } }
    val picks = remember(list) { list.map { m -> pickOf(context.applicationContext, m) } }
    val days = remember(list) { list.indices.groupBy { dayFormat.format(Date(list[it].time)) }.toList() }
    if (all == null) { Notice("Loading…", null) {}; return }
    if (all!!.isEmpty()) { Notice("No photos or videos on this phone", null) {}; return }

    Column {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                Text((album.ifEmpty { "All albums" }) + " ▾", fontWeight = FontWeight.Medium, fontSize = ts(13.5f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.clickableNoRipple { albums = true }.padding(vertical = 8.dp))
                RetroMenu(albums, onDismiss = { albums = false }) {
                    MenuRow("All albums · ${all!!.size}") { albums = false; album = "" }
                    all!!.groupingBy { it.folder }.eachCount().filterKeys { it.isNotEmpty() }.entries.sortedByDescending { it.value }.forEach { (n, c) -> MenuRow("$n · $c") { albums = false; album = n } }
                }
            }
            SelectAll(picks, picked, set)
        }
        LazyVerticalGrid(GridCells.Fixed(4), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            days.forEach { (day, idx) ->
                item(key = "d$day", span = { GridItemSpan(maxLineSpan) }) {
                    Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Label(day, Modifier.weight(1f))
                        val mine = idx.map { picks[it] }
                        val on = mine.all { it.key in picked }
                        Box(Modifier.clickableNoRipple { set(mine, !on) }.padding(6.dp)) { Tick(on) }
                    }
                }
                items(idx.size, key = { picks[idx[it]].key }) { n ->
                    val i = idx[n]
                    val on = picks[i].key in picked
                    Box(Modifier.aspectRatio(1f).background(tone.soft).clickableNoRipple { set(listOf(picks[i]), !on) }.then(if (on) Modifier.border(3.dp, tone.accent) else Modifier)) {
                        val bmp by produceState(Media.cached(list[i].id), list[i].id) { if (value == null) value = withContext(Dispatchers.IO) { Media.thumbnail(context, list[i]) } }
                        bmp?.let { Image(it.asImageBitmap(), list[i].name, Modifier.fillMaxSize().padding(if (on) 3.dp else 0.dp), contentScale = ContentScale.Crop) }
                        if (list[i].video) Text(Media.duration(list[i].durationMs), color = Color.White, fontSize = ts(10.5f), modifier = Modifier.align(Alignment.BottomStart).background(Color(0x99000000)).padding(horizontal = 5.dp, vertical = 2.dp))
                        if (on) Tick(true, Modifier.align(Alignment.TopEnd))
                    }
                }
            }
        }
    }
}

private fun pickOf(context: android.content.Context, m: MediaItem): Pick {
    val mime = com.pankqx.tonefer.net.ToneferClient.guessMime(m.name).takeIf { it.startsWith(if (m.video) "video/" else "image/") } ?: if (m.video) "video/mp4" else "image/jpeg"
    return Pick("p:${m.id}", m.name, mime, if (m.size > 0) m.size else -1, uri = m.uri.toString()) { context.contentResolver.openInputStream(m.uri) ?: throw IOException("Gone") }
}

@Composable
private fun SelectAll(items: List<Pick>, picked: Set<String>, set: (List<Pick>, Boolean) -> Unit) {
    val tone = LocalTone.current
    val all = items.isNotEmpty() && items.all { it.key in picked }
    Text(if (all) "SELECT NONE" else "SELECT ALL (${items.size})", color = tone.accent, fontWeight = FontWeight.SemiBold, fontSize = ts(12f), modifier = Modifier.clickableNoRipple { set(items, !all) }.padding(8.dp))
}

/** Narrows a long list. Hidden while the list is short. */
@Composable
private fun Search(query: String, total: Int, onChange: (String) -> Unit) {
    if (total < 12) return
    val tone = LocalTone.current
    BasicTextField(
        value = query, onValueChange = onChange, singleLine = true,
        textStyle = TextStyle(fontFamily = tone.family, fontSize = ts(14f), color = tone.ink), cursorBrush = SolidColor(tone.accent),
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp).background(tone.paper).border(1.dp, tone.line).padding(horizontal = 12.dp, vertical = 11.dp),
        decorationBox = { inner -> if (query.isEmpty()) Text("Search", color = tone.muted, fontSize = ts(14f)); inner() },
    )
}

@Composable
private fun PickRow(name: String, detail: String, on: Boolean, tag: String, onClick: () -> Unit) {
    val tone = LocalTone.current
    Row(Modifier.fillMaxWidth().background(if (on) tone.accentSoft else Color.Transparent).clickableNoRipple(onClick).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(38.dp).background(tone.soft), contentAlignment = Alignment.Center) { Text(tag, color = tone.accent, fontSize = ts(10f), fontWeight = FontWeight.SemiBold) }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(name, fontSize = ts(14f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail.isNotEmpty()) Text(detail, color = tone.muted, fontSize = ts(11.5f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Tick(on)
    }
}

private fun tag(name: String) = name.substringAfterLast('.', "file").take(4).uppercase()

@Composable
private fun ListTab(what: String, permission: String?, picked: Set<String>, set: (List<Pick>, Boolean) -> Unit, load: () -> List<Pick>) {
    val context = LocalContext.current
    var granted by remember(what) { mutableStateOf(permission == null || ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(what) { if (!granted && permission != null) ask.launch(permission) }
    if (!granted) { Notice("Tonefer needs your OK to list $what", "Allow access") { settingsOr(context) { ask.launch(permission!!) } }; return }
    val list by produceState<List<Pick>?>(null, what) { value = withContext(Dispatchers.IO) { load() } }
    var query by remember(what) { mutableStateOf("") }
    val all = list
    val items = remember(all, query) { all?.filter { it.name.contains(query.trim(), true) || it.detail.contains(query.trim(), true) } }
    when {
        items == null || all == null -> Notice("Loading…", null) {}
        all.isEmpty() -> Notice("No $what found", null) {}
        else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
            item("search") { Search(query, all.size) { query = it } }
            item("all") { Row(Modifier.fillMaxWidth().padding(end = 8.dp), horizontalArrangement = Arrangement.End) { SelectAll(items, picked, set) } }
            items(items, key = { it.key }) { p ->
                val on = p.key in picked
                PickRow(p.name.substringBeforeLast('.'), listOf(p.detail, Files.humanSize(p.size)).filter { it.isNotEmpty() }.joinToString(" · "), on, tag(p.name)) { set(listOf(p), !on) }
            }
        }
    }
}

@Composable
private fun FilesTab(app: ToneferApp, picked: Map<String, Pick>, set: (List<Pick>, Boolean) -> Unit) {
    val tone = LocalTone.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        lifecycle.addObserver(o)
        onDispose { lifecycle.removeObserver(o) }
    }
    val allowed = remember(tick) { FilesIndex.allowed(context) }
    val found by produceState<List<Pair<FileKind, Pick>>>(emptyList(), allowed) {
        if (allowed) value = withContext(Dispatchers.IO) {
            FilesIndex.load(context).map { f -> f.kind to Pick("f:${f.id}", f.name, f.mime, f.size, uri = f.uri.toString(), detail = f.folder) { context.applicationContext.contentResolver.openInputStream(f.uri) ?: throw IOException("Gone") } }
        }
    }
    val browse = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> set(uris.map { Pick.of(app.client.outgoingFrom(it), it) }, true) }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) scope.launch {
            val got = withContext(Dispatchers.IO) { Folders.walk(context.applicationContext, tree) }
            if (got.files.isEmpty()) Toast.makeText(context, "That folder is empty", Toast.LENGTH_SHORT).show()
            else set(got.files.map { Pick.of(it) }, true)
        }
    }
    var query by remember { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf<FileKind?>(null) }
    val shown = remember(found, query, kind) { found.filter { (k, p) -> (kind == null || k == kind) && (p.name.contains(query.trim(), true) || p.detail.contains(query.trim(), true)) }.map { it.second } }
    val extra = picked.values.filter { it.key.startsWith("o:") }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RetroButton("Browse files", icon = R.drawable.ic_file, modifier = Modifier.weight(1f), onClick = { browse.launch(arrayOf("*/*")) })
                RetroButton("A folder", icon = R.drawable.ic_plus, modifier = Modifier.weight(1f), onClick = { folder.launch(null) })
            }
        }
        items(extra, key = { it.key }) { p -> PickRow(p.name, p.path.substringBeforeLast('/', "").ifEmpty { Files.humanSize(maxOf(0L, p.size)) }, true, tag(p.name)) { set(listOf(p), false) } }
        if (!allowed) item {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Want every PDF, document and other file listed here too?", color = tone.muted, fontSize = ts(13f), textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                RetroButton("Allow file access", onClick = {
                    val i = if (Build.VERSION.SDK_INT >= 30) Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}"))
                    else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                    runCatching { context.startActivity(i) }
                })
            }
        } else if (found.isNotEmpty()) {
            item("kinds") {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (listOf(null) + FileKind.entries.filter { k -> found.any { it.first == k } }).forEach { k ->
                        val on = k == kind
                        Text(k?.label ?: "All", fontSize = ts(12f), color = if (on) tone.paper else tone.ink,
                            modifier = Modifier.background(if (on) tone.ink else tone.soft).clickableNoRipple { kind = k }.padding(horizontal = 11.dp, vertical = 7.dp))
                    }
                }
            }
            item("search") { Search(query, found.size) { query = it } }
            item("all") { Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) { Label("On this phone", Modifier.weight(1f)); SelectAll(shown, picked.keys, set) } }
            items(shown, key = { it.key }) { p ->
                val on = p.key in picked
                PickRow(p.name, listOf(p.detail, Files.humanSize(p.size)).filter { it.isNotEmpty() }.joinToString(" · "), on, tag(p.name)) { set(listOf(p), !on) }
            }
        }
    }
}

@Composable
private fun ContactsTab(picked: Set<String>, set: (List<Sources.Person>, Boolean) -> Unit) {
    val tone = LocalTone.current
    val context = LocalContext.current
    val permission = Manifest.permission.READ_CONTACTS
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) ask.launch(permission) }
    if (!granted) { Notice("Tonefer needs your OK to list contacts. Only the ones you pick are sent.", "Allow access") { settingsOr(context) { ask.launch(permission) } }; return }
    val list by produceState<List<Sources.Person>?>(null) { value = withContext(Dispatchers.IO) { Sources.contacts(context) } }
    var query by remember { mutableStateOf("") }
    val everyone = list
    val items = remember(everyone, query) { everyone?.filter { it.name.contains(query.trim(), true) } }
    if (items == null || everyone == null) { Notice("Loading…", null) {}; return }
    if (everyone.isEmpty()) { Notice("No contacts found", null) {}; return }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
        item("search") { Search(query, everyone.size) { query = it } }
        item("all") {
            val all = items.isNotEmpty() && items.all { it.key in picked }
            Row(Modifier.fillMaxWidth().padding(end = 8.dp), horizontalArrangement = Arrangement.End) {
                Text(if (all) "SELECT NONE" else "SELECT ALL (${items.size})", color = tone.accent, fontWeight = FontWeight.SemiBold, fontSize = ts(12f), modifier = Modifier.clickableNoRipple { set(items, !all) }.padding(8.dp))
            }
        }
        items(items, key = { it.key }) { p ->
            val on = p.key in picked
            PickRow(p.name, "", on, com.pankqx.tonefer.ui.components.initials(p.name)) { set(listOf(p), !on) }
        }
    }
}

/** After "Don't ask again", Android ignores the question, so open the app's settings page instead. */
private fun settingsOr(context: android.content.Context, ask: () -> Unit) {
    ask()
    Toast.makeText(context, "If nothing appears: Settings → Apps → Tonefer → Permissions", Toast.LENGTH_LONG).show()
}

@Composable
private fun Notice(text: String, action: String?, onAction: () -> Unit) {
    val tone = LocalTone.current
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, color = tone.muted, fontSize = ts(14f), lineHeight = ts(20f), textAlign = TextAlign.Center)
        if (action != null) { Spacer(Modifier.height(14.dp)); RetroButton(action, primary = true, onClick = onAction) }
    }
}
