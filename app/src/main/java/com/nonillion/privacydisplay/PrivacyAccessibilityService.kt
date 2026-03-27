package com.nonillion.privacydisplay

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.RoundedCorner
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

class PrivacyAccessibilityService : AccessibilityService() {

    private var overlayView: View? = null
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var windowManager: WindowManager
    private var trackedWindowId: Int = -1
    private var dismissRunnable: Runnable? = null
    private var overlayOpacity: Int = 50

    companion object {
        var instance: PrivacyAccessibilityService? = null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        Log.d("PrivacyDisplay", "✅ Accessibility Service CONNECTED")
    }

    fun setOpacity(percent: Int) {
        overlayOpacity = percent
    }

    private var pendingOverlayRunnable: Runnable? = null

    fun showOverlay() {
        // Cancel any pending overlay attempts
        pendingOverlayRunnable?.let { handler.removeCallbacks(it) }
        clearOverlay()
        trackedWindowId = -1

        pendingOverlayRunnable = Runnable {
            findAndTrackNotificationWindow()
        }
        // Small delay to let the notification banner render
        handler.postDelayed(pendingOverlayRunnable!!, 200)
    }

    private fun findAndTrackNotificationWindow(attempt: Int = 0) {
        val allWindows = windows ?: emptyList()
        Log.d("PrivacyDisplay", "🔍 All windows: ${allWindows.size} (attempt $attempt)")

        val displayMetrics = resources.displayMetrics
        val screenWidth = displayMetrics.widthPixels
        val screenHeight = displayMetrics.heightPixels
        val statusBarHeight = getStatusBarHeight()

        for (window in allWindows) {
            val bounds = Rect()
            window.getBoundsInScreen(bounds)
            Log.d("PrivacyDisplay", "📐 Window type=${window.type} bounds=$bounds")

            val isFullScreen = bounds.width() >= screenWidth * 0.95f &&
                    bounds.height() >= screenHeight * 0.95f

            // Must start BELOW the status bar
            val startsAfterStatusBar = bounds.top >= statusBarHeight

            // Must not be full screen
            val isNotFullScreen = !isFullScreen

            // Must be near top of screen
            val isNearTop = bounds.top < screenHeight * 0.4f

            // Must have meaningful height (notification banners are typically 150-400px)
            val hasMeaningfulHeight = bounds.height() > 100

            if (startsAfterStatusBar && isNotFullScreen && isNearTop && hasMeaningfulHeight) {
                trackedWindowId = window.id
                Log.d("PrivacyDisplay", "🎯 Found notification banner! bounds=$bounds")
                drawOrUpdateOverlay(bounds)
                scheduleDismiss()
                return
            }
        }

        if (attempt < 20) {
            handler.postDelayed({ findAndTrackNotificationWindow(attempt + 1) }, 100)
        } else {
            Log.d("PrivacyDisplay", "⚠️ Giving up, using fallback")
            showFallbackOverlay()
            scheduleDismiss()
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        when (event.eventType) {
            AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED -> {
                val notification = event.parcelableData
                if (notification != null) {
                    Log.d("PrivacyDisplay", "🔔 Notification state changed")
                    showOverlay()
                }
            }

            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> {
                if (trackedWindowId == -1) return
                val changedWindow = windows?.find { it.id == trackedWindowId } ?: run {
                    clearOverlay()
                    trackedWindowId = -1
                    return
                }
                val bounds = Rect()
                changedWindow.getBoundsInScreen(bounds)
                val displayMetrics = resources.displayMetrics
                if (bounds.width() >= displayMetrics.widthPixels * 0.95f &&
                    bounds.height() >= displayMetrics.heightPixels * 0.95f) {
                    clearOverlay()
                    trackedWindowId = -1
                    return
                }
                if (bounds.height() < 50) {
                    clearOverlay()
                    trackedWindowId = -1
                    return
                }
                drawOrUpdateOverlay(bounds)
                scheduleDismiss()
            }
        }
    }

    private fun drawOrUpdateOverlay(bounds: Rect) {
        handler.post {
            val cornerRadius = getCornerRadius(bounds)
            // Ensure opacity is never 0 or 100 accidentally
            val safeOpacity = overlayOpacity.coerceIn(1, 95)
            val alpha = (safeOpacity / 100f * 255).toInt()
            val color = (alpha shl 24) or 0x000000

            Log.d("PrivacyDisplay", "🎨 Drawing overlay opacity=$safeOpacity alpha=$alpha color=$color")

            val shape = GradientDrawable()
            shape.shape = GradientDrawable.RECTANGLE
            shape.cornerRadius = cornerRadius
            shape.setColor(color)

            if (overlayView == null) {
                val view = View(this)
                view.background = shape
                val params = buildLayoutParams(bounds)
                windowManager.addView(view, params)
                overlayView = view
                Log.d("PrivacyDisplay", "🎨 Overlay created: $bounds r=$cornerRadius alpha=$alpha")
            } else {
                try {
                    overlayView?.background = shape
                    val params = buildLayoutParams(bounds)
                    windowManager.updateViewLayout(overlayView, params)
                    Log.d("PrivacyDisplay", "🔄 Overlay updated: $bounds r=$cornerRadius alpha=$alpha")
                } catch (e: Exception) {
                    Log.e("PrivacyDisplay", "Update failed: ${e.message}")
                }
            }
        }
    }

    private fun buildLayoutParams(bounds: Rect): WindowManager.LayoutParams {
        return WindowManager.LayoutParams(
            bounds.width(),
            bounds.height(),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = bounds.left
            y = if (bounds.top == 0) getStatusBarHeight() else bounds.top
        }
    }

    private fun getStatusBarHeight(): Int {
        val resourceId = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (resourceId > 0) resources.getDimensionPixelSize(resourceId) else 0
    }

    private fun getCornerRadius(bounds: Rect): Float {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                val tempView = View(this)
                val tempParams = WindowManager.LayoutParams(
                    1, 1,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                    PixelFormat.TRANSLUCENT
                )
                windowManager.addView(tempView, tempParams)
                tempView.post {
                    val insets = tempView.rootWindowInsets
                    if (insets != null) {
                        val topLeft = insets.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)
                        val topRight = insets.getRoundedCorner(RoundedCorner.POSITION_TOP_RIGHT)
                        val radius = maxOf(
                            topLeft?.radius?.toFloat() ?: 0f,
                            topRight?.radius?.toFloat() ?: 0f
                        )
                        Log.d("PrivacyDisplay", "✅ Corner radius from WindowInsets: $radius")
                    }
                    windowManager.removeView(tempView)
                }
            } catch (e: Exception) {
                Log.e("PrivacyDisplay", "WindowInsets failed: ${e.message}")
            }
        }
        // Your device has radius=53 per logs, derive it from notification height
        val derived = bounds.height() * 0.15f
        Log.d("PrivacyDisplay", "✅ Derived corner radius: $derived")
        return derived
    }

    private fun scheduleDismiss() {
        dismissRunnable?.let { handler.removeCallbacks(it) }
        dismissRunnable = Runnable {
            clearOverlay()
            trackedWindowId = -1
        }
        handler.postDelayed(dismissRunnable!!, 5000)
    }

    private fun showFallbackOverlay() {
        val displayMetrics = resources.displayMetrics
        val screenWidth = displayMetrics.widthPixels
        val bannerHeight = (72 * displayMetrics.density).toInt()
        val statusBarHeight = getStatusBarHeight()
        val fallbackBounds = Rect(0, statusBarHeight, screenWidth, statusBarHeight + bannerHeight)
        drawOrUpdateOverlay(fallbackBounds)
    }

    private fun clearOverlay() {
        handler.post {
            overlayView?.let {
                try { windowManager.removeView(it) } catch (e: Exception) {}
                overlayView = null
                Log.d("PrivacyDisplay", "🗑 Overlay cleared")
            }
        }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        super.onDestroy()
        instance = null
        clearOverlay()
    }
}
