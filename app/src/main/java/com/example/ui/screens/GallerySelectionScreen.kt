package com.example.ui.screens

import android.app.Activity
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SelectAll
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import com.example.DefaultPickerPreference
import com.example.GalleryMedia
import com.example.MediaPickerApp
import com.example.R
import com.example.extractUrisFromPickerResult
import com.example.queryGalleryPickerApps
import com.example.ui.components.GalleryAppPickerSheet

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

    val selectedCount = images.count { it.isSelected }
    var showMenu by remember { mutableStateOf(false) }
    var showLockscreenNotifDialog by remember { mutableStateOf(false) }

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
                                text = { Text(stringResource(R.string.menu_select_all)) },
                                onClick = {
                                    showMenu = false
                                    images.filter { !it.isSelected }.forEach { onToggleSelection(it.id) }
                                },
                                leadingIcon = {
                                    Icon(Icons.Default.SelectAll, contentDescription = null)
                                }
                            )
                            if (selectedCount > 0) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.menu_delete_selected)) },
                                    onClick = {
                                        showMenu = false
                                        onDeleteImages(images.filter { it.isSelected }.map { it.id })
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Default.Delete, contentDescription = null)
                                    }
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

            if (images.isEmpty()) {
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
                        text = stringResource(R.string.empty_gallery_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.outline,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                    Button(
                        onClick = launchMediaPicker,
                        modifier = Modifier.testTag("add_images_button_empty")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = stringResource(R.string.cd_add_images)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.add_images_button))
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(images, key = { it.id }) { image ->
                    Box(
                        modifier = Modifier
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .combinedClickable(
                                onClick = { onToggleSelection(image.id) },
                                onLongClick = { onToggleSelection(image.id) }
                            )
                    ) {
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
