package com.pankqx.tonefer

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import com.pankqx.tonefer.data.AppSettings
import com.pankqx.tonefer.data.Item
import com.pankqx.tonefer.data.Pairing
import com.pankqx.tonefer.data.Palette
import com.pankqx.tonefer.data.ThemeMode
import com.pankqx.tonefer.data.Typeface
import com.pankqx.tonefer.data.WindowStyle
import com.pankqx.tonefer.net.Conn
import com.pankqx.tonefer.ui.screens.AboutScreen
import com.pankqx.tonefer.ui.screens.HomeScreen
import com.pankqx.tonefer.ui.screens.InstructionsScreen
import com.pankqx.tonefer.ui.screens.LoadingScreen
import com.pankqx.tonefer.ui.screens.PairScreen
import com.pankqx.tonefer.ui.screens.SettingsScreen
import com.pankqx.tonefer.ui.theme.ToneferTheme
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders every screen to app/screenshots/ so the UI can be reviewed without a device. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<ToneferApp>()

    private val sample = run {
        val now = System.currentTimeMillis()
        listOf(
            Item("a1", "text", "laptop", now - 3_600_000, text = "Slides for tomorrow: https://github.com/pankqx/tonefer"),
            Item("a2", "text", "phone", now - 3_000_000, text = "Pick up chai on the way back"),
            Item("a3", "file", "laptop", now - 2_000_000, name = "MCA-project-report.pdf", size = 2_480_000, mime = "application/pdf"),
            Item("a4", "file", "phone", now - 600_000, name = "IMG_2041.jpg", size = 3_100_000, mime = "image/jpeg"),
            Item("a5", "text", "phone", now - 60_000, text = "Sent the photo — check your Tonefer folder"),
        )
    }

    private fun pair() = runBlocking {
        app.settings.update { it.copy(pairing = Pairing.parse("http://10.42.0.15:8765/#k=AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8")!!.copy(laptop = "dell-g15")) }
    }

    private fun shot(name: String, settings: AppSettings = app.settings.current, content: @Composable () -> Unit) {
        compose.setContent { ToneferTheme(settings) { content() } }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("screenshots/$name.png")
    }

    @Test fun pairing() = shot("01-pair") { PairScreen(app, onHelp = {}) }

    @Test fun home() {
        pair()
        app.client.preview(sample, Conn.Online("10.42.0.15", "dell-g15"))
        shot("02-home") { HomeScreen(app, {}, {}, {}) }
    }

    @Test fun homeDark() {
        pair()
        app.client.preview(sample, Conn.Online("10.42.0.15", "dell-g15"))
        shot("03-home-dark", app.settings.current.copy(theme = ThemeMode.DARK)) { HomeScreen(app, {}, {}, {}) }
    }

    @Test fun homeKlein() {
        pair()
        app.client.preview(sample, Conn.Online("10.42.0.15", "dell-g15"))
        shot("13-home-klein", app.settings.current.copy(palette = Palette.KLEIN)) { HomeScreen(app, {}, {}, {}) }
    }

    @Test fun homeKleinDark() {
        pair()
        app.client.preview(sample, Conn.Online("10.42.0.15", "dell-g15"))
        shot("14-home-klein-dark", app.settings.current.copy(palette = Palette.KLEIN, theme = ThemeMode.DARK)) { HomeScreen(app, {}, {}, {}) }
    }

    @Test fun homeDusk() {
        pair()
        app.client.preview(sample, Conn.Online("10.42.0.15", "dell-g15"))
        shot("15-home-dusk", app.settings.current.copy(palette = Palette.DUSK)) { HomeScreen(app, {}, {}, {}) }
    }

    @Test fun homeDuskDark() {
        pair()
        app.client.preview(sample, Conn.Online("10.42.0.15", "dell-g15"))
        shot("16-home-dusk-dark", app.settings.current.copy(palette = Palette.DUSK, theme = ThemeMode.DARK)) { HomeScreen(app, {}, {}, {}) }
    }

    @Test fun homeOffline() {
        pair()
        app.client.preview(emptyList(), Conn.Offline("Laptop not found"))
        shot("04-home-offline") { HomeScreen(app, {}, {}, {}) }
    }

    @Test fun homeClassicSans() {
        pair()
        app.client.preview(sample, Conn.Online("10.42.0.15", "dell-g15"))
        shot("05-home-classic-sans", app.settings.current.copy(windowStyle = WindowStyle.CLASSIC, typeface = Typeface.SANS)) { HomeScreen(app, {}, {}, {}) }
    }

    @Test fun settings() {
        pair()
        app.client.preview(sample, Conn.Online("10.42.0.15", "dell-g15"))
        shot("06-settings") { SettingsScreen(app, {}, {}) }
    }

    @Test fun instructions() = shot("07-instructions") { InstructionsScreen {} }

    @Test fun about() = shot("08-about") { AboutScreen {} }

    @Test fun loading() = shot("00-loading") { LoadingScreen(animate = false) }

    @Test fun loadingDark() = shot("00-loading-dark", app.settings.current.copy(theme = ThemeMode.DARK)) {
        LoadingScreen(animate = false, frozenAtMs = 4_100f)
    }

    @Test fun phoneToPhoneIntro() {
        app.host.preview(com.pankqx.tonefer.p2p.PhoneHost.State())
        shot("10-p2p-intro") { com.pankqx.tonefer.p2p.HostScreen(app, onBack = {}) }
    }

    @Test fun phoneToPhoneCode() {
        app.host.preview(com.pankqx.tonefer.p2p.PhoneHost.State(running = true, port = 8765,
            addresses = listOf("192.168.43.1", "10.0.0.24"), key = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8"))
        shot("11-p2p-code") { com.pankqx.tonefer.p2p.HostScreen(app, onBack = {}) }
    }

    @Test fun phoneToPhoneChat() {
        val now = System.currentTimeMillis()
        app.host.preview(
            com.pankqx.tonefer.p2p.PhoneHost.State(running = true, port = 8765, addresses = listOf("192.168.43.1"), key = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8", guests = 1),
            listOf(
                Item("a1", "text", "phone", now - 60_000, text = "Sending the trip photos now", from = "d1", by = "Asha"),
                Item("a2", "file", "phone", now - 50_000, name = "Goa trip.zip", size = 812_000_000, mime = "application/zip", files = 214, from = "d1", by = "Asha"),
                Item("a5", "text", "phone", now - 30_000, text = "Can you send me the tickets?", from = "d2", by = "Ben", to = "host"),
                Item("a3", "text", "laptop", now - 20_000, text = "Got them, thanks!", from = "host", by = "Pixel"),
                Item("a4", "file", "laptop", now - 10_000, name = "boarding-pass.pdf", size = 184_000, mime = "application/pdf", from = "host", by = "Pixel", to = "d2"),
            ),
            listOf(com.pankqx.tonefer.p2p.PhoneHost.Transfer("t", "Receiving", "IMG_2041.MOV", .42f, 18.4e6)),
            listOf(com.pankqx.tonefer.p2p.PhoneHost.Person("d1", "Asha", null, null), com.pankqx.tonefer.p2p.PhoneHost.Person("d2", "Ben", null, null),
                com.pankqx.tonefer.p2p.PhoneHost.Person("d3", "Ravi", "g1", "Ravi")),
        )
        shot("12-p2p-chat") { com.pankqx.tonefer.p2p.HostScreen(app, onBack = {}) }
    }

    @Test fun homeQueued() {
        pair()
        app.client.preview(emptyList(), Conn.Searching)
        shot("09-home-searching-dark", app.settings.current.copy(theme = ThemeMode.DARK)) { HomeScreen(app, {}, {}, {}) }
    }

    // ---- app to app ----
    private val asha = com.pankqx.tonefer.nearby.Contact("a1a1a1a1a1a1a1a1", "Asha", "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=", 1)
    private val ravi = com.pankqx.tonefer.nearby.Contact("b2b2b2b2b2b2b2b2", "Ravi", "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=", 1)

    private fun crowd(empty: Boolean = false) {
        runBlocking { app.settings.update { it.copy(myName = "Pankaj") } }
        if (empty) { app.nearby.preview(emptyList(), emptyList(), emptyMap()); return }
        pair()
        app.client.preview(sample, Conn.Online("10.42.0.15", "dell-g15"))
        val now = 1_766_500_000_000L
        val photos = (1..50).map { com.pankqx.tonefer.nearby.Shared("IMG_20$it.jpg", "image/jpeg", 3_200_000, "content://media/$it") }
        app.nearby.preview(
            listOf(com.pankqx.tonefer.nearby.Near(asha.id, "Asha", false, "192.168.43.7", 8766), com.pankqx.tonefer.nearby.Near("c3c3c3c3c3c3c3c3", "Merel", false, "192.168.43.9", 8766)),
            listOf(asha, ravi),
            mapOf(
                asha.id to listOf(
                    com.pankqx.tonefer.nearby.Msg("m1", false, now, label = "50 photos", files = photos, count = 50, bytes = 160_000_000),
                    com.pankqx.tonefer.nearby.Msg("m2", true, now + 60_000, text = "Got all of them, thank you!"),
                    com.pankqx.tonefer.nearby.Msg("m3", false, now + 90_000, label = "Tonefer 2026-12-23 22.00.zip", files = listOf(com.pankqx.tonefer.nearby.Shared("Goa trip.zip", "application/zip", 812_000_000, "content://d/1")), count = 1, bytes = 812_000_000),
                    com.pankqx.tonefer.nearby.Msg("m4", true, now + 120_000, label = "3 videos", files = (1..3).map { com.pankqx.tonefer.nearby.Shared("VID_$it.mp4", "video/mp4", 90_000_000, "content://v/$it") }, count = 3, bytes = 270_000_000, state = com.pankqx.tonefer.nearby.MsgState.MOVING),
                ),
                ravi.id to listOf(com.pankqx.tonefer.nearby.Msg("n1", true, now, label = "notes.pdf", files = listOf(com.pankqx.tonefer.nearby.Shared("notes.pdf", "application/pdf", 900_000, null)), count = 1, bytes = 900_000)),
            ),
            listOf(com.pankqx.tonefer.nearby.Move("m4", asha.id, "Asha", true, "3 videos", 110_000_000, 270_000_000, 24.6e6, 1, 3)),
        )
    }

    private val links = com.pankqx.tonefer.nearby.HomeLinks()

    // The "still looking" squares never stop, so these are captured with the clock held.
    private fun still(name: String, settings: AppSettings = app.settings.current, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent { ToneferTheme(settings) { content() } }
        compose.mainClock.advanceTimeBy(600)
        compose.onRoot().captureRoboImage("screenshots/$name.png")
    }

    @Test fun people() { crowd(); still("20-people") { com.pankqx.tonefer.nearby.PeopleScreen(app, {}, {}, {}, links) } }

    @Test fun peopleDark() { crowd(); still("21-people-dark", app.settings.current.copy(theme = ThemeMode.DARK)) { com.pankqx.tonefer.nearby.PeopleScreen(app, {}, {}, {}, links) } }

    @Test fun peopleChoosing() {
        crowd()
        app.nearby.tray.value = com.pankqx.tonefer.nearby.Tray((1..50).map { com.pankqx.tonefer.nearby.Pick("p:$it", "a.jpg", "image/jpeg", 3_000_000) { "".byteInputStream() } }, false)
        still("22-people-choosing") { com.pankqx.tonefer.nearby.PeopleScreen(app, {}, {}, {}, links) }
        app.nearby.tray.value = null
    }

    @Test fun peopleEmpty() { crowd(empty = true); still("23-people-empty") { com.pankqx.tonefer.nearby.PeopleScreen(app, {}, {}, {}, links) } }

    @Test fun nearbyChat() { crowd(); shot("24-chat") { com.pankqx.tonefer.nearby.ChatScreen(app, asha.id, {}, {}, {}) } }

    @Test fun nearbyAsk() {
        app.nearby.preview(emptyList(), emptyList(), emptyMap(), ask = com.pankqx.tonefer.nearby.Ask("c3c3c3c3c3c3c3c3", "Merel", "4821"))
        compose.setContent { ToneferTheme(app.settings.current) { com.pankqx.tonefer.nearby.ConnectDialogs(app) } }
        compose.waitForIdle()
        compose.onNode(androidx.compose.ui.test.isDialog()).captureRoboImage("screenshots/25-ask.png")
    }

    @Test fun pickName() = shot("26-name") { com.pankqx.tonefer.nearby.NameScreen(app) }

    @Test fun galleryFiles() {
        fun f(id: Long, name: String, folder: String, size: Long, mime: String = "") =
            com.pankqx.tonefer.gallery.FileItem(id, android.net.Uri.parse("content://media/$id"), name, 1_766_500_000_000 - id * 40_000_000, size, folder, mime)
        com.pankqx.tonefer.gallery.FilesIndex.preview = listOf(
            f(1, "Discrete Maths notes.pdf", "Documents/College", 2_400_000), f(2, "Boarding pass.pdf", "Download", 180_000), f(3, "Resume.docx", "Documents", 64_000),
            f(4, "Trip budget.xlsx", "Download", 41_000), f(5, "Kesariya.mp3", "Music", 8_300_000), f(6, "Goa photos.zip", "Download/Tonefer", 214_000_000),
            f(7, "app-release.apk", "Download", 22_000_000), f(8, "recording", "Recordings", 1_200_000, "application/octet-stream"))
        try {
            org.robolectric.Shadows.shadowOf(app as android.app.Application).grantPermissions(android.Manifest.permission.READ_MEDIA_IMAGES)
            compose.setContent { ToneferTheme(app.settings.current) { com.pankqx.tonefer.gallery.GalleryScreen(app, {}) {} } }
            compose.waitUntil(8000) { compose.onAllNodes(androidx.compose.ui.test.hasText("PDFs  2")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(androidx.compose.ui.test.hasText("PDFs  2")).performClick(); compose.waitForIdle()
            compose.onRoot().captureRoboImage("screenshots/28-gallery-pdfs.png")
            compose.onNode(androidx.compose.ui.test.hasText("Everything  8")).performScrollTo().performClick(); compose.waitForIdle()
            compose.onRoot().captureRoboImage("screenshots/29-gallery-everything.png")
        } finally { com.pankqx.tonefer.gallery.FilesIndex.preview = null }
    }

    @Test fun sendContacts() { shot("27-send") { com.pankqx.tonefer.nearby.SendScreen(app, "Asha", {}) { _, _ -> } } }
}
