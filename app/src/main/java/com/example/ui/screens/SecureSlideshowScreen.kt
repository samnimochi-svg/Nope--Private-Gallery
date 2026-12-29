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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PushPin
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
import com.example.ui.components.SecurePdfViewer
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

    LaunchedEffect(pagerState.currentPage) {
        isCurrentItemZoomed = false
    }

    val pdfEntries = remember(imageUris) {
        imageUris.mapIndexedNotNull { index, item ->
            if (item.isPdf) index to item else null
        }
    }
    val hasMultiplePdfs = pdfEntries.size >= 2
    val currentMedia = imageUris.getOrNull(pagerState.currentPage)
    val isCurrentMarked = currentMedia != null && currentMedia.id in markedIds
    val bottomOverlayPaddingDp = when {
        hasMultiplePdfs && imageUris.size > 1 -> 124
        hasMultiplePdfs -> 92
        imageUris.size > 1 -> 84
        else -> 40
    }

    val pdfChipListState = rememberLazyListState()
    LaunchedEffect(pagerState.currentPage, pdfEntries) {
        val activePdfIdx = pdfEntries.indexOfFirst { it.first == pagerState.currentPage }
        if (activePdfIdx >= 0) {
            pdfChipListState.animateScrollToItem(activePdfIdx)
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
            userScrollEnabled = !isCurrentItemZoomed
        ) { page ->
            val media = imageUris[page]
            when {
                media.isPdf -> {
                    SecurePdfViewer(
                        uri = media.uri,
                        isActive = pagerState.currentPage == page,
                        isSinglePageMode = pdfSinglePageMode,
                        onToggleSinglePageMode = onTogglePdfSinglePageMode,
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
                        isActive = pagerState.currentPage == page
                    )
                }
                else -> {
                    ZoomableSecureImage(
                        uri = media.uri,
                        onZoomStateChanged = { zoomed ->
                            if (pagerState.currentPage == page) {
                                isCurrentItemZoomed = zoomed
                            }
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
        IconButton(
            onClick = onUnlockRequested,
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(16.dp)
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
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 16.dp, end = 72.dp, start = 16.dp)
        ) {
            if (hasMultiplePdfs) {
                LazyRow(
                    state = pdfChipListState,
                    contentPadding = PaddingValues(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .testTag("pdf_switcher_row")
                ) {
                    items(pdfEntries, key = { it.second.id }) { (pageIndex, pdfItem) ->
                        val isActivePdf = pagerState.currentPage == pageIndex
                        val pillBg = if (isActivePdf) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            Color.Black.copy(alpha = 0.7f)
                        }
                        val pillFg = if (isActivePdf) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            Color.White
                        }
                        val shortLabel = remember(pdfItem.displayName) {
                            val raw = pdfItem.displayName?.removeSuffix(".pdf")?.removeSuffix(".PDF")
                            raw?.ifBlank { null }
                        } ?: stringResource(R.string.pdf_default_name)

                        Surface(
                            color = pillBg,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .border(
                                    width = 1.dp,
                                    color = if (isActivePdf) Color.Transparent else Color.White.copy(alpha = 0.25f),
                                    shape = RoundedCornerShape(20.dp)
                                )
                                .clickable {
                                    isCurrentItemZoomed = false
                                    scope.launch {
                                        pagerState.animateScrollToPage(pageIndex)
                                    }
                                }
                                .semantics { selected = isActivePdf }
                                .testTag("pdf_switch_chip_${pdfItem.id}")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .widthIn(max = 180.dp)
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PictureAsPdf,
                                    contentDescription = null,
                                    tint = pillFg,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = shortLabel,
                                    color = pillFg,
                                    fontSize = 12.sp,
                                    fontWeight = if (isActivePdf) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            } else if (currentMedia?.isPdf == true && !currentMedia.displayName.isNullOrBlank()) {
                Text(
                    text = currentMedia.displayName.removeSuffix(".pdf").removeSuffix(".PDF"),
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

        // Bottom-right checkmark-only toggle button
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
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 16.dp, bottom = 16.dp)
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

