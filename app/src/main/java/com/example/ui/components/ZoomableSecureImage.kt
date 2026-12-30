package com.example.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Size as CoilSize
import java.io.File
import kotlin.math.abs

private fun getOptimalImageSize(context: Context, uri: Uri): CoilSize {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    try {
        if (uri.scheme == "file") {
            val file = File(uri.path ?: "")
            if (file.exists()) {
                BitmapFactory.decodeFile(file.absolutePath, options)
            }
        } else {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, options)
            }
        }
    } catch (_: Exception) {}

    val origWidth = options.outWidth
    val origHeight = options.outHeight

    return if (origWidth > 0 && origHeight > 0) {
        val maxDimension = 4096
        if (origWidth <= maxDimension && origHeight <= maxDimension) {
            CoilSize.ORIGINAL
        } else {
            val ratio = maxDimension.toFloat() / maxOf(origWidth, origHeight)
            val w = (origWidth * ratio).toInt().coerceAtLeast(1)
            val h = (origHeight * ratio).toInt().coerceAtLeast(1)
            CoilSize(w, h)
        }
    } else {
        CoilSize.ORIGINAL
    }
}

@Composable
fun ZoomableSecureImage(
    uri: Uri,
    onZoomStateChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onTap: () -> Unit = {}
) {
    val context = LocalContext.current
    val imageRequest = remember(uri) {
        val targetSize = getOptimalImageSize(context, uri)
        ImageRequest.Builder(context)
            .data(uri)
            .size(targetSize)
            .precision(Precision.EXACT)
            .allowRgb565(false)
            .memoryCacheKey("${uri}_fullres")
            .build()
    }

    var scale by remember(uri) { mutableFloatStateOf(1f) }
    var offset by remember(uri) { mutableStateOf(Offset.Zero) }
    var parentSize by remember { mutableStateOf(Size.Zero) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { intSize ->
                parentSize = Size(intSize.width.toFloat(), intSize.height.toFloat())
            }
            .pointerInput(uri) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { tapOffset ->
                        if (scale > 1f) {
                            scale = 1f
                            offset = Offset.Zero
                            onZoomStateChanged(false)
                        } else {
                            val newScale = 3f
                            val center = Offset(parentSize.width / 2f, parentSize.height / 2f)
                            val delta = center - tapOffset

                            val maxX = (parentSize.width * (newScale - 1f)) / 2f
                            val maxY = (parentSize.height * (newScale - 1f)) / 2f

                            val targetOffsetX = delta.x * (newScale - 1f)
                            val targetOffsetY = delta.y * (newScale - 1f)

                            offset = Offset(
                                x = targetOffsetX.coerceIn(-maxX, maxX),
                                y = targetOffsetY.coerceIn(-maxY, maxY)
                            )
                            scale = newScale
                            onZoomStateChanged(true)
                        }
                    }
                )
            }
            .pointerInput(uri) {
                awaitEachGesture {
                    var zoom = 1f
                    var pan = Offset.Zero
                    var pastTouchSlop = scale > 1f
                    val touchSlop = viewConfiguration.touchSlop

                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val canceled = event.changes.any { it.isConsumed }
                        if (!canceled) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()

                            if (!pastTouchSlop) {
                                zoom *= zoomChange
                                pan += panChange

                                val centroidSize = event.calculateCentroidSize(useCurrent = false)
                                val zoomMotion = abs(1f - zoom) * centroidSize
                                val panMotion = pan.getDistance()

                                if (zoomMotion > touchSlop || panMotion > touchSlop || event.changes.size > 1) {
                                    pastTouchSlop = true
                                }
                            }

                            if (pastTouchSlop) {
                                val isZooming = zoomChange != 1f
                                val isPanning = panChange != Offset.Zero

                                if (isZooming || isPanning) {
                                    val newScale = (scale * zoomChange).coerceIn(1f, 6f)
                                    onZoomStateChanged(newScale > 1f)

                                    if (newScale <= 1f) {
                                        scale = 1f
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
                                }

                                val maxX = (parentSize.width * (scale - 1f)) / 2f
                                val atLeftEdge = offset.x >= maxX - 1f
                                val atRightEdge = offset.x <= -maxX + 1f
                                val swipingLeft = panChange.x < 0
                                val swipingRight = panChange.x > 0

                                val isEdgeSwipe = (atLeftEdge && swipingRight) || (atRightEdge && swipingLeft)
                                val isHorizontalSwipe = abs(panChange.x) > abs(panChange.y)
                                val shouldConsume = if (scale > 1f && isEdgeSwipe && isHorizontalSwipe && event.changes.size == 1) {
                                    false
                                } else {
                                    scale > 1f || event.changes.size > 1
                                }

                                if (shouldConsume) {
                                    event.changes.forEach {
                                        if (it.positionChanged()) {
                                            it.consume()
                                        }
                                    }
                                }
                            }
                        }
                    } while (!canceled && event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = imageRequest,
            contentDescription = "Zoomable Secure Image",
            contentScale = ContentScale.Fit,
            filterQuality = FilterQuality.High,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y
                )
        )
    }
}
