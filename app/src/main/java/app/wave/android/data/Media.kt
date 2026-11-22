package app.wave.android.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import kotlin.math.min

data class PickedFile(val uri: Uri, val name: String, val size: Long)

object Media {
    fun describe(context: Context, uri: Uri): PickedFile {
        var name = "file"
        var size = -1L
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { name = c.getString(it) ?: name }
                c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let { size = c.getLong(it) }
            }
        }
        return PickedFile(uri, name, size)
    }

    fun readBytes(context: Context, uri: Uri): ByteArray =
        context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Couldn't read the file.")

    /** True when the bytes start like an MP3 (ID3 tag or MPEG frame sync). */
    fun looksLikeMp3(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        if (bytes[0] == 'I'.code.toByte() && bytes[1] == 'D'.code.toByte() && bytes[2] == '3'.code.toByte()) return true
        return (bytes[0].toInt() and 0xFF) == 0xFF && (bytes[1].toInt() and 0xE0) == 0xE0
    }

    fun durationSec(context: Context, uri: Uri): Int = runCatching {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(context, uri)
            ((r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) / 1000).toInt()
        } finally {
            r.release()
        }
    }.getOrDefault(0)

    /** Decode, centre-crop to a square (or keep ratio), downscale and re-encode as JPEG. */
    fun prepareImage(context: Context, uri: Uri, square: Boolean, maxPx: Int = 1600): Pair<ByteArray, Bitmap> {
        val raw = readBytes(context, uri)
        val src = BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: error("That image couldn't be opened.")
        val cropped = if (square) {
            val side = min(src.width, src.height)
            Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
        } else src
        val scale = min(1f, maxPx.toFloat() / maxOf(cropped.width, cropped.height))
        val out = if (scale < 1f) Bitmap.createScaledBitmap(cropped, (cropped.width * scale).toInt(), (cropped.height * scale).toInt(), true) else cropped
        val bos = ByteArrayOutputStream()
        out.compress(Bitmap.CompressFormat.JPEG, 90, bos)
        return bos.toByteArray() to out
    }

    fun formatSize(bytes: Long): String = when {
        bytes < 0 -> "Unknown size"
        bytes >= 1024 * 1024 -> "%.1f MB".format(bytes / 1024.0 / 1024.0)
        bytes >= 1024 -> "%.0f KB".format(bytes / 1024.0)
        else -> "$bytes B"
    }
}
