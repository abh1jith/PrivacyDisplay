package com.nonillion.privacydisplay

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import android.content.SharedPreferences
import android.graphics.drawable.GradientDrawable

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: SharedPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = getSharedPreferences("privacy_display", MODE_PRIVATE)

        // Permission buttons
        findViewById<Button>(R.id.btnNotificationAccess).setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }

        findViewById<Button>(R.id.btnOverlayPermission).setOnClickListener {
            startActivity(Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            ))
        }

        findViewById<Button>(R.id.btnAccessibility).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        // Opacity slider
        val tvOpacityLabel = findViewById<TextView>(R.id.tvOpacityLabel)
        val seekBar = findViewById<SeekBar>(R.id.seekBarOpacity)

        // Load saved opacity
        val savedOpacity = prefs.getInt("opacity", 50)
        seekBar.progress = savedOpacity
        tvOpacityLabel.text = "Overlay Opacity: $savedOpacity%"
        updatePreviewOverlay(savedOpacity)
        PrivacyAccessibilityService.instance?.setOpacity(savedOpacity)

        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                tvOpacityLabel.text = "Overlay Opacity: $progress%"
                updatePreviewOverlay(progress)
                PrivacyAccessibilityService.instance?.setOpacity(progress)
                prefs.edit().putInt("opacity", progress).apply()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar) {}
            override fun onStopTrackingTouch(seekBar: SeekBar) {}
        })

        updateStatus()
    }

    override fun onResume() {
        super.onResume()
        updateStatus()
        // Re-apply saved opacity to accessibility service when returning to app
        val savedOpacity = prefs.getInt("opacity", 50)
        PrivacyAccessibilityService.instance?.setOpacity(savedOpacity)
    }

    private fun updateStatus() {
        val tvStatus = findViewById<TextView>(R.id.tvStatus)
        val btnAccessibility = findViewById<Button>(R.id.btnAccessibility)
        val notificationGranted = isNotificationListenerEnabled()
        val overlayGranted = Settings.canDrawOverlays(this)
        val accessibilityGranted = isAccessibilityServiceEnabled()

        // Hide accessibility button if already granted
        btnAccessibility.visibility = if (accessibilityGranted)
            android.view.View.GONE else android.view.View.VISIBLE

        when {
            notificationGranted && overlayGranted && accessibilityGranted -> {
                tvStatus.text = "✅ All permissions granted! App is active."
                tvStatus.setTextColor(0xFF4CAF50.toInt())
            }
            else -> {
                val missing = mutableListOf<String>()
                if (!notificationGranted) missing.add("Notification Access")
                if (!overlayGranted) missing.add("Overlay Permission")
                if (!accessibilityGranted) missing.add("Accessibility Access")
                tvStatus.text = "❌ Missing: ${missing.joinToString(", ")}"
                tvStatus.setTextColor(0xFFFF6B6B.toInt())
            }
        }
    }

    private fun updatePreviewOverlay(percent: Int) {
        val previewOverlay = findViewById<android.view.View>(R.id.previewOverlay)
        val alpha = (percent / 100f * 255).toInt()
        val shape = GradientDrawable()
        shape.shape = GradientDrawable.RECTANGLE
        shape.setColor((alpha shl 24) or 0x000000)
        previewOverlay.background = shape
    }

    private fun isNotificationListenerEnabled(): Boolean {
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
        return flat?.contains(packageName) == true
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val flat = Settings.Secure.getString(contentResolver, "enabled_accessibility_services")
        return flat?.contains(packageName) == true
    }
}