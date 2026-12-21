package com.example.guard

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import com.example.alarm.AlarmActivity
import com.example.alarm.AlarmRingingService
import com.example.data.local.FocusMode
import com.example.focus.FocusLockActivity

/**
 * Optional user-enabled AccessibilityService that:
 * 1) Keeps ringing priority alarms (including Test Alarm) non-exitable until Snooze, Complete, or Dismiss is tapped.
 * 2) Enforces Focus Lock (either full STRICT_LOCKDOWN or blocking selected distracting apps + Settings anti-cheat)
 *    until the timer completes or the user passes their preselected hard unlock challenge.
 *
 * Privacy guarantee: canRetrieveWindowContent is false; only foreground package/class names are inspected locally.
 */
class VigilGuardAccessibilityService : AccessibilityService() {

    private var lastRedirectMs = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        val className = event.className?.toString() ?: ""
        val now = System.currentTimeMillis()

        // Never block our own app or critical system call/emergency/permission UI
        if (pkg == packageName || isAlwaysAllowedPackage(pkg)) return

        val snap = VigilGuardBridge.readSnapshot(this, now)

        // 1) Highest priority: non-exitable ringing alarm (real AND test alarms)
        val liveAlarmState = AlarmRingingService.ringingState.value
        val alarmShouldLock = (liveAlarmState != null && liveAlarmState.strictAlarmGuard) ||
            (snap.alarmActive && snap.alarmStrict)
        if (alarmShouldLock) {
            if (isAllowedAlarmSystemWindow(pkg, className)) return
            if (now - lastRedirectMs < 260L) return
            lastRedirectMs = now
            val alarmIntent = Intent(this, AlarmActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            runCatching { startActivity(alarmIntent) }
            return
        }

        // 2) Active Focus Lock guard
        if (!snap.focusActive) return
        if (snap.cameraBypassActive && isLikelyCameraPackage(pkg)) return
        if (isAllowedFocusSystemWindow(pkg, className)) return

        val shouldBlock = when {
            snap.blockSettingsDuringFocus && isSettingsPackage(pkg) -> true
            snap.focusMode == FocusMode.STRICT_LOCKDOWN -> true
            snap.focusMode == FocusMode.BLOCK_SELECTED_APPS -> snap.blockedPackages.contains(pkg)
            else -> false
        }

        if (!shouldBlock) return
        if (now - lastRedirectMs < 420L) return
        lastRedirectMs = now

        val lockIntent = FocusLockActivity.createIntent(this).apply {
            putExtra(FocusLockActivity.EXTRA_BLOCKED_PACKAGE_ATTEMPT, pkg)
        }
        runCatching { startActivity(lockIntent) }
    }

    override fun onInterrupt() {
        // No persistent feedback needed
    }

    private fun isAlwaysAllowedPackage(pkg: String): Boolean {
        return pkg == "com.android.incallui" ||
            pkg == "com.google.android.dialer" ||
            pkg == "com.android.dialer" ||
            pkg == "com.samsung.android.incallui" ||
            pkg == "com.samsung.android.dialer" ||
            pkg == "com.android.emergency" ||
            pkg == "com.android.phone" ||
            pkg == "com.google.android.permissioncontroller" ||
            pkg == "com.android.permissioncontroller"
    }

    private fun isAllowedAlarmSystemWindow(pkg: String, className: String): Boolean {
        if (pkg.contains("inputmethod", true) || pkg.contains("honeyboard", true) || pkg.contains("gboard", true)) {
            return true
        }
        if (pkg == "com.android.systemui" || pkg == "android") {
            val lower = className.lowercase()
            // Block Recents/Overview escape attempts, allow initial Screen Pinning prompt & keyguard/volume/shade
            val isRecents = lower.contains("recents") || lower.contains("overview") || lower.contains("taskswitcher")
            if (isRecents) return false
            return true
        }
        return false
    }

    private fun isAllowedFocusSystemWindow(pkg: String, className: String): Boolean {
        if (pkg.contains("inputmethod", true) || pkg.contains("honeyboard", true) || pkg.contains("gboard", true) || pkg.contains("latin", true)) {
            return true
        }
        if (pkg == "com.android.systemui" || pkg == "android") {
            val lower = className.lowercase()
            val isRecents = lower.contains("recents") || lower.contains("overview") || lower.contains("taskswitcher")
            if (isRecents) return false
            return true
        }
        return false
    }

    private fun isSettingsPackage(pkg: String): Boolean {
        return pkg == "com.android.settings" ||
            pkg == "com.samsung.android.settings" ||
            pkg == "com.miui.securitycenter"
    }

    private fun isLikelyCameraPackage(pkg: String): Boolean {
        return pkg.contains("camera", ignoreCase = true) ||
            pkg == "com.google.android.GoogleCamera" ||
            pkg == "com.sec.android.app.camera" ||
            pkg == "com.android.camera" ||
            pkg == "com.android.camera2"
    }
}
