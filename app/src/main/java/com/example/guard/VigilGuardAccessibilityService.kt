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
        // Never interrupt an incoming ringing call or active phone call
        if (isPhoneCallActive()) return
        if (snap.callBypassActive && isLikelyDialerPackage(pkg)) return
        if (snap.cameraBypassActive && isLikelyCameraPackage(pkg)) return
        if (isAllowedFocusSystemWindow(pkg, className)) return

        val shouldBlock = when {
            snap.blockSettingsDuringFocus && isSettingsPackage(pkg) -> true
            snap.focusMode == FocusMode.STRICT_LOCKDOWN -> true
            snap.focusMode == FocusMode.BLOCK_SELECTED_APPS -> {
                val allowed = snap.activeAllowedPackage
                val isCurrentlyAllowed = allowed != null &&
                    pkg == allowed &&
                    !snap.blockedPackages.contains(pkg)
                val isGmsSupport = allowed != null &&
                    pkg == "com.google.android.gms" &&
                    !snap.blockedPackages.contains(pkg)
                when {
                    isCurrentlyAllowed || isGmsSupport -> false
                    else -> true
                }
            }
            else -> false
        }

        if (!shouldBlock) return
        if (now - lastRedirectMs < 380L) return
        lastRedirectMs = now

        val wasHome = isHomeLauncherPackage(pkg)
        if (snap.focusMode == FocusMode.BLOCK_SELECTED_APPS) {
            // Leaving the permitted app via Home, Recents, or switching apps revokes permission immediately
            VigilGuardBridge.clearActiveAllowedApp(this)
        }

        val lockIntent = FocusLockActivity.createIntent(this).apply {
            putExtra(
                FocusLockActivity.EXTRA_BLOCKED_PACKAGE_ATTEMPT,
                if (wasHome) FocusLockActivity.BLOCKED_HOME_SENTINEL else pkg,
            )
        }
        runCatching { startActivity(lockIntent) }
    }

    private var cachedLauncherPackages: Set<String> = emptySet()
    private var cachedLauncherTimestampMs = 0L

    private fun isHomeLauncherPackage(pkg: String): Boolean {
        val now = System.currentTimeMillis()
        if (cachedLauncherPackages.isEmpty() || now - cachedLauncherTimestampMs > 60_000L) {
            val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            cachedLauncherPackages = runCatching {
                packageManager.queryIntentActivities(homeIntent, 0)
                    .mapNotNull { it.activityInfo?.packageName }
                    .toSet()
            }.getOrDefault(emptySet())
            cachedLauncherTimestampMs = now
        }
        if (pkg in cachedLauncherPackages) return true
        val lower = pkg.lowercase()
        return lower.contains("launcher") || lower == "com.miui.home" || lower.contains("trebuchet")
    }

    override fun onInterrupt() {
        // No persistent feedback needed
    }

    private fun isPhoneCallActive(): Boolean {
        val am = getSystemService(android.media.AudioManager::class.java) ?: return false
        return am.mode == android.media.AudioManager.MODE_RINGTONE ||
            am.mode == android.media.AudioManager.MODE_IN_CALL ||
            am.mode == android.media.AudioManager.MODE_IN_COMMUNICATION
    }

    private fun isAlwaysAllowedPackage(pkg: String): Boolean {
        if (pkg == "com.google.android.permissioncontroller" || pkg == "com.android.permissioncontroller") {
            return true
        }
        return isLikelyDialerPackage(pkg)
    }

    private fun isLikelyDialerPackage(pkg: String): Boolean {
        val lower = pkg.lowercase()
        if (
            lower.contains("incallui") ||
            lower.contains("dialer") ||
            lower.contains("telecom") ||
            lower == "com.android.phone" ||
            lower == "com.android.emergency"
        ) {
            return true
        }
        // Always allow the user's configured default Phone app (works on all OEMs & custom dialers)
        val defaultDialer = runCatching {
            getSystemService(android.telecom.TelecomManager::class.java)?.defaultDialerPackage
        }.getOrNull()
        if (!defaultDialer.isNullOrBlank() && pkg == defaultDialer) return true

        // Allow OEM packages explicitly handling ACTION_DIAL
        val resolvesDial = runCatching {
            val dialIntent = Intent(Intent.ACTION_DIAL).setPackage(pkg)
            packageManager.resolveActivity(dialIntent, 0) != null
        }.getOrDefault(false)
        return resolvesDial
    }

    private fun isAllowedAlarmSystemWindow(pkg: String, className: String): Boolean {
        if (pkg.contains("inputmethod", true) || pkg.contains("honeyboard", true) || pkg.contains("gboard", true)) {
            return true
        }
        if (pkg == "com.android.systemui" || pkg == "android") {
            val lower = className.lowercase()
            // Block Recents/Overview escape attempts, allow initial Screen Pinning prompt & keyguard/volume/shade/call banner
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
