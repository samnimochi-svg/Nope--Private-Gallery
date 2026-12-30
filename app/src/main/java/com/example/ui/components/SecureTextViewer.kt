package com.example.ui.components

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalConfiguration
import kotlinx.coroutines.launch
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.TextDecrease
import androidx.compose.material.icons.filled.TextIncrease
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.TEXT_PREVIEW_MAX_BYTES
import com.example.decodeText
import com.example.parseDelimited
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private val PageBackground = Color(0xFF121212)
private val TextColor = Color(0xFFECECEC)
private val CodeBackground = Color(0xFF262626)
private val GridLine = Color(0xFF444444)

private sealed interface TextContent {
    data object Loading : TextContent
    data object Error : TextContent
    data class Lines(val lines: List<MarkdownLine>, val truncated: Boolean) : TextContent
    data class Table(
        val rows: List<List<String>>,
        val columnWidths: List<Int>,
        val truncated: Boolean
    ) : TextContent
}

private enum class LineKind { PLAIN, BODY, H1, H2, H3, BULLET, QUOTE, CODE, RULE }

private data class MarkdownLine(val kind: LineKind, val text: String)

/**
 * テキスト・Markdown・CSV/TSV の閲覧専用ビューア。
 * 文字の選択・コピー、リンクの起動はできない。
 */
@Composable
fun SecureTextViewer(
    uri: Uri,
    onToggleControls: () -> Unit,
    controlsVisible: Boolean,
    options: DocumentOptions,
    modifier: Modifier = Modifier,
    bottomOverlayPaddingDp: Int = 84
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val content by produceState<TextContent>(TextContent.Loading, uri) {
        value = withContext(Dispatchers.IO) { loadTextContent(context, uri) }
    }
    var fontSize by rememberSaveable { mutableIntStateOf(15) }
    val currentOnToggleControls by rememberUpdatedState(onToggleControls)
    val padding = PaddingValues(
        start = 16.dp,
        end = 16.dp,
        // ボタンを消したら余白も詰めて、画面全体を閲覧範囲にする
        top = if (controlsVisible) 120.dp else 40.dp,
        bottom = if (controlsVisible) bottomOverlayPaddingDp.dp + 32.dp else 16.dp
    )

    // 画面の高さと文字サイズから、1ページに入れる行数を決める
    val perPage = ((LocalConfiguration.current.screenHeightDp - 72) / (fontSize * 1.8f)).toInt().coerceAtLeast(8)
    val itemCount = when (val c = content) {
        is TextContent.Lines -> c.lines.size
        is TextContent.Table -> c.rows.size
        else -> 0
    }
    val pageCount = (itemCount + perPage - 1) / perPage
    val pager = rememberPagerState(pageCount = { pageCount.coerceAtLeast(1) })
    val currentPage = if (options.singlePage) pager.currentPage else listState.firstVisibleItemIndex / perPage
    // モードを切り替えても同じ場所を表示する
    var lastPage by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(options.singlePage, pageCount) {
        if (pageCount > 0) {
            if (options.singlePage) pager.scrollToPage(lastPage.coerceAtMost(pageCount - 1))
            else listState.scrollToItem(lastPage * perPage)
            snapshotFlow { if (options.singlePage) pager.currentPage else listState.firstVisibleItemIndex / perPage }
                .collect { lastPage = it }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(PageBackground)
            .pointerInput(Unit) { detectTapGestures { currentOnToggleControls() } }
            .testTag("secure_text_viewer")
    ) {
        when (val loaded = content) {
            TextContent.Loading -> CircularProgressIndicator(
                color = Color.White,
                modifier = Modifier.align(Alignment.Center)
            )

            TextContent.Error -> Text(
                text = stringResource(R.string.text_load_error),
                color = TextColor,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(32.dp)
            )

            is TextContent.Lines -> PagedRows(
                options.singlePage, listState, pager, perPage, loaded.lines.size,
                padding, Modifier.fillMaxSize(), loaded.truncated
            ) { index -> MarkdownLineView(loaded.lines[index], fontSize) }

            is TextContent.Table -> {
                // 画面が広がって表が余る場合は、列を広げて画面幅いっぱいに表示する
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val columnSum = loaded.columnWidths.sum().coerceAtLeast(1)
                val scale = maxOf(fontSize / 15f, (maxWidth.value - 32f) / columnSum)
                val totalWidth = (columnSum * scale).dp
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .horizontalScroll(rememberScrollState())
                ) {
                    PagedRows(
                        options.singlePage, listState, pager, perPage, loaded.rows.size, padding,
                        Modifier.width(totalWidth + 32.dp).fillMaxHeight(), loaded.truncated
                    ) { rowIndex ->
                            val row = loaded.rows[rowIndex]
                            Row {
                                loaded.columnWidths.forEachIndexed { column, width ->
                                    Text(
                                        text = row.getOrElse(column) { "" },
                                        color = TextColor,
                                        fontSize = fontSize.sp,
                                        fontWeight = if (rowIndex == 0) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 4,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .width((width * scale).dp)
                                            .background(if (rowIndex == 0) CodeBackground else PageBackground)
                                            .padding(horizontal = 8.dp, vertical = 6.dp)
                                    )
                                }
                            }
                            HorizontalDivider(color = GridLine, modifier = Modifier.width(totalWidth))
                        }
                }
                }
            }
        }

        DocumentControls(
            visible = controlsVisible,
            options = options,
            currentPage = currentPage,
            pageCount = pageCount,
            onJumpToPage = { target ->
                scope.launch {
                    if (options.singlePage) pager.scrollToPage(target) else listState.scrollToItem(target * perPage)
                }
            },
            bottomPaddingDp = bottomOverlayPaddingDp
        )

        if (controlsVisible) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 72.dp, end = 16.dp)
            ) {
                IconButton(
                    onClick = { fontSize = (fontSize - 2).coerceAtLeast(11) },
                    modifier = Modifier
                        .size(48.dp)
                        .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.TextDecrease,
                        contentDescription = stringResource(R.string.cd_text_smaller),
                        tint = Color.White
                    )
                }
                IconButton(
                    onClick = { fontSize = (fontSize + 2).coerceAtMost(31) },
                    modifier = Modifier
                        .size(48.dp)
                        .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.TextIncrease,
                        contentDescription = stringResource(R.string.cd_text_larger),
                        tint = Color.White
                    )
                }
            }
        }
    }
}

