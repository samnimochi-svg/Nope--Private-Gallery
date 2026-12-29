package com.example

import android.content.Context
import android.provider.Settings

enum class LockscreenNotificationStatus {
    /** Both lock screen notifications and private/sensitive content are enabled. */
    CONTENT_VISIBLE,

    /** Either lock screen notifications are off or sensitive content is hidden. */
    PROTECTED,

    /** Setting keys are missing or blocked from reading on this OS/OEM. */
    UNKNOWN
}

private const val KEY_LOCK_SCREEN_SHOW_NOTIFICATIONS = "lock_screen_show_notifications"
private const val KEY_LOCK_SCREEN_ALLOW_PRIVATE_NOTIFICATIONS = "lock_screen_allow_private_notifications"

fun checkLockscreenNotificationStatus(context: Context): LockscreenNotificationStatus {
    val resolver = context.contentResolver ?: return LockscreenNotificationStatus.UNKNOWN
    val showNotifications = runCatching {
        Settings.Secure.getInt(resolver, KEY_LOCK_SCREEN_SHOW_NOTIFICATIONS)
    }.getOrNull()
    val allowPrivate = runCatching {
        Settings.Secure.getInt(resolver, KEY_LOCK_SCREEN_ALLOW_PRIVATE_NOTIFICATIONS)
    }.getOrNull()

    return when {
        showNotifications == 0 || allowPrivate == 0 -> LockscreenNotificationStatus.PROTECTED
        showNotifications == 1 && allowPrivate == 1 -> LockscreenNotificationStatus.CONTENT_VISIBLE
        else -> LockscreenNotificationStatus.UNKNOWN
    }
}
