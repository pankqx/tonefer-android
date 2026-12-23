package com.pankqx.tonefer.nearby

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream

/**
 * Writes a received file straight into the phone's gallery or Downloads, with no second copy and
 * nothing left to "download". Android hides it until [finish].
 */
class MediaSink(private val context: Context, name: String, mime: String, person: String?, path: String) : NearbyCore.Sink {
    private val uri: Uri

    init {
        val volume = MediaStore.VOLUME_EXTERNAL_PRIMARY
        val sub = listOfNotNull(person?.let(NearbyCore::safe), path.ifEmpty { null }).joinToString("") { "/$it" }
        val downloads = MediaStore.Downloads.getContentUri(volume) to "${Environment.DIRECTORY_DOWNLOADS}/Tonefer$sub"
        // A folder that was sent keeps its shape, so everything in it goes to Downloads.
        val place = when {
            path.isNotEmpty() -> downloads
            mime.startsWith("image/") -> MediaStore.Images.Media.getContentUri(volume) to "${Environment.DIRECTORY_PICTURES}/Tonefer$sub"
            mime.startsWith("video/") -> MediaStore.Video.Media.getContentUri(volume) to "${Environment.DIRECTORY_MOVIES}/Tonefer$sub"
            else -> downloads
        }
        uri = try { insert(place, name, mime) }
        catch (_: Exception) {
            try { insert(downloads, name, "application/octet-stream") }
            // Android gives up after 32 files with one name, so make this one different.
            catch (_: Exception) { insert(downloads, "${System.currentTimeMillis()}-$name", "application/octet-stream") }
        }
    }

    private fun insert(place: Pair<Uri, String>, name: String, mime: String): Uri = context.contentResolver.insert(place.first, ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, name)
        put(MediaStore.MediaColumns.MIME_TYPE, mime)
        put(MediaStore.MediaColumns.RELATIVE_PATH, place.second)
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    }) ?: throw IOException("Couldn't create $name")

    override fun at(offset: Long): OutputStream {
        val pfd = context.contentResolver.openFileDescriptor(uri, "rw") ?: throw IOException("Couldn't open the file")
        val out = FileOutputStream(pfd.fileDescriptor)
        out.channel.truncate(offset)
        out.channel.position(offset)
        return object : OutputStream() {
            override fun write(b: Int) = out.write(b)
            override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
            override fun close() { out.close(); pfd.close() }
        }
    }

    override fun finish(): String {
        context.contentResolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        return uri.toString()
    }

    override fun abort() {
        try { context.contentResolver.delete(uri, null, null) } catch (_: Exception) { }
    }
}
