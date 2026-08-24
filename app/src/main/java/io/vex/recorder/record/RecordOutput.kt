package io.vex.recorder.record

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Creates the output MP4 file, preferring the MediaStore on API 29+ for
 * gallery visibility, or falling back to the app-specific external files dir.
 */
class RecordOutput(private val context: Context) {

    data class OutputTarget(
        val file: File,
        val pfd: ParcelFileDescriptor?,
        val uri: Uri?,
        val displayPath: String
    )

    fun createOutput(settings: io.vex.recorder.data.RecordSettings): OutputTarget? {
        val timestamp = TIMESTAMP_FORMAT.format(Date())
        val name = "Vex_$timestamp.mp4"
        // MediaStore on API 29+
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Vex")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                val pfd = resolver.openFileDescriptor(uri, "rw") ?: return null
                val file = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)?.resolve("Vex"), name)
                return OutputTarget(file, pfd, uri, uri.toString())
            }
        }
        // Fallback to app-specific dir
        val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "Vex")
        dir.mkdirs()
        val file = File(dir, name)
        val pfd = runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_WRITE)
        }.getOrNull()
        return OutputTarget(file, pfd, null, file.absolutePath)
    }

    companion object {
        private val TIMESTAMP_FORMAT = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
    }
}