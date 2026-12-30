package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FirstPage
import androidx.compose.material.icons.filled.LastPage
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import kotlin.math.roundToInt

/**
 * Right-edge vertical fast-scroll thumb for jumping rapidly through long PDFs.
 * Keeps a generous 48.dp touch target while displaying a slim, unobtrusive track.
 */
@Composable
fun PdfFastScrollEdgeHandle(
    currentPage: Int,
    pageCount: Int,
    onJumpToPage: (Int) -> Unit,
    onDraggingChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    if (pageCount < 4) return

    var trackHeightPx by remember { mutableIntStateOf(1) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var lastSentPage by remember { mutableIntStateOf(currentPage) }

    val safeFraction = if (isDragging) {
        dragFraction
    } else {
        (currentPage.toFloat() / (pageCount - 1).coerceAtLeast(1)).coerceIn(0f, 1f)
    }
    val previewPage = (safeFraction * (pageCount - 1)).roundToInt().coerceIn(0, pageCount - 1)
    val density = LocalDensity.current
    val thumbHeightPx = remember(density) { with(density) { 42.dp.roundToPx() } }
    val previewOffsetXPx = remember(density) { with(density) { (-56).dp.roundToPx() } }
    val usableHeightPx = (trackHeightPx - thumbHeightPx).coerceAtLeast(1)
    val thumbOffsetY = (usableHeightPx * safeFraction).roundToInt()

    val fastScrollCd = stringResource(R.string.cd_pdf_fast_scroll)

    Box(
        modifier = modifier
            .width(48.dp)
            .fillMaxHeight()
            .onSizeChanged { trackHeightPx = it.height.coerceAtLeast(1) }
            .semantics { contentDescription = fastScrollCd }
            .pointerInput(pageCount, trackHeightPx) {
                detectVerticalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        onDraggingChanged(true)
                        val f = (offset.y / trackHeightPx.toFloat()).coerceIn(0f, 1f)
                        dragFraction = f
                        val target = (f * (pageCount - 1)).roundToInt().coerceIn(0, pageCount - 1)
                        lastSentPage = target
                        onJumpToPage(target)
                    },
                    onDragEnd = {
                        isDragging = false
                        onDraggingChanged(false)
                    },
                    onDragCancel = {
                        isDragging = false
                        onDraggingChanged(false)
                    },
                    onVerticalDrag = { change, _ ->
                        change.consume()
                        val f = (change.position.y / trackHeightPx.toFloat()).coerceIn(0f, 1f)
                        dragFraction = f
                        val target = (f * (pageCount - 1)).roundToInt().coerceIn(0, pageCount - 1)
                        if (target != lastSentPage) {
                            lastSentPage = target
                            onJumpToPage(target)
                        }
                    }
                )
            }
            .testTag("pdf_fast_scroll_handle"),
        contentAlignment = Alignment.TopEnd
    ) {
        // Slim vertical guide rail
        Box(
            modifier = Modifier
                .padding(end = 6.dp)
                .width(3.dp)
                .fillMaxHeight()
                .background(Color.White.copy(alpha = if (isDragging) 0.35f else 0.16f), RoundedCornerShape(2.dp))
        )

        // Draggable thumb pill
        Box(
            modifier = Modifier
                .offset { IntOffset(x = 0, y = thumbOffsetY) }
                .padding(end = 2.dp)
                .width(if (isDragging) 14.dp else 10.dp)
                .height(42.dp)
                .background(
                    color = if (isDragging) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        Color.White.copy(alpha = 0.72f)
                    },
                    shape = RoundedCornerShape(8.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.UnfoldMore,
                contentDescription = null,
                tint = if (isDragging) MaterialTheme.colorScheme.onPrimary else Color.Black.copy(alpha = 0.6f),
                modifier = Modifier.size(10.dp)
            )
        }

        // Floating page bubble shown while scrubbing
        AnimatedVisibility(
            visible = isDragging,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .offset { IntOffset(x = previewOffsetXPx, y = (thumbOffsetY - 4).coerceAtLeast(0)) }
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primary,
                shape = RoundedCornerShape(14.dp),
                tonalElevation = 6.dp
            ) {
                Text(
                    text = stringResource(R.string.pdf_page_indicator, previewPage + 1, pageCount),
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }
}

/**
 * Floating bottom scrubber bar for jumping smoothly via slider, first/last buttons,
 * or exact page number dialog.
 */
@Composable
fun PdfPageScrubberBar(
    currentPage: Int,
    pageCount: Int,
    onJumpToPage: (Int) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var sliderValue by remember(currentPage, pageCount) {
        mutableFloatStateOf(currentPage.coerceIn(0, (pageCount - 1).coerceAtLeast(0)).toFloat())
    }
    var showJumpDialog by remember { mutableStateOf(false) }

    if (showJumpDialog) {
        PdfJumpToPageDialog(
            currentPage = currentPage,
            pageCount = pageCount,
            onConfirmPage = { target ->
                showJumpDialog = false
                onJumpToPage(target)
            },
            onDismiss = { showJumpDialog = false }
        )
    }

    Surface(
        color = Color.Black.copy(alpha = 0.84f),
        shape = RoundedCornerShape(20.dp),
        tonalElevation = 6.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("pdf_page_scrubber_bar")
    ) {
        Column(
            modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(
                        R.string.pdf_page_indicator,
                        (sliderValue.roundToInt() + 1).coerceIn(1, pageCount),
                        pageCount
                    ),
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    color = Color.White.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showJumpDialog = true }
                        .testTag("pdf_jump_number_button")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.pdf_jump_number_button),
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("pdf_close_scrubber_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.cd_pdf_close_scrubber),
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(
                    onClick = { onJumpToPage(0) },
                    enabled = currentPage > 0,
                    modifier = Modifier
                        .size(48.dp)
                        .background(Color.White.copy(alpha = 0.08f), CircleShape)
                        .testTag("pdf_jump_first_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.FirstPage,
                        contentDescription = stringResource(R.string.cd_pdf_jump_first),
                        tint = if (currentPage > 0) Color.White else Color.White.copy(alpha = 0.35f)
                    )
                }

                Slider(
                    value = sliderValue,
                    onValueChange = { value ->
                        sliderValue = value
                        onJumpToPage(value.roundToInt().coerceIn(0, pageCount - 1))
                    },
                    valueRange = 0f..(pageCount - 1).coerceAtLeast(1).toFloat(),
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = Color.White.copy(alpha = 0.28f)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp)
                        .testTag("pdf_page_slider")
                )

                IconButton(
                    onClick = { onJumpToPage(pageCount - 1) },
                    enabled = currentPage < pageCount - 1,
                    modifier = Modifier
                        .size(48.dp)
                        .background(Color.White.copy(alpha = 0.08f), CircleShape)
                        .testTag("pdf_jump_last_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.LastPage,
                        contentDescription = stringResource(R.string.cd_pdf_jump_last),
                        tint = if (currentPage < pageCount - 1) Color.White else Color.White.copy(alpha = 0.35f)
                    )
                }
            }
        }
    }
}

