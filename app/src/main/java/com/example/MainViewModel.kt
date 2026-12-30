package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel

class MainViewModel : ViewModel() {
    val galleryImages = mutableStateListOf<GalleryMedia>()
    var isSecureModeActive by mutableStateOf(false)
    val secureImages = mutableStateListOf<GalleryMedia>()
    val markedMediaIds = mutableStateListOf<String>()
    val savedMarkedSessions = mutableStateListOf<SavedMarkedSession>()
    val hiddenFromHistoryIds = mutableStateListOf<String>()
    var currentViewingSessionId by mutableStateOf<String?>(null)
    var showMarkedReviewOnReturn by mutableStateOf(false)
    var pdfSinglePageMode by mutableStateOf(false)
    var isLaunchedFromShare by mutableStateOf(false)
    var keepHistory by mutableStateOf(true)
    var useDeviceCredentialOnly by mutableStateOf(false)
    var skipAuthOnShare by mutableStateOf(false)
    var isAppUnlocked by mutableStateOf(false)
    var wasLockedByScreenOff by mutableStateOf(false)
    var pendingStartSecureFromShare by mutableStateOf(false)
    var isPickingMedia by mutableStateOf(false)
    var isAppPinned by mutableStateOf(false)
    var defaultPicker by mutableStateOf(DefaultPickerPreference())
    var isInitialized by mutableStateOf(false)
}
