package com.example.ui.components

import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.TEXT_EXTENSIONS
import com.example.decodeText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile

private class DocPreview(val image: ImageBitmap? = null, val text: String = "")

private val previewCache = LruCache<String, DocPreview>(60)
private const val READ_LIMIT = 256 * 1024

/**
 * 書類の一覧用サムネイル。
 * Office 文書に埋め込みサムネイルがあればそれを、無ければ冒頭の文章を紙面風に表示する。
 * 読み取れない場合（旧形式の .xls など）は拡張子だけを表示する。
 */
@Composable
fun TextFileThumbnail(
    uri: Uri,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    badgeTopPadding: Dp = 0.dp
) {
    val key = uri.toString()
    val extension = uri.lastPathSegment?.substringAfterLast('.', "")?.lowercase().orEmpty()
    val preview by produceState(previewCache.get(key), key) {
        if (value == null) {
            value = withContext(Dispatchers.IO) {
                runCatching { loadPreview(File(requireNotNull(uri.path)), extension) }.getOrNull()
            }?.also { previewCache.put(key, it) }
        }
    }
    val badgeColor = when (extension) {
        "docx" -> Color(0xFF1E5AA8)
        "xlsx", "xlsm", "xls", "csv", "tsv" -> Color(0xFF217346)
        "pptx", "ppsx", "pptm" -> Color(0xFFC4472D)
        else -> Color(0xFF546E7A)
    }

    Box(modifier = modifier.background(Color(0xFFF5F5F5))) {
        val image = preview?.image
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = preview?.text.orEmpty(),
                color = Color(0xFF222222),
                fontSize = if (compact) 4.sp else 8.sp,
                lineHeight = if (compact) 5.sp else 11.sp,
                overflow = TextOverflow.Clip,
                modifier = Modifier.fillMaxSize().padding(if (compact) 2.dp else 6.dp)
            )
        }
        if (!compact) {
            Text(
                text = extension.uppercase(),
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    // 右上はチェックボタンが重なるため、左上に置く
                    .align(Alignment.TopStart)
                    .padding(top = badgeTopPadding)
                    .background(badgeColor)
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            )
        } else if (preview?.image == null && preview?.text.isNullOrBlank()) {
            Box(Modifier.fillMaxSize().background(badgeColor))
        }
    }
}

private fun InputStream.readLimited(): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val chunk = ByteArray(16 * 1024)
    while (out.size() < READ_LIMIT) {
        val read = read(chunk)
        if (read < 0) break
        out.write(chunk, 0, read)
    }
    return out.toByteArray()
}

private fun loadPreview(file: File, extension: String): DocPreview {
    if (extension in TEXT_EXTENSIONS) {
        val bytes = file.inputStream().use { it.readLimited() }
        val text = decodeText(bytes, truncated = file.length() > bytes.size)
        return DocPreview(text = text.take(600))
    }
    ZipFile(file).use { zip ->
        fun bytesOf(name: String): ByteArray? =
            zip.getEntry(name)?.let { entry -> zip.getInputStream(entry).use { it.readLimited() } }

        for (name in listOf("docProps/thumbnail.jpeg", "docProps/thumbnail.png")) {
            val data = bytesOf(name) ?: continue
            val bitmap = BitmapFactory.decodeByteArray(data, 0, data.size) ?: continue
            return DocPreview(image = bitmap.asImageBitmap())
        }
        val source = when (extension) {
            "docx" -> "word/document.xml"
            "pptx", "ppsx", "pptm" -> "ppt/slides/slide1.xml"
            else -> "xl/sharedStrings.xml"
        }
        val xml = bytesOf(source)?.toString(Charsets.UTF_8).orEmpty()
        return DocPreview(text = extractText(xml))
    }
}

/** Office の XML から本文の文字だけを段落ごとに取り出す。 */
private fun extractText(xml: String): String {
    val token = Regex("<(?:w:|a:)?t(?:\\s[^>]*)?>([^<]*)<|</(?:w:p|a:p|si)>")
    val out = StringBuilder()
    for (match in token.findAll(xml)) {
        val text = match.groups[1]?.value
        if (text != null) {
            out.append(text)
        } else if (out.isNotEmpty() && out.last() != '\n') {
            out.append('\n')
        }
        if (out.length > 600) break
    }
    return out.toString()
        .replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&apos;", "'")
        .replace("&amp;", "&")
}