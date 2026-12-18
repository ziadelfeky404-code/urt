package com.example.service

import android.app.Notification
import android.app.RemoteInput
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.core.UrtLogger
import com.example.model.NotificationMirrorItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Real NotificationListenerService backing KDE Connect notification mirroring,
 * dismissal, RemoteInput inline replies, and per-package blocklist enforcement.
 */
class UrtNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
        _isConnected.value = true
        refreshActive()
        UrtLogger.info("NotifListener", "NotificationListenerService connected")
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        _isConnected.value = false
        if (instance === this) instance = null
        UrtLogger.info("NotifListener", "NotificationListenerService disconnected")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        refreshActive()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        refreshActive()
    }

    private fun refreshActive() {
        val blocked = _blockedPackages.value
        val active = runCatching { activeNotifications }.getOrNull().orEmpty()
        val pm = packageManager
        val list = active.mapNotNull { sbn ->
            val pkg = sbn.packageName ?: return@mapNotNull null
            if (pkg in blocked || pkg == packageName) return@mapNotNull null
            val extras = sbn.notification?.extras ?: return@mapNotNull null
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
            val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
            if (title.isBlank() && text.isBlank()) return@mapNotNull null
            val appName = runCatching {
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            }.getOrDefault(pkg)
            val replyAction = findReplyAction(sbn.notification)
            if (replyAction != null) {
                replyCache[sbn.key] = replyAction
            } else {
                replyCache.remove(sbn.key)
            }
            NotificationMirrorItem(
                id = sbn.key,
                packageName = pkg,
                appName = appName,
                title = title,
                text = text,
                timestampEpochSec = sbn.postTime / 1000L,
                canReply = replyAction != null
            )
        }.sortedByDescending { it.timestampEpochSec }
        _notifications.value = list
    }

    private fun findReplyAction(notification: Notification?): Notification.Action? {
        val actions = notification?.actions ?: return null
        return actions.firstOrNull { action ->
            val inputs = action.remoteInputs
            inputs != null && inputs.isNotEmpty()
        }
    }

    fun dismissByKey(key: String): Boolean {
        return runCatching {
            cancelNotification(key)
            replyCache.remove(key)
            refreshActive()
            true
        }.getOrDefault(false)
    }

    fun replyByKey(key: String, replyText: String): Boolean {
        val action = replyCache[key] ?: return false
        val remoteInputs = action.remoteInputs ?: return false
        return runCatching {
            val intent = Intent()
            val bundle = Bundle()
            for (input in remoteInputs) {
                bundle.putCharSequence(input.resultKey, replyText)
            }
            RemoteInput.addResultsToIntent(remoteInputs, intent, bundle)
            action.actionIntent.send(this, 0, intent)
            true
        }.onFailure {
            UrtLogger.warn("NotifListener", "Reply failed for $key: ${it.message}")
        }.getOrDefault(false)
    }

    companion object {
        @Volatile
        private var instance: UrtNotificationListenerService? = null
        private val replyCache = mutableMapOf<String, Notification.Action>()

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _notifications = MutableStateFlow<List<NotificationMirrorItem>>(emptyList())
        val notifications: StateFlow<List<NotificationMirrorItem>> = _notifications.asStateFlow()

        private val _blockedPackages = MutableStateFlow<Set<String>>(emptySet())
        val blockedPackages: StateFlow<Set<String>> = _blockedPackages.asStateFlow()

        fun isEnabled(): Boolean = _isConnected.value

        fun getActive(): List<NotificationMirrorItem> = _notifications.value

        fun setBlocklist(packages: Set<String>) {
            _blockedPackages.value = packages
            instance?.refreshActive()
        }

        fun getBlocklist(): Set<String> = _blockedPackages.value

        fun dismiss(key: String): Boolean = instance?.dismissByKey(key) ?: false

        fun reply(key: String, text: String): Boolean = instance?.replyByKey(key, text) ?: false
    }
}
