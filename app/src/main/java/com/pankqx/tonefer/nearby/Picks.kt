package com.pankqx.tonefer.nearby

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.provider.ContactsContract
import android.provider.MediaStore
import androidx.core.content.IntentCompat
import com.pankqx.tonefer.net.Outgoing
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** One thing chosen to send. [open] may be called again if the transfer has to resume. */
class Pick(
    val key: String,
    val name: String,
    val mime: String,
    val size: Long,
    /** Folder path including the name, for files that belong to a folder. */
    val path: String = "",
    val uri: String? = null,
    val detail: String = "",
    val open: () -> InputStream,
) {
    val isMedia get() = mime.startsWith("image/") || mime.startsWith("video/")
    fun outgoing() = Outgoing(name, mime, size, path.ifEmpty { name }, open)

    companion object {
        fun of(o: Outgoing, uri: Uri? = null) = Pick("o:" + (uri ?: o.path ?: o.name), o.name, o.mime, o.size,
            o.path.orEmpty().takeIf { '/' in it }.orEmpty(), uri?.toString(), "", o.open)

        /** "50 photos", "3 videos", "12 items"… */
        fun describe(picks: List<Pick>): String {
            val root = picks.firstOrNull()?.path?.substringBefore('/', "").orEmpty()
            return when {
                picks.size == 1 -> picks[0].name
                root.isNotEmpty() && picks.all { it.path.startsWith("$root/") } -> root
                picks.all { it.mime.startsWith("image/") } -> "${picks.size} photos"
                picks.all { it.mime.startsWith("video/") } -> "${picks.size} videos"
                picks.all { it.isMedia } -> "${picks.size} photos & videos"
                picks.all { it.key.startsWith("app:") } -> "${picks.size} apps"
                picks.all { it.mime.startsWith("audio/") } -> "${picks.size} songs"
                else -> "${picks.size} items"
            }
        }
    }
}

/** Builds zips while they are being sent, so packing a big folder needs no free space. */
object Zips {
    private val PACKED = setOf("jpg", "jpeg", "png", "webp", "heic", "gif", "mp4", "mov", "mkv", "webm", "3gp", "zip", "apk", "apks", "7z", "rar", "gz", "mp3", "m4a", "aac", "ogg", "opus")

    fun pack(name: String, picks: List<Pick>, mime: String = "application/zip"): Pick =
        Pick("zip:$name", name, mime, -1, detail = "${picks.size} files") { stream(picks) }

    /** The same bytes every time it is opened, so an interrupted zip can carry on where it stopped. */
    fun stream(picks: List<Pick>): InputStream {
        val used = HashSet<String>()
        val names = picks.map { p ->
            val want = p.path.ifEmpty { p.name }
            var n = want
            var i = 1
            while (!used.add(n)) {
                val dot = want.lastIndexOf('.')
                n = if (dot > 0) "${want.substring(0, dot)} (${i++})${want.substring(dot)}" else "$want (${i++})"
            }
            n
        }
        return Produced { out ->
            ZipOutputStream(out).use { z ->
                val buf = ByteArray(256 * 1024)
                picks.forEachIndexed { i, p ->
                    // Photos, videos and archives are already compressed: squeezing them again only costs time.
                    z.setLevel(if (p.name.substringAfterLast('.', "").lowercase() in PACKED) 0 else 4)
                    z.putNextEntry(ZipEntry(names[i]).apply { time = 1_700_000_000_000L })
                    p.open().use { input -> while (true) { val n = input.read(buf); if (n < 0) break; z.write(buf, 0, n) } }
                    z.closeEntry()
                }
            }
        }
    }

    /** Turns "write to this stream" into "read from this stream". Errors while writing reach the reader. */
    private class Produced(write: (OutputStream) -> Unit) : InputStream() {
        private val queue = ArrayBlockingQueue<ByteArray>(16)
        @Volatile private var closed = false
        @Volatile private var error: Throwable? = null
        private var cur = ByteArray(0)
        private var at = 0
        private var ended = false

