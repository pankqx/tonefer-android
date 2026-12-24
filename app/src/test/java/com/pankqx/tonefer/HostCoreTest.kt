package com.pankqx.tonefer

import com.pankqx.tonefer.crypto.SecretBox
import com.pankqx.tonefer.p2p.HostCore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.file.Files
import java.util.Base64

/** Phone to phone: the host speaks the same protocol as the laptop (upload, download, auth). */
class HostCoreTest {
    private lateinit var dir: File
    private lateinit var host: HostCore
    private val got = mutableListOf<HostCore.Item>()
    private var port = 0
    private lateinit var key: ByteArray
    private lateinit var token: String

    @Before fun setUp() {
        dir = Files.createTempDirectory("host").toFile()
        val page = "<html>tonefer</html>".toByteArray()
        host = HostCore(dir, { path -> if (path == "phone/index.html") page else throw java.io.IOException("missing") }, object : HostCore.Listener {
            override fun onItem(item: HostCore.Item) { synchronized(got) { got += item } }
            override fun onDeleted(id: String) {}
            override fun onGuests(connected: Int) {}
            override fun onProgress(id: String, label: String, name: String, done: Long, total: Long, bytesPerSecond: Double) {}
            override fun onProgressDone(id: String) {}
        }, "Test phone")
        port = host.start(28765)
        val me = join(host.keyB64Url(), "ab12")
        key = me.key
        token = me.token
    }

    /** A phone that scanned a code: opens the live connection like the page does, which claims the code. */
    private inner class Joined(code: String, device: String, prev: String = "") {
        val key: ByteArray = Base64.getUrlDecoder().decode(code)
        val token = HostCore.tokenFor(key)
        private val socket = java.net.Socket("127.0.0.1", port).apply { soTimeout = 5000 }
        private val input = java.io.DataInputStream(socket.getInputStream().buffered())
        var closed = 0
        /** The first message: who is here and the history this phone may see. */
        val hello: String

        init {
            socket.getOutputStream().write(("GET /ws?t=$token&d=$device" + (if (prev.isEmpty()) "" else "&prev=$prev") +
                " HTTP/1.1\r\nHost: x\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: eA==\r\n\r\n").toByteArray())
            while (true) { val l = StringBuilder(); while (true) { val c = input.read(); if (c < 0 || c == 10) break; if (c != 13) l.append(c.toChar()) }; if (l.isEmpty()) break }
            hello = next()
        }

        fun next(): String {
            val op = input.read() and 15
            var n = input.read() and 127
            if (n == 126) n = input.readUnsignedShort() else if (n == 127) n = input.readLong().toInt()
            val b = ByteArray(n).also { input.readFully(it) }
            if (op == 8) { closed = ByteBuffer.wrap(b).short.toInt(); return "" }
            return String(SecretBox.open(key, Base64.getDecoder().decode(String(b))))
        }

        /** Everything that arrives within a moment, as one text. */
        fun soon(): String {
            socket.soTimeout = 400
            val all = StringBuilder()
            try { while (closed == 0) all.append(next()) } catch (_: java.io.IOException) { }
            return all.toString()
        }

        fun get(path: String): Int = (URL("http://127.0.0.1:$port$path").openConnection() as HttpURLConnection).run {
            setRequestProperty("Connection", "close"); setRequestProperty("X-Tonefer-Token", token); responseCode
        }

        fun leave() = socket.close()
    }

    private fun join(code: String, device: String, prev: String = "") = Joined(code, device, prev)

    @After fun tearDown() { host.stop(); dir.deleteRecursively() }

