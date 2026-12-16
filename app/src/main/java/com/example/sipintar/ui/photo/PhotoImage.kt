package com.example.sipintar.ui.photo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/** Prepares photos for /vision/extract: upright, 1600 px on the long edge, JPEG under 4 MB. */
object PhotoImage {
    const val MAX_EDGE = 1600
    const val MAX_BYTES = 4 * 1024 * 1024

    class PhotoException(message: String) : Exception(message)

    /** Decodes a picked image without loading the full original into memory. */
    fun fromUri(context: Context, uri: Uri): ByteArray {
        val resolver = context.contentResolver
        val type = resolver.getType(uri).orEmpty()
        if (type.isNotEmpty() && !type.startsWith("image/")) throw PhotoException("Pilih file gambar, ya.")

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            ?: throw PhotoException("Foto tidak bisa dibuka.")
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw PhotoException("Format foto tidak didukung.")

        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_EDGE) sample *= 2
        val decoded = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: throw PhotoException("Foto tidak bisa dibuka.")

        val degrees = runCatching {
            resolver.openInputStream(uri)?.use { exifDegrees(ExifInterface(it)) } ?: 0
        }.getOrDefault(0)
        return encode(decoded, degrees)
    }

    /** [degrees] is CameraX's rotationDegrees for the captured frame. */
    fun fromBitmap(bitmap: Bitmap, degrees: Int): ByteArray = encode(bitmap, degrees)

    private fun exifDegrees(exif: ExifInterface): Int = when (
        exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    ) {
        ExifInterface.ORIENTATION_ROTATE_90, ExifInterface.ORIENTATION_TRANSPOSE -> 90
        ExifInterface.ORIENTATION_ROTATE_180 -> 180
        ExifInterface.ORIENTATION_ROTATE_270, ExifInterface.ORIENTATION_TRANSVERSE -> 270
        else -> 0
    }

    private fun encode(source: Bitmap, degrees: Int): ByteArray {
        val longEdge = max(source.width, source.height)
        val scale = if (longEdge > MAX_EDGE) MAX_EDGE.toFloat() / longEdge else 1f
        val matrix = Matrix().apply {
            postScale(scale, scale)
            if (degrees != 0) postRotate(degrees.toFloat())
        }
        val upright = if (scale == 1f && degrees == 0) source else Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        try {
            var quality = 85
            while (true) {
                val out = ByteArrayOutputStream()
                upright.compress(Bitmap.CompressFormat.JPEG, quality, out)
                if (out.size() <= MAX_BYTES || quality <= 40) {
                    if (out.size() > MAX_BYTES) throw PhotoException("Foto terlalu besar. Coba foto ulang lebih dekat.")
                    return out.toByteArray()
                }
                quality = (quality - 15).coerceAtLeast(40)
            }
        } finally {
            if (upright !== source) upright.recycle()
            source.recycle()
        }
    }

    /** Rounded size label for the UI, e.g. "1,8 MB". */
    fun sizeLabel(bytes: Long): String = if (bytes >= 1024 * 1024) {
        "%,.1f MB".format(java.util.Locale.forLanguageTag("id-ID"), bytes / (1024f * 1024f))
    } else {
        "${(bytes / 1024f).roundToInt().coerceAtLeast(1)} KB"
    }
}
