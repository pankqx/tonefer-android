package com.pankqx.tonefer

import android.os.Looper
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pankqx.tonefer.nearby.MsgState
import com.pankqx.tonefer.nearby.NearbyCore
import com.pankqx.tonefer.nearby.Pick
import com.pankqx.tonefer.ui.MainActivity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.random.Random

private fun waitFor(what: String, seconds: Int = 20, step: () -> Unit = {}, done: () -> Boolean) {
    val until = System.currentTimeMillis() + seconds * 1000
    while (System.currentTimeMillis() < until) {
        shadowOf(Looper.getMainLooper()).idle()
        step()
        if (done()) return
        Thread.sleep(25)
    }
    throw AssertionError("Timed out: $what")
}

/** Opens every screen of the real app, the way a new user would. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AppFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun see(text: String) = waitFor("\"$text\" on screen", step = { compose.mainClock.advanceTimeBy(100) }) {
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun tap(text: String) { see(text); compose.onAllNodesWithText(text).onFirst().performClick(); compose.mainClock.advanceTimeBy(300) }

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.mainClock.advanceTimeBy(300)
    }

    private fun menu(item: String) {
        compose.onNodeWithContentDescription("Menu").performClick()
        compose.mainClock.advanceTimeBy(300)
        tap(item)
    }

    @Test fun everyScreenOpensAndBackReturnsHome() {
        // The home screen has an animation that never ends, so the clock is moved by hand.
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(12_000)
        see("Pick a username")
        compose.onNode(hasSetTextAction()).performTextInput("Pankaj")
        tap("Continue")
        see("NEARBY")
        see("No phones here yet")

        tap("Send")
        see("What do you want to send?")
        for (tab in listOf("Files", "Apps", "Music", "Contacts", "Photos & videos")) tap(tab)
        back(); see("NEARBY")

        menu("Settings"); see("Visible to people nearby"); back(); see("NEARBY")
        menu("Gallery"); back(); see("NEARBY")
        menu("Send with a QR code"); see("For phones without Tonefer".uppercase()); back(); see("NEARBY")
        menu("Pair a laptop with its code"); see("Scan pairing code"); back(); see("NEARBY")
        menu("Instructions"); see("Be on the same network"); back(); see("NEARBY")
        menu("About Tonefer"); see("K S Pankaj"); back(); back(); see("NEARBY")

        tap("Pankaj"); see("there's no account")
    }
}

/** A second phone (just the engine) with the real app: connect, talk, send, forget. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class NearbyAppTest {
    private val app get() = ApplicationProvider.getApplicationContext<ToneferApp>()

    @Test fun someoneConnectsChatsAndGetsFiles() {
        runBlocking { app.settings.update { it.copy(myName = "Pankaj") } }
        val asha = NearbyTest.Side("aaaaaaaaaaaaaaaa", "Asha", 18_740, beacon = NearbyCore.BEACON_PORT)
        val her = "aaaaaaaaaaaaaaaa"
        waitFor("the username to be saved") { app.settings.current.myName == "Pankaj" }
        app.nearby.enter()
        asha.core.start()
        try {
            waitFor("the app to see Asha") { app.nearby.isNear(her) }
            val me = app.client.device
            waitFor("Asha to see the app") { asha.core.peer(me)?.name == "Pankaj" }

            var code = ""
            val asking = Thread {
                asha.core.connect(asha.core.peer(me), object : NearbyCore.Asking {
                    override fun onCode(c: String) { code = c }
                    override fun stillWanted() = true
                })
            }.apply { start() }
            waitFor("the question") { app.nearby.asks.value.isNotEmpty() }
            val ask = app.nearby.asks.value.single()
            waitFor("the code") { code.isNotEmpty() }
            assertEquals(code, ask.code)
            app.nearby.answer(ask, true)
            asking.join(10_000)
            assertEquals("Asha", app.nearby.contact(her)!!.name)

            asha.core.sendText(me, "0011223344556677", "hello")
            assertEquals("hello", app.nearby.chats.value[her]!!.single().text)
            assertEquals(1, app.nearby.unread.value[her])

            app.nearby.sendText(her, "hi Asha")
            assertEquals("hi Asha", asha.texts.poll(10, TimeUnit.SECONDS))

            val data = List(5) { Random(it).nextBytes(700_000) }
            app.nearby.send(her, data.mapIndexed { i, d -> Pick("p$i", "IMG_$i.jpg", "image/jpeg", d.size.toLong()) { ByteArrayInputStream(d) } })
            waitFor("5 photos") { app.nearby.chats.value[her]!!.last().let { it.label == "5 photos" && it.state == MsgState.DONE } }
            data.forEachIndexed { i, d -> assertArrayEquals(d, asha.files[i]!!.readBytes()) }
            assertTrue(app.nearby.moves.value.isEmpty())

            // The history is on disk, so it survives a restart.
            waitFor("the history to be saved") { File(app.filesDir, "nearby/chat-$her.json").let { it.exists() && "5 photos" in it.readText() } }

            app.nearby.forget(her)
            assertFalse("a forgotten person can't send", asha.core.check(me))
            assertTrue(app.nearby.chats.value[her].isNullOrEmpty())
        } finally { asha.core.stop() }
    }
}
