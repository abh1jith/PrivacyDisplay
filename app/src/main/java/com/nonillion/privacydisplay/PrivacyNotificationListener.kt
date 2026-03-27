package com.nonillion.privacydisplay

import android.app.Notification
import android.content.Intent
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log

class PrivacyNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        Log.d("PrivacyDisplay", "✅ Notification Listener CONNECTED")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        Log.d("PrivacyDisplay", "📩 Notification received from: ${sbn.packageName}")
        if (sbn.packageName == packageName) return
        val appName = getAppName(sbn.packageName)
        Log.d("PrivacyDisplay", "🚀 Starting OverlayService for: $appName")
        // Let AccessibilityService handle the overlay via TYPE_NOTIFICATION_STATE_CHANGED
        // No direct call needed here
    }

    private fun getAppName(packageName: String): String {
        return try {
            val pm = applicationContext.packageManager
            val info = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(info).toString()
        } catch (e: Exception) {
            packageName
        }
    }
}