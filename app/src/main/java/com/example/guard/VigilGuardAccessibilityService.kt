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
 * User-enabled AccessibilityService that powers:
 * 1) Non-exitable ringing priority alarms (including Test Alarm Lock).
 * 2) Instant, gesture-proof Focus Lock app blocking using a dual-layer defense:
 *    - Instant TYPE_ACCESSIBILITY_OVERLAY shield (immune to Android 10–16 BAL restrictions & gesture escapes)
 *    - Parallel FocusLockActivity relaunch + GLOBAL_ACTION_BACK escalation when needed
 * 3) Anti-flashing guarantee: Once an allowed app is active or the user returns to Focus Lock,
 *    grace windows and persistent overlay hiding eliminate back-and-forth window loops.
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
    private var cachedLaunchablePackages: Set<String> = emptySet()
    private var cachedImePackages: Set<String> = emptySet()
    private var cacheTimestampMs = 0L

    private lateinit var overlayManager: FocusShieldOverlayManager

    private val watchdogRunnable = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            val snap = VigilGuardBridge.readSnapshot(this@VigilGuardAccessibilityService, now)

            if (!snap.focusActive && !snap.alarmActive) {
                overlayManager.hide()
                watchdogRunning = false
                consecutiveBlockedHits = 0
                lastEscalatedPkg = null
                return
            }

            if (snap.focusActive && isPhoneCallActive()) {
                overlayManager.hide()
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
            onReturnToFocus = {
                overlayManager.hide()
                val intent = FocusLockActivity.createIntent(this).apply {
                    addFlags(
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP
                    )
                }
                runCatching { startActivity(intent) }
            },
            onOpenAllowedApp = {
                overlayManager.hide()
                val intent = FocusLockActivity.createIntent(this).apply {
                    addFlags(
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP
                    )
                    putExtra(FocusLockActivity.EXTRA_OPEN_ALLOWED_APPS, true)
                }
                runCatching { startActivity(intent) }
            },
            onOpenDialer = {
                VigilGuardBridge.allowTemporaryCallBypass(this, 180_000L)
                overlayManager.hide()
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
                if (!pkg.isNullOrBlank()) {
                    evaluatePackage(pkg, cls, now, fromWatchdog = false)
                }
            }
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> {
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

        // User is inside Vigil or FocusLock itself -> instantly hide any overlay and return
        if (pkg == packageName || pkg == "com.example" || className.contains("FocusLockActivity", true)) {
            overlayManagerSafeHide()
            consecutiveBlockedHits = 0
            lastEscalatedPkg = null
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

        // Phone calls, dialer bypass, and keyboards are always permitted
        if (isPhoneCallActive() || isLikelyDialerPackage(pkg) || (snap.callBypassActive && isLikelyDialerPackage(pkg))) {
            overlayManagerSafeHide()
            return
        }
        if (pkg in cachedImePackages || isPermissionController(pkg)) {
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

        // 2a) Anti-Cheat Settings Shield (never allowed even during grace window)
        if (snap.blockSettingsDuringFocus && isSettings) {
            enforceFocusBlock(pkg, snap, now, wasHome = false, reasonTitle = "Settings blocked", reasonMsg = "Settings is locked during Focus so Focus Guard can't be turned off.", isHardBlock = true, fromWatchdog = fromWatchdog)
            return
        }

        // 2b) Explicitly blocked apps (never allowed, even during launch grace or via links/widgets!)
        if (isExplicitlyBlocked) {
            val label = InstalledAppsHelper.getAppLabel(this, pkg)
            if (snap.focusMode == FocusMode.BLOCK_SELECTED_APPS) {
                VigilGuardBridge.clearActiveAllowedApp(this)
            }
            enforceFocusBlock(
                pkg = pkg,
                snap = snap,
                now = now,
                wasHome = false,
                reasonTitle = "$label is blocked",
                reasonMsg = "Finish your timer or pass your unlock challenge in Focus Lock to open $label.",
                isHardBlock = true,
                fromWatchdog = fromWatchdog,
            )
            return
        }

        // 2c) Ignore transient system / overlay / helper packages so unblocked apps work smoothly!
        if (!isRecents && !isHome && isTransientHelperPackage(pkg, className)) {
            return
        }

        // 2d) Strict Lockdown: block Home, Recents, and every other app
        if (snap.focusMode == FocusMode.STRICT_LOCKDOWN) {
            val label = if (isHome || isRecents) "Stay in Focus Lock" else "${InstalledAppsHelper.getAppLabel(this, pkg)} is locked"
            val msg = if (isHome || isRecents) {
                "Home screen and app switching are locked until your Focus timer ends."
            } else {
                "Full Phone Lockdown is active. Phone calls are always allowed."
            }
            enforceFocusBlock(pkg, snap, now, wasHome = isHome || isRecents, reasonTitle = label, reasonMsg = msg, isHardBlock = !(isHome || isRecents), fromWatchdog = fromWatchdog)
            return
        }

        // 2e) Block Selected Apps:
        val allowed = snap.activeAllowedPackage
        val inGrace = snap.isInAllowedLaunchGrace(now)

        if (allowed != null && pkg == allowed) {
            // User is actively inside their chosen allowed app! Hide any lingering overlay immediately and stand down.
            overlayManagerSafeHide()
            consecutiveBlockedHits = 0
            lastEscalatedPkg = null
            return
        }

        // If user goes to Home screen or Recents overview while an allowed app was open:
        if (isHome || isRecents) {
            // CRITICAL ANTI-FLASH FIX: If we are within the launch grace window OR coming from Recents right after using an allowed app,
            // do NOT trap the user in a flashing loop! If they switched to Home/Recents intentionally, revoke the allowed pass and show shield cleanly ONCE.
            if (inGrace && !isRecents && !fromWatchdog) return

            // If user opened Recents (overview) or swiped Home, revoke active allowed app and show shield cleanly without re-launching FocusLockActivity repeatedly.
            VigilGuardBridge.clearActiveAllowedApp(this)
            
            // If overlay is already showing for Home/Recents, don't spam start intents (stops the flashing loop entirely)
            if (overlayManager.isShowing) {
                return
            }

            enforceFocusBlock(
                pkg = pkg,
                snap = snap,
                now = now,
                wasHome = true,
                reasonTitle = "Returned to Focus Lock",
                reasonMsg = "Pick another allowed app from Focus Lock, or finish your timer to unlock.",
                isHardBlock = false,
                fromWatchdog = fromWatchdog,
                suppressActivityRestart = isRecents, // Don't bounce if viewing Recents
            )
            return
        }

        val isRealUserApp = pkg in cachedLaunchablePackages
        if (isRealUserApp) {
            // If the user launched another unblocked app directly (not via Allowed Apps menu):
            if (inGrace) return
            VigilGuardBridge.clearActiveAllowedApp(this)
            
            if (overlayManager.isShowing) return

            val label = InstalledAppsHelper.getAppLabel(this, pkg)
            enforceFocusBlock(
                pkg = pkg,
                snap = snap,
                now = now,
                wasHome = false,
                reasonTitle = "Returned to Focus Lock",
                reasonMsg = "Open \"$label\" from the Allowed Apps menu in Focus Lock instead of switching directly.",
                isHardBlock = false,
                fromWatchdog = fromWatchdog,
                suppressActivityRestart = false,
            )
        }
    }

    private fun enforceFocusBlock(
        pkg: String,
        snap: VigilGuardBridge.Snapshot,
        now: Long,
        wasHome: Boolean,
        reasonTitle: String,
        reasonMsg: String,
        isHardBlock: Boolean,
        fromWatchdog: Boolean,
        suppressActivityRestart: Boolean = false,
    ) {
        val remaining = (snap.focusEndMillis - now).coerceAtLeast(0L)

        // Layer 1 (INSTANT, zero BAL restrictions): Full-screen Accessibility Shield Overlay
        if (::overlayManager.isInitialized) {
            overlayManager.show(
                kicker = if (isHardBlock) "BLOCKED APP" else "FOCUS LOCK ACTIVE",
                title = reasonTitle,
                message = reasonMsg,
                remainingMillis = remaining,
                focusMode = snap.focusMode,
                isHardBlock = isHardBlock,
            )
        }

        // CRITICAL ANTI-FLASH FIX: If the overlay is already showing, hold steady and DO NOT spam startActivity activity bounces.
        // This eliminates screen flashing completely while keeping the focus shield locked in place.
        if (overlayManager.isShowing) {
            return
        }

        if (suppressActivityRestart) return

        // Layer 2: Throttle Activity relaunch + BACK escalation so Android/OEM doesn't rate-limit us
        if (now - lastRedirectMs < REDIRECT_THROTTLE_MS) return
        lastRedirectMs = now

        if (lastEscalatedPkg == pkg) {
            consecutiveBlockedHits++
        } else {
            lastEscalatedPkg = pkg
            consecutiveBlockedHits = 1
        }

        if (!wasHome && (consecutiveBlockedHits >= 2 || fromWatchdog)) {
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

    private fun detectTopApplicationPackage(): String? {
        val activeRootPkg = runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull()
        val windowList = runCatching { windows }.getOrNull().orEmpty()
        val topAppWindow = windowList
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .maxByOrNull { it.layer }
        val topWindowPkg = runCatching { topAppWindow?.root?.packageName?.toString() }.getOrNull()
        return topWindowPkg?.takeIf { it.isNotBlank() } ?: activeRootPkg?.takeIf { it.isNotBlank() }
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

        val launchIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        cachedLaunchablePackages = runCatching {
            packageManager.queryIntentActivities(launchIntent, PackageManager.MATCH_ALL)
                .mapNotNull { it.activityInfo?.packageName }
                .filter { it != packageName }
                .toSet()
        }.getOrDefault(emptySet())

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
        private const val WATCHDOG_INTERVAL_MS = 450L
        private const val REDIRECT_THROTTLE_MS = 600L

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
                    svc.consecutiveBlockedHits = 0
                    svc.lastEscalatedPkg = null
                    svc.overlayManagerSafeHide()
                    svc.ensureWatchdogIfNeeded()
                }
            }
        }

        fun onFocusSessionStopped() {
            instance?.let { svc ->
                svc.handler.post {
                    svc.consecutiveBlockedHits = 0
                    svc.lastEscalatedPkg = null
                    svc.overlayManagerSafeHide()
                }
            }
        }
    }
}
