package com.example

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Locale

/** テキスト系ファイルの判定・文字コード判定・CSV解析（Android非依存）。 */

val TEXT_EXTENSIONS = setOf("txt", "log", "md", "markdown", "csv", "tsv")

/** 画面に読み込む最大サイズ。これを超える分は表示しない。 */
const val TEXT_PREVIEW_MAX_BYTES = 2 * 1024 * 1024

/**
 * テキスト系ファイルなら保存用の拡張子を、それ以外なら null を返す。
 * ファイル名の拡張子を優先し、無い場合だけ MIME タイプで判定する。
 */
fun textExtensionFor(mimeType: String?, fileName: String?): String? {
    val ext = fileName?.substringAfterLast('.', "")?.lowercase(Locale.US).orEmpty()
    if (ext in TEXT_EXTENSIONS) return if (ext == "markdown") "md" else ext
    // 画像・動画・PDFの拡張子を持つものはテキスト扱いにしない
    if (ext in setOf("pdf", "jpg", "jpeg", "png", "gif", "webp", "heic", "mp4", "webm", "mkv")) return null
    return when (mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.US)) {
        "text/plain" -> "txt"
        "text/csv", "text/comma-separated-values" -> "csv"
        "text/tab-separated-values" -> "tsv"
        "text/markdown", "text/x-markdown" -> "md"
        else -> null
    }
}

/**
 * BOM → UTF-8 → 端末言語の従来文字コード（日本語は Shift_JIS、韓国語は CP949）の順に判定する。
 * [truncated] が true の場合、末尾で途切れた文字は捨てる。
 */
fun decodeText(bytes: ByteArray, truncated: Boolean = false, language: String = Locale.getDefault().language): String {
    fun has(vararg bom: Int) = bytes.size >= bom.size && bom.indices.all { bytes[it] == bom[it].toByte() }

    if (has(0xEF, 0xBB, 0xBF)) return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
    if (has(0xFF, 0xFE)) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
    if (has(0xFE, 0xFF)) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)

    // 途中で切った場合は、UTF-8 の文字境界まで最大3バイト戻す
    for (cut in 0..(if (truncated) 3 else 0)) {
        if (cut > bytes.size) break
        strictUtf8(bytes, bytes.size - cut)?.let { return it }
    }

    val legacy = if (language == "ko") "x-windows-949" else "windows-31j"
    val charset = runCatching { Charset.forName(legacy) }.getOrDefault(Charsets.UTF_8)
    return String(bytes, charset)
}

private fun strictUtf8(bytes: ByteArray, length: Int): String? = try {
    Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(bytes, 0, length))
        .toString()
} catch (e: CharacterCodingException) {
    null
}

/**
 * CSV/TSV を行と列に分解する。CSV は引用符（"a,b"、"" 、引用符内の改行）に対応。
 */
fun parseDelimited(
    text: String,
    delimiter: Char,
    maxRows: Int = 5000,
    maxColumns: Int = 50
): List<List<String>> {
    val rows = ArrayList<List<String>>()
    var row = ArrayList<String>()
    val cell = StringBuilder()
    var quoted = false
    val useQuotes = delimiter == ','
    var i = 0

    fun endCell() {
        if (row.size < maxColumns) row.add(cell.toString())
        cell.setLength(0)
    }

    fun endRow() {
        endCell()
        rows.add(row)
        row = ArrayList()
    }

    while (i < text.length && rows.size < maxRows) {
        val c = text[i]
        if (quoted) {
            if (c == '"') {
                if (i + 1 < text.length && text[i + 1] == '"') {
                    cell.append('"')
                    i++
                } else {
                    quoted = false
                }
            } else {
                cell.append(c)
            }
        } else {
            when {
                useQuotes && c == '"' && cell.isEmpty() -> quoted = true
                c == delimiter -> endCell()
                c == '\n' -> endRow()
                c == '\r' -> {
                    if (i + 1 < text.length && text[i + 1] == '\n') i++
                    endRow()
                }
                else -> cell.append(c)
            }
        }
        i++
    }
    if (rows.size < maxRows && (cell.isNotEmpty() || row.isNotEmpty())) endRow()
    return rows
}

const val DOCX_MIME_TYPE =
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document"

/** Word（.docx）かどうか。旧形式の .doc は対象外。 */
fun isDocxFile(mimeType: String?, fileName: String?): Boolean =
    mimeType == DOCX_MIME_TYPE || fileName?.lowercase(Locale.US)?.endsWith(".docx") == true

const val XLSX_MIME_TYPE =
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
const val XLS_MIME_TYPE = "application/vnd.ms-excel"
const val XLSM_MIME_TYPE = "application/vnd.ms-excel.sheet.macroEnabled.12"

val EXCEL_EXTENSIONS = setOf("xlsx", "xlsm", "xls")

/**
 * Excel ファイルなら保存用の拡張子を、それ以外なら null を返す。
 * CSV が Excel の MIME タイプで届くことがあるため、拡張子を優先する。
 */
fun excelExtensionFor(mimeType: String?, fileName: String?): String? {
    val ext = fileName?.substringAfterLast('.', "")?.lowercase(Locale.US).orEmpty()
    if (ext in EXCEL_EXTENSIONS) return ext
    if (ext in TEXT_EXTENSIONS) return null
    return when (mimeType) {
        XLSX_MIME_TYPE -> "xlsx"
        XLSM_MIME_TYPE -> "xlsm"
        XLS_MIME_TYPE -> "xls"
        else -> null
    }
}

const val PPTX_MIME_TYPE =
    "application/vnd.openxmlformats-officedocument.presentationml.presentation"
const val PPSX_MIME_TYPE =
    "application/vnd.openxmlformats-officedocument.presentationml.slideshow"
const val PPTM_MIME_TYPE = "application/vnd.ms-powerpoint.presentation.macroEnabled.12"

val SLIDE_EXTENSIONS = setOf("pptx", "ppsx", "pptm")

/** PowerPoint ファイルなら保存用の拡張子を、それ以外なら null を返す。旧形式の .ppt は対象外。 */
fun slideExtensionFor(mimeType: String?, fileName: String?): String? {
    val ext = fileName?.substringAfterLast('.', "")?.lowercase(Locale.US).orEmpty()
    if (ext in SLIDE_EXTENSIONS) return ext
    return when (mimeType) {
        PPTX_MIME_TYPE -> "pptx"
        PPSX_MIME_TYPE -> "ppsx"
        PPTM_MIME_TYPE -> "pptm"
        else -> null
    }
}
