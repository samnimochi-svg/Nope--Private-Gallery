package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.example.MediaPickerApp
import com.example.R

private const val SYSTEM_PHOTO_PICKER_KEY = "system:photo_picker"
private const val PDF_PICKER_KEY = "system:pdf_picker"
private const val GRID_COLUMNS = 4

private sealed interface PickerGridEntry {
    val key: String

    data class AppEntry(val app: MediaPickerApp) : PickerGridEntry {
        override val key: String = "app:${app.packageName}"
    }

    data object SystemPhotoPicker : PickerGridEntry {
        override val key: String = SYSTEM_PHOTO_PICKER_KEY
    }

    data object PdfPicker : PickerGridEntry {
        override val key: String = PDF_PICKER_KEY
    }

    data object OtherAppsFolder : PickerGridEntry {
        override val key: String = "folder:other_apps"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryAppPickerSheet(
    apps: List<MediaPickerApp>,
    onLaunchApp: (app: MediaPickerApp, saveAsDefault: Boolean) -> Unit,
    onLaunchSystemPhotoPicker: (saveAsDefault: Boolean) -> Unit,
    onLaunchPdfPicker: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val galleryApps = remember(apps) { apps.filter { it.isGalleryApp } }
    val otherApps = remember(apps) { apps.filter { !it.isGalleryApp } }
    val appByKey = remember(apps) { apps.associateBy { "app:${it.packageName}" } }

    var showOtherApps by remember { mutableStateOf(false) }
    var selectedKey by remember { mutableStateOf<String?>(null) }

    val mainEntries = remember(galleryApps, otherApps) {
        buildList {
            galleryApps.forEach { add(PickerGridEntry.AppEntry(it)) }
            add(PickerGridEntry.SystemPhotoPicker)
            add(PickerGridEntry.PdfPicker)
            if (otherApps.isNotEmpty()) {
                add(PickerGridEntry.OtherAppsFolder)
            }
        }
    }
    val otherEntries = remember(otherApps) {
        otherApps.map { PickerGridEntry.AppEntry(it) }
    }

    val launchSelected: (Boolean) -> Unit = { saveAsDefault ->
        val key = selectedKey
        if (key == SYSTEM_PHOTO_PICKER_KEY) {
            onLaunchSystemPhotoPicker(saveAsDefault)
        } else if (key != null) {
            appByKey[key]?.let { app ->
                onLaunchApp(app, saveAsDefault)
            }
        }
    }

    val handleEntryTap: (PickerGridEntry) -> Unit = { entry ->
        when (entry) {
            PickerGridEntry.OtherAppsFolder -> {
                selectedKey = null
                showOtherApps = true
            }
            PickerGridEntry.PdfPicker -> {
                onLaunchPdfPicker()
            }
            else -> {
                if (selectedKey == entry.key) {
                    launchSelected(false)
                } else {
                    selectedKey = entry.key
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.testTag("gallery_app_picker_sheet")
    ) {
        BackHandler(enabled = showOtherApps) {
            selectedKey = null
            showOtherApps = false
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            // Header
            AnimatedContent(
                targetState = showOtherApps,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "picker_header_transition"
            ) { showingOther ->
                if (showingOther) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 8.dp, end = 20.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                selectedKey = null
                                showOtherApps = false
                            },
                            modifier = Modifier.testTag("picker_back_to_gallery_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back_to_gallery_apps)
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.picker_section_other),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.picker_tap_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.media_picker_chooser_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.picker_tap_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Icon Grid
            AnimatedContent(
                targetState = showOtherApps,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "picker_grid_transition"
            ) { showingOther ->
                val entries = if (showingOther) otherEntries else mainEntries
                val rows = remember(entries) { entries.chunked(GRID_COLUMNS) }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rows.forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            rowItems.forEach { entry ->
                                val isSelected = selectedKey == entry.key
                                Box(modifier = Modifier.weight(1f)) {
                                    when (entry) {
                                        is PickerGridEntry.AppEntry -> {
                                            PickerAppTile(
                                                app = entry.app,
                                                isSelected = isSelected,
                                                onClick = { handleEntryTap(entry) }
                                            )
                                        }
                                        PickerGridEntry.SystemPhotoPicker -> {
                                            PickerSpecialTile(
                                                icon = Icons.Default.PhotoLibrary,
                                                label = stringResource(R.string.picker_system_photo_picker_short),
                                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                isSelected = isSelected,
                                                testTag = "picker_system_photo_picker_tile",
                                                onClick = { handleEntryTap(entry) }
                                            )
                                        }
                                        PickerGridEntry.PdfPicker -> {
                                            PickerSpecialTile(
                                                icon = Icons.Default.PictureAsPdf,
                                                label = stringResource(R.string.picker_add_pdf_short),
                                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                                iconTint = MaterialTheme.colorScheme.onErrorContainer,
                                                isSelected = false,
                                                testTag = "picker_pdf_tile",
                                                onClick = { handleEntryTap(entry) }
                                            )
                                        }
                                        PickerGridEntry.OtherAppsFolder -> {
                                            PickerSpecialTile(
                                                icon = Icons.Default.Apps,
                                                label = stringResource(R.string.picker_other_apps_short),
                                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                                iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                isSelected = false,
                                                testTag = "picker_other_apps_tile",
                                                onClick = { handleEntryTap(entry) }
                                            )
                                        }
                                    }
                                }
                            }
                            repeat(GRID_COLUMNS - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }

            HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp))

            // Just once / Always actions
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = { launchSelected(false) },
                    enabled = selectedKey != null,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("picker_just_once_button")
                ) {
                    Text(
                        text = stringResource(R.string.picker_just_once),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Button(
                    onClick = { launchSelected(true) },
                    enabled = selectedKey != null,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("picker_always_button")
                ) {
                    Text(
                        text = stringResource(R.string.picker_always),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun PickerAppTile(
    app: MediaPickerApp,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val iconSizePx = with(LocalDensity.current) { 52.dp.roundToPx().coerceAtLeast(104) }
    val iconBitmap = remember(app.packageName, app.activityName, iconSizePx) {
        app.icon?.let { drawable ->
            runCatching {
                drawable.toBitmap(width = iconSizePx, height = iconSizePx).asImageBitmap()
            }.getOrNull()
        }
    }

    PickerTileFrame(
        label = app.label,
        isSelected = isSelected,
        testTag = "picker_app_${app.packageName}",
        onClick = onClick
    ) {
        if (iconBitmap != null) {
            Image(
                bitmap = iconBitmap,
                contentDescription = app.label,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
            )
        } else {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.PhotoLibrary,
                    contentDescription = app.label,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(26.dp)
                )
            }
        }
    }
}

@Composable
private fun PickerSpecialTile(
    icon: ImageVector,
    label: String,
    containerColor: Color,
    iconTint: Color,
    isSelected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    PickerTileFrame(
        label = label,
        isSelected = isSelected,
        testTag = testTag,
        onClick = onClick
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(containerColor),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = iconTint,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}

@Composable
private fun PickerTileFrame(
    label: String,
    isSelected: Boolean,
    testTag: String,
    onClick: () -> Unit,
    iconContent: @Composable () -> Unit
) {
    val tileShape = RoundedCornerShape(14.dp)
    val iconContainerShape = RoundedCornerShape(16.dp)
    val borderColor = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent
    val highlightColor = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    } else {
        Color.Transparent
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(tileShape)
            .background(highlightColor)
            .clickable(onClick = onClick)
            .semantics { selected = isSelected }
            .padding(horizontal = 4.dp, vertical = 8.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(60.dp)
                .clip(iconContainerShape)
                .border(
                    width = if (isSelected) 2.dp else 0.dp,
                    color = borderColor,
                    shape = iconContainerShape
                ),
            contentAlignment = Alignment.Center
        ) {
            iconContent()
            if (isSelected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(2.dp)
                        .size(18.dp)
                        .background(MaterialTheme.colorScheme.surface, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                lineHeight = 14.sp
            ),
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (isSelected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
