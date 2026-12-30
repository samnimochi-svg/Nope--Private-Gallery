package com.example

import android.app.ActivityManager
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.provider.Settings
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import coil.Coil
import coil.ImageLoader
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.decode.VideoFrameDecoder
import com.example.ui.screens.GallerySelectionScreen
import com.example.ui.screens.SecureSlideshowScreen
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {

    private lateinit var mediaRepository: MediaRepository
    private lateinit var markedHistoryRepository: MarkedHistoryRepository
    private lateinit var viewModel: MainViewModel
    private lateinit var dnd: DndController
    private var isAuthenticating = false
    private var muteNotifications by mutableStateOf(false)
    private var lockscreenNotifExposed by mutableStateOf(false)
    private var dismissLockscreenNotifWarning by mutableStateOf(false)
    private var pendingAuthSuccess: (() -> Unit)? = null
    private var pendingAuthCancel: (() -> Unit)? = null

    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    viewModel.isPickingMedia = false
                    if (viewModel.isSecureModeActive) {
                        returnToTopScreen(lockApp = true)
                    } else {
                        if (checkIsAppPinned()) {
                            tryStopLockTask()
                            viewModel.isAppPinned = false
                        }
                        viewModel.isAppUnlocked = false
                        viewModel.wasLockedByScreenOff = isDeviceSecure()
                    }
                }
                Intent.ACTION_USER_PRESENT -> {
                    // Treat device unlock as app unlock only when the device actually has a screen lock configured
                    if (isDeviceSecure() && !viewModel.isSecureModeActive && !viewModel.pendingStartSecureFromShare) {
                        viewModel.isAppUnlocked = true
                        viewModel.wasLockedByScreenOff = false
                    }
                }
            }
        }
    }

    private val confirmCredentialLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val callback = pendingAuthSuccess
            pendingAuthSuccess = null
            pendingAuthCancel = null
            callback?.invoke()
        } else {
            pendingAuthSuccess = null
            val cancelCallback = pendingAuthCancel
            pendingAuthCancel = null
            cancelCallback?.invoke()
            Toast.makeText(
                applicationContext,
                getString(R.string.auth_failed),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Protect screen content in recent apps overview
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)

        val screenFilter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(
            this,
            screenStateReceiver,
            screenFilter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        mediaRepository = MediaRepository(this)
        markedHistoryRepository = MarkedHistoryRepository(this)
        viewModel = ViewModelProvider(this)[MainViewModel::class.java]

        dnd = DndController(this)
        muteNotifications = dnd.isEnabledBySetting
        refreshLockscreenNotificationStatus()
        // 前回、強制終了などで戻せなかった場合の後始末
        if (!viewModel.isSecureModeActive) dnd.disable()

        if (!viewModel.isInitialized) {
            val prefs = getSharedPreferences("settings", Context.MODE_PRIVATE)
            viewModel.keepHistory = prefs.getBoolean("keepHistory", true)
            viewModel.useDeviceCredentialOnly = prefs.getBoolean("useDeviceCredentialOnly", false)
            viewModel.skipAuthOnShare = prefs.getBoolean("skipAuthOnShare", false)
            viewModel.pdfSinglePageMode = prefs.getBoolean("pdfSinglePageMode", false)
            val savedPickerPkg = prefs.getString("defaultPickerPackage", null)
            val savedPickerIsSystem = prefs.getBoolean("defaultPickerIsSystem", false)
            viewModel.defaultPicker = DefaultPickerPreference(
                packageName = if (savedPickerIsSystem) null else savedPickerPkg,
                isSystemPhotoPicker = savedPickerIsSystem
            )

            val loadedMedia = mediaRepository.getHistory()
            val validIds = loadedMedia.map { it.id }.toSet()
            val storedActive = markedHistoryRepository.loadActiveMarks().filter { it in validIds }
            val storedSessions = markedHistoryRepository.pruneMissing(
                validMediaIds = validIds,
                sessions = markedHistoryRepository.loadSavedSessions()
            )
            viewModel.markedMediaIds.addAll(storedActive)
            markedHistoryRepository.saveActiveMarks(storedActive)
            viewModel.savedMarkedSessions.addAll(storedSessions)

            if (!viewModel.keepHistory) {
                val protectedIds = getProtectedMediaIds()
                val removableIds = loadedMedia.map { it.id }.filterNot { it in protectedIds }
                if (removableIds.isNotEmpty()) {
                    lifecycleScope.launch {
                        mediaRepository.deleteMedia(removableIds)
                    }
                }
                viewModel.galleryImages.addAll(loadedMedia.filter { it.id in protectedIds })
                hideFromTopHistory(protectedIds)
            } else {
                viewModel.galleryImages.addAll(loadedMedia)
            }
            viewModel.isInitialized = true
        }

        val imageLoader = ImageLoader.Builder(this)
            .components {
                if (Build.VERSION.SDK_INT >= 28) {
                    add(ImageDecoderDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
                add(VideoFrameDecoder.Factory())
            }
            .allowRgb565(false)
            .build()
        Coil.setImageLoader(imageLoader)

        enableEdgeToEdge()
        handleIntent(intent)
        if (!viewModel.isSecureModeActive && !viewModel.pendingStartSecureFromShare && isDeviceSecure() && !isKeyguardLocked()) {
            viewModel.isAppUnlocked = true
            viewModel.wasLockedByScreenOff = false
        }

        setContent {
            val view = LocalView.current
            val window = (view.context as? android.app.Activity)?.window
            LaunchedEffect(viewModel.isSecureModeActive) {
                if (window != null) {
                    val insetsController = WindowCompat.getInsetsController(window, window.decorView)
                    if (viewModel.isSecureModeActive) {
                        insetsController.hide(WindowInsetsCompat.Type.systemBars())
                        insetsController.systemBarsBehavior =
                            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    } else {
                        insetsController.show(WindowInsetsCompat.Type.systemBars())
                    }
                }
            }

            MyApplicationTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    if (!viewModel.isAppUnlocked) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.background)
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = 480.dp)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.ic_nope_icon),
                                    contentDescription = stringResource(R.string.app_name),
                                    modifier = Modifier
                                        .size(76.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                Text(
                                    text = stringResource(R.string.app_name),
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = stringResource(R.string.auth_subtitle_startup),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(24.dp))
                                Button(
                                    onClick = { promptAppUnlock() },
                                    modifier = Modifier
                                        .fillMaxWidth(0.7f)
                                        .height(48.dp)
                                        .testTag("unlock_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.LockOpen,
                                        contentDescription = null,
                                        modifier = Modifier.padding(end = 8.dp)
                                    )
                                    Text(stringResource(R.string.unlock_button_label))
                                }
                                Spacer(modifier = Modifier.height(32.dp))
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("startup_power_off_notice")
                                ) {
                                    Column(modifier = Modifier.padding(16.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Default.PowerSettingsNew,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = stringResource(R.string.power_off_unlock_title),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(
                                            text = stringResource(R.string.power_off_unlock_desc),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (lockscreenNotifExposed) {
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Card(
                                        colors = CardDefaults.cardColors(
                                            containerColor = MaterialTheme.colorScheme.errorContainer
                                        ),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("startup_lockscreen_notif_warning")
                                    ) {
                                        Column(modifier = Modifier.padding(16.dp)) {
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
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text(
                                                text = stringResource(R.string.lockscreen_notif_warning_desc),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onErrorContainer
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        LaunchedEffect(Unit) {
                            // Only prompt app auth when device keyguard is unlocked and either a share launch requires auth or device has no screen lock
                            if (!isKeyguardLocked() && (viewModel.pendingStartSecureFromShare || !isDeviceSecure())) {
                                promptAppUnlock()
                            }
                        }
                    } else if (viewModel.isSecureModeActive) {
                        SecureSlideshowScreen(
                            imageUris = viewModel.secureImages.toList(),
                            isAppPinned = viewModel.isAppPinned,
                            markedIds = viewModel.markedMediaIds.toSet(),
                            onToggleMark = { id -> toggleMark(id) },
                            pdfSinglePageMode = viewModel.pdfSinglePageMode,
                            onTogglePdfSinglePageMode = {
                                viewModel.pdfSinglePageMode = !viewModel.pdfSinglePageMode
                                getSharedPreferences("settings", Context.MODE_PRIVATE)
                                    .edit()
                                    .putBoolean("pdfSinglePageMode", viewModel.pdfSinglePageMode)
                                    .apply()
                            },
                            onRequestPin = { startPinning() },
                            onCheckPinState = {
                                refreshPinState()
                            },
                            onUnlockRequested = {
                                authenticateAndUnlock {
                                    returnToTopScreen(lockApp = false)
                                }
                            }
                        )
                    } else {
                        GallerySelectionScreen(
                            images = viewModel.galleryImages.toList(),
                            keepHistory = viewModel.keepHistory,
                            useDeviceCredentialOnly = viewModel.useDeviceCredentialOnly,
                            skipAuthOnShare = viewModel.skipAuthOnShare,
                            defaultPicker = viewModel.defaultPicker,
                            onToggleKeepHistory = {
                                viewModel.keepHistory = !viewModel.keepHistory
                                getSharedPreferences("settings", Context.MODE_PRIVATE)
                                    .edit()
                                    .putBoolean("keepHistory", viewModel.keepHistory)
                                    .apply()
                                if (!viewModel.keepHistory) {
                                    hideFromTopHistory(getProtectedMediaIds())
                                }
                            },
                            onToggleUseDeviceCredentialOnly = {
                                viewModel.useDeviceCredentialOnly = !viewModel.useDeviceCredentialOnly
                                getSharedPreferences("settings", Context.MODE_PRIVATE)
                                    .edit()
                                    .putBoolean("useDeviceCredentialOnly", viewModel.useDeviceCredentialOnly)
                                    .apply()
                            },
                            onToggleSkipAuthOnShare = {
                                viewModel.skipAuthOnShare = !viewModel.skipAuthOnShare
                                getSharedPreferences("settings", Context.MODE_PRIVATE)
                                    .edit()
                                    .putBoolean("skipAuthOnShare", viewModel.skipAuthOnShare)
                                    .apply()
                            },
                            muteNotifications = muteNotifications,
                            onToggleMuteNotifications = { toggleMuteNotifications() },
                            showLockscreenNotifWarning = lockscreenNotifExposed && !dismissLockscreenNotifWarning,
                            onDismissLockscreenNotifWarning = { dismissLockscreenNotifWarning = true },
                            onOpenLockscreenNotificationSettings = { openLockscreenNotificationSettings() },
                            markedIds = viewModel.markedMediaIds.toSet(),
                            hiddenFromHistoryIds = viewModel.hiddenFromHistoryIds.toSet(),
                            savedSessions = viewModel.savedMarkedSessions.toList(),
                            autoOpenMarkedReview = viewModel.showMarkedReviewOnReturn,
                            onAutoOpenMarkedReviewConsumed = { viewModel.showMarkedReviewOnReturn = false },
                            onToggleMark = { id -> toggleMark(id) },
                            onClearMarked = { clearActiveMarks() },
                            onSaveMarkedSession = { persistCurrentMarksAsSession(showToast = true) },
                            onOpenSavedSession = { session -> openSavedSession(session) },
                            onDeleteSavedSession = { sessionId -> deleteSavedSession(sessionId) },
                            onShareMedia = { items -> shareMediaItems(items) },
                            onSaveDefaultPicker = { pref ->
                                viewModel.defaultPicker = pref
                                val editor = getSharedPreferences("settings", Context.MODE_PRIVATE).edit()
                                if (pref.isSystemPhotoPicker) {
                                    editor.remove("defaultPickerPackage")
                                    editor.putBoolean("defaultPickerIsSystem", true)
                                } else if (!pref.packageName.isNullOrBlank()) {
                                    editor.putString("defaultPickerPackage", pref.packageName)
                                    editor.putBoolean("defaultPickerIsSystem", false)
                                } else {
                                    editor.remove("defaultPickerPackage")
                                    editor.remove("defaultPickerIsSystem")
                                }
                                editor.apply()
                            },
                            onAddImages = { uris ->
                                lifecycleScope.launch {
                                    uris.forEach { uri ->
                                        val media = mediaRepository.saveMedia(uri)
                                        if (media != null) {
                                            val existing = viewModel.galleryImages.firstOrNull { it.uri == media.uri }
                                            if (existing == null) {
                                                viewModel.galleryImages.add(0, media)
                                                viewModel.hiddenFromHistoryIds.remove(media.id)
                                            } else {
                                                viewModel.hiddenFromHistoryIds.remove(existing.id)
                                            }
                                        }
                                    }
                                }
                            },
                            onMediaPickerLaunching = {
                                viewModel.isPickingMedia = true
                            },
                            onMediaPickerFinished = {
                                viewModel.isPickingMedia = false
                            },
                            onToggleSelection = { id ->
                                val index = viewModel.galleryImages.indexOfFirst { it.id == id }
                                if (index != -1) {
                                    val item = viewModel.galleryImages[index]
                                    viewModel.galleryImages[index] = item.copy(isSelected = !item.isSelected)
                                }
                            },
                            onDeleteImages = { ids ->
                                lifecycleScope.launch {
                                    mediaRepository.deleteMedia(ids)
                                    viewModel.galleryImages.removeAll { it.id in ids }
                                    viewModel.hiddenFromHistoryIds.removeAll { it in ids }
                                    viewModel.markedMediaIds.removeAll { it in ids }
                                    markedHistoryRepository.saveActiveMarks(viewModel.markedMediaIds.toList())
                                    val validIds = viewModel.galleryImages.map { it.id }.toSet()
                                    val pruned = markedHistoryRepository.pruneMissing(
                                        validMediaIds = validIds,
                                        sessions = viewModel.savedMarkedSessions.toList()
                                    )
                                    viewModel.savedMarkedSessions.clear()
                                    viewModel.savedMarkedSessions.addAll(pruned)
                                }
                            },
                            onStartSecureMode = {
                                val selectedMedia = viewModel.galleryImages.filter {
                                    it.isSelected && (viewModel.keepHistory || it.id !in viewModel.hiddenFromHistoryIds)
                                }
                                if (selectedMedia.isNotEmpty()) {
                                    clearActiveMarks()
                                    viewModel.currentViewingSessionId = null
                                    viewModel.showMarkedReviewOnReturn = false
                                    viewModel.pendingStartSecureFromShare = false
                                    viewModel.wasLockedByScreenOff = false
                                    viewModel.secureImages.clear()
                                    viewModel.secureImages.addAll(selectedMedia)
                                    viewModel.isSecureModeActive = true
                                    startPinning()
                                } else {
                                    Toast.makeText(
                                        this@MainActivity,
                                        getString(R.string.select_media_prompt),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val isInteractive = pm?.isInteractive ?: true
        val isLockedOrScreenOff = !isInteractive || (isKeyguardLocked() && !isAuthenticating)
        if (isLockedOrScreenOff) {
            if (viewModel.isSecureModeActive && !isChangingConfigurations) {
                returnToTopScreen(lockApp = true)
            } else if (!isChangingConfigurations) {
                if (checkIsAppPinned()) {
                    tryStopLockTask()
                    viewModel.isAppPinned = false
                }
                viewModel.isAppUnlocked = false
                viewModel.wasLockedByScreenOff = isDeviceSecure()
            }
        } else if (!isDeviceSecure() && !viewModel.isPickingMedia && !isAuthenticating && !isChangingConfigurations) {
            // Keep app lock active across app switches when no device lock is set
            viewModel.isAppUnlocked = false
            viewModel.wasLockedByScreenOff = false
        }
        // 固定されていない状態でアプリを離れたら通知を戻す
        if (!isChangingConfigurations && !isAuthenticating && !checkIsAppPinned()) {
            dnd.disable()
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.isPickingMedia = false
        val keyguardLocked = isKeyguardLocked()
        viewModel.isAppPinned = checkIsAppPinned()
        refreshLockscreenNotificationStatus()
        if (keyguardLocked && !isAuthenticating && !isChangingConfigurations) {
            if (viewModel.isSecureModeActive) {
                returnToTopScreen(lockApp = true)
            } else if (viewModel.isAppPinned) {
                tryStopLockTask()
                viewModel.isAppPinned = false
            }
        }
        if (!viewModel.isSecureModeActive) {
            if (keyguardLocked) {
                viewModel.isAppUnlocked = false
            } else if (isDeviceSecure() && !viewModel.pendingStartSecureFromShare) {
                // Device is secured and unlocked -> go directly to the app top screen
                viewModel.isAppUnlocked = true
                viewModel.wasLockedByScreenOff = false
            }
        } else if (viewModel.isAppUnlocked && !isAuthenticating && !keyguardLocked) {
            startPinning()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            refreshPinState()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) {
            if (viewModel.markedMediaIds.isNotEmpty()) {
                persistCurrentMarksAsSession(showToast = false)
            }
            dnd.disable()
        }
        try {
            unregisterReceiver(screenStateReceiver)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
        if (viewModel.isSecureModeActive && viewModel.isAppUnlocked && !isAuthenticating &&
            !isKeyguardLocked() && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        ) {
            startPinning()
        }
    }

    @Suppress("DEPRECATION")
    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action

        if (action == Intent.ACTION_SEND || action == Intent.ACTION_SEND_MULTIPLE || action == Intent.ACTION_VIEW) {
            val uris = mutableListOf<Uri>()

            val clipData = intent.clipData
            if (clipData != null) {
                for (i in 0 until clipData.itemCount) {
                    clipData.getItemAt(i).uri?.let { uris.add(it) }
                }
            }

            if (uris.isEmpty()) {
                if (Intent.ACTION_SEND == action) {
                    intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.let { uris.add(it) }
                } else if (Intent.ACTION_SEND_MULTIPLE == action) {
                    val list = intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                    if (list != null) {
                        uris.addAll(list)
                    }
                } else if (Intent.ACTION_VIEW == action) {
                    intent.data?.let { uris.add(it) }
                }
            }

            val uniqueUris = uris.filter { it != Uri.EMPTY }.filter { uri ->
                val mimeType = contentResolver.getType(uri) ?: intent.type
                val uriLower = uri.toString().lowercase()
                mimeType?.startsWith("image/") == true ||
                    mimeType?.startsWith("video/") == true ||
                    mimeType == "application/pdf" ||
                    uriLower.endsWith(".pdf")
            }.distinct()

            if (uniqueUris.isNotEmpty()) {
                // Clear handled share/view intent so activity recreation cannot re-enter pinning automatically
                setIntent(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER))
                viewModel.isLaunchedFromShare = true
                viewModel.wasLockedByScreenOff = false
                if (viewModel.skipAuthOnShare) {
                    viewModel.pendingStartSecureFromShare = false
                    viewModel.isAppUnlocked = true
                } else {
                    viewModel.pendingStartSecureFromShare = true
                }
                lifecycleScope.launch {
                    val savedMedia = uniqueUris.mapNotNull { mediaRepository.saveMedia(it) }
                    savedMedia.forEach {
                        if (viewModel.galleryImages.none { existing -> existing.uri == it.uri }) {
                            viewModel.galleryImages.add(0, it)
                        }
                    }
                    if (savedMedia.isNotEmpty()) {
                        clearActiveMarks()
                        viewModel.currentViewingSessionId = null
                        viewModel.showMarkedReviewOnReturn = false
                        viewModel.secureImages.clear()
                        viewModel.secureImages.addAll(savedMedia)
                        viewModel.isSecureModeActive = true
                        if (viewModel.isAppUnlocked) {
                            viewModel.pendingStartSecureFromShare = false
                            if (!isKeyguardLocked() && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                                startPinning()
                            }
                        }
                        Toast.makeText(
                            this@MainActivity,
                            getString(R.string.media_received, savedMedia.size),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }
    }

    private fun isDeviceSecure(): Boolean {
        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return false
        return km.isDeviceSecure
    }

    private fun isKeyguardLocked(): Boolean {
        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return false
        return km.isKeyguardLocked
    }

    private fun checkIsAppPinned(): Boolean {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
        return am.lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE
    }

    private fun refreshPinState() {
        val pinned = checkIsAppPinned()
        // 認証のためにアプリ自身が固定を外している間は、通知を戻さない
        if (viewModel.isAppPinned && !pinned && !isAuthenticating) {
            dnd.disable()
        }
        viewModel.isAppPinned = pinned
    }

    private fun toggleMuteNotifications() {
        muteNotifications = !muteNotifications
        dnd.isEnabledBySetting = muteNotifications
        if (muteNotifications && !dnd.hasAccess) {
            Toast.makeText(this, R.string.dnd_access_needed, Toast.LENGTH_LONG).show()
            viewModel.isPickingMedia = true // 設定画面から戻っても再認証にしない
            try {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            } catch (e: Exception) {
                viewModel.isPickingMedia = false
                e.printStackTrace()
            }
        }
    }

    private fun openLockscreenNotificationSettings() {
        val candidates = listOf(
            Intent("android.settings.NOTIFICATION_SETTINGS"),
            Intent("android.settings.LOCKSCREEN_SETTINGS"),
            Intent(Settings.ACTION_SECURITY_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        viewModel.isPickingMedia = true // 設定画面から戻っても再認証にしない
        for (intent in candidates) {
            val launched = runCatching {
                startActivity(intent)
                true
            }.getOrDefault(false)
            if (launched) return
        }
        viewModel.isPickingMedia = false
    }

    private fun refreshLockscreenNotificationStatus() {
        val exposed = checkLockscreenNotificationStatus(this) == LockscreenNotificationStatus.CONTENT_VISIBLE
        lockscreenNotifExposed = exposed
        if (!exposed) {
            dismissLockscreenNotifWarning = false
        }
    }

    private fun toggleMark(id: String) {
        if (id in viewModel.markedMediaIds) {
            viewModel.markedMediaIds.remove(id)
        } else {
            viewModel.markedMediaIds.add(id)
        }
        markedHistoryRepository.saveActiveMarks(viewModel.markedMediaIds.toList())
        if (viewModel.isSecureModeActive) {
            if (viewModel.markedMediaIds.isNotEmpty()) {
                // Persist immediately into the single active viewing session so power-off/kill never loses checks
                persistCurrentMarksAsSession(showToast = false)
            } else {
                val emptySessionId = viewModel.currentViewingSessionId
                if (emptySessionId != null) {
                    deleteSavedSession(emptySessionId)
                    viewModel.currentViewingSessionId = null
                }
            }
        }
    }

    private fun clearActiveMarks() {
        viewModel.markedMediaIds.clear()
        markedHistoryRepository.saveActiveMarks(emptyList())
    }

    private fun getProtectedMediaIds(): Set<String> {
        val fromActive = viewModel.markedMediaIds.toSet()
        val fromSessions = viewModel.savedMarkedSessions.flatMap { it.mediaIds }.toSet()
        return fromActive + fromSessions
    }

    private fun hideFromTopHistory(ids: Set<String>) {
        if (ids.isEmpty()) return
        ids.forEach { id ->
            if (id !in viewModel.hiddenFromHistoryIds) {
                viewModel.hiddenFromHistoryIds.add(id)
            }
        }
        for (i in viewModel.galleryImages.indices) {
            val item = viewModel.galleryImages[i]
            if (item.id in ids && item.isSelected) {
                viewModel.galleryImages[i] = item.copy(isSelected = false)
            }
        }
    }

    private fun applyHistoryRetentionAfterViewing() {
        val protectedIds = getProtectedMediaIds()
        hideFromTopHistory(protectedIds)
        val removableIds = viewModel.galleryImages.map { it.id }.filterNot { it in protectedIds }
        if (removableIds.isNotEmpty()) {
            lifecycleScope.launch {
                mediaRepository.deleteMedia(removableIds)
                viewModel.galleryImages.removeAll { it.id in removableIds }
                viewModel.hiddenFromHistoryIds.removeAll { it in removableIds }
            }
        }
    }

    private fun persistCurrentMarksAsSession(showToast: Boolean) {
        val ids = viewModel.markedMediaIds.toList()
        if (ids.isEmpty()) return
        val (savedId, updated) = markedHistoryRepository.recordSession(
            mediaIds = ids,
            existing = viewModel.savedMarkedSessions.toList(),
            sessionId = viewModel.currentViewingSessionId
        )
        viewModel.currentViewingSessionId = savedId
        viewModel.savedMarkedSessions.clear()
        viewModel.savedMarkedSessions.addAll(updated)
        if (showToast) {
            Toast.makeText(this, R.string.saved_checks_saved_toast, Toast.LENGTH_SHORT).show()
        }
    }

    private fun openSavedSession(session: SavedMarkedSession) {
        val validIds = viewModel.galleryImages.map { it.id }.toSet()
        val ids = session.mediaIds.filter { it in validIds }
        viewModel.currentViewingSessionId = session.id
        viewModel.markedMediaIds.clear()
        viewModel.markedMediaIds.addAll(ids)
        markedHistoryRepository.saveActiveMarks(ids)
    }

    private fun deleteSavedSession(sessionId: String) {
        val target = viewModel.savedMarkedSessions.firstOrNull { it.id == sessionId } ?: return
        val deletedIds = target.mediaIds.toSet()
        val next = viewModel.savedMarkedSessions.filterNot { it.id == sessionId }
        viewModel.savedMarkedSessions.clear()
        viewModel.savedMarkedSessions.addAll(next)
        markedHistoryRepository.saveSessions(next)
        if (!viewModel.keepHistory) {
            val protectedIds = getProtectedMediaIds()
            // Only prune hidden media that belonged exclusively to the deleted session;
            // never delete files currently shown or selected on the top screen.
            val removableIds = deletedIds.filter { id ->
                id !in protectedIds && id in viewModel.hiddenFromHistoryIds
            }
            if (removableIds.isNotEmpty()) {
                lifecycleScope.launch {
                    mediaRepository.deleteMedia(removableIds)
                    viewModel.galleryImages.removeAll { it.id in removableIds }
                    viewModel.hiddenFromHistoryIds.removeAll { it in removableIds }
                }
            }
        }
    }

    private fun shareMediaItems(items: List<GalleryMedia>) {
        if (items.isEmpty()) return
        viewModel.isPickingMedia = true // 共有シートから戻っても再認証にしない
        val launched = launchMediaShareChooser(this, items)
        if (!launched) {
            viewModel.isPickingMedia = false
        }
    }

    private fun tryStopLockTask() {
        try {
            stopLockTask()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun startPinning() {
        if (!viewModel.isSecureModeActive || isAuthenticating) return
        dnd.enable()
        try {
            startLockTask()
        } catch (e: Exception) {
            e.printStackTrace()
        }
        viewModel.isAppPinned = checkIsAppPinned()
    }

    private fun authenticate(
        title: String,
        subtitle: String,
        onSuccess: () -> Unit,
        onCancelOrError: (() -> Unit)? = null
    ) {
        val keyguardManager = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val isDeviceSecure = keyguardManager?.isDeviceSecure == true

        if (!isDeviceSecure) {
            Toast.makeText(
                applicationContext,
                getString(R.string.no_lock_set_warning),
                Toast.LENGTH_SHORT
            ).show()
            onSuccess()
            return
        }

        // If useDeviceCredentialOnly is selected on Android 10 or lower,
        // use KeyguardManager directly for PIN/Pattern/Password confirmation
        if (viewModel.useDeviceCredentialOnly && Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            launchConfirmDeviceCredential(title, subtitle, onSuccess, onCancelOrError)
            return
        }

        val executor = ContextCompat.getMainExecutor(this)
        val biometricPrompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    // If error indicates no enrolled biometrics or unavailable hardware, fallback to device credentials
                    if (errorCode == BiometricPrompt.ERROR_NO_BIOMETRICS ||
                        errorCode == BiometricPrompt.ERROR_HW_NOT_PRESENT ||
                        errorCode == BiometricPrompt.ERROR_HW_UNAVAILABLE
                    ) {
                        launchConfirmDeviceCredential(title, subtitle, onSuccess, onCancelOrError)
                    } else {
                        if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                            errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                            errorCode != BiometricPrompt.ERROR_CANCELED
                        ) {
                            Toast.makeText(
                                applicationContext,
                                getString(R.string.auth_error, errString),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        onCancelOrError?.invoke()
                    }
                }

                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    onSuccess()
                }

                override fun onAuthenticationFailed() {
                    super.onAuthenticationFailed()
                    Toast.makeText(
                        applicationContext,
                        getString(R.string.auth_failed),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )

        try {
            val promptInfoBuilder = BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val authenticators = if (viewModel.useDeviceCredentialOnly) {
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
                } else {
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
                }
                promptInfoBuilder.setAllowedAuthenticators(authenticators)
            } else {
                @Suppress("DEPRECATION")
                promptInfoBuilder.setDeviceCredentialAllowed(true)
            }

            val promptInfo = promptInfoBuilder.build()
            biometricPrompt.authenticate(promptInfo)
        } catch (e: Exception) {
            e.printStackTrace()
            // Graceful fallback to KeyguardManager on Android 10 or vendor-specific issues
            launchConfirmDeviceCredential(title, subtitle, onSuccess, onCancelOrError)
        }
    }

    @Suppress("DEPRECATION")
    private fun launchConfirmDeviceCredential(
        title: String,
        subtitle: String,
        onSuccess: () -> Unit,
        onCancelOrError: (() -> Unit)? = null
    ) {
        val keyguardManager = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val intent = keyguardManager?.createConfirmDeviceCredentialIntent(title, subtitle)
        if (intent != null) {
            pendingAuthSuccess = onSuccess
            pendingAuthCancel = onCancelOrError
            confirmCredentialLauncher.launch(intent)
        } else {
            // If device cannot confirm credentials, unlock safely
            onSuccess()
        }
    }

    private fun promptAppUnlock() {
        authenticate(
            title = getString(R.string.auth_title_startup),
            subtitle = getString(R.string.auth_subtitle_startup),
            onSuccess = {
                viewModel.wasLockedByScreenOff = false
                if (viewModel.pendingStartSecureFromShare && viewModel.isSecureModeActive) {
                    // Fresh share launch awaiting authentication before entering protected viewing
                    viewModel.pendingStartSecureFromShare = false
                    viewModel.isAppUnlocked = true
                    startPinning()
                } else {
                    // Any other unlock from the app lock screen returns cleanly to the gallery top screen
                    returnToTopScreen(lockApp = false)
                }
            }
        )
    }

    private fun authenticateAndUnlock(onSuccess: () -> Unit) {
        // Stop lock task first so Android 10 does not block the BiometricPrompt
        // with "履歴と戻るの同時長押しで解除してください"
        try {
            stopLockTask()
        } catch (e: Exception) {
            e.printStackTrace()
        }

        isAuthenticating = true
        authenticate(
            title = getString(R.string.auth_title_unlock),
            subtitle = getString(R.string.auth_subtitle_unlock),
            onSuccess = {
                try {
                    stopLockTask()
                } catch (e: Exception) {
                    e.printStackTrace()
                }
                viewModel.isAppPinned = false
                onSuccess()
                isAuthenticating = false
            },
            onCancelOrError = {
                // Only re-pin if still in active foreground viewing mode
                isAuthenticating = false
                if (viewModel.isSecureModeActive && !isKeyguardLocked() &&
                    lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                ) {
                    startPinning()
                } else if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                    dnd.disable()
                }
            }
        )
    }

    private fun returnToTopScreen(lockApp: Boolean) {
        if (viewModel.markedMediaIds.isNotEmpty()) {
            persistCurrentMarksAsSession(showToast = false)
            viewModel.showMarkedReviewOnReturn = true
        }
        tryStopLockTask()
        viewModel.isAppPinned = false
        viewModel.isSecureModeActive = false
        viewModel.isLaunchedFromShare = false
        viewModel.pendingStartSecureFromShare = false
        viewModel.secureImages.clear()
        dnd.disable()
        if (!viewModel.keepHistory) {
            // Keep checked/saved media files only for saved check lists, not as top-screen history
            applyHistoryRetentionAfterViewing()
        }
        if (lockApp) {
            viewModel.isAppUnlocked = false
            viewModel.wasLockedByScreenOff = isDeviceSecure()
        } else {
            viewModel.isAppUnlocked = true
            viewModel.wasLockedByScreenOff = false
        }
    }
}