        private val sink = object : OutputStream() {
            private val buf = ByteArray(128 * 1024)
            private var n = 0
            override fun write(b: Int) { buf[n++] = b.toByte(); if (n == buf.size) flushOut() }
            override fun write(b: ByteArray, off: Int, len: Int) {
                var o = off
                var left = len
                while (left > 0) {
                    val k = minOf(left, buf.size - n)
                    System.arraycopy(b, o, buf, n, k)
                    n += k; o += k; left -= k
                    if (n == buf.size) flushOut()
                }
            }
            fun flushOut() {
                if (n == 0) return
                push(buf.copyOf(n))
                n = 0
            }
        }

        private fun push(b: ByteArray) {
            while (!queue.offer(b, 500, TimeUnit.MILLISECONDS)) if (closed) throw IOException("Closed")
            if (closed) throw IOException("Closed")
        }

        init {
            Thread({
                try { write(sink); sink.flushOut() } catch (t: Throwable) { error = t }
                try { push(ByteArray(0)) } catch (_: IOException) { }
            }, "zip").apply { isDaemon = true }.start()
        }

        private fun more(): Boolean {
            if (ended) return false
            cur = queue.take()
            at = 0
            if (cur.isEmpty()) {
                ended = true
                error?.let { throw IOException("Couldn't build the zip", it) }
                return false
            }
            return true
        }

        override fun read(): Int = if (at < cur.size || more()) cur[at++].toInt() and 255 else -1

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (at >= cur.size && !more()) return -1
            val n = minOf(len, cur.size - at)
            System.arraycopy(cur, at, b, off, n)
            at += n
            return n
        }

        override fun close() { closed = true; queue.clear() }
    }

    /** Unpacks a received zip into the gallery and Downloads. Returns what came out. */
    fun unpack(context: Context, zip: Uri, person: String?): List<Shared> {
        val out = ArrayList<Shared>()
        ZipInputStream((context.contentResolver.openInputStream(zip) ?: throw IOException("The zip is gone")).buffered(256 * 1024)).use { z ->
            val buf = ByteArray(256 * 1024)
            while (true) {
                val e = z.nextEntry ?: break
                if (e.isDirectory) continue
                val name = NearbyCore.safe(e.name)
                val mime = com.pankqx.tonefer.net.ToneferClient.guessMime(name)
                val sink = MediaSink(context, name, mime, person, NearbyCore.path(e.name))
                var size = 0L
                try {
                    sink.at(0).use { o -> while (true) { val n = z.read(buf); if (n < 0) break; o.write(buf, 0, n); size += n } }
                    out += Shared(name, mime, size, sink.finish())
                } catch (t: Throwable) {
                    sink.abort()
                    if (out.isEmpty()) throw t
                    return out      // damaged or out of space: keep what did come out
                }
            }
        }
        return out
    }
}

/** Installed apps, songs and contacts that can be sent. All read on the phone, only when their tab is opened. */
object Sources {

    fun apps(context: Context): List<Pick> {
        val pm = context.packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(main, 0).map { it.activityInfo.applicationInfo }.distinctBy { it.packageName }.mapNotNull { info ->
            try {
                val label = NearbyCore.safe(pm.getApplicationLabel(info).toString())
                val files = (listOf(info.sourceDir) + info.splitSourceDirs.orEmpty()).map(::File)
                val size = files.sumOf { it.length() }
                if (files.size == 1) Pick("app:${info.packageName}", "$label.apk", "application/vnd.android.package-archive", size, detail = info.packageName) { FileInputStream(files[0]) }
                else {
                    // Play Store apps come in several parts. They travel together as one .apks file.
                    val parts = files.map { f -> Pick(f.path, f.name, "application/vnd.android.package-archive", f.length()) { FileInputStream(f) } }
                    Pick("app:${info.packageName}", "$label.apks", Installer.APKS, size, detail = info.packageName) { Zips.stream(parts) }
                }
            } catch (_: Exception) { null }
        }.sortedBy { it.name.lowercase() }
    }

