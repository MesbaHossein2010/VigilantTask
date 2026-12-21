package com.example.guard

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import com.example.alarm.AlarmActivity
import com.example.alarm.AlarmRingingService
import com.example.data.local.FocusMode
import com.example.focus.FocusLockActivity

/**
 * User-enabled AccessibilityService that:
 * 1) Keeps ringing priority alarms (including Test Alarm) non-exitable until Snooze, Complete, or Dismiss is tapped.
 * 2) Enforces Focus Lock reliably even with gesture navigation, widgets, and Recents switching by combining:
 *    - `TYPE_WINDOW_STATE_CHANGED` + `TYPE_WINDOWS_CHANGED` instant interception
 *    - A lightweight active-window watchdog loop (400ms, ONLY while a Focus session is active)
 *    - `performGlobalAction(GLOBAL_ACTION_BACK)` escalation if an OEM throttles background activity launch
 *
 * Privacy guarantee: canRetrieveWindowContent is false; only foreground package/class names are inspected locally.
 */
class VigilGuardAccessibilityService : AccessibilityService() {

    private var lastRedirectMs = 0L
    private var lastEscalatedPkg: String? = null
    private var consecutiveBlockedHits = 0
    private val handler = Handler(Looper.getMainLooper())
    private var watchdogRunning = false

    private var cachedLauncherPackages: Set<String> = emptySet()
    private var cachedLauncherTimestampMs = 0L

    private val watchdogRunnable = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            val snap = VigilGuardBridge.readSnapshot(this@VigilGuardAccessibilityService, now)
            if (!snap.focusActive && !snap.alarmActive) {
                watchdogRunning = false
                consecutiveBlockedHits = 0
                lastEscalatedPkg = null
                return
            }
            val pm = getSystemService(android.os.PowerManager::class.java)
            if (pm == null || pm.isInteractive) {
                val topPkg = detectTopApplicationPackage()
                if (topPkg != null) {
                    evaluatePackage(topPkg, className = "", now = now)
                }
            }
            handler.postDelayed(this, WATCHDOG_INTERVAL_MS)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        ensureWatchdogIfNeeded()
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        handler.removeCallbacks(watchdogRunnable)
        watchdogRunning = false
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val now = System.currentTimeMillis()
        ensureWatchdogIfNeeded()

        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                val pkg = event.packageName?.toString()
                val cls = event.className?.toString() ?: ""
                if (!pkg.isNullOrBlank()) {
                    evaluatePackage(pkg, cls, now)
                }
            }
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> {
                // Gesture swipes and widget launches often emit WINDOWS_CHANGED without WINDOW_STATE_CHANGED
                val topPkg = detectTopApplicationPackage()
                if (!topPkg.isNullOrBlank()) {
                    evaluatePackage(topPkg, className = "", now = now)
                }
            }
        }
    }

    private fun evaluatePackage(pkg: String, className: String, now: Long) {
        if (pkg == packageName || isAlwaysAllowedPackage(pkg)) {
            consecutiveBlockedHits = 0
            lastEscalatedPkg = null
            return
        }

        val snap = VigilGuardBridge.readSnapshot(this, now)

        // 1) Highest priority: non-exitable ringing alarm (real AND test alarms)
        val liveAlarmState = AlarmRingingService.ringingState.value
        val alarmShouldLock = (liveAlarmState != null && liveAlarmState.strictAlarmGuard) ||
            (snap.alarmActive && snap.alarmStrict)
        if (alarmShouldLock) {
            if (isAllowedAlarmSystemWindow(pkg, className)) return
            if (now - lastRedirectMs < 240L) return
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
                !(isCurrentlyAllowed || isGmsSupport)
            }
            else -> false
        }

        if (!shouldBlock) {
            consecutiveBlockedHits = 0
            lastEscalatedPkg = null
            return
        }

        val wasHome = isHomeLauncherPackage(pkg)
        if (now - lastRedirectMs < 260L) return
        lastRedirectMs = now

        if (lastEscalatedPkg == pkg) {
            consecutiveBlockedHits++
        } else {
            lastEscalatedPkg = pkg
            consecutiveBlockedHits = 1
        }

        if (snap.focusMode == FocusMode.BLOCK_SELECTED_APPS) {
            // Revoke the single-app pass immediately whenever Home, Recents, or another app appears
            VigilGuardBridge.clearActiveAllowedApp(this)
        }

        // If an OEM throttled background activity launch and the blocked app stayed on top, pop it back first
        if (consecutiveBlockedHits >= 2 && !wasHome) {
            runCatching { performGlobalAction(GLOBAL_ACTION_BACK) }
        }

        val lockIntent = FocusLockActivity.createIntent(this).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            putExtra(
                FocusLockActivity.EXTRA_BLOCKED_PACKAGE_ATTEMPT,
                if (wasHome) FocusLockActivity.BLOCKED_HOME_SENTINEL else pkg,
            )
        }
        runCatching { startActivity(lockIntent) }
    }

    /**
     * Queries active interactive windows (permitted by flagRetrieveInteractiveWindows) to find the
     * actual foreground application package even when gesture navigation suppresses WINDOW_STATE_CHANGED.
     */
    private fun detectTopApplicationPackage(): String? {
        val activeRootPkg = runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull()
        val windowList = runCatching { windows }.getOrNull().orEmpty()
        val topAppWindow = windowList
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .maxByOrNull { it.layer }
        val topWindowPkg = runCatching { topAppWindow?.root?.packageName?.toString() }.getOrNull()
        return topWindowPkg?.takeIf { it.isNotBlank() } ?: activeRootPkg?.takeIf { it.isNotBlank() }
    }

    private fun ensureWatchdogIfNeeded() {
        val snap = VigilGuardBridge.readSnapshot(this)
        if ((snap.focusActive || snap.alarmActive) && !watchdogRunning) {
            watchdogRunning = true
            handler.removeCallbacks(watchdogRunnable)
            handler.postDelayed(watchdogRunnable, WATCHDOG_INTERVAL_MS)
        }
    }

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
            lower == "com.android.server.telecom" ||
            lower == "com.android.phone" ||
            lower == "com.android.emergency"
        ) {
            return true
        }
        val defaultDialer = runCatching {
            getSystemService(android.telecom.TelecomManager::class.java)?.defaultDialerPackage
        }.getOrNull()
        return !defaultDialer.isNullOrBlank() && pkg == defaultDialer
    }

    private fun isAllowedAlarmSystemWindow(pkg: String, className: String): Boolean {
        if (pkg.contains("inputmethod", true) || pkg.contains("honeyboard", true) || pkg.contains("gboard", true)) {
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

    companion object {
        private const val WATCHDOG_INTERVAL_MS = 380L

        @Volatile
        private var instance: VigilGuardAccessibilityService? = null

        fun notifyStateChanged() {
            instance?.let { svc ->
                svc.handler.post { svc.ensureWatchdogIfNeeded() }
            }
        }
    }
}
