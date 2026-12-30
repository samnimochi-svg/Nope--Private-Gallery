package com.example.ui.screens

import android.app.Activity
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.DOCX_MIME_TYPE
import com.example.DefaultPickerPreference
import com.example.PPSX_MIME_TYPE
import com.example.PPTM_MIME_TYPE
import com.example.PPTX_MIME_TYPE
import com.example.XLSM_MIME_TYPE
import com.example.XLSX_MIME_TYPE
import com.example.GalleryMedia
import com.example.MediaPickerApp
import com.example.R
import com.example.SavedMarkedSession
import com.example.extractUrisFromPickerResult
import com.example.queryGalleryPickerApps
import com.example.ui.components.GalleryAppPickerSheet
import com.example.ui.components.MarkedMediaReviewSheet
import com.example.ui.components.PdfThumbnail
import com.example.ui.components.TextFileThumbnail
import com.example.ui.components.SavedMarkedListsSheet

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun GallerySelectionScreen(
    images: List<GalleryMedia>,
    keepHistory: Boolean,
    useDeviceCredentialOnly: Boolean,
    skipAuthOnShare: Boolean,
    defaultPicker: DefaultPickerPreference = DefaultPickerPreference(),
    onToggleKeepHistory: () -> Unit,
    onToggleUseDeviceCredentialOnly: () -> Unit,
    onToggleSkipAuthOnShare: () -> Unit,
    onSaveDefaultPicker: (DefaultPickerPreference) -> Unit = {},
    muteNotifications: Boolean = false,
    onToggleMuteNotifications: () -> Unit = {},
    showLockscreenNotifWarning: Boolean = false,
    onDismissLockscreenNotifWarning: () -> Unit = {},
    onOpenLockscreenNotificationSettings: () -> Unit = {},
    markedIds: Set<String> = emptySet(),
    hiddenFromHistoryIds: Set<String> = emptySet(),
    savedSessions: List<SavedMarkedSession> = emptyList(),
    autoOpenMarkedReview: Boolean = false,
    onAutoOpenMarkedReviewConsumed: () -> Unit = {},
    onToggleMark: (String) -> Unit = {},
    onClearMarked: () -> Unit = {},
    onSaveMarkedSession: () -> Unit = {},
    onOpenSavedSession: (SavedMarkedSession) -> Unit = {},
    onDeleteSavedSession: (String) -> Unit = {},
    onShareMedia: (List<GalleryMedia>) -> Unit = {},
    onAddImages: (List<Uri>) -> Unit,
    onMediaPickerLaunching: () -> Unit = {},
    onMediaPickerFinished: () -> Unit = {},
    onToggleSelection: (String) -> Unit,
    onDeleteImages: (List<String>) -> Unit,
    onStartSecureMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showPickerSheet by remember { mutableStateOf(false) }

    val galleryPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
        onResult = { result ->
            onMediaPickerFinished()
            if (result.resultCode == Activity.RESULT_OK) {
                val uris = extractUrisFromPickerResult(result.data)
                if (uris.isNotEmpty()) {
                    onAddImages(uris)
                }
            }
        }
    )

    val photoPickerFallbackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(),
        onResult = { uris ->
            onMediaPickerFinished()
            if (uris.isNotEmpty()) {
                onAddImages(uris)
            }
        }
    )

    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris ->
            onMediaPickerFinished()
            if (uris.isNotEmpty()) {
                onAddImages(uris)
            }
        }
    )

    val launchPdfPicker = {
        onMediaPickerLaunching()
        try {
            pdfPickerLauncher.launch(
                arrayOf(
                    "application/pdf",
                    DOCX_MIME_TYPE,
                    XLSX_MIME_TYPE,
                    XLSM_MIME_TYPE,
                    PPTX_MIME_TYPE,
                    PPSX_MIME_TYPE,
                    PPTM_MIME_TYPE,
                    "text/plain",
                    "text/csv",
                    "text/comma-separated-values",
                    "text/tab-separated-values",
                    "text/markdown",
                    "text/x-markdown",
                    // 端末によって CSV や Markdown がこの種類になる（取り込み時に拡張子で判定）
                    "application/vnd.ms-excel",
                    "application/octet-stream"
                )
            )
        } catch (e: Exception) {
            e.printStackTrace()
            onMediaPickerFinished()
        }
    }

    val launchSystemPhotoPicker = {
        onMediaPickerLaunching()
        try {
            photoPickerFallbackLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
            )
        } catch (fallbackError: Exception) {
            fallbackError.printStackTrace()
            onMediaPickerFinished()
        }
    }

    val launchAppIntent: (MediaPickerApp) -> Unit = { app ->
        onMediaPickerLaunching()
        try {
            galleryPickerLauncher.launch(app.launchIntent)
        } catch (e: Exception) {
            e.printStackTrace()
            launchSystemPhotoPicker()
        }
    }

    val launchMediaPicker = {
        when {
            defaultPicker.isSystemPhotoPicker -> launchSystemPhotoPicker()
            !defaultPicker.packageName.isNullOrBlank() -> {
                val matched = queryGalleryPickerApps(context)
                    .firstOrNull { it.packageName == defaultPicker.packageName }
                if (matched != null) {
                    launchAppIntent(matched)
                } else {
                    onSaveDefaultPicker(DefaultPickerPreference())
                    showPickerSheet = true
                }
            }
            else -> showPickerSheet = true
        }
    }

    val gridImages = if (keepHistory) images else images.filterNot { it.id in hiddenFromHistoryIds }
    val selectedCount = gridImages.count { it.isSelected }
    val markedItems = images.filter { it.id in markedIds }
    var showMenu by remember { mutableStateOf(false) }
    var showLockscreenNotifDialog by remember { mutableStateOf(false) }
    var reviewSheetItems by remember { mutableStateOf<List<GalleryMedia>?>(null) }
    var reviewSheetFromSavedSession by remember { mutableStateOf(false) }
    var showSavedChecksSheet by remember { mutableStateOf(false) }
    var pendingDeleteMediaIds by remember { mutableStateOf<List<String>?>(null) }
    var showClearMarkedConfirmDialog by remember { mutableStateOf(false) }

    LaunchedEffect(autoOpenMarkedReview) {
        if (autoOpenMarkedReview) {
            if (markedItems.isNotEmpty()) {
                reviewSheetItems = markedItems
                reviewSheetFromSavedSession = false
            }
            onAutoOpenMarkedReviewConsumed()
        }
    }

    if (showSavedChecksSheet) {
        SavedMarkedListsSheet(
            sessions = savedSessions,
            allMedia = images,
            onOpenSession = { session ->
                showSavedChecksSheet = false
                val sessionItems = session.mediaIds.mapNotNull { id -> images.firstOrNull { it.id == id } }
                if (sessionItems.isNotEmpty()) {
                    reviewSheetItems = sessionItems
                    reviewSheetFromSavedSession = true
                }
            },
            onShareSession = { items ->
                showSavedChecksSheet = false
                onShareMedia(items)
            },
            onDeleteSession = onDeleteSavedSession,
            onDismiss = { showSavedChecksSheet = false }
        )
    }

    reviewSheetItems?.let { itemsToReview ->
        MarkedMediaReviewSheet(
            markedItems = itemsToReview,
            onShareSelected = { selectedToShare ->
                reviewSheetItems = null
                onShareMedia(selectedToShare)
            },
            onClearAll = if (!reviewSheetFromSavedSession) {
                {
                    reviewSheetItems = null
                    onClearMarked()
                }
            } else {
                null
            },
            onDismiss = { reviewSheetItems = null }
        )
    }

    pendingDeleteMediaIds?.let { targetIds ->
        AlertDialog(
            onDismissRequest = { pendingDeleteMediaIds = null },
            icon = {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = {
                Text(stringResource(R.string.delete_media_dialog_title))
            },
            text = {
                Text(stringResource(R.string.delete_media_dialog_desc, targetIds.size))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteMediaIds = null
                        onDeleteImages(targetIds)
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier.testTag("confirm_delete_media_button")
                ) {
                    Text(stringResource(R.string.confirm_delete_button))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDeleteMediaIds = null },
                    modifier = Modifier.testTag("cancel_delete_media_button")
                ) {
                    Text(stringResource(R.string.cancel_button))
                }
            },
            modifier = Modifier.testTag("delete_media_confirm_dialog")
        )
    }

    if (showClearMarkedConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearMarkedConfirmDialog = false },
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
                        showClearMarkedConfirmDialog = false
                        onClearMarked()
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier.testTag("confirm_clear_marked_banner_button")
                ) {
                    Text(stringResource(R.string.confirm_clear_button))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearMarkedConfirmDialog = false },
                    modifier = Modifier.testTag("cancel_clear_marked_banner_button")
                ) {
                    Text(stringResource(R.string.cancel_button))
                }
            },
            modifier = Modifier.testTag("clear_marked_banner_confirm_dialog")
        )
    }

    if (showLockscreenNotifDialog) {
        AlertDialog(
            onDismissRequest = { showLockscreenNotifDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Default.NotificationsOff,
                    contentDescription = null
                )
            },
            title = {
                Text(stringResource(R.string.lockscreen_notif_dialog_title))
            },
            text = {
                Text(stringResource(R.string.lockscreen_notif_dialog_desc))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLockscreenNotifDialog = false
                        onOpenLockscreenNotificationSettings()
                    },
                    modifier = Modifier.testTag("open_lockscreen_notif_settings_button")
                ) {
                    Text(stringResource(R.string.open_settings_button))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showLockscreenNotifDialog = false },
                    modifier = Modifier.testTag("close_lockscreen_notif_dialog_button")
                ) {
                    Text(stringResource(R.string.close_button))
                }
            },
            modifier = Modifier.testTag("lockscreen_notif_dialog")
        )
    }

    if (showPickerSheet) {
        val pickerApps = remember(showPickerSheet) {
            queryGalleryPickerApps(context)
        }
        GalleryAppPickerSheet(
            apps = pickerApps,
            onLaunchApp = { app, saveAsDefault ->
                showPickerSheet = false
                if (saveAsDefault) {
                    onSaveDefaultPicker(
                        DefaultPickerPreference(
                            packageName = app.packageName,
                            isSystemPhotoPicker = false
                        )
                    )
                    Toast.makeText(
                        context,
                        context.getString(R.string.default_picker_saved_toast, app.label),
                        Toast.LENGTH_SHORT
                    ).show()
                }
                launchAppIntent(app)
            },
            onLaunchSystemPhotoPicker = { saveAsDefault ->
                showPickerSheet = false
                if (saveAsDefault) {
                    onSaveDefaultPicker(
                        DefaultPickerPreference(isSystemPhotoPicker = true)
                    )
                    Toast.makeText(
                        context,
                        context.getString(
                            R.string.default_picker_saved_toast,
                            context.getString(R.string.picker_system_photo_picker)
                        ),
                        Toast.LENGTH_SHORT
                    ).show()
                }
                launchSystemPhotoPicker()
            },
            onLaunchPdfPicker = {
                showPickerSheet = false
                launchPdfPicker()
            },
            onDismiss = { showPickerSheet = false }
        )
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.gallery_title),
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                actions = {
                    IconButton(
                        onClick = launchMediaPicker,
                        modifier = Modifier.testTag("add_images_button_top")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = stringResource(R.string.cd_add_images)
                        )
                    }
                    Box {
                        IconButton(onClick = { showMenu = !showMenu }) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = stringResource(R.string.cd_menu)
                            )
                        }
                        DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_keep_history)) },
                                onClick = onToggleKeepHistory,
                                trailingIcon = {
                                    Switch(
                                        checked = keepHistory,
                                        onCheckedChange = { onToggleKeepHistory() }
                                    )
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_use_pattern_pin)) },
                                onClick = onToggleUseDeviceCredentialOnly,
                                trailingIcon = {
                                    Switch(
                                        checked = useDeviceCredentialOnly,
                                        onCheckedChange = { onToggleUseDeviceCredentialOnly() }
                                    )
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_skip_auth_on_share)) },
                                onClick = onToggleSkipAuthOnShare,
                                trailingIcon = {
                                    Switch(
                                        checked = skipAuthOnShare,
                                        onCheckedChange = { onToggleSkipAuthOnShare() }
                                    )
                                }
                            )

                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_mute_notifications)) },
                                onClick = onToggleMuteNotifications,
                                trailingIcon = {
                                    Switch(
                                        checked = muteNotifications,
                                        onCheckedChange = { onToggleMuteNotifications() }
                                    )
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_lockscreen_notification_settings)) },
                                onClick = {
                                    showMenu = false
                                    showLockscreenNotifDialog = true
                                },
                                leadingIcon = {
                                    Icon(Icons.Default.NotificationsOff, contentDescription = null)
                                },
                                modifier = Modifier.testTag("menu_lockscreen_notification_settings")
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_change_picker_app)) },
                                onClick = {
                                    showMenu = false
                                    showPickerSheet = true
                                },
                                leadingIcon = {
                                    Icon(Icons.Default.PhotoLibrary, contentDescription = null)
                                },
                                modifier = Modifier.testTag("menu_change_picker_app")
                            )
                            if (defaultPicker.isSet) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.menu_reset_default_picker)) },
                                    onClick = {
                                        showMenu = false
                                        onSaveDefaultPicker(DefaultPickerPreference())
                                        Toast.makeText(
                                            context,
                                            context.getString(R.string.default_picker_reset_toast),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Default.RestartAlt, contentDescription = null)
                                    },
                                    modifier = Modifier.testTag("menu_reset_default_picker")
                                )
                            }
                            HorizontalDivider()

                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_add_pdf)) },
                                onClick = {
                                    showMenu = false
                                    launchPdfPicker()
                                },
                                leadingIcon = {
                                    Icon(Icons.Default.PictureAsPdf, contentDescription = null)
                                },
                                modifier = Modifier.testTag("menu_add_pdf")
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_saved_checks)) },
                                onClick = {
                                    showMenu = false
                                    showSavedChecksSheet = true
                                },
                                leadingIcon = {
                                    Icon(Icons.Default.Bookmark, contentDescription = null)
                                },
                                modifier = Modifier.testTag("menu_saved_checks")
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_select_all)) },
                                onClick = {
                                    showMenu = false
                                    gridImages.filter { !it.isSelected }.forEach { onToggleSelection(it.id) }
                                },
                                leadingIcon = {
                                    Icon(Icons.Default.SelectAll, contentDescription = null)
                                }
                            )
                            if (selectedCount > 0) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.menu_share_selected)) },
                                    onClick = {
                                        showMenu = false
                                        onShareMedia(gridImages.filter { it.isSelected })
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Default.Share, contentDescription = null)
                                    },
                                    modifier = Modifier.testTag("menu_share_selected")
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.menu_delete_selected)) },
                                    onClick = {
                                        showMenu = false
                                        val ids = gridImages.filter { it.isSelected }.map { it.id }
                                        if (ids.isNotEmpty()) {
                                            pendingDeleteMediaIds = ids
                                        }
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Default.Delete, contentDescription = null)
                                    },
                                    modifier = Modifier.testTag("menu_delete_selected")
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    titleContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
        },
        bottomBar = {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                tonalElevation = 8.dp,
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = stringResource(R.string.gallery_power_off_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    Button(
                        onClick = onStartSecureMode,
                        modifier = Modifier
                            .fillMaxWidth(0.95f)
                            .widthIn(max = 420.dp)
                            .heightIn(min = 52.dp)
                            .testTag("start_secure_button"),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        ),
                        shape = RoundedCornerShape(26.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = stringResource(R.string.slideshow_start),
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        Text(
                            text = stringResource(R.string.slideshow_start),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (showLockscreenNotifWarning) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("gallery_lockscreen_notif_warning")
                ) {
                    Column(
                        modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.NotificationsOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.lockscreen_notif_warning_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.lockscreen_notif_warning_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = onDismissLockscreenNotifWarning,
                                modifier = Modifier.testTag("banner_dismiss_lockscreen_notif_warning_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.close_button),
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                            TextButton(
                                onClick = onOpenLockscreenNotificationSettings,
                                modifier = Modifier.testTag("banner_open_lockscreen_notif_settings_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.open_settings_button),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }
            }

            if (markedItems.isNotEmpty()) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("marked_review_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.marked_banner_title, markedItems.size),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.marked_banner_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = { showClearMarkedConfirmDialog = true },
                                modifier = Modifier.testTag("clear_marked_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.marked_clear_action),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            TextButton(
                                onClick = onSaveMarkedSession,
                                modifier = Modifier.testTag("save_marked_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.save_current_checks),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            TextButton(
                                onClick = {
                                    reviewSheetItems = markedItems
                                    reviewSheetFromSavedSession = false
                                },
                                modifier = Modifier.testTag("open_marked_review_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.marked_review_action),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }
            }

            if (savedSessions.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showSavedChecksSheet = true }
                        .testTag("saved_checks_shortcut_card")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Bookmark,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.saved_checks_banner_title, savedSessions.size),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.saved_checks_banner_action),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            if (gridImages.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = stringResource(R.string.empty_gallery_title),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.outline
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.empty_gallery_subtitle_with_pdf),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.outline,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(24.dp))
                        Button(
                            onClick = launchMediaPicker,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("add_images_button_empty")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = stringResource(R.string.cd_add_images)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.add_images_button))
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = launchPdfPicker,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("add_pdf_button_empty")
                        ) {
                            Icon(
                                imageVector = Icons.Default.PictureAsPdf,
                                contentDescription = stringResource(R.string.cd_pdf),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.add_pdf_button))
                        }
                    }
                }
            } else {
            // よく使う操作は画面上にも出す
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                val selected = gridImages.filter { it.isSelected }
                val allSelected = selected.size == gridImages.size
                val compact = PaddingValues(horizontal = 4.dp)
                OutlinedButton(
                    onClick = {
                        gridImages.filter { it.isSelected == allSelected }.forEach { onToggleSelection(it.id) }
                    },
                    contentPadding = compact,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    Text(
                        stringResource(if (allSelected) R.string.btn_deselect_all else R.string.menu_select_all),
                        maxLines = 1
                    )
                }
                OutlinedButton(
                    onClick = { onShareMedia(selected) },
                    enabled = selected.isNotEmpty(),
                    contentPadding = compact,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.btn_share), maxLines = 1)
                }
                OutlinedButton(
                    onClick = { pendingDeleteMediaIds = selected.map { it.id } },
                    enabled = selected.isNotEmpty(),
                    contentPadding = compact,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.btn_delete), maxLines = 1)
                }
            }
            LazyVerticalGrid(
                // 画面幅に応じて列数を増やす（スマホ縦は3列、タブレットや折りたたみを開いた時は5列以上）
                columns = GridCells.Adaptive(minSize = 112.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(gridImages, key = { it.id }) { image ->
                    var showItemMenu by remember { mutableStateOf(false) }
                    Box(
                        modifier = Modifier
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .combinedClickable(
                                onClick = { onToggleSelection(image.id) },
                                onLongClick = { showItemMenu = true }
                            )
                    ) {
                        if (image.isText || image.isWord || image.isExcel || image.isSlides) {
                            TextFileThumbnail(
                                uri = image.uri,
                                modifier = Modifier.fillMaxSize()
                            )
                            Text(
                                text = image.displayName ?: stringResource(R.string.text_default_name),
                                color = Color.White,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .background(Color.Black.copy(alpha = 0.65f))
                                    .padding(horizontal = 6.dp, vertical = 3.dp)
                            )
                        } else if (image.isPdf) {
                            PdfThumbnail(
                                uri = image.uri,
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
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = image.displayName?.removeSuffix(".pdf")?.removeSuffix(".PDF")
                                        ?.ifBlank { null }
                                        ?: stringResource(R.string.pdf_default_name),
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        } else {
                            AsyncImage(
                                model = image.uri,
                                contentDescription = "Gallery Image Preview",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )

                            if (image.isVideo) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = stringResource(R.string.cd_video),
                                    tint = Color.White,
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(4.dp)
                                        .size(24.dp)
                                        .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                                )
                            }
                        }

                        if (image.id in markedIds) {
                            Surface(
                                color = MaterialTheme.colorScheme.primary,
                                shape = CircleShape,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(bottom = if (image.isPdf || image.isText || image.isWord || image.isExcel || image.isSlides) 22.dp else 4.dp, end = 4.dp)
                                    .size(22.dp)
                                    .testTag("grid_marked_badge_${image.id}")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Share,
                                        contentDescription = stringResource(R.string.cd_marked_badge),
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }

                        // 長押しメニュー
                        DropdownMenu(expanded = showItemMenu, onDismissRequest = { showItemMenu = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.btn_toggle_selection)) },
                                leadingIcon = { Icon(Icons.Default.SelectAll, contentDescription = null) },
                                onClick = { showItemMenu = false; onToggleSelection(image.id) }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.btn_share)) },
                                leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                                onClick = { showItemMenu = false; onShareMedia(listOf(image)) }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.btn_delete)) },
                                leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                                onClick = { showItemMenu = false; pendingDeleteMediaIds = listOf(image.id) }
                            )
                        }

                        // Selection overlay
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    if (image.isSelected) Color.Black.copy(alpha = 0.2f)
                                    else Color.Transparent
                                )
                        )

                        IconButton(
                            onClick = { onToggleSelection(image.id) },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                                .size(32.dp)
                                .background(Color.Black.copy(alpha = 0.4f), CircleShape)
                        ) {
                            Icon(
                                imageVector = if (image.isSelected) Icons.Filled.CheckCircle else Icons.Outlined.CheckCircle,
                                contentDescription = stringResource(R.string.cd_selection_state),
                                tint = if (image.isSelected) MaterialTheme.colorScheme.primary else Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }
            }
        }
        }
    }
}