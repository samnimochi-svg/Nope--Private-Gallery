package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.GalleryMedia
import com.example.R
import com.example.formatFileSize

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun MarkedMediaReviewSheet(
    markedItems: List<GalleryMedia>,
    onShareSelected: (List<GalleryMedia>) -> Unit,
    onClearAll: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showClearConfirmDialog by remember { mutableStateOf(false) }

    // Keep all items visible in the sheet; unchecking dims them and excludes them from sharing only
    val excludedIds = remember(markedItems) { mutableStateListOf<String>() }
    val selectedItems = markedItems.filter { it.id !in excludedIds }
    val selectedTotalBytes = selectedItems.sumOf { it.sizeBytes }
    val allTotalBytes = markedItems.sumOf { it.sizeBytes }

    // 長押しで中身を確認しているファイル
    var previewItem by remember(markedItems) { mutableStateOf<GalleryMedia?>(null) }

    previewItem?.let { item ->
        MarkedItemPreviewDialog(
            item = item,
            isExcluded = item.id in excludedIds,
            onToggleExcluded = {
                if (!excludedIds.remove(item.id)) excludedIds.add(item.id)
            },
            onDismiss = { previewItem = null }
        )
    }

    if (showClearConfirmDialog && onClearAll != null) {
        AlertDialog(
            onDismissRequest = { showClearConfirmDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = {
                Text(stringResource(R.string.clear_marked_dialog_title))
            },
            text = {
                Text(stringResource(R.string.clear_marked_dialog_desc, markedItems.size))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirmDialog = false
                        onClearAll()
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier.testTag("confirm_clear_marked_button")
                ) {
                    Text(stringResource(R.string.confirm_clear_button))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearConfirmDialog = false },
                    modifier = Modifier.testTag("cancel_clear_marked_button")
                ) {
                    Text(stringResource(R.string.cancel_button))
                }
            },
            modifier = Modifier.testTag("clear_marked_confirm_dialog")
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.testTag("marked_media_review_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 4.dp)
            ) {
                Text(
                    text = stringResource(
                        R.string.marked_sheet_title_ratio,
                        selectedItems.size,
                        markedItems.size
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.marked_sheet_subtitle_keep_history),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (markedItems.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("marked_total_size_badge")
                    ) {
                        Text(
                            text = if (selectedItems.size < markedItems.size) {
                                stringResource(
                                    R.string.marked_total_size_with_all_label,
                                    formatFileSize(selectedTotalBytes),
                                    formatFileSize(allTotalBytes)
                                )
                            } else {
                                stringResource(
                                    R.string.marked_total_size_label,
                                    formatFileSize(selectedTotalBytes)
                                )
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (markedItems.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.marked_empty_notice),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                ) {
                    items(markedItems, key = { it.id }) { item ->
                        val isExcluded = item.id in excludedIds
                        Box(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .border(
                                    width = if (isExcluded) 1.dp else 2.dp,
                                    color = if (isExcluded) {
                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                    shape = RoundedCornerShape(10.dp)
                                )
                                // タップで選択の切替、長押しで中身を表示
                                .combinedClickable(
                                    onClick = {
                                        if (isExcluded) {
                                            excludedIds.remove(item.id)
                                        } else {
                                            excludedIds.add(item.id)
                                        }
                                    },
                                    onLongClick = { previewItem = item }
                                )
                                .semantics { selected = !isExcluded }
                                .testTag("marked_review_item_${item.id}")
                        ) {
                            if (item.isText || item.isWord || item.isExcel || item.isSlides) {
                                TextFileThumbnail(
                                    uri = item.uri,
                                    modifier = Modifier.fillMaxSize(),
                                    // 左上のファイルサイズ表示の下に形式を出す
                                    badgeTopPadding = 28.dp
                                )
                            } else if (item.isPdf) {
                                PdfThumbnail(
                                    uri = item.uri,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .fillMaxWidth()
                                        .background(Color.Black.copy(alpha = 0.65f))
                                        .padding(horizontal = 6.dp, vertical = 3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PictureAsPdf,
                                        contentDescription = stringResource(R.string.cd_pdf),
                                        tint = Color.White,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = item.displayName ?: stringResource(R.string.pdf_default_name),
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            } else {
                                AsyncImage(
                                    model = item.uri,
                                    contentDescription = item.displayName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                if (item.isVideo) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = stringResource(R.string.cd_video),
                                        tint = Color.White,
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(4.dp)
                                            .size(22.dp)
                                            .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                                    )
                                }
                            }

                            // Per-file size pill at top-left so it never overlaps check icon, video icon, or PDF name bar
                            Surface(
                                color = Color.Black.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(4.dp)
                                    .testTag("marked_item_size_${item.id}")
                            ) {
                                Text(
                                    text = formatFileSize(item.sizeBytes),
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                )
                            }

                            // Darken excluded items so users can clearly see they are unselected for sharing
                            if (isExcluded) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = 0.62f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Surface(
                                        color = Color.Black.copy(alpha = 0.72f),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.marked_excluded_label),
                                            color = Color.White,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp)
                                    .size(24.dp)
                                    .background(
                                        color = if (isExcluded) {
                                            Color.Black.copy(alpha = 0.65f)
                                        } else {
                                            MaterialTheme.colorScheme.surface
                                        },
                                        shape = CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isExcluded) {
                                        Icons.Outlined.CheckCircle
                                    } else {
                                        Icons.Filled.CheckCircle
                                    },
                                    contentDescription = if (isExcluded) {
                                        stringResource(R.string.marked_excluded_label)
                                    } else {
                                        stringResource(R.string.cd_marked_badge)
                                    },
                                    tint = if (isExcluded) {
                                        Color.White.copy(alpha = 0.8f)
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (onClearAll != null) {
                    OutlinedButton(
                        onClick = { showClearConfirmDialog = true },
                        enabled = markedItems.isNotEmpty(),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("clear_marked_in_sheet_button")
                    ) {
                        Text(
                            text = stringResource(R.string.marked_clear_action),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Button(
                    onClick = { onShareSelected(selectedItems) },
                    enabled = selectedItems.isNotEmpty(),
                    modifier = Modifier
                        .weight(if (onClearAll != null) 1.4f else 1f)
                        .heightIn(min = 48.dp)
                        .testTag("share_marked_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.marked_share_button, selectedItems.size),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/** 確認画面の上に全画面で重ねる閲覧専用プレビュー。スクリーンショット禁止は元の画面から引き継ぐ。 */
@Composable
private fun MarkedItemPreviewDialog(
    item: GalleryMedia,
    isExcluded: Boolean,
    onToggleExcluded: () -> Unit,
    onDismiss: () -> Unit
) {
    var controlsVisible by remember(item.id) { mutableStateOf(true) }
    var singlePage by remember(item.id) { mutableStateOf(false) }
    val toggleControls = { controlsVisible = !controlsVisible }
    val documentOptions = DocumentOptions(
        singlePage = singlePage && !item.isExcel,
        onToggleMode = { singlePage = !singlePage },
        showLock = false,
        locked = false,
        onToggleLock = {},
        showModeToggle = !item.isExcel
    )

    // 相手に渡してはいけない画面だと分かるよう、外枠をゆっくり点滅させる
    val borderAlpha = rememberInfiniteTransition(label = "previewWarning").animateFloat(
        initialValue = 1f,
        targetValue = 0.2f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 700), RepeatMode.Reverse),
        label = "previewWarningAlpha"
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .statusBarsPadding()
                .navigationBarsPadding()
                // 中身の上に重ねて描く。描画だけなのでタッチ操作は妨げない
                .drawWithContent {
                    drawContent()
                    val stroke = 6.dp.toPx()
                    drawRect(
                        color = Color(0xFFFFD600),
                        topLeft = Offset(stroke / 2, stroke / 2),
                        size = Size(size.width - stroke, size.height - stroke),
                        alpha = borderAlpha.value,
                        style = Stroke(width = stroke)
                    )
                }
                // 動画などが枠に重ならないよう、内側に寄せる
                .padding(6.dp)
                .testTag("marked_item_preview")
        ) {
            // 操作ボタンを消しても常に見えるよう、注意文言は最上部に固定する
            Text(
                text = stringResource(R.string.marked_preview_warning),
                color = Color.Black,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFFFFD600))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .testTag("marked_preview_warning")
            )

            // ビューア内の操作ボタンと重ならないよう、閉じる操作は上の帯に置く
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.close_button),
                        tint = Color.White
                    )
                }
                Text(
                    text = item.displayName.orEmpty(),
                    color = Color.White,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onToggleExcluded) {
                    Icon(
                        imageVector = if (isExcluded) {
                            Icons.Outlined.CheckCircle
                        } else {
                            Icons.Filled.CheckCircle
                        },
                        contentDescription = stringResource(
                            if (isExcluded) R.string.marked_excluded_label else R.string.cd_marked_badge
                        ),
                        tint = if (isExcluded) Color.White else MaterialTheme.colorScheme.primary
                    )
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when {
                    item.isText -> SecureTextViewer(
                        uri = item.uri,
                        onToggleControls = toggleControls,
                        controlsVisible = controlsVisible,
                        options = documentOptions,
                        bottomOverlayPaddingDp = 16
                    )
                    item.isWord || item.isExcel || item.isSlides -> SecureDocxViewer(
                        uri = item.uri,
                        onToggleControls = toggleControls,
                        onZoomStateChanged = {},
                        options = documentOptions,
                        controlsVisible = controlsVisible,
                        bottomOverlayPaddingDp = 16
                    )
                    item.isPdf -> SecurePdfViewer(
                        uri = item.uri,
                        isActive = true,
                        onZoomStateChanged = {},
                        isSinglePageMode = singlePage,
                        onToggleSinglePageMode = { singlePage = !singlePage },
                        controlsVisible = controlsVisible,
                        onToggleControls = toggleControls,
                        bottomOverlayPaddingDp = 16
                    )
                    item.isVideo -> SecureVideoPlayer(
                        uri = item.uri,
                        isActive = true,
                        controlsVisible = controlsVisible,
                        onToggleControls = toggleControls,
                        bottomOverlayPaddingDp = 16
                    )
                    else -> ZoomableSecureImage(
                        uri = item.uri,
                        onZoomStateChanged = {},
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}