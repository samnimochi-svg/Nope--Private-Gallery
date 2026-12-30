package com.example.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.GalleryMedia
import com.example.R
import com.example.ui.components.DocumentOptions
import kotlin.math.abs
import com.example.ui.components.TextFileThumbnail
import com.example.ui.components.PdfThumbnail
import coil.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import com.example.ui.components.SecureDocxViewer
import com.example.ui.components.SecurePdfViewer
import com.example.ui.components.SecureTextViewer
import com.example.ui.components.SecureVideoPlayer
import com.example.ui.components.ZoomableSecureImage
import com.example.ui.theme.AlertRed
import com.example.ui.theme.AlertRedContainer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SecureSlideshowScreen(
    imageUris: List<GalleryMedia>,
    onUnlockRequested: () -> Unit,
    modifier: Modifier = Modifier,
    isAppPinned: Boolean = true,
    markedIds: Set<String> = emptySet(),
    onToggleMark: (String) -> Unit = {},
    pdfSinglePageMode: Boolean = false,
    onTogglePdfSinglePageMode: () -> Unit = {},
    onRequestPin: () -> Unit = {},
    onCheckPinState: () -> Unit = {}
) {
    val context = LocalContext.current
    val windowInfo = LocalWindowInfo.current
    val scope = rememberCoroutineScope()

    DisposableEffect(Unit) {
        val activity = context as? Activity
        val originalOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR
        onDispose {
            activity?.requestedOrientation = originalOrientation
        }
    }

    // Brief grace period prevents a false flash before the system pinning dialog takes focus
    var isPinCheckGraceOver by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(450L)
        isPinCheckGraceOver = true
    }

    LaunchedEffect(windowInfo.isWindowFocused) {
        while (true) {
            onCheckPinState()
            delay(600L)
        }
    }

    val showUnpinnedAlert = !isAppPinned && isPinCheckGraceOver && windowInfo.isWindowFocused

    BackHandler {
        onUnlockRequested()
    }

    val pagerState = rememberPagerState(pageCount = { imageUris.size })
    var isCurrentItemZoomed by remember { mutableStateOf(false) }
    var isPdfVerticalScrollActive by remember { mutableStateOf(false) }
    var isPdfFileSwitchLocked by remember { mutableStateOf(false) }
    var areControlsVisible by remember { mutableStateOf(true) }
    val pdfPageCounts = remember { mutableStateMapOf<String, Int>() }

    LaunchedEffect(pagerState.currentPage) {
        isCurrentItemZoomed = false
        isPdfVerticalScrollActive = false
    }

    val hasMediaSwitcher = imageUris.size >= 2
    val currentMedia = imageUris.getOrNull(pagerState.currentPage)
    val isCurrentMarked = currentMedia != null && currentMedia.id in markedIds
    val currentPdfPageCount = currentMedia?.takeIf { it.isPdf }?.let { pdfPageCounts[it.id] ?: 0 } ?: 0
    val isHorizontalLockApplicable = imageUris.size > 1 && currentMedia?.isPdf == true && currentPdfPageCount > 1
    val isHorizontalSwipeBlocked = isCurrentItemZoomed ||
        isPdfVerticalScrollActive ||
        (isHorizontalLockApplicable && isPdfFileSwitchLocked) ||
        (isPdfFileSwitchLocked && imageUris.size > 1 && currentMedia != null &&
            (currentMedia.isText || currentMedia.isWord || currentMedia.isExcel || currentMedia.isSlides))

    val bottomOverlayPaddingDp = if (hasMediaSwitcher) 118 else 40

    val mediaChipListState = rememberLazyListState()
    LaunchedEffect(pagerState.currentPage, imageUris.size) {
        if (hasMediaSwitcher && pagerState.currentPage in imageUris.indices) {
            mediaChipListState.animateScrollToItem(pagerState.currentPage)
        }
    }

    // 書類（WebView）の横スワイプは、ここでページャーを直接動かす
    var swipeStartPage by remember { mutableStateOf<Int?>(null) }
    val canSwitchDocument = imageUris.size > 1 && !isPdfFileSwitchLocked
    val flingVelocity = 400f * context.resources.displayMetrics.density
    val onSwipeDrag: (Float) -> Unit = { dx ->
        if (canSwitchDocument) {
            if (swipeStartPage == null) swipeStartPage = pagerState.currentPage
            pagerState.dispatchRawDelta(-dx)
        }
    }
    val onSwipeEnd: (Float) -> Unit = { velocity ->
        swipeStartPage?.let { start ->
            swipeStartPage = null
            val moved = pagerState.currentPage + pagerState.currentPageOffsetFraction - start
            val target = when {
                moved > 0f && velocity < -flingVelocity -> start + 1
                moved < 0f && velocity > flingVelocity -> start - 1
                moved > 0.25f -> start + 1
                moved < -0.25f -> start - 1
                else -> start
            }
            scope.launch { pagerState.animateScrollToPage(target.coerceIn(0, imageUris.lastIndex)) }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = !isHorizontalSwipeBlocked
        ) { page ->
            val media = imageUris[page]
            val documentOptions = DocumentOptions(
                singlePage = pdfSinglePageMode && !media.isExcel,
                showModeToggle = !media.isExcel,
                onToggleMode = onTogglePdfSinglePageMode,
                showLock = imageUris.size > 1,
                locked = isPdfFileSwitchLocked,
                onToggleLock = { isPdfFileSwitchLocked = !isPdfFileSwitchLocked }
            )
            when {
                media.isText -> {
                    SecureTextViewer(
                        options = documentOptions,
                        uri = media.uri,
                        controlsVisible = areControlsVisible,
                        onToggleControls = {
                            areControlsVisible = !areControlsVisible
                        },
                        bottomOverlayPaddingDp = bottomOverlayPaddingDp
                    )
                }
                media.isWord || media.isExcel || media.isSlides -> {
                    SecureDocxViewer(
                        options = documentOptions,
                        controlsVisible = areControlsVisible,
                        onSwipeDrag = onSwipeDrag,
                        onSwipeEnd = onSwipeEnd,
                        uri = media.uri,
                        bottomOverlayPaddingDp = bottomOverlayPaddingDp,
                        onToggleControls = {
                            areControlsVisible = !areControlsVisible
                        },
                        onZoomStateChanged = { zoomed ->
                            if (pagerState.currentPage == page) {
                                isCurrentItemZoomed = zoomed
                            }
                        }
                    )
                }
                media.isPdf -> {
                    SecurePdfViewer(
                        uri = media.uri,
                        isActive = pagerState.currentPage == page,
                        isSinglePageMode = pdfSinglePageMode,
                        onToggleSinglePageMode = onTogglePdfSinglePageMode,
                        controlsVisible = areControlsVisible,
                        onToggleControls = {
                            areControlsVisible = !areControlsVisible
                        },
                        showFileSwitchLockToggle = imageUris.size > 1,
                        isFileSwitchLocked = isPdfFileSwitchLocked,
                        onToggleFileSwitchLock = {
                            isPdfFileSwitchLocked = !isPdfFileSwitchLocked
                        },
                        onVerticalScrollActiveChanged = { scrolling ->
                            if (pagerState.currentPage == page) {
                                isPdfVerticalScrollActive = scrolling
                            }
                        },
                        onPageCountLoaded = { count ->
                            pdfPageCounts[media.id] = count
                        },
                        bottomOverlayPaddingDp = bottomOverlayPaddingDp,
                        onZoomStateChanged = { zoomed ->
                            if (pagerState.currentPage == page) {
                                isCurrentItemZoomed = zoomed
                            }
                        }
                    )
                }
                media.isVideo -> {
                    SecureVideoPlayer(
                        uri = media.uri,
                        isActive = pagerState.currentPage == page,
                        controlsVisible = areControlsVisible,
                        onToggleControls = {
                            areControlsVisible = !areControlsVisible
                        },
                        bottomOverlayPaddingDp = if (hasMediaSwitcher) bottomOverlayPaddingDp else 76
                    )
                }
                else -> {
                    ZoomableSecureImage(
                        uri = media.uri,
                        onZoomStateChanged = { zoomed ->
                            if (pagerState.currentPage == page) {
                                isCurrentItemZoomed = zoomed
                            }
                        },
                        onTap = {
                            areControlsVisible = !areControlsVisible
                        }
                    )
                }
            }
        }

        // Blinking red frame around the entire screen when the app is NOT pinned
        if (showUnpinnedAlert) {
            val infiniteTransition = rememberInfiniteTransition(label = "unpinned_border_pulse")
            val pulseAlpha by infiniteTransition.animateFloat(
                initialValue = 0.25f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 550, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "unpinned_border_alpha"
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(
                        width = 8.dp,
                        color = AlertRed.copy(alpha = pulseAlpha)
                    )
                    .testTag("unpinned_warning_border")
            )
        }

        // Exit unlock button
        AnimatedVisibility(
            visible = areControlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(16.dp)
        ) {
            IconButton(
                onClick = onUnlockRequested,
                modifier = Modifier
                    .size(48.dp)
                    .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                    .testTag("unlock_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.cd_exit_privacy_area),
                    tint = Color.White
                )
            }
        }

        // Warning banner when the app is not pinned (positioned below the exit button)
        AnimatedVisibility(
            visible = showUnpinnedAlert,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 76.dp, start = 16.dp, end = 16.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = AlertRedContainer.copy(alpha = 0.95f),
                tonalElevation = 8.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp)
                    .border(2.dp, AlertRed, RoundedCornerShape(16.dp))
                    .semantics { liveRegion = LiveRegionMode.Assertive }
                    .testTag("unpinned_warning_banner")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.unpinned_warning_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.unpinned_warning_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.92f),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = onRequestPin,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = AlertRedContainer
                        ),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("retry_pin_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PushPin,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.unpinned_retry_button),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Bottom controls: multi-PDF switcher chips + single PDF filename + item page indicator
        AnimatedVisibility(
            visible = areControlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 16.dp, end = 72.dp, start = 16.dp)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (hasMediaSwitcher) {
                    val defaultPdfLabel = stringResource(R.string.pdf_default_name)
                    val defaultVideoLabel = stringResource(R.string.media_default_video)
                    val defaultImageLabel = stringResource(R.string.media_default_image)
                    val defaultTextLabel = stringResource(R.string.text_default_name)
                    val defaultWordLabel = stringResource(R.string.word_default_name)
                    val defaultExcelLabel = stringResource(R.string.excel_default_name)
                    val defaultSlidesLabel = stringResource(R.string.slides_default_name)
                    val chipLabels = remember(imageUris, defaultPdfLabel, defaultVideoLabel, defaultImageLabel, defaultTextLabel, defaultWordLabel, defaultExcelLabel, defaultSlidesLabel) {
                        var imgCount = 0
                        var vidCount = 0
                        var pdfCount = 0
                        var textCount = 0
                        var wordCount = 0
                        var excelCount = 0
                        var slideCount = 0
                        imageUris.map { media ->
                            val cleanName = stripKnownExtension(media.displayName)
                            when {
                                media.isText -> {
                                    textCount += 1
                                    cleanName ?: "$defaultTextLabel $textCount"
                                }
                                media.isWord -> {
                                    wordCount += 1
                                    cleanName ?: "$defaultWordLabel $wordCount"
                                }
                                media.isExcel -> {
                                    excelCount += 1
                                    cleanName ?: "$defaultExcelLabel $excelCount"
                                }
                                media.isSlides -> {
                                    slideCount += 1
                                    cleanName ?: "$defaultSlidesLabel $slideCount"
                                }
                                media.isPdf -> {
                                    pdfCount += 1
                                    cleanName ?: "$defaultPdfLabel $pdfCount"
                                }
                                media.isVideo -> {
                                    vidCount += 1
                                    cleanName ?: "$defaultVideoLabel $vidCount"
                                }
                                else -> {
                                    imgCount += 1
                                    cleanName ?: "$defaultImageLabel $imgCount"
                                }
                            }
                        }
                    }

                    LazyRow(
                        state = mediaChipListState,
                        contentPadding = PaddingValues(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                            .testTag("media_switcher_row")
                    ) {
                        itemsIndexed(imageUris, key = { _, item -> item.id }) { pageIndex, mediaItem ->
                            val isActiveItem = pagerState.currentPage == pageIndex
                            val isItemMarked = mediaItem.id in markedIds
                            val pillBg = if (isActiveItem) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                Color.Black.copy(alpha = 0.72f)
                            }
                            val pillFg = if (isActiveItem) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                Color.White
                            }
                            val typeIcon = when {
                                mediaItem.isText || mediaItem.isWord || mediaItem.isExcel || mediaItem.isSlides -> Icons.Default.Description
                                mediaItem.isPdf -> Icons.Default.PictureAsPdf
                                mediaItem.isVideo -> Icons.Default.Videocam
                                else -> Icons.Default.Image
                            }
                            val typeCd = when {
                                mediaItem.isText -> stringResource(R.string.cd_text)
                                mediaItem.isWord -> stringResource(R.string.cd_word)
                                mediaItem.isExcel -> stringResource(R.string.cd_excel)
                                mediaItem.isSlides -> stringResource(R.string.cd_slides)
                                mediaItem.isPdf -> stringResource(R.string.cd_pdf)
                                mediaItem.isVideo -> stringResource(R.string.cd_video)
                                else -> stringResource(R.string.cd_image)
                            }
                            val chipLabel = chipLabels.getOrElse(pageIndex) { defaultImageLabel }

                            Surface(
                                color = pillBg,
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(20.dp))
                                    .border(
                                        width = 1.dp,
                                        color = if (isActiveItem) Color.Transparent else Color.White.copy(alpha = 0.25f),
                                        shape = RoundedCornerShape(20.dp)
                                    )
                                    .clickable {
                                        isCurrentItemZoomed = false
                                        isPdfVerticalScrollActive = false
                                        scope.launch {
                                            pagerState.animateScrollToPage(pageIndex)
                                        }
                                    }
                                    .semantics { selected = isActiveItem }
                                    .testTag(
                                        if (mediaItem.isPdf) "pdf_switch_chip_${mediaItem.id}"
                                        else "media_switch_chip_${mediaItem.id}"
                                    )
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .widthIn(max = 200.dp)
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                    ) {
                                        val thumb = Modifier.fillMaxSize()
                                        when {
                                            mediaItem.isText || mediaItem.isWord || mediaItem.isExcel || mediaItem.isSlides ->
                                                TextFileThumbnail(mediaItem.uri, thumb, compact = true)
                                            mediaItem.isPdf -> PdfThumbnail(uri = mediaItem.uri, modifier = thumb)
                                            else -> AsyncImage(
                                                model = mediaItem.uri,
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = thumb
                                            )
                                        }
                                        Icon(
                                            imageVector = typeIcon,
                                            contentDescription = typeCd,
                                            tint = Color.White,
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .background(Color.Black.copy(alpha = 0.6f))
                                                .size(12.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = chipLabel,
                                        color = pillFg,
                                        fontSize = 12.sp,
                                        fontWeight = if (isActiveItem) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (isItemMarked) {
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Icon(
                                            imageVector = Icons.Filled.CheckCircle,
                                            contentDescription = stringResource(R.string.cd_marked_badge),
                                            tint = if (isActiveItem) pillFg else MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else if (currentMedia != null) {
                    val singleName = stripKnownExtension(currentMedia.displayName)
                    if (singleName != null) {
                        Text(
                            text = singleName,
                            color = Color.White,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                if (imageUris.size > 1) {
                    Text(
                        text = "${pagerState.currentPage + 1} / ${imageUris.size}",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // Bottom-right checkmark-only toggle button
        AnimatedVisibility(
            visible = areControlsVisible && currentMedia != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 16.dp, bottom = 16.dp)
        ) {
            if (currentMedia != null) {
                val btnBg = if (isCurrentMarked) {
                    MaterialTheme.colorScheme.primary
                } else {
                    Color.Black.copy(alpha = 0.62f)
                }
                val btnTint = if (isCurrentMarked) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    Color.White
                }

                IconButton(
                    onClick = { onToggleMark(currentMedia.id) },
                    modifier = Modifier
                        .size(48.dp)
                        .background(btnBg, CircleShape)
                        .border(
                            width = if (isCurrentMarked) 0.dp else 1.dp,
                            color = if (isCurrentMarked) Color.Transparent else Color.White.copy(alpha = 0.35f),
                            shape = CircleShape
                        )
                        .semantics { selected = isCurrentMarked }
                        .testTag("viewer_mark_button")
                ) {
                    Icon(
                        imageVector = if (isCurrentMarked) {
                            Icons.Filled.CheckCircle
                        } else {
                            Icons.Outlined.CheckCircle
                        },
                        contentDescription = stringResource(R.string.cd_viewer_mark),
                        tint = btnTint,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }
    }
}

private val KNOWN_MEDIA_EXTENSIONS = setOf(
    "pdf", "jpg", "jpeg", "png", "webp", "heic", "heif", "gif", "bmp", "mp4", "webm", "mkv", "mov",
    "txt", "log", "md", "markdown", "csv", "tsv", "docx", "xlsx", "xlsm", "xls", "pptx", "ppsx", "pptm"
)

private fun stripKnownExtension(name: String?): String? {
    val trimmed = name?.trim()?.ifBlank { null } ?: return null
    val dotIdx = trimmed.lastIndexOf('.')
    if (dotIdx > 0 && dotIdx < trimmed.length - 1) {
        val ext = trimmed.substring(dotIdx + 1).lowercase()
        if (ext in KNOWN_MEDIA_EXTENSIONS) {
            return trimmed.substring(0, dotIdx).trim().ifBlank { null }
        }
    }
    return trimmed
}