package com.example.util

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

object MediaUtils {

    private const val MAX_IMAGE_RAW_BYTES = 280_000
    private const val MAX_AVATAR_RAW_BYTES = 110_000
    private const val MAX_FILE_RAW_BYTES = 300_000
    private const val MAX_IMAGE_DIMENSION = 960

    suspend fun compressAvatarToDataUri(context: Context, uri: Uri): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, boundsOpts)
                }
                if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) {
                    return@withContext Result.failure(IllegalArgumentException("Unable to read selected photo."))
                }
                var sampleSize = 1
                var w = boundsOpts.outWidth
                var h = boundsOpts.outHeight
                while (w / 2 >= 360 || h / 2 >= 360) {
                    w /= 2
                    h /= 2
                    sampleSize *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, decodeOpts)
                } ?: return@withContext Result.failure(IllegalArgumentException("Failed to decode avatar image."))

                val minSide = minOf(decoded.width, decoded.height)
                val xOff = ((decoded.width - minSide) / 2).coerceAtLeast(0)
                val yOff = ((decoded.height - minSide) / 2).coerceAtLeast(0)
                val cropped = Bitmap.createBitmap(decoded, xOff, yOff, minSide, minSide)
                if (cropped != decoded) decoded.recycle()

                val target = Bitmap.createScaledBitmap(cropped, 256, 256, true)
                if (target != cropped) cropped.recycle()

                var quality = 82
                var bytes = ByteArray(0)
                while (quality >= 35) {
                    val baos = ByteArrayOutputStream()
                    target.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                    bytes = baos.toByteArray()
                    if (bytes.size <= MAX_AVATAR_RAW_BYTES) break
                    quality -= 10
                }
                target.recycle()
                val dataUri = "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
                if (dataUri.length > 195_000) {
                    return@withContext Result.failure(IllegalStateException("Avatar photo too large after compression."))
                }
                Result.success(dataUri)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun compressBitmapToDataUri(
        bitmap: Bitmap,
        maxDimension: Int = MAX_IMAGE_DIMENSION,
        maxBytes: Int = MAX_IMAGE_RAW_BYTES
    ): Result<Pair<String, Long>> = withContext(Dispatchers.IO) {
        try {
            val maxSide = maxOf(bitmap.width, bitmap.height)
            val scaled = if (maxSide > maxDimension) {
                val ratio = maxDimension.toFloat() / maxSide.toFloat()
                val targetW = (bitmap.width * ratio).toInt().coerceAtLeast(1)
                val targetH = (bitmap.height * ratio).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
            } else {
                bitmap
            }
            var quality = 84
            var jpegBytes = ByteArray(0)
            while (quality >= 30) {
                val baos = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                jpegBytes = baos.toByteArray()
                if (jpegBytes.size <= maxBytes) break
                quality -= 12
            }
            if (scaled != bitmap) scaled.recycle()
            val dataUri = "data:image/jpeg;base64," + Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
            Result.success(dataUri to jpegBytes.size.toLong())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun compressImageToDataUri(context: Context, uri: Uri): Result<Pair<String, Long>> =
        withContext(Dispatchers.IO) {
            try {
                // 1. Inspect bounds without loading full bitmap into RAM
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, boundsOpts)
                }

                if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) {
                    return@withContext Result.failure(IllegalArgumentException("Unable to read image file."))
                }

                // 2. Compute subsampling factor
                var sampleSize = 1
                var w = boundsOpts.outWidth
                var h = boundsOpts.outHeight
                while (w / 2 >= MAX_IMAGE_DIMENSION || h / 2 >= MAX_IMAGE_DIMENSION) {
                    w /= 2
                    h /= 2
                    sampleSize *= 2
                }

                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, decodeOpts)
                } ?: return@withContext Result.failure(IllegalArgumentException("Failed to decode selected photo."))

                // 3. Scale down if still exceeding MAX_IMAGE_DIMENSION
                val maxSide = maxOf(decoded.width, decoded.height)
                val scaled = if (maxSide > MAX_IMAGE_DIMENSION) {
                    val ratio = MAX_IMAGE_DIMENSION.toFloat() / maxSide.toFloat()
                    val targetW = (decoded.width * ratio).toInt().coerceAtLeast(1)
                    val targetH = (decoded.height * ratio).toInt().coerceAtLeast(1)
                    Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                        if (it != decoded) decoded.recycle()
                    }
                } else {
                    decoded
                }

                // 4. Compress iteratively to fit Firestore rule cap (< 500 KB Base64)
                var quality = 82
                var jpegBytes = ByteArray(0)
                while (quality >= 25) {
                    val baos = ByteArrayOutputStream()
                    scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                    jpegBytes = baos.toByteArray()
                    if (jpegBytes.size <= MAX_IMAGE_RAW_BYTES) break
                    quality -= 12
                }

                // Final downscale fallback if high-entropy image is still > MAX_IMAGE_RAW_BYTES
                if (jpegBytes.size > MAX_IMAGE_RAW_BYTES) {
                    val tiny = Bitmap.createScaledBitmap(
                        scaled,
                        (scaled.width * 0.65f).toInt().coerceAtLeast(1),
                        (scaled.height * 0.65f).toInt().coerceAtLeast(1),
                        true
                    )
                    val baos = ByteArrayOutputStream()
                    tiny.compress(Bitmap.CompressFormat.JPEG, 55, baos)
                    jpegBytes = baos.toByteArray()
                    if (tiny != scaled) tiny.recycle()
                }
                scaled.recycle()

                if (jpegBytes.size > 360_000) {
                    return@withContext Result.failure(IllegalStateException("Image is too large even after compression."))
                }

                val dataUri = "data:image/jpeg;base64," + Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
                Result.success(dataUri to jpegBytes.size.toLong())
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun readDocumentToDataUri(context: Context, uri: Uri): Result<Triple<String, String, Long>> =
        withContext(Dispatchers.IO) {
            try {
                val fileName = queryFileName(context, uri) ?: "document_${System.currentTimeMillis()}"
                val mimeType = context.contentResolver.getType(uri) ?: "application/octet-stream"
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: return@withContext Result.failure(IllegalArgumentException("Cannot open selected file."))

                if (bytes.isEmpty()) {
                    return@withContext Result.failure(IllegalArgumentException("Selected file is empty."))
                }
                if (bytes.size > MAX_FILE_RAW_BYTES) {
                    val kb = bytes.size / 1024
                    return@withContext Result.failure(
                        IllegalArgumentException("File is ${kb}KB. Maximum supported attachment size is 290KB.")
                    )
                }

                val dataUri = "data:$mimeType;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
                Result.success(Triple(dataUri, fileName, bytes.size.toLong()))
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun saveAttachmentToDownloads(
        context: Context,
        dataUri: String,
        fileName: String,
        mediaType: String
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val base64Part = dataUri.substringAfter("base64,", missingDelimiterValue = "")
            if (base64Part.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Attachment data unavailable."))
            }
            val bytes = Base64.decode(base64Part, Base64.DEFAULT)
            val defaultMime = when (mediaType) {
                "image" -> "image/jpeg"
                "audio" -> "audio/mp4"
                else -> "application/octet-stream"
            }
            val mimeType = dataUri.substringAfter("data:", "")
                .substringBefore(";base64", defaultMime)
                .ifBlank { defaultMime }

            val defaultExt = when {
                mimeType.contains("jpeg") || mediaType == "image" -> ".jpg"
                mimeType.contains("png") -> ".png"
                mimeType.contains("pdf") -> ".pdf"
                mediaType == "audio" -> ".m4a"
                else -> ""
            }
            val cleanBase = fileName.ifBlank { "pulsechat_${System.currentTimeMillis()}" }
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val finalName = if (cleanBase.contains('.') || defaultExt.isEmpty()) cleanBase else "$cleanBase$defaultExt"

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val isImage = mediaType == "image" || mimeType.startsWith("image/")
                val collection = if (isImage) {
                    MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                } else {
                    MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                }
                val relativeDir = if (isImage) {
                    "${Environment.DIRECTORY_PICTURES}/PulseChat"
                } else {
                    "${Environment.DIRECTORY_DOWNLOADS}/PulseChat"
                }
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, finalName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relativeDir)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val itemUri = resolver.insert(collection, values)
                    ?: return@withContext Result.failure(IllegalStateException("Could not create MediaStore destination."))
                resolver.openOutputStream(itemUri)?.use { out ->
                    out.write(bytes)
                    out.flush()
                } ?: return@withContext Result.failure(IllegalStateException("Failed to write file."))
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(itemUri, values, null, null)
                Result.success(if (isImage) "Saved to Pictures/PulseChat/$finalName" else "Saved to Downloads/PulseChat/$finalName")
            } else {
                val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                    ?: File(context.filesDir, "downloads")
                dir.mkdirs()
                val outFile = File(dir, finalName)
                FileOutputStream(outFile).use { it.write(bytes) }
                Result.success("Saved: ${outFile.name}")
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun decodeBase64Bitmap(dataUri: String): Bitmap? {
        return try {
            val base64Part = dataUri.substringAfter("base64,", missingDelimiterValue = "")
            if (base64Part.isBlank()) return null
            val bytes = Base64.decode(base64Part, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        }
    }

    fun saveDataUriToCache(context: Context, dataUri: String, fileName: String): File? {
        return try {
            val base64Part = dataUri.substringAfter("base64,", missingDelimiterValue = "")
            if (base64Part.isBlank()) return null
            val bytes = Base64.decode(base64Part, Base64.DEFAULT)
            val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val outDir = File(context.cacheDir, "shared_media").apply { mkdirs() }
            val outFile = File(outDir, safeName)
            FileOutputStream(outFile).use { it.write(bytes) }
            outFile
        } catch (_: Exception) {
            null
        }
    }

    fun openCachedFile(context: Context, dataUri: String, fileName: String): Boolean {
        val file = saveDataUriToCache(context, dataUri, fileName) ?: return false
        return try {
            val mimeType = dataUri.substringAfter("data:", "").substringBefore(";base64", "application/octet-stream")
                .ifBlank { "application/octet-stream" }
            val contentUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Open $fileName"))
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun queryFileName(context: Context, uri: Uri): String? {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return cursor.getString(idx)
            }
        }
        return null
    }
}
