package com.pankqx.tonefer.ui

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.pankqx.tonefer.ToneferApp
import com.pankqx.tonefer.net.Conn
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import com.pankqx.tonefer.nearby.ChatScreen
import com.pankqx.tonefer.nearby.ConnectDialogs
import com.pankqx.tonefer.nearby.HomeLinks
import com.pankqx.tonefer.nearby.NameScreen
import com.pankqx.tonefer.nearby.PeopleScreen
import com.pankqx.tonefer.nearby.Pick
import com.pankqx.tonefer.nearby.SendScreen
import com.pankqx.tonefer.nearby.Tray
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.pankqx.tonefer.ui.screens.AboutScreen
import com.pankqx.tonefer.ui.screens.HomeScreen
import com.pankqx.tonefer.ui.screens.InstructionsScreen
import com.pankqx.tonefer.ui.screens.LOADING_MS
import com.pankqx.tonefer.ui.screens.LoadingScreen
import com.pankqx.tonefer.ui.screens.PairScreen
import com.pankqx.tonefer.ui.screens.SettingsScreen
import com.pankqx.tonefer.ui.theme.LocalTone
import com.pankqx.tonefer.ui.theme.ToneferTheme

class MainActivity : ComponentActivity() {
    companion object {
        /** "host" opens the QR code screen, "people" the list of people, "chat:<id>" one chat. */
        const val EXTRA_SCREEN = "screen"
        const val ACTION_CHOOSE = "com.pankqx.tonefer.CHOOSE"
    }

    /** Bumped when a notification asks for a screen while the app is already open. */
    private val wanted = mutableStateOf<String?>(null)

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        take(intent)
        intent.getStringExtra(EXTRA_SCREEN)?.let { wanted.value = it }
    }

    /** From Share → Tonefer: the shared files come along with permission to read them, so nothing is copied. */
    private fun take(intent: android.content.Intent?) {
        if (intent?.action != ACTION_CHOOSE) return
        val app = application as ToneferApp
        val text = intent.getStringExtra(android.content.Intent.EXTRA_TEXT)
        val clip = intent.clipData
        val uris = if (clip == null) emptyList() else (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
            // Another app may only offer its own files, never paths into Tonefer's private storage.
            .filter { it.scheme == "content" && it.authority != "$packageName.files" }
        if (uris.isNotEmpty()) app.nearby.tray.value = Tray(uris.map { Pick.of(app.client.outgoingFrom(it), it) }, false)
        else if (!text.isNullOrBlank()) app.nearby.tray.value = Tray(emptyList(), false, text)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) { take(intent); wanted.value = intent?.getStringExtra(EXTRA_SCREEN) }
        enableEdgeToEdge()
        val app = application as ToneferApp
        setContent {
            val settings by app.settings.state.collectAsState()
            ToneferTheme(settings) {
                val dark = LocalTone.current.dark
                LaunchedEffect(dark) {
                    val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                    else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                }
                Root(app, wanted)
            }
        }
    }
}

private enum class Screen { HOME, CHAT, SEND, LAPTOP, PAIR, SETTINGS, ABOUT, GALLERY, HOST }

@Composable
private fun Root(app: ToneferApp, wanted: androidx.compose.runtime.MutableState<String?>) {
    var booting by rememberSaveable { mutableStateOf(true) }
    val exit = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (!booting) return@LaunchedEffect
        kotlinx.coroutines.delay(LOADING_MS.toLong())
        // The start-up screen lifts away like a shutter, revealing the app underneath.
        exit.animateTo(1f, tween(520, easing = CubicBezierEasing(.7f, 0f, .2f, 1f)))
        booting = false
    }
    Box(Modifier.fillMaxSize()) {
        val settings by app.settings.state.collectAsState()
        // A username first: it's how people nearby recognise you.
        if (settings.myName.isBlank()) NameScreen(app) else Screens(app, wanted)
        if (!booting) ConnectDialogs(app) { wanted.value = "chat:$it" }
        if (booting) LoadingScreen(
            Modifier
                .graphicsLayer { translationY = -size.height * exit.value }
                // Swallow touches so nothing underneath is tapped while it's up.
                .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } }
        )
    }
}

