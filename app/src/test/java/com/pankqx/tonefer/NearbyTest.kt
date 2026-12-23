package com.pankqx.tonefer

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pankqx.tonefer.crypto.X25519
import com.pankqx.tonefer.nearby.NearbyCore
import com.pankqx.tonefer.nearby.Pick
import com.pankqx.tonefer.nearby.Zips
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream
import kotlin.random.Random

/** Two copies of the app-to-app engine talking to each other over real sockets. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class NearbyTest {
    internal class Side(id: String, name: String, port: Int, val net: Net = Net(), beacon: Int = 18_767) : NearbyCore.Listener {
        val keys = ConcurrentHashMap<String, ByteArray>()
        val texts = LinkedBlockingQueue<String>()
        val files = ConcurrentHashMap<Int, File>()
        val ends = LinkedBlockingQueue<Boolean>()
        val seen = ConcurrentHashMap.newKeySet<String>()!!
        val dir: File = kotlin.io.path.createTempDirectory("near").toFile()
        @Volatile var code = ""
        @Volatile var accept = true
        val core = NearbyCore(id, name, this, net, port, beacon)
        override fun onPeers() {}
        override fun onRequest(id: String, name: String, code: String) { this.code = code; core.answer(id, accept) }
        override fun onRequestGone(id: String) {}
        override fun onContact(id: String, name: String, key: ByteArray) { keys[id] = key }
        override fun keyOf(id: String): ByteArray? = keys[id]
        override fun knows(id: String, messageId: String) = !seen.add(messageId)
        override fun onText(id: String, messageId: String, text: String) { texts += text }
        override fun onBatch(id: String, batch: String, label: String, count: Int, total: Long) = true
        override fun open(id: String, batch: String, index: Int, name: String, mime: String, path: String, size: Long): NearbyCore.Sink {
            val f = File(dir, "$index-$name")
            files[index] = f
            return object : NearbyCore.Sink {
                override fun at(offset: Long): OutputStream {
                    val r = RandomAccessFile(f, "rw").apply { setLength(offset); seek(offset) }
                    return object : OutputStream() {
                        override fun write(b: Int) = r.write(b)
                        override fun write(b: ByteArray, off: Int, len: Int) = r.write(b, off, len)
                        override fun close() = r.close()
                    }
                }
                override fun finish() = f.path
                override fun abort() { f.delete() }
            }
        }
        override fun onProgress(id: String, batch: String, bytes: Long) {}
        override fun onFile(id: String, batch: String, index: Int, name: String, mime: String, size: Long, where: String) {}
        override fun onBatchEnd(id: String, batch: String, complete: Boolean) { ends += complete }
    }

    /** Cuts each connection after [dropAfter] bytes, like walking out of range. */
    internal class Net : NearbyCore.Net {
        @Volatile var dropAfter = Long.MAX_VALUE
        override fun socket(host: String) = object : Socket() {
            override fun getOutputStream(): OutputStream {
                val o = super.getOutputStream()
                val me = this
                return object : OutputStream() {
                    var n = 0L
                    private fun count(k: Int) { n += k; if (n > dropAfter) { me.close(); throw IOException("dropped") } }
                    override fun write(b: Int) { count(1); o.write(b) }
                    override fun write(b: ByteArray, off: Int, len: Int) { count(len); o.write(b, off, len) }
                    override fun flush() = o.flush()
                }
            }
        }
        override fun bind(s: DatagramSocket, local: InetAddress) { s.bind(InetSocketAddress(local, 0)) }
    }

    private val a = Side("aaaaaaaaaaaaaaaa", "Asha", 18_700)
    private val b = Side("bbbbbbbbbbbbbbbb", "Ben", 18_720)
    private val ben = "bbbbbbbbbbbbbbbb"
    private val quiet = object : NearbyCore.Sending {
        override fun onProgress(bytes: Long) {}
        override fun onFile(index: Int, ok: Boolean) {}
    }

    private fun file(name: String, data: ByteArray) = NearbyCore.FileOut(name, "image/jpeg", "", data.size.toLong()) { ByteArrayInputStream(data) }

    @Before fun meet() {
        a.core.start(); b.core.start()
        val until = System.currentTimeMillis() + 20_000
        while ((a.core.peer(ben) == null || b.core.peer("aaaaaaaaaaaaaaaa") == null) && System.currentTimeMillis() < until) Thread.sleep(50)
        assertEquals("Ben", a.core.peer(ben).name)
    }

    @After fun part() { a.core.stop(); b.core.stop() }

    private fun connect(): String {
        var code = ""
        a.core.connect(a.core.peer(ben), object : NearbyCore.Asking {
            override fun onCode(c: String) { code = c }
            override fun stillWanted() = true
        })
        return code
    }

    @Test fun bothSeeTheSameCodeAndCanTalk() {
        assertEquals(connect(), b.code)
        assertArrayEquals(a.keys[ben], b.keys["aaaaaaaaaaaaaaaa"])
        a.core.sendText(ben, "0011223344556677", "hi")
        a.core.sendText(ben, "0011223344556677", "hi")
        assertEquals("hi", b.texts.poll(2, TimeUnit.SECONDS))
        assertTrue("a repeat is ignored", b.texts.isEmpty())
    }

    @Test fun askingEachOtherAtOnceStillGivesOneKey() {
        val ask = object : NearbyCore.Asking {
            override fun onCode(c: String) {}
            override fun stillWanted() = true
        }
        val one = Thread { runCatching { a.core.connect(a.core.peer(ben), ask) } }
        val two = Thread { runCatching { b.core.connect(b.core.peer("aaaaaaaaaaaaaaaa"), ask) } }
        one.start(); two.start(); one.join(); two.join()
        assertArrayEquals(a.keys[ben]!!, b.keys["aaaaaaaaaaaaaaaa"]!!)
    }

    @Test fun namesCannotEscapeOrDisguiseThemselves() {
        fun safe(n: String): String = NearbyCore::class.java.getDeclaredMethod("safe", String::class.java).apply { isAccessible = true }.invoke(null, n) as String
        assertEquals("file", safe(".."))
        assertEquals("passwd", safe("../../etc/passwd"))
        assertEquals("photogpj.apk", safe("photo\u202egpj.apk"))
    }

    @Test fun strangersCannotSend() {
        b.accept = false
        try { connect(); fail() } catch (e: NearbyCore.Refused) { assertEquals("Ben declined", e.message) }
        try { a.core.sendText(ben, "0011223344556677", "hi"); fail() } catch (_: NearbyCore.Refused) { }
        // Even with a made-up key.
        a.keys[ben] = ByteArray(32)
        assertFalse(a.core.check(ben))
        assertTrue(b.texts.isEmpty())
    }

    @Test fun photosArriveAndResumeAfterDrops() {
        connect()
        val photos = List(12) { Random(it).nextBytes(1_500_000 + it * 100_000) }
        a.net.dropAfter = 1_700_000
        assertEquals(12, a.core.sendFiles(ben, "b100000000000001", "12 photos", photos.mapIndexed { i, d -> file("IMG_$i.jpg", d) }, quiet))
        photos.forEachIndexed { i, d -> assertArrayEquals(d, b.files[i]!!.readBytes()) }
        assertEquals(true, b.ends.poll(3, TimeUnit.SECONDS))
    }

    @Test fun keyAgreementMatchesTheStandard() {
        fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        assertArrayEquals(hex("c3da55379de9c6908e94ea4df28d084f32eccf03491c71f754b4075577a28552"),
            X25519.scalarMult(hex("a546e36bf0527c9d3b16154b82465edd62144c0ac1fc5a18506a2244ba449ac4"), hex("e6db6867583030db3594c1a424b15f7c726624ec26b3353b10a903a6d0ab1c4c")))
    }

    @Test fun zipIsTheSameEveryTimeAndOpens() {
        val picks = List(3) { i -> val d = Random(i).nextBytes(400_000); Pick("$i", "a.jpg", "image/jpeg", d.size.toLong()) { ByteArrayInputStream(d) } }
        val once = Zips.stream(picks).readBytes()
        assertArrayEquals(once, Zips.stream(picks).readBytes())
        val names = ArrayList<String>()
        ZipInputStream(once.inputStream()).use { z -> while (true) { val e = z.nextEntry ?: break; names += e.name; assertEquals(400_000, z.readBytes().size) } }
        assertEquals(listOf("a.jpg", "a (1).jpg", "a (2).jpg"), names)
        val broken = Pick("x", "x.txt", "text/plain", 1) { throw IOException("gone") }
        try { Zips.stream(picks + broken).readBytes(); fail() } catch (_: IOException) { }
    }
}
