package com.example.guard

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.telecom.TelecomManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.InputMethodManager
import com.example.alarm.AlarmActivity
import com.example.alarm.AlarmRingingService
import com.example.data.local.FocusMode
import com.example.focus.FocusLockActivity

/**
 * User-enabled AccessibilityService powering:
 * 1) Non-exitable ringing priority alarms (including Test Alarm Lock).
 * 2) Two clean, zero-flash Focus Lock modes:
 *    - STRICT_LOCKDOWN: Keeps the user on FocusLockActivity (Phone calls always allowed).
 *    - BLOCK_SELECTED_APPS (Digital Wellbeing style): Home, Recents, Phone, and all unlocked apps
 *      are freely usable with ZERO flashing or intercepted touches. Only explicitly blocked apps
 *      (and Settings when Settings Shield is ON) display a single steady blocking screen with
 *      "Go Back Home", "Focus Timer", and "Phone Call".
 *
 * Privacy guarantee: canRetrieveWindowContent is false; only foreground package/class names are inspected locally.
 */
class VigilGuardAccessibilityService : AccessibilityService() {

    private var lastRedirectMs = 0L
    private val handler = Handler(Looper.getMainLooper())
    private var watchdogRunning = false

    private var cachedLauncherPackages: Set<String> = emptySet()
    private var cachedImePackages: Set<String> = emptySet()
    private var cacheTimestampMs = 0L

    private lateinit var overlayManager: FocusShieldOverlayManager

    private val watchdogRunnable = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            val snap = VigilGuardBridge.readSnapshot(this@VigilGuardAccessibilityService, now)

            if (!snap.focusActive && !snap.alarmActive) {
                overlayManagerSafeHide()
                watchdogRunning = false
                return
            }

            if (snap.focusActive && isPhoneCallActive()) {
                overlayManagerSafeHide()
                handler.postDelayed(this, WATCHDOG_INTERVAL_MS)
                return
            }

            if (snap.focusActive && overlayManager.isShowing) {
                overlayManager.updateCountdown((snap.focusEndMillis - now).coerceAtLeast(0L))
            }