@Composable
private fun Screens(app: ToneferApp, wanted: androidx.compose.runtime.MutableState<String?>) {
    val settings by app.settings.state.collectAsState()
    val conn by app.client.conn.collectAsState()
    val context = LocalContext.current
    var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
    /** Where Back goes from Settings and Send. */
    var from by rememberSaveable { mutableStateOf(Screen.HOME) }
    var chat by rememberSaveable { mutableStateOf("") }
    var help by rememberSaveable { mutableStateOf(false) }
    fun go(s: Screen) { from = screen; screen = s }

    LaunchedEffect(Unit) { app.nearby.notices.collect { Toast.makeText(context, it, Toast.LENGTH_LONG).show() } }
    LaunchedEffect(wanted.value) {
        val w = wanted.value ?: return@LaunchedEffect
        help = false
        when {
            w == "host" -> screen = Screen.HOST
            w == "people" -> screen = Screen.HOME
            w.startsWith("chat:") && app.nearby.contact(w.drop(5)) != null -> { chat = w.drop(5); screen = Screen.CHAT }
        }
        wanted.value = null
    }

    fun back() {
        if (help) { help = false; return }
        screen = when (screen) {
            Screen.ABOUT -> Screen.SETTINGS
            Screen.SETTINGS, Screen.SEND -> if (from == screen || from == Screen.ABOUT) Screen.HOME else from
            else -> Screen.HOME
        }
    }
    BackHandler(enabled = screen != Screen.HOME || help) { back() }
    if (help) { InstructionsScreen(onBack = { help = false }); return }

    val unpaired = settings.pairing == null || conn is Conn.Unpaired
    when (screen) {
        Screen.HOME -> PeopleScreen(
            app,
            onChat = { chat = it; screen = Screen.CHAT },
            onLaptop = { screen = Screen.LAPTOP },
            onSend = { chat = ""; go(Screen.SEND) },
            links = HomeLinks(
                gallery = { screen = Screen.GALLERY }, pairLaptop = { screen = Screen.PAIR }, qr = { shareByCode(app); screen = Screen.HOST },
                give = { app.nearby.tray.value = Tray(listOf(com.pankqx.tonefer.nearby.Sources.tonefer(context)), false); shareByCode(app); screen = Screen.HOST },
                settings = { go(Screen.SETTINGS) }, help = { help = true }, about = { screen = Screen.ABOUT },
            ),
        )
        Screen.CHAT -> ChatScreen(app, chat, onBack = { screen = Screen.HOME }, onAttach = { go(Screen.SEND) }, onForward = { screen = Screen.HOME })
        Screen.SEND -> {
            val laptop = from == Screen.LAPTOP
            val to = if (laptop) settings.pairing?.laptop?.ifBlank { null } ?: "laptop" else app.nearby.contact(chat)?.name
            SendScreen(app, to, onBack = { back() }) { picks, zip ->
                when {
                    laptop -> {
                        app.scope.launch {
                            val out = picks.map { it.outgoing() }
                            if (zip) app.client.sendZip(Pick.describe(picks).substringBeforeLast('.'), out) else app.client.sendFiles(out)
                        }
                        screen = Screen.LAPTOP
                    }
                    to != null -> { app.nearby.send(chat, picks, zip); screen = Screen.CHAT }
                    else -> { app.nearby.tray.value = Tray(picks, zip); screen = Screen.HOME }
                }
            }
        }
        Screen.LAPTOP, Screen.PAIR ->
            if (unpaired || screen == Screen.PAIR) {
                val key = settings.pairing?.keyB64
                var had by rememberSaveable { mutableStateOf(key) }
                // Paired just now: show the laptop.
                LaunchedEffect(key) { if (key != had) { had = key; screen = Screen.LAPTOP } }
                PairScreen(app, unpaired = settings.pairing != null && conn is Conn.Unpaired, onHelp = { help = true }, onPhoneToPhone = { screen = Screen.HOME })
            } else HomeScreen(
                app, onSettings = { go(Screen.SETTINGS) }, onHelp = { help = true }, onAbout = { screen = Screen.ABOUT },
                onGallery = { screen = Screen.GALLERY }, onPhoneToPhone = { screen = Screen.HOST },
                onBack = { screen = Screen.HOME }, onAttach = { go(Screen.SEND) },
            )
        Screen.SETTINGS -> SettingsScreen(app, onBack = { back() }, onAbout = { screen = Screen.ABOUT })
        Screen.ABOUT -> AboutScreen(onBack = { screen = Screen.SETTINGS })
        Screen.GALLERY -> com.pankqx.tonefer.gallery.GalleryScreen(app, onBack = { screen = Screen.HOME }) { uris ->
            app.nearby.tray.value = Tray(uris.map { Pick.of(app.client.outgoingFrom(it), it) }, false)
            screen = Screen.HOME
        }
        Screen.HOST -> com.pankqx.tonefer.p2p.HostScreen(app, onBack = { screen = Screen.HOME }, onSettings = { go(Screen.SETTINGS) })
    }
}

/** Something was chosen but the other phone has no Tonefer: offer it behind the QR code instead. */
private fun shareByCode(app: ToneferApp) {
    val t = app.nearby.tray.value ?: return
    app.nearby.tray.value = null
    app.scope.launch(Dispatchers.IO) {
        app.host.start()
        if (t.text != null) { app.host.sendText(t.text); return@launch }
        val (have, make) = t.picks.partition { it.uri != null }
        if (have.isNotEmpty()) app.host.sendUris(have.map { android.net.Uri.parse(it.uri) })
        // Apps and contact cards are made on the spot, so they need a file to serve.
        val dir = java.io.File(app.host.dir, "sent").apply { mkdirs() }
        app.host.sendStaged(make.mapNotNull { p ->
            try {
                val f = java.io.File(dir, "${System.nanoTime() % 100000}_${com.pankqx.tonefer.net.ToneferClient.safeName(p.name)}")
                p.open().use { i -> f.outputStream().use { o -> i.copyTo(o, 256 * 1024) } }
                f to p.mime
            } catch (_: Exception) { null }
        })
    }
}
