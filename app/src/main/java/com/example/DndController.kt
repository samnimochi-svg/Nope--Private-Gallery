package com.example

import android.app.NotificationManager
import android.content.Context
import android.os.Build

/** ギャラリー表示中だけ通知をミュートし、自分でオンにした場合のみ元に戻す。 */
class DndController(context: Context) {
    private val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var isEnabledBySetting: Boolean
        get() = prefs.getBoolean("muteNotifications", false)
        set(value) = prefs.edit().putBoolean("muteNotifications", value).apply()

    val hasAccess: Boolean
        get() = manager.isNotificationPolicyAccessGranted

    fun enable() {
        if (!isEnabledBySetting || !hasAccess) return
        // ユーザーがすでにサイレントモードにしている場合は変更しない
        if (manager.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL) return
        prefs.edit().putBoolean("dndSetByApp", true).apply()
        manager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALARMS)
    }

    fun disable() {
        if (!prefs.getBoolean("dndSetByApp", false) || !hasAccess) return
        // Android 15以降はこのアプリのルールだけが解除される。
        // 14以前は、途中でユーザーが変更した設定を上書きしない。
        if (Build.VERSION.SDK_INT >= 35 ||
            manager.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALARMS
        ) {
            manager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
        }
        prefs.edit().remove("dndSetByApp").apply()
    }
}