            val pm = getSystemService(PowerManager::class.java)
            if (pm == null || pm.isInteractive) {
                val topPkg = detectTopApplicationPackage()
                if (!topPkg.isNullOrBlank()) {
                    evaluatePackage(topPkg, className = "", now = now, fromWatchdog = true)
                }
            }
            handler.postDelayed(this, WATCHDOG_INTERVAL_MS)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        overlayManager = FocusShieldOverlayManager(
            service = this,
            onGoHome = {
                overlayManagerSafeHide()
                performGlobalAction(GLOBAL_ACTION_HOME)
            },
            onReturnToFocus = {
                overlayManagerSafeHide()
                val intent = FocusLockActivity.createIntent(this).apply {
                    addFlags(
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP
                    )
                }
                runCatching { startActivity(intent) }
            },
            onOpenDialer = {
                VigilGuardBridge.allowTemporaryCallBypass(this, 180_000L)
                overlayManagerSafeHide()
                runCatching {
                    startActivity(
                        Intent(Intent.ACTION_DIAL).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        }
                    )
                }
            },
        )
        refreshPackageCachesIfNeeded(force = true)
        ensureWatchdogIfNeeded()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        overlayManagerSafeHide()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        handler.removeCallbacks(watchdogRunnable)
        watchdogRunning = false
        overlayManagerSafeHide()
        super.onDestroy()
    }

    override fun onInterrupt() {
        // No persistent feedback needed
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val now = System.currentTimeMillis()
        ensureWatchdogIfNeeded()

        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                val pkg = event.packageName?.toString()
                val cls = event.className?.toString() ?: ""
                if (pkg.isNullOrBlank()) return
                // Ignore transient notifications / dialogs emitted by our own overlay window
                if (::overlayManager.isInitialized && overlayManager.isShowing && pkg == packageName && !cls.contains("Activity", ignoreCase = true)) {
                    return
                }
                evaluatePackage(pkg, cls, now, fromWatchdog = false)
            }
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> {
                // Only inspect real TYPE_APPLICATION windows (never our own overlay)
                val topPkg = detectTopApplicationPackage()
                if (!topPkg.isNullOrBlank()) {
                    evaluatePackage(topPkg, className = "", now = now, fromWatchdog = true)
                }
            }
        }
    }

    private fun evaluatePackage(pkg: String, className: String, now: Long, fromWatchdog: Boolean) {
        refreshPackageCachesIfNeeded(force = false)
        val snap = VigilGuardBridge.readSnapshot(this, now)

        // Ignore our own overlay window reporting as packageName unless a real Vigil Activity is on top
        if (pkg == packageName || pkg == "com.example" || className.contains("FocusLockActivity", true)) {
            if (fromWatchdog && ::overlayManager.isInitialized && overlayManager.isShowing) {
                val realTop = detectTopApplicationPackage()
                if (realTop != packageName && realTop != "com.example") {
                    return
                }
            }
            overlayManagerSafeHide()
            return
        }

        // 1) Highest priority: non-exitable ringing alarm (real AND test alarms)
        val liveAlarmState = AlarmRingingService.ringingState.value
        val alarmShouldLock = (liveAlarmState != null && liveAlarmState.strictAlarmGuard) ||
            (snap.alarmActive && snap.alarmStrict)
        if (alarmShouldLock) {
            if (isAlwaysAllowedPhoneOrIme(pkg) || isAllowedAlarmSystemWindow(pkg, className)) return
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
        if (!snap.focusActive) {
            overlayManagerSafeHide()
            return
        }

        // Phone calls, dialer, keyboards, and permission prompts are ALWAYS allowed with zero overlay
        if (isPhoneCallActive() || isLikelyDialerPackage(pkg) || pkg in cachedImePackages || isPermissionController(pkg)) {
            overlayManagerSafeHide()
            return
        }
        if (snap.cameraBypassActive && isLikelyCameraPackage(pkg)) {
            overlayManagerSafeHide()
            return
        }

        val isRecents = isRecentsWindow(pkg, className)
        val isHome = isHomeLauncherPackage(pkg)
        val isSettings = isSettingsPackage(pkg)
        val isExplicitlyBlocked = snap.blockedPackages.contains(pkg)

        // 2a) Anti-Cheat Settings Shield
        if (snap.blockSettingsDuringFocus && isSettings) {
            showSteadyShield(
                pkg = pkg,
                snap = snap,
                now = now,
                reasonTitle = "Settings is blocked",
                reasonMsg = "Settings stays locked during Focus so Focus Guard can't be turned off.",
                isHardBlock = true,
                tryActivityRelaunch = snap.focusMode == FocusMode.STRICT_LOCKDOWN,
                wasHome = false,
            )
            return
        }

        // 2b) Explicitly blocked apps (Digital Wellbeing style steady shield)
        if (isExplicitlyBlocked) {
            val label = InstalledAppsHelper.getAppLabel(this, pkg)
            showSteadyShield(
                pkg = pkg,
                snap = snap,
                now = now,
                reasonTitle = "$label is blocked",
                reasonMsg = "This app is blocked until your Focus timer ends. Tap \"Go Back Home\" to return.",
                isHardBlock = true,
                tryActivityRelaunch = false, // Never bounce/flash FocusLockActivity over blocked apps!
                wasHome = false,
            )
            return
        }

        // 2c) Ignore transient system windows (status bar, volume panel, autofill, etc.)
        if (!isRecents && !isHome && isTransientHelperPackage(pkg, className)) {
            return
        }

        // 2d) BLOCK_SELECTED_APPS (Digital Wellbeing mode):
        //     Home, Recents, Phone, and all unlocked apps are COMPLETELY FREE — hide any shield and stay quiet!
        if (snap.focusMode == FocusMode.BLOCK_SELECTED_APPS) {
            overlayManagerSafeHide()
            return
        }

        // 2e) STRICT_LOCKDOWN (Full Phone Lockdown): keep Home, Recents, and all other apps locked
        val label = if (isHome || isRecents) "Stay in Focus Lock" else "${InstalledAppsHelper.getAppLabel(this, pkg)} is locked"
        val msg = if (isHome || isRecents) {
            "Full Phone Lockdown is active until your Focus timer ends."
        } else {
            "Full Phone Lockdown is active. Phone calls are always allowed."
        }
        showSteadyShield(
            pkg = pkg,
            snap = snap,
            now = now,
            reasonTitle = label,
            reasonMsg = msg,
            isHardBlock = !(isHome || isRecents),
            tryActivityRelaunch = !(isHome || isRecents),
            wasHome = isHome || isRecents,
        )
    }

    private fun showSteadyShield(
        pkg: String,
        snap: VigilGuardBridge.Snapshot,
        now: Long,
        reasonTitle: String,
        reasonMsg: String,
        isHardBlock: Boolean,
        tryActivityRelaunch: Boolean,
        wasHome: Boolean,
    ) {
        val remaining = (snap.focusEndMillis - now).coerceAtLeast(0L)
        if (!::overlayManager.isInitialized) return

        val alreadyShowingForSamePkg = overlayManager.isShowing && overlayManager.currentBlockedPackage == pkg
        if (alreadyShowingForSamePkg) {
            overlayManager.updateCountdown(remaining)
            return
        }

        overlayManager.show(
            blockedPackage = pkg,
            kicker = if (isHardBlock) "BLOCKED APP" else "FOCUS LOCK ACTIVE",
            title = reasonTitle,
            message = reasonMsg,
            remainingMillis = remaining,
            focusMode = snap.focusMode,
            isHardBlock = isHardBlock,
        )

        // Never spam startActivity() in BLOCK_SELECTED_APPS mode or while our shield is already visible
        if (!tryActivityRelaunch || overlayManager.isShowing) {
            return
        }

        if (now - lastRedirectMs < REDIRECT_THROTTLE_MS) return
        lastRedirectMs = now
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
     * Reads ONLY real TYPE_APPLICATION windows so our own TYPE_ACCESSIBILITY_OVERLAY can never
     * masquerade as the foreground app and trigger a hide/show strobe loop.
     */
    private fun detectTopApplicationPackage(): String? {
        val windowList = runCatching { windows }.getOrNull().orEmpty()
        val topAppWindow = windowList
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .maxByOrNull { it.layer }
        val topWindowPkg = runCatching { topAppWindow?.root?.packageName?.toString() }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
        if (topWindowPkg != null) return topWindowPkg

        // Only fall back to rootInActiveWindow when our overlay is NOT attached
        if (::overlayManager.isInitialized && overlayManager.isShowing) {
            return null
        }
        return runCatching { rootInActiveWindow?.packageName?.toString() }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
    }

    private fun refreshPackageCachesIfNeeded(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && cachedLauncherPackages.isNotEmpty() && now - cacheTimestampMs < 60_000L) return

        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val queriedHomes = runCatching {
            packageManager.queryIntentActivities(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
                .mapNotNull { it.activityInfo?.packageName }
                .toSet()
        }.getOrDefault(emptySet())
        cachedLauncherPackages = queriedHomes + KNOWN_LAUNCHER_PACKAGES

        cachedImePackages = runCatching {
            getSystemService(InputMethodManager::class.java)
                ?.enabledInputMethodList
                ?.mapNotNull { it.packageName }
                ?.toSet()
        }.getOrNull().orEmpty()

        cacheTimestampMs = now
    }

    private fun ensureWatchdogIfNeeded() {
        val snap = VigilGuardBridge.readSnapshot(this)
        if ((snap.focusActive || snap.alarmActive || (::overlayManager.isInitialized && overlayManager.isShowing)) && !watchdogRunning) {
            watchdogRunning = true
            handler.removeCallbacks(watchdogRunnable)
            handler.postDelayed(watchdogRunnable, WATCHDOG_INTERVAL_MS)
        }
    }

    private fun isHomeLauncherPackage(pkg: String): Boolean {
        if (pkg in cachedLauncherPackages) return true
        val lower = pkg.lowercase()
        return lower.contains("launcher") || lower == "com.miui.home" || lower.contains("trebuchet")
    }

    private fun isRecentsWindow(pkg: String, className: String): Boolean {
        if (className.isBlank()) return false
        val lower = className.lowercase()
        val recentsKeyword = lower.contains("recents") ||
            lower.contains("overview") ||
            lower.contains("taskswitcher") ||
            lower.contains("recentapps") ||
            lower.contains("quickstep") ||
            lower.contains("navstub") ||
            lower.contains("appswitcher")
        return recentsKeyword && (pkg == "com.android.systemui" || pkg == "android" || isHomeLauncherPackage(pkg))
    }

    private fun isPhoneCallActive(): Boolean {
        val am = getSystemService(AudioManager::class.java) ?: return false
        return am.mode == AudioManager.MODE_RINGTONE || am.mode == AudioManager.MODE_IN_CALL
    }

    private fun isAlwaysAllowedPhoneOrIme(pkg: String): Boolean =
        isPermissionController(pkg) || pkg in cachedImePackages || isLikelyDialerPackage(pkg)

    private fun isPermissionController(pkg: String): Boolean =
        pkg == "com.google.android.permissioncontroller" || pkg == "com.android.permissioncontroller"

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
            getSystemService(TelecomManager::class.java)?.defaultDialerPackage
        }.getOrNull()
        return !defaultDialer.isNullOrBlank() && pkg == defaultDialer
    }

    private fun isTransientHelperPackage(pkg: String, className: String): Boolean {
        if (pkg in TRANSIENT_HELPER_PACKAGES) return true
        val lowerPkg = pkg.lowercase()
        if (
            lowerPkg.contains("inputmethod") ||
            lowerPkg.contains("honeyboard") ||
            lowerPkg.contains("gboard") ||
            lowerPkg.contains("swiftkey") ||
            lowerPkg.contains("webview") ||
            lowerPkg.contains("biometric") ||
            lowerPkg.contains("autofill") ||
            lowerPkg.contains("credential") ||
            lowerPkg.contains("documentsui")
        ) {
            return true
        }
        if (pkg == "com.android.systemui" || pkg == "android") {
            return !isRecentsWindow(pkg, className)
        }
        return false
    }

    private fun isAllowedAlarmSystemWindow(pkg: String, className: String): Boolean {
        if (pkg in cachedImePackages || pkg.contains("inputmethod", true) || pkg.contains("honeyboard", true) || pkg.contains("gboard", true)) {
            return true
        }
        if (pkg == "com.android.systemui" || pkg == "android") {
            return !isRecentsWindow(pkg, className)
        }
        return false
    }

    private fun isSettingsPackage(pkg: String): Boolean =
        pkg in SETTINGS_PACKAGES

    private fun isLikelyCameraPackage(pkg: String): Boolean =
        pkg.contains("camera", ignoreCase = true) ||
            pkg == "com.google.android.GoogleCamera" ||
            pkg == "com.sec.android.app.camera" ||
            pkg == "com.android.camera" ||
            pkg == "com.android.camera2"

    private fun overlayManagerSafeHide() {
        if (::overlayManager.isInitialized) {
            overlayManager.hide()
        }
    }

    companion object {
        private const val WATCHDOG_INTERVAL_MS = 500L
        private const val REDIRECT_THROTTLE_MS = 700L

        private val KNOWN_LAUNCHER_PACKAGES = setOf(
            "com.sec.android.app.launcher",
            "com.miui.home",
            "com.google.android.apps.nexuslauncher",
            "com.oneplus.launcher",
            "com.oppo.launcher",
            "com.huawei.android.launcher",
            "com.bbk.launcher2",
            "com.transsion.launcher",
            "com.android.launcher3",
            "com.teslacoilsw.launcher",
            "com.microsoft.launcher",
        )

        private val SETTINGS_PACKAGES = setOf(
            "com.android.settings",
            "com.samsung.android.settings",
            "com.miui.securitycenter",
            "com.coloros.safecenter",
            "com.oppo.safe",
            "com.iqoo.secure",
            "com.huawei.systemmanager",
            "com.oneplus.security",
            "com.vivo.permissionmanager",
        )

        private val TRANSIENT_HELPER_PACKAGES = setOf(
            "com.google.android.gms",
            "com.google.android.gsf",
            "com.google.android.ext.services",
            "com.google.android.webview",
            "com.android.webview",
            "com.android.intentresolver",
            "com.android.documentsui",
            "com.google.android.documentsui",
            "com.android.captiveportallogin",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.android.biometrics",
            "com.samsung.android.biometrics",
            "com.samsung.android.app.spage",
            "com.samsung.android.app.clipboardedge",
            "com.samsung.android.app.cocktailbarservice",
        )

        @Volatile
        private var instance: VigilGuardAccessibilityService? = null

        fun notifyStateChanged() {
            instance?.let { svc ->
                svc.handler.post { svc.ensureWatchdogIfNeeded() }
            }
        }

        fun hideFocusOverlay() {
            instance?.let { svc ->
                svc.handler.post { svc.overlayManagerSafeHide() }
            }
        }

        fun onAllowedAppLaunched() {
            instance?.let { svc ->
                svc.handler.post {
                    svc.overlayManagerSafeHide()
                    svc.ensureWatchdogIfNeeded()
                }
            }
        }

        fun onFocusSessionStopped() {
            instance?.let { svc ->
                svc.handler.post {
                    svc.overlayManagerSafeHide()
                }
            }
        }
    }
}
