package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.ViewDay
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import androidx.compose.runtime.rememberCoroutineScope
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

private const val THUMB_CACHE_MAX_KB = 8 * 1024 // 8 MB
private const val PAGE_CACHE_MAX_KB = 16 * 1024 // 16 MB
private const val MAX_PAGE_WIDTH_PX = 1600
private const val MAX_PAGE_HEIGHT_PX = 2400

private val pdfThumbnailCache = object : LruCache<String, Bitmap>(THUMB_CACHE_MAX_KB) {
    override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
}

private class SafePdfDocument(
    private val pfd: ParcelFileDescriptor,
    private val renderer: PdfRenderer
) {
    private val mutex = Mutex()
    private var isClosed = false
    val pageCount: Int = renderer.pageCount

    val pageAspectRatios: List<Float> = runCatching {
        List(pageCount) { index ->
            renderer.openPage(index).use { page ->
                if (page.height > 0) page.width.toFloat() / page.height.toFloat() else 0.707f
            }
        }
    }.getOrDefault(List(pageCount) { 0.707f })

    suspend fun renderPage(index: Int, maxLongEdgePx: Int): Bitmap? = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (isClosed || index !in 0 until pageCount) return@withLock null
            runCatching {
                renderer.openPage(index).use { page ->
                    val rawW = page.width.coerceAtLeast(1)
                    val rawH = page.height.coerceAtLeast(1)
                    val clampedMax = maxLongEdgePx.coerceIn(600, MAX_PAGE_HEIGHT_PX)
                    val maxW = MAX_PAGE_WIDTH_PX.coerceAtMost(clampedMax)
                    val maxH = clampedMax
                    val fitScale = minOf(maxW.toFloat() / rawW, maxH.toFloat() / rawH)
                    val outW = (rawW * fitScale).roundToInt().coerceAtLeast(1)
                    val outH = (rawH * fitScale).roundToInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bitmap)
                    canvas.drawColor(AndroidColor.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            }.getOrNull()
        }
    }

    suspend fun closeSafely() = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!isClosed) {
                isClosed = true
                runCatching { renderer.close() }
                runCatching { pfd.close() }
            }
        }
    }
}

private suspend fun openPdfDocument(
    uri: Uri,
    fileResolver: (Uri) -> ParcelFileDescriptor?
): SafePdfDocument? = withContext(Dispatchers.IO) {
    val pfd = runCatching { fileResolver(uri) }.getOrNull() ?: return@withContext null
    runCatching {
        val renderer = PdfRenderer(pfd)
        SafePdfDocument(pfd, renderer)
    }.onFailure {
        runCatching { pfd.close() }
    }.getOrNull()
}

private fun openReadOnlyPfd(context: android.content.Context, uri: Uri): ParcelFileDescriptor? {
    return if (uri.scheme == "file") {
        val file = uri.path?.let { File(it) } ?: return null
        if (!file.exists()) return null
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    } else {
        context.contentResolver.openFileDescriptor(uri, "r")
    }
}

@Composable
fun PdfThumbnail(
    uri: Uri,
    modifier: Modifier = Modifier,
    maxWidthPx: Int = 360
) {
    val context = LocalContext.current
    val cacheKey = remember(uri, maxWidthPx) { "${uri}_$maxWidthPx" }
    var bitmap by remember(cacheKey) { mutableStateOf(pdfThumbnailCache.get(cacheKey)) }
    var failed by remember(cacheKey) { mutableStateOf(false) }

    LaunchedEffect(cacheKey) {
        if (bitmap != null) return@LaunchedEffect
        val rendered = withContext(Dispatchers.IO) {
            val pfd = runCatching { openReadOnlyPfd(context, uri) }.getOrNull() ?: return@withContext null
            runCatching {
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount <= 0) return@use null
                    renderer.openPage(0).use { page ->
                        val rawW = page.width.coerceAtLeast(1)
                        val rawH = page.height.coerceAtLeast(1)
                        val outW = maxWidthPx.coerceIn(180, 600)
                        val outH = (rawH.toFloat() * outW / rawW).roundToInt().coerceIn(180, 900)
                        val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                        Canvas(bmp).drawColor(AndroidColor.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp
                    }
                }
            }.also {
                runCatching { pfd.close() }
            }.getOrNull()
        }
        if (rendered != null) {
            pdfThumbnailCache.put(cacheKey, rendered)
            bitmap = rendered
        } else {
            failed = true
        }
    }

    val currentBitmap = bitmap
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        if (currentBitmap != null) {
            Image(
                bitmap = currentBitmap.asImageBitmap(),
                contentDescription = stringResource(R.string.cd_pdf),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Default.PictureAsPdf,
                contentDescription = stringResource(R.string.cd_pdf),
                tint = if (failed) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                },
                modifier = Modifier.size(36.dp)
            )
        }
    }
}

