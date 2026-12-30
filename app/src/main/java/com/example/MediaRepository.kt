package com.example

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID

data class GalleryMedia(
    val id: String = UUID.randomUUID().toString(),
    val uri: Uri,
    val isVideo: Boolean = false,
    val isGif: Boolean = false,
    val isPdf: Boolean = false,
    val isText: Boolean = false,
    val isWord: Boolean = false,
    val isExcel: Boolean = false,
    val isSlides: Boolean = false,
    val displayName: String? = null,
    val sizeBytes: Long = 0L,
    val isSelected: Boolean = false
)

fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / kb)
        bytes < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / mb)
        else -> String.format(Locale.US, "%.2f GB", bytes / gb)
    }
}

class MediaRepository(private val context: Context) {
    private val historyDir = File(context.filesDir, "history")
    private val metaPrefs = context.getSharedPreferences("media_meta", Context.MODE_PRIVATE)

    init {
        if (!historyDir.exists()) historyDir.mkdirs()
    }

    fun getHistory(): List<GalleryMedia> {
        val files = historyDir.listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()
        return files.map { file ->
            val ext = file.extension.lowercase()
            val id = file.nameWithoutExtension
            val isVid = ext == "mp4" || ext == "webm" || ext == "mkv"
            val isG = ext == "gif"
            val isP = ext == "pdf"
            GalleryMedia(
                id = id,
                uri = Uri.fromFile(file),
                isVideo = isVid,
                isGif = isG,
                isPdf = isP,
                isText = ext in TEXT_EXTENSIONS,
                isWord = ext == "docx",
                isExcel = ext in EXCEL_EXTENSIONS,
                isSlides = ext in SLIDE_EXTENSIONS,
                displayName = metaPrefs.getString(id, null),
                sizeBytes = file.length(),
                isSelected = false
            )
        }
    }

    suspend fun saveMedia(uri: Uri): GalleryMedia? = withContext(Dispatchers.IO) {
        val type = context.contentResolver.getType(uri)
        val rawName = queryDisplayName(uri)
        val lowerName = rawName?.lowercase().orEmpty()
        val uriString = uri.toString().lowercase()
        val isPdfHint = type == "application/pdf" ||
            lowerName.endsWith(".pdf") ||
            uriString.endsWith(".pdf")

        val textExt = if (isPdfHint) null else textExtensionFor(type, rawName ?: uri.lastPathSegment)
        // 画像・動画の MIME タイプが付いているものはテキストとして扱わない
        val isText = textExt != null &&
            type?.startsWith("image/") != true &&
            type?.startsWith("video/") != true

        val isWord = !isPdfHint && !isText && isDocxFile(type, rawName ?: uri.lastPathSegment) &&
            type?.startsWith("image/") != true &&
            type?.startsWith("video/") != true

        val excelExt = if (isPdfHint || isText || isWord) {
            null
        } else {
            excelExtensionFor(type, rawName ?: uri.lastPathSegment)
        }
        val isExcel = excelExt != null &&
            type?.startsWith("image/") != true &&
            type?.startsWith("video/") != true

        val slideExt = if (isPdfHint || isText || isWord || isExcel) {
            null
        } else {
            slideExtensionFor(type, rawName ?: uri.lastPathSegment)
        }
        val isSlides = slideExt != null &&
            type?.startsWith("image/") != true &&
            type?.startsWith("video/") != true

        if (!isText && !isWord && !isExcel && !isSlides && type != null &&
            !type.startsWith("image/") &&
            !type.startsWith("video/") &&
            type != "application/pdf" &&
            type != "application/octet-stream"
        ) {
            return@withContext null
        }

        val isVideo = !isPdfHint && (
            type?.startsWith("video/") == true ||
                lowerName.endsWith(".mp4") || lowerName.endsWith(".webm") || lowerName.endsWith(".mkv") ||
                uriString.endsWith(".mp4") || uriString.endsWith(".webm") || uriString.endsWith(".mkv")
            )
        val isGif = !isPdfHint && (type == "image/gif" || lowerName.endsWith(".gif") || uriString.endsWith(".gif"))
        val tempExt = when {
            isText -> textExt!!
            isWord -> "docx"
            isExcel -> excelExt!!
            isSlides -> slideExt!!
            isPdfHint -> "pdf"
            isVideo -> "mp4"
            isGif -> "gif"
            type == "image/png" || lowerName.endsWith(".png") || uriString.endsWith(".png") -> "png"
            type == "image/webp" || lowerName.endsWith(".webp") || uriString.endsWith(".webp") -> "webp"
            type == "image/heic" || lowerName.endsWith(".heic") || uriString.endsWith(".heic") -> "heic"
            else -> "jpg"
        }

        val id = UUID.randomUUID().toString()
        var destFile = File(historyDir, "$id.$tempExt")
        try {
            val copied = context.contentResolver.openInputStream(uri)?.use { input ->
                destFile.outputStream().use { output ->
                    input.copyTo(output)
                }
                true
            } ?: false
            if (!copied || destFile.length() == 0L) {
                destFile.delete()
                return@withContext null
            }

            // Detect PDF magic header (%PDF-) when MIME type is generic octet-stream
            val isPdf = isPdfHint || (type == "application/octet-stream" && hasPdfHeader(destFile))
            if (isPdf && tempExt != "pdf") {
                val pdfFile = File(historyDir, "$id.pdf")
                if (destFile.renameTo(pdfFile)) {
                    destFile = pdfFile
                }
            }

            // 種類不明のファイルは、画像として読めなければ取り込まない
            if (!isText && !isWord && !isExcel && !isSlides && !isPdf && !isVideo && !isGif && type == "application/octet-stream") {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(destFile.path, bounds)
                if (bounds.outWidth <= 0) {
                    destFile.delete()
                    return@withContext null
                }
            }

            val cleanDisplayName = rawName?.trim()?.take(60)?.ifBlank { null }
                ?: if (isPdf) context.getString(R.string.pdf_default_name) else null
            if (cleanDisplayName != null) {
                metaPrefs.edit().putString(id, cleanDisplayName).apply()
            }

            GalleryMedia(
                id = id,
                uri = Uri.fromFile(destFile),
                isVideo = isVideo && !isPdf,
                isGif = isGif && !isPdf,
                isPdf = isPdf,
                isText = isText,
                isWord = isWord,
                isExcel = isExcel,
                isSlides = isSlides,
                displayName = cleanDisplayName,
                sizeBytes = destFile.length(),
                isSelected = true
            )
        } catch (e: Exception) {
            destFile.delete()
            e.printStackTrace()
            null
        }
    }

    suspend fun deleteMedia(ids: List<String>) = withContext(Dispatchers.IO) {
        val files = historyDir.listFiles() ?: emptyArray()
        val editor = metaPrefs.edit()
        ids.forEach { id ->
            files.filter { it.name.startsWith(id) }.forEach { it.delete() }
            editor.remove(id)
        }
        editor.apply()
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            if (uri.scheme == "file") {
                uri.lastPathSegment
            } else {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else {
                        null
                    }
                }
            }
        }.getOrNull()
    }

    private fun hasPdfHeader(file: File): Boolean {
        return runCatching {
            val header = ByteArray(5)
            val read = file.inputStream().use { it.read(header) }
            read == 5 && String(header, Charsets.US_ASCII) == "%PDF-"
        }.getOrDefault(false)
    }
}