    private fun call(method: String, path: String, body: ByteArray? = null, auth: Boolean = true): Pair<Int, ByteArray> {
        val c = URL("http://127.0.0.1:$port$path").openConnection() as HttpURLConnection
        c.requestMethod = method
        // A fresh connection every call: a kept-alive one can still reach the previous test's host (other key → 401).
        c.setRequestProperty("Connection", "close")
        if (auth) c.setRequestProperty("X-Tonefer-Token", token)
        if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body) } }
        val code = c.responseCode
        val bytes = (if (code < 400) c.inputStream else c.errorStream)?.use { it.readBytes() } ?: ByteArray(0)
        return code to bytes
    }

    private fun sealJson(json: String) = Base64.getEncoder().encodeToString(SecretBox.seal(key, json.toByteArray())).toByteArray()
    private fun field(json: String, name: String) = Regex("\"$name\":\"?([^\",}]+)").find(json)!!.groupValues[1]

    @Test fun servesPageAndChecksToken() {
        assertEquals(200, call("GET", "/").first)
        assertEquals(200, call("GET", "/api/ping").first)
        assertEquals(401, call("GET", "/api/ping", auth = false).first)
        assertEquals(404, call("GET", "/static/../secret").first)
    }

    @Test fun chunkedUploadArrivesIntact() {
        val data = ByteArray(9 * 1024 * 1024 + 7) { (it * 31).toByte() }
        val (_, start) = call("POST", "/api/upload/start", sealJson("""{"name":"clip.mp4","mime":"video/mp4","size":${data.size}}"""))
        val tid = field(String(start), "id")
        val chunk = 4 * 1024 * 1024
        val count = (data.size + chunk - 1) / chunk
        for (i in 0 until count) {
            val part = data.copyOfRange(i * chunk, minOf(data.size, (i + 1) * chunk))
            val header = ByteBuffer.allocate(21).put(tid.toByteArray()).putInt(i).put(if (i == count - 1) 1 else 0).array()
            val (code, _) = call("POST", "/api/upload/$tid/$i", SecretBox.seal(key, header + part))
            assertEquals(200, code)
        }
        val item = synchronized(got) { got.single() }
        assertEquals("clip.mp4", item.name)
        assertTrue(item.file.readBytes().contentEquals(data))
    }

    @Test fun filesFromAPersonGoInTheirFolderAndTheyAreRemembered() {
        val data = "hello".toByteArray()
        val (_, start) = call("POST", "/api/upload/start",
            sealJson("""{"name":"note.txt","mime":"text/plain","size":${data.size},"device":"ab12","by":"Asha"}"""))
        val tid = field(String(start), "id")
        val header = ByteBuffer.allocate(21).put(tid.toByteArray()).putInt(0).put(1).array()
        assertEquals(200, call("POST", "/api/upload/$tid/0", SecretBox.seal(key, header + data)).first)
        val item = synchronized(got) { got.single() }
        assertEquals("Asha", item.file.parentFile!!.name)
        assertEquals(listOf("Asha"), host.contacts().map { it.name })
        host.forget("ab12")
        assertTrue(host.contacts().isEmpty())
    }

    @Test fun framedDownloadMatches() {
        val f = File(dir, "out.bin").apply { writeBytes(ByteArray(2_500_000) { (it % 251).toByte() }) }
        val item = host.sendFile(f, "out.bin", "application/octet-stream")
        val (code, body) = call("GET", "/api/file/${item.id}?v=2")
        assertEquals(200, code)
        val buf = ByteBuffer.wrap(body)
        val out = java.io.ByteArrayOutputStream()
        while (buf.hasRemaining()) {
            val n = buf.int
            val sealed = ByteArray(n).also { buf.get(it) }
            val plain = SecretBox.open(key, sealed)
            out.write(plain, 21, plain.size - 21)
        }
        assertTrue(out.toByteArray().contentEquals(f.readBytes()))
    }

    @Test fun aNewPhoneNeverSeesWhatWasSentBefore() {
        val first = host.keyB64Url()
        host.sendText("for the first phone")
        val f = File(dir, "id.jpg").apply { writeBytes(ByteArray(5000)) }
        val photo = host.sendFile(f, "id.jpg", "image/jpeg")
        val friend = join(first, "cd34")
        assertTrue("\"items\":[]" in friend.hello)
        assertEquals(404, friend.get("/api/file/${photo.id}?v=2"))
        assertEquals(200, call("GET", "/api/file/${photo.id}?v=2").first)
        host.sendText("now you are here")
        assertTrue("now you are here" in friend.soon())
    }

    @Test fun aCodeWorksForOnePhone() {
        val code = host.keyB64Url()
        join(code, "cd34")
        assertTrue(host.keyB64Url() != code)
        assertEquals(4001, join(code, "ef56").closed)
        val guest = host.startGuest("Ravi", 12)
        assertTrue("Ravi" in join(guest.keyB64Url(), "0a0a").hello)
        assertEquals(4001, join(guest.keyB64Url(), "0b0b").closed)
    }

    @Test fun privateNotesReachOnePhoneEvenAfterItLeft() {
        val code = host.keyB64Url()
        val asha = join(code, "cd34")
        val ravi = join(host.keyB64Url(), "ef56")
        host.sendText("only for asha", null, "cd34")
        assertTrue("only for asha" in asha.soon())
        assertTrue("only for asha" !in ravi.soon())
        asha.leave()
        Thread.sleep(200)
        host.sendText("while you were away", null, "cd34")
        assertTrue("while you were away" !in ravi.soon())
        assertTrue("while you were away" in join(code, "cd34").hello)
    }

    @Test fun aPhoneKeepsItsChatOnlyWithProof() {
        host.sendText("mine")
        val next = host.keyB64Url()
        assertTrue("mine" in join(next, "ab12", prev = token).hello)
        assertTrue("\"items\":[]" in join(host.keyB64Url(), "ab12").hello)      // the same id without the old key
    }

    @Test fun removingOnePhoneLeavesTheOthers() {
        val code = host.keyB64Url()
        val friend = join(code, "cd34")
        host.remove("cd34")
        friend.soon()
        assertEquals(4001, friend.closed)
        assertEquals(401, friend.get("/api/ping"))
        assertEquals(200, call("GET", "/api/ping").first)
    }

    @Test fun historyAndKeysSurviveARestart() {
        host.sendText("kept", null, null)
        val g = host.startGuest("Ravi", 12)
        host.sendText("for ravi only", g.id, null)
        host.stop()
        val again = HostCore(dir, { ByteArray(0) }, object : HostCore.Listener {
            override fun onItem(item: HostCore.Item) {}
            override fun onDeleted(id: String) {}
            override fun onGuests(connected: Int) {}
            override fun onProgress(id: String, label: String, name: String, done: Long, total: Long, bytesPerSecond: Double) {}
            override fun onProgressDone(id: String) {}
        }, "Test phone")
        assertEquals(2, again.items().size)
        port = again.start(28765)
        assertTrue("kept" in join(Base64.getUrlEncoder().withoutPadding().encodeToString(key), "ab12").hello)
        assertEquals(listOf("Ravi"), again.guestSessions().map { it.name })
        again.endGuest(g.id)
        assertTrue(again.guestSessions().isEmpty())
        again.stop()
    }

    @Test fun filesAreSortedIntoKinds() {
        fun k(name: String, mime: String = "application/octet-stream") = com.pankqx.tonefer.gallery.FileKind.of(name, mime).name
        assertEquals(listOf("PDF", "DOC", "MUSIC", "ZIP", "APP", "OTHER", "PDF", "PHOTO"),
            listOf(k("a.PDF"), k("b.docx"), k("c.m4a"), k("d.7z"), k("e.apk"), k("noending"), k("scan", "application/pdf"), k("x.dng", "image/x-adobe-dng")))
    }
}