/** 連続表示は1本のリスト、単ページ表示は [perPage] 行ごとに上下スワイプでめくる。 */
@Composable
private fun PagedRows(
    single: Boolean,
    listState: LazyListState,
    pager: PagerState,
    perPage: Int,
    count: Int,
    padding: PaddingValues,
    modifier: Modifier,
    truncated: Boolean,
    row: @Composable (Int) -> Unit
) {
    if (single) {
        VerticalPager(state = pager, modifier = modifier) { page ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding)) {
                for (index in page * perPage until minOf(count, (page + 1) * perPage)) row(index)
                if (truncated && (page + 1) * perPage >= count) TruncatedNotice()
            }
        }
    } else {
        LazyColumn(state = listState, contentPadding = padding, modifier = modifier) {
            items(count) { row(it) }
            if (truncated) item { TruncatedNotice() }
        }
    }
}

@Composable
private fun TruncatedNotice() {
    Text(
        text = stringResource(R.string.text_truncated),
        color = Color(0xFFFFCC80),
        fontSize = 13.sp,
        modifier = Modifier.padding(top = 16.dp)
    )
}

@Composable
private fun MarkdownLineView(line: MarkdownLine, fontSize: Int) {
    if (line.kind == LineKind.RULE) {
        HorizontalDivider(color = GridLine, modifier = Modifier.padding(vertical = 8.dp))
        return
    }
    val size = when (line.kind) {
        LineKind.H1 -> fontSize * 1.6f
        LineKind.H2 -> fontSize * 1.35f
        LineKind.H3 -> fontSize * 1.15f
        else -> fontSize.toFloat()
    }
    val isHeading = line.kind == LineKind.H1 || line.kind == LineKind.H2 || line.kind == LineKind.H3
    val text = when (line.kind) {
        LineKind.CODE, LineKind.PLAIN -> AnnotatedString(line.text)
        else -> inlineMarkdown(line.text)
    }
    Text(
        text = text,
        color = if (line.kind == LineKind.QUOTE) Color(0xFFB0BEC5) else TextColor,
        fontSize = size.sp,
        lineHeight = (size * 1.5f).sp,
        fontWeight = if (isHeading) FontWeight.Bold else FontWeight.Normal,
        fontFamily = if (line.kind == LineKind.CODE) FontFamily.Monospace else FontFamily.Default,
        modifier = Modifier
            .fillMaxWidth()
            .background(if (line.kind == LineKind.CODE) CodeBackground else Color.Transparent)
            .padding(
                start = when (line.kind) {
                    LineKind.BULLET, LineKind.QUOTE -> 12.dp
                    LineKind.CODE -> 8.dp
                    else -> 0.dp
                },
                top = if (isHeading) 12.dp else 0.dp
            )
    )
}

