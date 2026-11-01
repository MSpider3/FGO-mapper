package io.github.fgomapper.record

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaMuxer
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import io.github.fgomapper.keymap.KeymapServer
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * One MP4 in `Movies/FGO Mapper/` (capture doc §3): a pending MediaStore entry on 29+, a plain file
 * plus a media scan on 24–28. [finish] publishes it, or deletes it when nothing playable was written.
 */
class RecordingFile private constructor(
    private val context: Context,
    val name: String,
    private val uri: Uri?,
    private val file: File?,
    private val fd: ParcelFileDescriptor?,
) {
    companion object {
        const val FOLDER = "FGO Mapper"
        private val NAME = Regex("""FGO_(EN|JP)_\d{8}_\d{6}\.mp4""")

        /** Creates the entry and a muxer writing into it. */
        fun create(context: Context, server: KeymapServer): Pair<RecordingFile, MediaMuxer> {
            val name = "FGO_${server.name}_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.mp4"
            val resolver = context.contentResolver
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, name)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/$FOLDER")
                    // Hidden from other apps until finish(): a half-written MP4 doesn't play.
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val uri = checkNotNull(resolver.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)) {
                    "MediaStore refused $name"
                }
                val fd = try {
                    checkNotNull(resolver.openFileDescriptor(uri, "rw")) { "can't open $uri" }
                } catch (e: Exception) {
                    resolver.delete(uri, null, null)
                    throw e
                }
                return try {
                    RecordingFile(context, name, uri, null, fd) to MediaMuxer(fd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                } catch (e: Exception) {
                    fd.close()
                    resolver.delete(uri, null, null)
                    throw e
                }
            }
            check(
                ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED,
            ) { "storage permission off (Android 9 and older need it to save videos)" }
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), FOLDER)
            check(dir.isDirectory || dir.mkdirs()) { "can't create $dir" }
            val file = File(dir, name)
            return RecordingFile(context, name, null, file, null) to MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        }

        /** [name] is one of ours, and which server it came from. */
        fun serverOf(name: String) = NAME.matchEntire(name)?.groupValues?.get(1)
    }

    /** After the muxer is released. [keep] = the file plays; otherwise it's deleted. */
    fun finish(keep: Boolean) {
        fd?.close()
        val resolver = context.contentResolver
        when {
            uri != null && keep -> resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
            uri != null -> resolver.delete(uri, null, null)
            keep -> MediaScannerConnection.scanFile(context, arrayOf(file!!.path), arrayOf("video/mp4"), null)
            else -> file!!.delete()
        }
    }
}

/** A finished recording, as the Recordings screen lists it. */
data class SavedRecording(val uri: Uri, val name: String, val durationMs: Long, val addedSec: Long) {
    val server get() = RecordingFile.serverOf(name)
}

/** Our recordings in `Movies/FGO Mapper/`, newest first. Pending (still recording) ones are left out. */
fun savedRecordings(context: Context): List<SavedRecording> {
    val collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    val (selection, arg) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        "${MediaStore.Video.Media.RELATIVE_PATH} = ?" to "${Environment.DIRECTORY_MOVIES}/${RecordingFile.FOLDER}/"
    } else {
        @Suppress("DEPRECATION")
        "${MediaStore.Video.Media.DATA} LIKE ?" to "%/${Environment.DIRECTORY_MOVIES}/${RecordingFile.FOLDER}/%"
    }
    val columns = arrayOf(
        MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.DURATION, MediaStore.Video.Media.DATE_ADDED,
    )
    val sort = "${MediaStore.Video.Media.DATE_ADDED} DESC"
    return context.contentResolver.query(collection, columns, selection, arrayOf(arg), sort)?.use { c ->
        buildList {
            while (c.moveToNext()) {
                val id = c.getLong(0)
                add(SavedRecording(ContentUris.withAppendedId(collection, id), c.getString(1).orEmpty(), c.getLong(2), c.getLong(3)))
            }
        }
    }.orEmpty()
}