    /** Tonefer itself, for a friend who doesn't have it yet. */
    fun tonefer(context: Context): Pick {
        val f = File(context.applicationInfo.sourceDir)
        return Pick("app:self", "Tonefer.apk", "application/vnd.android.package-archive", f.length()) { FileInputStream(f) }
    }

    fun music(context: Context): List<Pick> {
        val out = ArrayList<Pick>()
        val base = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val cols = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.MIME_TYPE, MediaStore.Audio.Media.SIZE, MediaStore.Audio.Media.ARTIST)
        try {
            context.contentResolver.query(base, cols, "${MediaStore.Audio.Media.SIZE} > 0", null, "${MediaStore.Audio.Media.DATE_ADDED} DESC")?.use { c ->
                while (c.moveToNext()) {
                    val uri = ContentUris.withAppendedId(base, c.getLong(0))
                    out += Pick("m:$uri", c.getString(1) ?: continue, c.getString(2) ?: "audio/mpeg", c.getLong(3), uri = uri.toString(),
                        detail = c.getString(4)?.takeIf { it != MediaStore.UNKNOWN_STRING }.orEmpty()) { context.contentResolver.openInputStream(uri) ?: throw IOException("Gone") }
                }
            }
        } catch (_: Exception) { }
        return out
    }

    class Person(val key: String, val name: String)

    fun contacts(context: Context): List<Person> {
        val out = ArrayList<Person>()
        try {
            context.contentResolver.query(ContactsContract.Contacts.CONTENT_URI,
                arrayOf(ContactsContract.Contacts.LOOKUP_KEY, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY), null, null,
                "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} COLLATE LOCALIZED ASC")?.use { c ->
                while (c.moveToNext()) out += Person(c.getString(0) ?: continue, c.getString(1) ?: continue)
            }
        } catch (_: Exception) { }
        return out.distinctBy { it.key }
    }

    /** The chosen contacts as one standard .vcf card file, which any phone can import. */
    fun card(context: Context, people: List<Person>): Pick {
        val name = if (people.size == 1) NearbyCore.safe(people[0].name) + ".vcf" else "${people.size} contacts.vcf"
        return Pick("vcf", name, "text/x-vcard", -1, detail = "Contacts") {
            val all = java.io.ByteArrayOutputStream()
            people.chunked(50).forEach { some ->
                val uri = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_MULTI_VCARD_URI, Uri.encode(some.joinToString(":") { it.key }))
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { fd -> fd.createInputStream().use { it.copyTo(all) } }
            }
            if (all.size() == 0) throw IOException("Couldn't read the contacts")
            all.toByteArray().inputStream()
        }
    }
}

/** Installs a received app that came in several parts. Android still asks the owner first. */
object Installer {
    const val APKS = "application/x-apks"

    fun install(context: Context, apks: Uri) {
        val pi = context.packageManager.packageInstaller
        val id = pi.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL))
        try {
            pi.openSession(id).use { s ->
                ZipInputStream((context.contentResolver.openInputStream(apks) ?: throw IOException("The file is gone")).buffered()).use { z ->
                    var n = 0
                    while (true) {
                        val e = z.nextEntry ?: break
                        if (!e.name.endsWith(".apk")) continue
                        s.openWrite("part${n++}.apk", 0, -1).use { out -> z.copyTo(out, 256 * 1024); s.fsync(out) }
                    }
                    if (n == 0) throw IOException("There's no app in this file")
                }
                val done = PendingIntent.getBroadcast(context, id, Intent(context, InstallReceiver::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
                s.commit(done.intentSender)
            }
        } catch (t: Throwable) { runCatching { pi.abandonSession(id) }; throw t }
    }
}

class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION ->
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            PackageInstaller.STATUS_SUCCESS -> android.widget.Toast.makeText(context, "Installed", android.widget.Toast.LENGTH_SHORT).show()
            PackageInstaller.STATUS_FAILURE_ABORTED -> Unit
            else -> android.widget.Toast.makeText(context, "This app doesn't fit this phone", android.widget.Toast.LENGTH_LONG).show()
        }
    }
}
