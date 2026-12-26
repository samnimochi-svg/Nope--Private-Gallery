package com.example

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
  @Test
  fun addition_isCorrect() {
    assertEquals(4, 2 + 2)
  }

  @Test
  fun focalZoom_anchorsAtTouchPoint() {
    val parentWidth = 1000f
    val parentHeight = 1000f
    val center = androidx.compose.ui.geometry.Offset(parentWidth / 2f, parentHeight / 2f)

    var scale = 1f
    var offset = androidx.compose.ui.geometry.Offset.Zero

    // User pinches out with focus at (800, 800)
    val focus = androidx.compose.ui.geometry.Offset(800f, 800f)
    val zoomChange = 2f
    val newScale = (scale * zoomChange).coerceIn(1f, 6f)
    val effectiveZoom = newScale / scale

    val newOffsetX = offset.x + (1f - effectiveZoom) * (focus.x - center.x - offset.x)
    val newOffsetY = offset.y + (1f - effectiveZoom) * (focus.y - center.y - offset.y)

    scale = newScale
    offset = androidx.compose.ui.geometry.Offset(newOffsetX, newOffsetY)

    // Check where the unscaled content point that was at (800, 800) is located now
    // Content point relative to center:
    val px = focus.x - center.x
    val py = focus.y - center.y
    val screenX = center.x + offset.x + px * scale
    val screenY = center.y + offset.y + py * scale

    assertEquals(800f, screenX, 0.001f)
    assertEquals(800f, screenY, 0.001f)
  }

  @Test
  fun doubleTapZoom_anchorsAtTapPoint() {
    val parentWidth = 1080f
    val parentHeight = 2400f
    val center = androidx.compose.ui.geometry.Offset(parentWidth / 2f, parentHeight / 2f)

    val tapOffset = androidx.compose.ui.geometry.Offset(300f, 800f)
    val newScale = 3f
    val delta = center - tapOffset

    val targetOffsetX = delta.x * (newScale - 1f)
    val targetOffsetY = delta.y * (newScale - 1f)

    val px = tapOffset.x - center.x
    val py = tapOffset.y - center.y
    val screenX = center.x + targetOffsetX + px * newScale
    val screenY = center.y + targetOffsetY + py * newScale

    assertEquals(300f, screenX, 0.001f)
    assertEquals(800f, screenY, 0.001f)
  }
}
