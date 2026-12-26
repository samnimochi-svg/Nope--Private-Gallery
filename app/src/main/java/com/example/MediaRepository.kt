package com.example

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

data class GalleryMedia(
    val id: String = UUID.randomUUID().toString(),
    val uri: Uri,
    val isVideo: Boolean = false,
    val isGif: Boolean = false,
    val isSelected: Boolean = false
)

class MediaRepository(private val context: Context) {
    private val historyDir = File(context.filesDir, "history")
    
    init {
        if (!historyDir.exists()) historyDir.mkdirs()
    }
    
    fun getHistory(): List<GalleryMedia> {
        val files = historyDir.listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()
        return files.map { file ->
            val ext = file.extension.lowercase()
            val isVid = ext == "mp4" || ext == "webm" || ext == "mkv"
            val isG = ext == "gif"
            GalleryMedia(
                id = file.nameWithoutExtension,
                uri = Uri.fromFile(file),
                isVideo = isVid,
                isGif = isG,
                isSelected = false
            )
        }
    }
    
    suspend fun saveMedia(uri: Uri): GalleryMedia? = withContext(Dispatchers.IO) {
        val type = context.contentResolver.getType(uri)
        if (type != null &&
            !type.startsWith("image/") &&
            !type.startsWith("video/") &&
            type != "application/octet-stream"
        ) {
            return@withContext null
        }
        val uriString = uri.toString().lowercase()
        val isVideo = type?.startsWith("video/") == true ||
            uriString.endsWith(".mp4") || uriString.endsWith(".webm") || uriString.endsWith(".mkv")
        val isGif = type == "image/gif" || uriString.endsWith(".gif")
        val extension = when {
            isVideo -> "mp4"
            isGif -> "gif"
            type == "image/png" || uriString.endsWith(".png") -> "png"
            type == "image/webp" || uriString.endsWith(".webp") -> "webp"
            type == "image/heic" || uriString.endsWith(".heic") -> "heic"
            else -> "jpg"
        }
        val id = UUID.randomUUID().toString()
        val destFile = File(historyDir, "$id.$extension")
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
            GalleryMedia(id, Uri.fromFile(destFile), isVideo = isVideo, isGif = isGif, isSelected = true)
        } catch (e: Exception) {
            destFile.delete()
            e.printStackTrace()
            null
        }
    }

    suspend fun deleteMedia(ids: List<String>) = withContext(Dispatchers.IO) {
        val files = historyDir.listFiles() ?: emptyArray()
        ids.forEach { id ->
            files.filter { it.name.startsWith(id) }.forEach { it.delete() }
        }
    }
}