@Composable
private fun PdfJumpToPageDialog(
    currentPage: Int,
    pageCount: Int,
    onConfirmPage: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf((currentPage + 1).toString()) }
    val parsed = text.trim().toIntOrNull()
    val isValid = parsed != null && parsed in 1..pageCount

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(R.string.pdf_jump_title))
        },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { value ->
                    if (value.length <= 5 && value.all { it.isDigit() }) {
                        text = value
                    }
                },
                label = {
                    Text(stringResource(R.string.pdf_jump_input_label, pageCount))
                },
                isError = text.isNotEmpty() && !isValid,
                supportingText = if (text.isNotEmpty() && !isValid) {
                    { Text(stringResource(R.string.pdf_jump_invalid, pageCount)) }
                } else {
                    null
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Go
                ),
                keyboardActions = KeyboardActions(
                    onGo = {
                        if (isValid && parsed != null) {
                            onConfirmPage(parsed - 1)
                        }
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pdf_jump_page_input")
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (isValid && parsed != null) {
                        onConfirmPage(parsed - 1)
                    }
                },
                enabled = isValid,
                modifier = Modifier.testTag("confirm_pdf_jump_button")
            ) {
                Text(stringResource(R.string.pdf_jump_button))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_pdf_jump_button")
            ) {
                Text(stringResource(R.string.cancel_button))
            }
        },
        modifier = Modifier.testTag("pdf_jump_dialog")
    )
}
