package io.github.pocketdesk

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Liefert die aktiven Benachrichtigungen an das Flyout. Freigabe per Root: `cmd notification allow_listener` (DexService). */
class DexNotificationListener : NotificationListenerService() {
    companion object {
        /** Sichtbare Benachrichtigungen (ohne DexServer-PIN, eigene Dienst-Meldung und Gruppen-Summaries). */
        var visible by mutableStateOf<List<StatusBarNotification>>(emptyList())
            private set
        @Volatile private var instance: DexNotificationListener? = null

        fun isShown(sbn: StatusBarNotification) =
            sbn.packageName != "io.github.pocketdesk" &&
                sbn.notification.flags and android.app.Notification.FLAG_GROUP_SUMMARY == 0

        fun cancel(key: String) { try { instance?.cancelNotification(key) } catch (e: Exception) { Log.w(TAG, "cancel", e) } }

        fun cancelAllVisible() {
            val keys = visible.filter { it.isClearable }.map { it.key }.toTypedArray()
            if (keys.isNotEmpty()) try { instance?.cancelNotifications(keys) } catch (e: Exception) { Log.w(TAG, "cancelAll", e) }
        }
    }

    private fun refresh() {
        visible = try {
            (activeNotifications ?: emptyArray()).filter { isShown(it) }.sortedByDescending { it.postTime }
        } catch (e: Exception) { Log.w(TAG, "activeNotifications", e); emptyList() }
    }

    override fun onListenerConnected() { instance = this; Log.i(TAG, "Listener verbunden"); refresh() }
    override fun onListenerDisconnected() { instance = null; visible = emptyList() }
    override fun onNotificationPosted(sbn: StatusBarNotification) { refresh(); DexToasts.onPosted(sbn) }
    override fun onNotificationRemoved(sbn: StatusBarNotification) = refresh()
}
