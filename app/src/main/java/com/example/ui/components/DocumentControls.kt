package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.ViewDay
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R

/** 書類の表示モード・切替ロックの指定（PDFと共通の状態を使う）。 */
data class DocumentOptions(
    val singlePage: Boolean,
    val onToggleMode: () -> Unit,
    val showLock: Boolean,
    val locked: Boolean,
    val onToggleLock: () -> Unit,
    val showModeToggle: Boolean = true
)

@Composable
private fun Pill(icon: ImageVector?, label: String, active: Boolean, onClick: () -> Unit) {
    val background = if (active) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.68f)
    val foreground = if (active) MaterialTheme.colorScheme.onPrimary else Color.White
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(background)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp)
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = foreground, modifier = Modifier.size(18.dp))
        Text(label, color = foreground, fontSize = 12.sp, maxLines = 1)
    }
}

/** 右上の切替ボタンと、左下のページ表示（タップでページ移動バー）。 */
@Composable
fun BoxScope.DocumentControls(
    visible: Boolean,
    options: DocumentOptions,
    currentPage: Int,
    pageCount: Int,
    onJumpToPage: (Int) -> Unit,
    bottomPaddingDp: Int,
    scrubberLiftDp: Int = 0
) {
    var showScrubber by remember { mutableStateOf(false) }
    if (!visible) return
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 16.dp, end = 16.dp)
    ) {
        if (options.showLock) {
            Pill(
                if (options.locked) Icons.Default.Lock else Icons.Default.LockOpen,
                stringResource(if (options.locked) R.string.pdf_lock_switch_on else R.string.pdf_lock_switch_off),
                options.locked,
                options.onToggleLock
            )
        }
        if (options.showModeToggle) {
            Pill(
                if (options.singlePage) Icons.Default.ViewAgenda else Icons.Default.ViewDay,
                stringResource(if (options.singlePage) R.string.pdf_mode_single else R.string.pdf_mode_continuous),
                false,
                options.onToggleMode
            )
        }
    }
    if (showScrubber && pageCount > 1) {
        PdfPageScrubberBar(
            currentPage = currentPage,
            pageCount = pageCount,
            onJumpToPage = onJumpToPage,
            onClose = { showScrubber = false },
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
                .padding(start = 16.dp, end = 72.dp, bottom = (bottomPaddingDp + 56 + scrubberLiftDp).dp)
        )
    }
    if (pageCount > 0) {
        Box(
            Modifier.align(Alignment.BottomStart).navigationBarsPadding()
                .padding(start = 12.dp, bottom = bottomPaddingDp.dp)
        ) {
            Pill(null, "P.${currentPage + 1} / $pageCount", false) { showScrubber = !showScrubber }
        }
    }
}