/** **太字** と `コード` のみ装飾する。 */
private fun inlineMarkdown(source: String): AnnotatedString = buildAnnotatedString {
    var last = 0
    Regex("\\*\\*(.+?)\\*\\*|`([^`]+)`").findAll(source).forEach { match ->
        append(source.substring(last, match.range.first))
        val bold = match.groups[1]?.value
        if (bold != null) {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(bold) }
        } else {
            withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = CodeBackground)) {
                append(match.groups[2]?.value.orEmpty())
            }
        }
        last = match.range.last + 1
    }
    append(source.substring(last))
}

// 改行の無い巨大な行は描画が重くなるため分割する
private fun toPlainLines(text: String): List<MarkdownLine> =
    text.lineSequence()
        .flatMap { line -> if (line.length <= 2000) sequenceOf(line) else line.chunkedSequence(2000) }
        .map { MarkdownLine(LineKind.PLAIN, it) }
        .toList()

private fun toMarkdownLines(text: String): List<MarkdownLine> {
    var inCode = false
    val result = ArrayList<MarkdownLine>()
    text.lineSequence().forEach { raw ->
        val line = raw.trimStart()
        when {
            line.startsWith("```") -> inCode = !inCode
            inCode -> result.add(MarkdownLine(LineKind.CODE, raw))
            line.startsWith("# ") -> result.add(MarkdownLine(LineKind.H1, line.drop(2)))
            line.startsWith("## ") -> result.add(MarkdownLine(LineKind.H2, line.drop(3)))
            line.startsWith("###") -> result.add(MarkdownLine(LineKind.H3, line.trimStart('#').trim()))
            line == "---" || line == "***" -> result.add(MarkdownLine(LineKind.RULE, ""))
            line.startsWith("- ") || line.startsWith("* ") ->
                result.add(MarkdownLine(LineKind.BULLET, "• " + line.drop(2)))
            line.startsWith(">") -> result.add(MarkdownLine(LineKind.QUOTE, line.drop(1).trim()))
            line.startsWith("|") -> result.add(MarkdownLine(LineKind.CODE, line))
            else -> result.add(MarkdownLine(LineKind.BODY, raw))
        }
    }
    return result
}

private fun loadTextContent(context: Context, uri: Uri): TextContent = runCatching {
    val input = if (uri.scheme == "file") {
        File(requireNotNull(uri.path)).inputStream()
    } else {
        requireNotNull(context.contentResolver.openInputStream(uri))
    }
    var truncated = false
    val bytes = input.use { stream ->
        val buffer = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(64 * 1024)
        while (buffer.size() <= TEXT_PREVIEW_MAX_BYTES) {
            val read = stream.read(chunk)
            if (read < 0) break
            buffer.write(chunk, 0, read)
        }
        val all = buffer.toByteArray()
        truncated = all.size > TEXT_PREVIEW_MAX_BYTES
        if (truncated) all.copyOf(TEXT_PREVIEW_MAX_BYTES) else all
    }
    val text = decodeText(bytes, truncated)

    when (val ext = uri.lastPathSegment?.substringAfterLast('.', "")?.lowercase()) {
        "csv", "tsv" -> {
            val maxRows = 5000
            val rows = parseDelimited(text, if (ext == "tsv") '\t' else ',', maxRows)
            val columns = rows.maxOfOrNull { it.size } ?: 0
            // 全角文字は半角の約2倍として列幅を見積もる（先頭200行を参照）
            val widths = List(columns) { column ->
                val longest = rows.take(200).maxOfOrNull { row ->
                    row.getOrElse(column) { "" }.sumOf { c -> if (c.code < 0x80) 1L else 2L }
                } ?: 0L
                (longest.toInt() * 8 + 20).coerceIn(56, 240)
            }
            if (columns == 0) {
                TextContent.Lines(emptyList(), truncated)
            } else {
                TextContent.Table(rows, widths, truncated || rows.size >= maxRows)
            }
        }
        "md" -> TextContent.Lines(toMarkdownLines(text), truncated)
        else -> TextContent.Lines(toPlainLines(text), truncated)
    }
}.getOrDefault(TextContent.Error)