package com.example

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

/**
 * Shares one or more private history media items (images, videos, PDFs, text and Office files) via the system share sheet
 * using temporary read-only FileProvider URIs scoped strictly to files/history/.
 * Returns true if the chooser activity was started successfully.
 */
fun launchMediaShareChooser(context: Context, items: List<GalleryMedia>): Boolean {
    if (items.isEmpty()) return false
    val authority = "${context.packageName}.fileprovider"

    val shareEntries = items.mapNotNull { media ->
        val shareUri = resolveShareUri(context, authority, media.uri) ?: return@mapNotNull null
        shareUri to mimeTypeFor(media)
    }
    if (shareEntries.isEmpty()) {
        Toast.makeText(context, R.string.share_no_app_error, Toast.LENGTH_SHORT).show()
        return false
    }

    val mimeType = computeCommonMimeType(shareEntries.map { it.second })
    val shareIntent = if (shareEntries.size == 1) {
        val (uri, singleMime) = shareEntries.first()
        Intent(Intent.ACTION_SEND).apply {
            type = singleMime
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(context.contentResolver, "media", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    } else {
        val uriList = ArrayList(shareEntries.map { it.first })
        val clip = ClipData.newUri(context.contentResolver, "media", uriList.first()).apply {
            uriList.drop(1).forEach { addItem(ClipData.Item(it)) }
        }
        Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = mimeType
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uriList)
            clipData = clip
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    val chooser = Intent.createChooser(
        shareIntent,
        context.getString(R.string.share_chooser_title)
    ).apply {
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    return runCatching {
        context.startActivity(chooser)
        true
    }.onFailure {
        Toast.makeText(context, R.string.share_no_app_error, Toast.LENGTH_SHORT).show()
    }.getOrDefault(false)
}

private fun resolveShareUri(context: Context, authority: String, uri: Uri): Uri? {
    return if (uri.scheme == "file") {
        val file = uri.path?.let { File(it) } ?: return null
        if (!file.exists()) return null
        runCatching { FileProvider.getUriForFile(context, authority, file) }.getOrNull()
    } else {
        uri
    }
}

private fun mimeTypeFor(media: GalleryMedia): String {
    val ext = media.uri.lastPathSegment?.substringAfterLast('.', "")?.lowercase().orEmpty()
    return when {
        media.isText -> when (ext) {
            "csv" -> "text/csv"
            "tsv" -> "text/tab-separated-values"
            "md" -> "text/markdown"
            else -> "text/plain"
        }
        media.isWord -> DOCX_MIME_TYPE
        media.isExcel -> when (ext) {
            "xls" -> XLS_MIME_TYPE
            "xlsm" -> XLSM_MIME_TYPE
            else -> XLSX_MIME_TYPE
        }
        media.isSlides -> when (ext) {
            "ppsx" -> PPSX_MIME_TYPE
            "pptm" -> PPTM_MIME_TYPE
            else -> PPTX_MIME_TYPE
        }
        media.isPdf || ext == "pdf" -> "application/pdf"
        media.isVideo -> when (ext) {
            "webm" -> "video/webm"
            "mkv" -> "video/x-matroska"
            else -> "video/mp4"
        }
        media.isGif || ext == "gif" -> "image/gif"
        ext == "png" -> "image/png"
        ext == "webp" -> "image/webp"
        ext == "heic" -> "image/heic"
        else -> "image/jpeg"
    }
}

private fun computeCommonMimeType(mimeTypes: List<String>): String {
    val distinct = mimeTypes.distinct()
    if (distinct.size == 1) return distinct.first()
    val groups = distinct.map { it.substringBefore('/') }.distinct()
    return if (groups.size == 1 && groups.first() in setOf("image", "video")) {
        "${groups.first()}/*"
    } else {
        "*/*"
    }
}
