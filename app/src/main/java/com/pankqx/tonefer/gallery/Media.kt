package com.pankqx.tonefer.gallery

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size

/** One photo or video on the phone. */
data class MediaItem(
    val id: Long,
    val uri: Uri,
    val name: String,
    val time: Long,        // milliseconds
    val size: Long,
    val video: Boolean,
    val durationMs: Long,
    val folder: String,
)

object Media {

    /** Every photo and video the system knows about, newest first. Nothing is opened, so it is fast. */
    fun load(context: Context): List<MediaItem> {
        val out = ArrayList<MediaItem>()
        val files = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val cols = arrayOf(
            MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.DATE_TAKEN, MediaStore.Files.FileColumns.DATE_MODIFIED,
            MediaStore.Files.FileColumns.SIZE, MediaStore.Files.FileColumns.MEDIA_TYPE,
            MediaStore.Files.FileColumns.DURATION, MediaStore.Files.FileColumns.BUCKET_DISPLAY_NAME,
        )
        val where = "${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (" +
            "${MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE}, ${MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO})"
        try {
            context.contentResolver.query(files, cols, where, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val video = c.getInt(5) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                    val taken = if (c.isNull(2)) 0L else c.getLong(2)
                    val modified = (if (c.isNull(3)) 0L else c.getLong(3)) * 1000
                    val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    out.add(MediaItem(
                        id = id, uri = ContentUris.withAppendedId(base, id),
                        name = c.getString(1) ?: "file",
                        time = if (taken > 0) taken else modified,
                        size = if (c.isNull(4)) 0L else c.getLong(4),
                        video = video,
                        durationMs = if (c.isNull(6)) 0L else c.getLong(6),
                        folder = c.getString(7) ?: "",
                    ))
                }
            }
        } catch (_: SecurityException) {
            // Permission was taken away while the screen was open.
        }
        out.sortByDescending { it.time }
        return out
    }

    /** Thumbnails kept in memory, capped at a sixth of the app's heap. */
    private val cache = object : LruCache<Long, Bitmap>((Runtime.getRuntime().maxMemory() / 6 / 1024).toInt()) {
        override fun sizeOf(key: Long, value: Bitmap) = value.byteCount / 1024
    }

    fun cached(id: Long): Bitmap? = cache.get(id)

    /** Android's own thumbnail for the item (it keeps them on disk, so this is quick after the first time). */
    fun thumbnail(context: Context, item: MediaItem, px: Int = 320): Bitmap? {
        cache.get(item.id)?.let { return it }
        return try {
            context.contentResolver.loadThumbnail(item.uri, Size(px, px), null).also { cache.put(item.id, it) }
        } catch (_: Exception) { null }
    }

    /** The first page of a PDF, small. Null when it is locked or damaged. */
    fun pdfPage(context: Context, item: FileItem, width: Int = 300): Bitmap? {
        cache.get(item.id)?.let { return it }
        return try {
            context.contentResolver.openFileDescriptor(item.uri, "r")?.use { fd ->
                android.graphics.pdf.PdfRenderer(fd).use { pdf ->
                    pdf.openPage(0).use { page ->
                        val height = (width.toLong() * page.height / page.width.coerceAtLeast(1)).toInt().coerceIn(width / 2, width * 2)
                        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                            it.eraseColor(android.graphics.Color.WHITE)
                            page.render(it, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            cache.put(item.id, it)
                        }
                    }
                }
            }
        } catch (_: Exception) { null } catch (_: LinkageError) { null }
    }

    fun forget(id: Long) { cache.remove(id) }

    fun duration(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }
}

/** What kind of file it is. The same groups as in the laptop's Gallery. */
enum class FileKind(val label: String, ext: String) {
    PHOTO("Photos", ""),
    VIDEO("Videos", ""),
    PDF("PDFs", "pdf"),
    DOC("Documents", "doc docx docm odt rtf txt md pages xls xlsx xlsm ods csv tsv numbers ppt pptx pps ppsx odp epub mobi azw3 tex djvu ics vcf html htm"),
    MUSIC("Music", "mp3 wav m4a flac ogg oga opus aac wma amr mid midi aiff"),
    ZIP("Zips", "zip rar 7z tar gz tgz bz2 xz zst iso"),
    APP("Apps", "apk apks xapk aab exe msi deb"),
    OTHER("Other", "");

    val extensions = ext.split(' ').filter { it.isNotEmpty() }.toSet()

    companion object {
        private val byExt = entries.flatMap { k -> k.extensions.map { it to k } }.toMap()

        fun of(name: String, mime: String): FileKind = byExt[name.substringAfterLast('.', "").lowercase()] ?: when {
            mime == "application/pdf" -> PDF
            mime.startsWith("image/") -> PHOTO
            mime.startsWith("video/") -> VIDEO
            mime.startsWith("audio/") -> MUSIC
            mime.startsWith("text/") -> DOC
            else -> OTHER
        }
    }
}

/** Any file on the phone that isn't in the photo and video list (Gallery → PDFs, Documents, …). */
data class FileItem(
    val id: Long,
    val uri: Uri,
    val name: String,
    val time: Long,
    val size: Long,
    val folder: String,
    val mime: String,
    val kind: FileKind = FileKind.of(name, mime),
)

object FilesIndex {
    /** A fixed list for screenshots and tests. */
    @androidx.annotation.VisibleForTesting var preview: List<FileItem>? = null

    /** True when Tonefer may list every file (Android's "All files access", or the old storage permission). */
    fun allowed(context: Context): Boolean =
        if (preview != null) true
        else if (android.os.Build.VERSION.SDK_INT >= 30) try { android.os.Environment.isExternalStorageManager() } catch (_: RuntimeException) { false }   // no shared storage right now
        else context.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED

    /**
     * Every file on the phone and its SD card, newest first. Android keeps this list itself, so it
     * is quick even with tens of thousands of files. Hidden folders and other apps' private folders
     * are left out (Android doesn't let any app read those).
     */
    @Suppress("DEPRECATION")   // DATA is only read to tell a folder from a file without an ending
    fun load(context: Context): List<FileItem> {
        preview?.let { return it }
        val out = ArrayList<FileItem>()
        val base = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val cols = arrayOf(
            MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.DATE_MODIFIED, MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.RELATIVE_PATH, MediaStore.Files.FileColumns.MIME_TYPE,
            MediaStore.Files.FileColumns.DATA,
        )
        val where = "${MediaStore.Files.FileColumns.MEDIA_TYPE} NOT IN (" +
            "${MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE}, ${MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO}) AND " +
            "${MediaStore.Files.FileColumns.SIZE} > 0"
        try {
            context.contentResolver.query(base, cols, where, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(1) ?: continue
                    val folder = (c.getString(4) ?: "").trimEnd('/')
                    if (name.startsWith('.') || folder.startsWith('.') || "/." in folder) continue
                    val mime = c.getString(5)
                    if (mime == null && c.getString(6)?.let { java.io.File(it).isDirectory } == true) continue
                    val id = c.getLong(0)
                    out.add(FileItem(
                        id = id, uri = ContentUris.withAppendedId(base, id), name = name,
                        time = (if (c.isNull(2)) 0L else c.getLong(2)) * 1000,
                        size = if (c.isNull(3)) 0L else c.getLong(3),
                        folder = folder,
                        mime = mime ?: "application/octet-stream",
                    ))
                }
            }
        } catch (_: Exception) { }
        out.sortByDescending { it.time }
        return out
    }
}