@Composable
fun SecurePdfViewer(
    uri: Uri,
    isActive: Boolean,
    onZoomStateChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    isSinglePageMode: Boolean = false,
    onToggleSinglePageMode: () -> Unit = {},
    controlsVisible: Boolean = true,
    onToggleControls: () -> Unit = {},
    showFileSwitchLockToggle: Boolean = false,
    isFileSwitchLocked: Boolean = false,
    onToggleFileSwitchLock: () -> Unit = {},
    onVerticalScrollActiveChanged: (Boolean) -> Unit = {},
    onPageCountLoaded: (Int) -> Unit = {},
    bottomOverlayPaddingDp: Int = 84
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    var document by remember(uri) { mutableStateOf<SafePdfDocument?>(null) }
    var isLoading by remember(uri) { mutableStateOf(true) }
    var loadError by remember(uri) { mutableStateOf(false) }

    val pageCache = remember(uri) {
        object : LruCache<Int, Bitmap>(PAGE_CACHE_MAX_KB) {
            override fun sizeOf(key: Int, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
        }
    }

    LaunchedEffect(uri) {
        isLoading = true
        loadError = false
        val opened = openPdfDocument(uri) { target -> openReadOnlyPfd(context, target) }
        if (opened == null || opened.pageCount <= 0) {
            opened?.closeSafely()
            loadError = true
            isLoading = false
            onPageCountLoaded(0)
        } else {
            document = opened
            isLoading = false
            onPageCountLoaded(opened.pageCount)
        }
    }

    DisposableEffect(uri, document) {
        val activeDoc = document
        onDispose {
            pageCache.evictAll()
            if (activeDoc != null) {
                CoroutineScope(Dispatchers.IO).launch {
                    activeDoc.closeSafely()
                }
            }
        }
    }

    var scale by remember(uri, isSinglePageMode) { mutableFloatStateOf(1f) }
    var offset by remember(uri, isSinglePageMode) { mutableStateOf(Offset.Zero) }
    var parentSize by remember { mutableStateOf(Size.Zero) }
    var singlePageIndex by remember(uri) { mutableIntStateOf(0) }
    var showScrubberBar by remember(uri) { mutableStateOf(false) }
    var isScrubberDragging by remember(uri) { mutableStateOf(false) }
    var verticalDragSignal by remember(uri) { mutableIntStateOf(0) }

    val listState = rememberLazyListState()
    val loadedPageCount = document?.pageCount?.coerceAtLeast(1) ?: 1
    val verticalPagerState = rememberPagerState(
        initialPage = singlePageIndex.coerceIn(0, loadedPageCount - 1),
        pageCount = { loadedPageCount }
    )

    val continuousPageIndex by remember {
        derivedStateOf { listState.firstVisibleItemIndex }
    }
    val displayedPageIndex = if (isSinglePageMode) verticalPagerState.currentPage else continuousPageIndex

    // Keep singlePageIndex synced when swiping vertically
    LaunchedEffect(verticalPagerState.currentPage, isSinglePageMode) {
        if (isSinglePageMode) {
            if (singlePageIndex != verticalPagerState.currentPage) {
                scale = 1f
                offset = Offset.Zero
                onZoomStateChanged(false)
            }
            singlePageIndex = verticalPagerState.currentPage
        }
    }

    // Report vertical scroll/scrubbing activity to guard parent HorizontalPager against diagonal swipes
    val isCurrentlyScrollingVertically = isScrubberDragging ||
        (if (isSinglePageMode) verticalPagerState.isScrollInProgress else listState.isScrollInProgress)

    LaunchedEffect(isActive, isCurrentlyScrollingVertically, verticalDragSignal) {
        if (!isActive) {
            onVerticalScrollActiveChanged(false)
        } else if (isCurrentlyScrollingVertically || verticalDragSignal > 0) {
            onVerticalScrollActiveChanged(true)
            if (!isCurrentlyScrollingVertically) {
                delay(320L)
                verticalDragSignal = 0
                onVerticalScrollActiveChanged(false)
            }
        } else {
            delay(280L)
            onVerticalScrollActiveChanged(false)
        }
    }

    val verticalPriorityNestedScroll = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && abs(available.y) > abs(available.x) * 0.7f && abs(available.y) > 2f) {
                    verticalDragSignal += 1
                    onVerticalScrollActiveChanged(true)
                }
                return Offset.Zero
            }
        }
    }

    LaunchedEffect(isActive) {
        if (!isActive) {
            scale = 1f
            offset = Offset.Zero
            showScrubberBar = false
            isScrubberDragging = false
            onZoomStateChanged(false)
            onVerticalScrollActiveChanged(false)
        }
    }

    // Sync page index seamlessly when switching between single-page and continuous modes
    LaunchedEffect(isSinglePageMode, document) {
        val doc = document ?: return@LaunchedEffect
        val maxIdx = (doc.pageCount - 1).coerceAtLeast(0)
        if (isSinglePageMode) {
            val target = continuousPageIndex.coerceIn(0, maxIdx)
            singlePageIndex = target
            if (verticalPagerState.currentPage != target) {
                verticalPagerState.scrollToPage(target)
            }
        } else {
            val target = singlePageIndex.coerceIn(0, maxIdx)
            if (target > 0) {
                listState.scrollToItem(target)
            }
        }
        onZoomStateChanged(false)
    }

    val minScale = 1f

    val resetZoom: () -> Unit = {
        scale = 1f
        offset = Offset.Zero
        onZoomStateChanged(false)
    }

    val jumpToPage: (Int) -> Unit = { target ->
        val doc = document
        if (doc != null && doc.pageCount > 0) {
            val safeTarget = target.coerceIn(0, doc.pageCount - 1)
            resetZoom()
            singlePageIndex = safeTarget
            scope.launch {
                if (isSinglePageMode) {
                    verticalPagerState.scrollToPage(safeTarget)
                } else {
                    listState.scrollToItem(safeTarget)
                }
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF1A1A1A))
            .nestedScroll(verticalPriorityNestedScroll)
            .onSizeChanged { intSize ->
                parentSize = Size(intSize.width.toFloat(), intSize.height.toFloat())
            }
            .pointerInput(uri) {
                detectTapGestures(
                    onTap = { onToggleControls() },
                    onDoubleTap = { tapOffset ->
                        if (abs(scale - 1f) > 0.05f) {
                            resetZoom()
                        } else {
                            val newScale = 2.5f
                            val center = Offset(parentSize.width / 2f, parentSize.height / 2f)
                            val delta = center - tapOffset
                            val maxX = (parentSize.width * (newScale - 1f)) / 2f
                            val maxY = (parentSize.height * (newScale - 1f)) / 2f
                            scale = newScale
                            offset = Offset(
                                x = (delta.x * (newScale - 1f)).coerceIn(-maxX, maxX),
                                y = (delta.y * (newScale - 1f)).coerceIn(-maxY, maxY)
                            )
                            onZoomStateChanged(true)
                        }
                    }
                )
            }
            .pointerInput(uri, isSinglePageMode) {
                awaitEachGesture {
                    var zoom = 1f
                    var pastTouchSlop = scale > 1.01f
                    val touchSlop = viewConfiguration.touchSlop

                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val canceled = event.changes.any { it.isConsumed }
                        if (!canceled) {
                            val isMultiTouch = event.changes.size > 1
                            if (!isMultiTouch && scale <= 1.01f) {
                                // Let LazyColumn (vertical) and HorizontalPager (horizontal) handle single-finger drags
                                continue
                            }

                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()

                            if (!pastTouchSlop) {
                                zoom *= zoomChange
                                val centroidSize = event.calculateCentroidSize(useCurrent = false)
                                val zoomMotion = abs(1f - zoom) * centroidSize
                                if (zoomMotion > touchSlop || isMultiTouch) {
                                    pastTouchSlop = true
                                }
                            }

                            if (pastTouchSlop && (isMultiTouch || scale > 1.01f)) {
                                val newScale = (scale * zoomChange).coerceIn(minScale, 4f)
                                onZoomStateChanged(newScale > 1.01f)
                                if (newScale <= 1.01f) {
                                    scale = newScale
                                    offset = Offset.Zero
                                } else {
                                    val effectiveZoom = newScale / scale
                                    val center = Offset(parentSize.width / 2f, parentSize.height / 2f)
                                    val rawCentroid = event.calculateCentroid(useCurrent = false).let {
                                        if (it.isSpecified) it else event.calculateCentroid(useCurrent = true)
                                    }
                                    val focus = if (rawCentroid.isSpecified && rawCentroid.x.isFinite() && rawCentroid.y.isFinite()) {
                                        rawCentroid
                                    } else {
                                        center
                                    }
                                    val newOffsetX = offset.x + panChange.x + (1f - effectiveZoom) * (focus.x - center.x - offset.x)
                                    val newOffsetY = offset.y + panChange.y + (1f - effectiveZoom) * (focus.y - center.y - offset.y)
                                    val maxX = (parentSize.width * (newScale - 1f)) / 2f
                                    val maxY = (parentSize.height * (newScale - 1f)) / 2f
                                    scale = newScale
                                    offset = Offset(
                                        x = newOffsetX.coerceIn(-maxX, maxX),
                                        y = newOffsetY.coerceIn(-maxY, maxY)
                                    )
                                }

                                event.changes.forEach { change ->
                                    if (change.positionChanged()) {
                                        change.consume()
                                    }
                                }
                            }
                        }
                    } while (!canceled && event.changes.any { it.pressed })
                }
            }
            .testTag("secure_pdf_viewer"),
        contentAlignment = Alignment.Center
    ) {
        val targetRenderWidthPx = remember(maxWidth, maxHeight, density) {
            val longerDp = maxOf(maxWidth, maxHeight)
            with(density) { longerDp.roundToPx() }.coerceIn(900, MAX_PAGE_HEIGHT_PX)
        }

        // Automatically re-fit single-page (and reset stale zoom/pan) on screen rotation or foldable resize
        LaunchedEffect(maxWidth, maxHeight, isSinglePageMode) {
            scale = 1f
            offset = Offset.Zero
            onZoomStateChanged(false)
        }

        when {
            isLoading -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Color.White)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.pdf_loading),
                        color = Color.White.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            loadError || document == null -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.pdf_load_error),
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )
                }
            }
            else -> {
                val doc = document!!
                if (isSinglePageMode) {
                    // Single-page vertical-swipe mode: fits each page's long edge cleanly inside 1 screen
                    // across portrait, landscape, and foldable window sizes.
                    val isLandscapeOrCompactHeight = maxWidth > maxHeight || maxHeight < 520.dp
                    val topPad = if (isLandscapeOrCompactHeight) 4.dp else 56.dp
                    val bottomPad = if (isLandscapeOrCompactHeight) 4.dp else (bottomOverlayPaddingDp - 24).coerceAtLeast(48).dp

                    VerticalPager(
                        state = verticalPagerState,
                        userScrollEnabled = scale <= 1.01f && !isScrubberDragging,
                        beyondViewportPageCount = 1,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("pdf_single_vertical_pager")
                    ) { pageIndex ->
                        val safeIndex = pageIndex.coerceIn(0, (doc.pageCount - 1).coerceAtLeast(0))
                        val pageAspect = doc.pageAspectRatios.getOrElse(safeIndex) { 0.707f }.coerceIn(0.25f, 4.0f)

                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxSize()
                                .displayCutoutPadding()
                                .statusBarsPadding()
                                .navigationBarsPadding()
                                .padding(
                                    start = 4.dp,
                                    end = 4.dp,
                                    top = topPad,
                                    bottom = bottomPad
                                )
                                .graphicsLayer(
                                    scaleX = if (verticalPagerState.currentPage == pageIndex) scale else 1f,
                                    scaleY = if (verticalPagerState.currentPage == pageIndex) scale else 1f,
                                    translationX = if (verticalPagerState.currentPage == pageIndex) offset.x else 0f,
                                    translationY = if (verticalPagerState.currentPage == pageIndex) offset.y else 0f
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            val availW = maxWidth
                            val availH = maxHeight
                            val containerAspect = if (availH.value > 0f) availW / availH else 1f
                            val fitW = if (pageAspect >= containerAspect) availW else availH * pageAspect
                            val fitH = if (pageAspect >= containerAspect) availW / pageAspect else availH

                            PdfSinglePageFitView(
                                document = doc,
                                pageIndex = safeIndex,
                                targetWidthPx = targetRenderWidthPx,
                                cache = pageCache,
                                modifier = Modifier.size(width = fitW, height = fitH)
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        userScrollEnabled = scale <= 1.01f && !isScrubberDragging,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(
                            start = 8.dp,
                            end = 8.dp,
                            top = 72.dp,
                            bottom = bottomOverlayPaddingDp.dp
                        ),
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offset.x,
                                translationY = offset.y
                            )
                    ) {
                        items(count = doc.pageCount, key = { it }) { pageIndex ->
                            val aspect = doc.pageAspectRatios.getOrElse(pageIndex) { 0.707f }.coerceIn(0.35f, 3.0f)
                            PdfPageCard(
                                document = doc,
                                pageIndex = pageIndex,
                                aspectRatio = aspect,
                                targetWidthPx = targetRenderWidthPx,
                                cache = pageCache
                            )
                        }
                    }
                }

                // Right-edge fast-scroll handle for long PDFs (stays clear of top buttons and bottom-right check mark)
                AnimatedVisibility(
                    visible = controlsVisible && doc.pageCount >= 4,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(
                            top = if (maxWidth > maxHeight || maxHeight < 520.dp) 68.dp else 76.dp,
                            bottom = if (maxWidth > maxHeight || maxHeight < 520.dp) 72.dp else (bottomOverlayPaddingDp + 72).dp,
                            end = 2.dp
                        )
                ) {
                    PdfFastScrollEdgeHandle(
                        currentPage = displayedPageIndex,
                        pageCount = doc.pageCount,
                        onJumpToPage = jumpToPage,
                        onDraggingChanged = { dragging ->
                            isScrubberDragging = dragging
                            if (dragging) onVerticalScrollActiveChanged(true)
                        }
                    )
                }

                // Top-right controls: horizontal file-switch lock toggle + single/continuous mode toggle
                AnimatedVisibility(
                    visible = controlsVisible,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(top = 16.dp, end = 16.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (showFileSwitchLockToggle && doc.pageCount > 1) {
                            val lockBg = if (isFileSwitchLocked) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.92f)
                            } else {
                                Color.Black.copy(alpha = 0.68f)
                            }
                            val lockFg = if (isFileSwitchLocked) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                Color.White
                            }
                            Surface(
                                color = lockBg,
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(24.dp))
                                    .clickable { onToggleFileSwitchLock() }
                                    .testTag("pdf_file_switch_lock_toggle")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isFileSwitchLocked) {
                                            Icons.Default.Lock
                                        } else {
                                            Icons.Default.LockOpen
                                        },
                                        contentDescription = stringResource(R.string.cd_pdf_lock_switch),
                                        tint = lockFg,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = stringResource(
                                            if (isFileSwitchLocked) R.string.pdf_lock_switch_on else R.string.pdf_lock_switch_off
                                        ),
                                        color = lockFg,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        Surface(
                            color = Color.Black.copy(alpha = 0.68f),
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .clickable { onToggleSinglePageMode() }
                                .testTag("pdf_view_mode_toggle")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(
                                    imageVector = if (isSinglePageMode) {
                                        Icons.Default.ViewAgenda
                                    } else {
                                        Icons.Default.ViewDay
                                    },
                                    contentDescription = stringResource(R.string.cd_pdf_toggle_mode),
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = stringResource(
                                        if (isSinglePageMode) R.string.pdf_mode_single else R.string.pdf_mode_continuous
                                    ),
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // Floating page jump scrubber bar (opened by tapping P.x / N badge)
                AnimatedVisibility(
                    visible = controlsVisible && showScrubberBar && doc.pageCount > 1,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(
                            start = 16.dp,
                            end = 72.dp,
                            bottom = (bottomOverlayPaddingDp + 56).dp
                        )
                ) {
                    PdfPageScrubberBar(
                        currentPage = displayedPageIndex,
                        pageCount = doc.pageCount,
                        onJumpToPage = jumpToPage,
                        onClose = { showScrubberBar = false }
                    )
                }

                // Bottom-left tappable page indicator (opens page jump bar) + reset zoom button
                AnimatedVisibility(
                    visible = controlsVisible,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .navigationBarsPadding()
                        .padding(start = 12.dp, bottom = bottomOverlayPaddingDp.dp, end = 72.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            color = Color.Black.copy(alpha = 0.68f),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .then(
                                    if (doc.pageCount > 1) {
                                        Modifier
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(16.dp))
                                            .clickable { showScrubberBar = !showScrubberBar }
                                    } else {
                                        Modifier
                                    }
                                )
                                .testTag("pdf_page_indicator_button")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PictureAsPdf,
                                    contentDescription = if (doc.pageCount > 1) stringResource(R.string.cd_pdf_open_scrubber) else null,
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(
                                        R.string.pdf_page_indicator,
                                        (displayedPageIndex + 1).coerceIn(1, doc.pageCount),
                                        doc.pageCount
                                    ),
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.testTag("pdf_page_indicator")
                                )
                                if (doc.pageCount > 1) {
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(
                                        imageVector = Icons.Default.UnfoldMore,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.8f),
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }

                        if (abs(scale - 1f) > 0.05f) {
                            IconButton(
                                onClick = resetZoom,
                                modifier = Modifier
                                    .size(48.dp)
                                    .background(Color.Black.copy(alpha = 0.68f), CircleShape)
                                    .testTag("pdf_reset_zoom_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ZoomOutMap,
                                    contentDescription = stringResource(R.string.cd_pdf_reset_zoom),
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfPageCard(
    document: SafePdfDocument,
    pageIndex: Int,
    aspectRatio: Float,
    targetWidthPx: Int,
    cache: LruCache<Int, Bitmap>
) {
    var pageBitmap by remember(document, pageIndex) { mutableStateOf(cache.get(pageIndex)) }

    LaunchedEffect(document, pageIndex, targetWidthPx) {
        if (pageBitmap != null) return@LaunchedEffect
        val cached = cache.get(pageIndex)
        if (cached != null) {
            pageBitmap = cached
            return@LaunchedEffect
        }
        val rendered = document.renderPage(pageIndex, targetWidthPx)
        if (rendered != null) {
            cache.put(pageIndex, rendered)
            pageBitmap = rendered
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio)
            .background(Color.White, RoundedCornerShape(4.dp)),
        contentAlignment = Alignment.Center
    ) {
        val bmp = pageBitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "${stringResource(R.string.cd_pdf)} ${pageIndex + 1}",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            CircularProgressIndicator(
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

@Composable
private fun PdfSinglePageFitView(
    document: SafePdfDocument,
    pageIndex: Int,
    targetWidthPx: Int,
    cache: LruCache<Int, Bitmap>,
    modifier: Modifier = Modifier
) {
    var pageBitmap by remember(document, pageIndex) { mutableStateOf(cache.get(pageIndex)) }

    LaunchedEffect(document, pageIndex, targetWidthPx) {
        if (pageBitmap != null) return@LaunchedEffect
        val cached = cache.get(pageIndex)
        if (cached != null) {
            pageBitmap = cached
            return@LaunchedEffect
        }
        val rendered = document.renderPage(pageIndex, targetWidthPx)
        if (rendered != null) {
            cache.put(pageIndex, rendered)
            pageBitmap = rendered
        }
    }

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        val bmp = pageBitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "${stringResource(R.string.cd_pdf)} ${pageIndex + 1}",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("pdf_single_page_image")
            )
        } else {
            CircularProgressIndicator(
                strokeWidth = 2.dp,
                color = Color.White,
                modifier = Modifier.size(32.dp)
            )
        }
    }
}
