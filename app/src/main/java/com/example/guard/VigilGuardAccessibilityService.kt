package com.example.guard

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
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
 * 2) Two hardened, zero-flash Focus Lock modes:
 *    - STRICT_LOCKDOWN: Keeps the user on FocusLockActivity (dialer / active phone calls always allowed,
 *      but swiping away from Phone immediately pulls back to FocusLockActivity).
 *    - BLOCK_SELECTED_APPS (Digital Wellbeing style): Home, Recents, Phone, and all unlocked apps
 *      are freely usable with zero flashing. Only explicitly blocked apps (including in split-screen
 *      or floating windows) and Settings (when Settings Shield is ON) display a steady shield.
 *      Tapping "Focus Timer" returns Home first so the blocked app is never left exposed underneath.
 *
 * Privacy guarantee: canRetrieveWindowContent is false; only foreground package/class names are inspected locally.
 */
class VigilGuardAccessibilityService : AccessibilityService() {

    private var lastRedirectMs = 0L
    private var lastFocusHandoffMs = 0L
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
                val visiblePkgs = detectVisibleApplicationPackages()
                if (visiblePkgs.isNotEmpty()) {
                    evaluateVisiblePackages(visiblePkgs, className = "", now = now, fromWatchdog = true)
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
                VigilGuardBridge.clearCallBypass(this)
                overlayManagerSafeHide()
                performGlobalAction(GLOBAL_ACTION_HOME)
            },
            onReturnToFocus = {
                VigilGuardBridge.clearCallBypass(this)
                VigilGuardBridge.clearActiveAllowedApp(this)
                lastFocusHandoffMs = System.currentTimeMillis()
                // Evict the blocked app FIRST via Home so even if Android delays startActivity(),
                // the blocked app can never stay exposed on screen underneath Focus Timer.
                performGlobalAction(GLOBAL_ACTION_HOME)
                handler.postDelayed({
                    val intent = FocusLockActivity.createIntent(this).apply {
                        addFlags(
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP
                        )
                    }
                    runCatching { startActivity(intent) }
                }, 120L)
                // Keep the shield up briefly until FocusLockActivity resumes or Home takes over
                handler.postDelayed({
                    val visible = detectVisibleApplicationPackages()
                    val snap = VigilGuardBridge.readSnapshot(this)
                    val stillBlockedVisible = snap.focusActive && visible.any { p ->
                        snap.blockedPackages.contains(p) ||
                            (snap.blockSettingsDuringFocus && isCoreSettingsPackage(p))
                    }
                    val strictStillOutside = snap.focusActive &&
                        snap.focusMode == FocusMode.STRICT_LOCKDOWN &&
                        visible.none { it == packageName || isLikelyDialerPackage(it) }
                    if (!stillBlockedVisible && !strictStillOutside) {
                        overlayManagerSafeHide()
                    }
                }, 480L)
            },
            onOpenDialer = {
                // Short launch grace only — once dialer is open, dialer itself is always allowed;
                // swiping to Home/Recents/any other app clears bypass and re-locks immediately.
                VigilGuardBridge.allowTemporaryCallBypass(this, 2_500L)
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
                // Ignore non-Activity events emitted by our own overlay or notifications
                if (pkg == packageName && !isVigilForegroundActivity(cls)) {
                    return
                }
                val visible = detectVisibleApplicationPackages()
                val combined = if (visible.isEmpty()) listOf(pkg) else buildList {
                    add(pkg)
                    visible.forEach { if (it != pkg) add(it) }
                }
                evaluateVisiblePackages(combined, cls, now, fromWatchdog = false)
            }
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> {
                val visiblePkgs = detectVisibleApplicationPackages()
                if (visiblePkgs.isNotEmpty()) {
                    evaluateVisiblePackages(visiblePkgs, className = "", now = now, fromWatchdog = true)
                }
            }
        }
    }

    private fun evaluateVisiblePackages(
        visiblePkgs: List<String>,
        className: String,
        now: Long,
        fromWatchdog: Boolean,
    ) {
        if (visiblePkgs.isEmpty()) return
        refreshPackageCachesIfNeeded(force = false)
        val snap = VigilGuardBridge.readSnapshot(this, now)
        val primaryPkg = visiblePkgs.first()

        // 1) Highest priority: non-exitable ringing alarm (real AND test alarms)
        val liveAlarmState = AlarmRingingService.ringingState.value
        val alarmShouldLock = (liveAlarmState != null && liveAlarmState.strictAlarmGuard) ||
            (snap.alarmActive && snap.alarmStrict)
        if (alarmShouldLock) {
            if (primaryPkg == packageName || isVigilForegroundActivity(className)) return
            if (isAlwaysAllowedPhoneOrIme(primaryPkg) || isAllowedAlarmSystemWindow(primaryPkg, className)) return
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

        // Active ringing or connected phone call is ALWAYS allowed cleanly
        if (isPhoneCallActive()) {
            overlayManagerSafeHide()
            return
        }

        // Ignore transient notifications/overlay events coming from Vigil itself,
        // while still catching blocked apps open simultaneously in split-screen/floating windows.
        if (primaryPkg == packageName || primaryPkg == "com.example") {
            val blockedSplit = findBlockedVisiblePackage(visiblePkgs, snap, className)
            if (blockedSplit == null) {
                if (fromWatchdog || isVigilForegroundActivity(className)) {
                    overlayManagerSafeHide()
                }
                return
            }
        }

        // If user is actively inside the Dialer/In-Call UI, allow it (and don't leak bypass to other apps)
        if (isLikelyDialerPackage(primaryPkg)) {
            val blockedSplit = findBlockedVisiblePackage(visiblePkgs, snap, className)
            if (blockedSplit != null) {
                // Even if Dialer is in split-screen alongside a blocked app, block it!
                showSteadyShield(
                    pkg = blockedSplit,
                    snap = snap,
                    now = now,
                    reasonTitle = if (isSettingsPackage(blockedSplit)) "Settings is blocked"
                    else "${InstalledAppsHelper.getAppLabel(this, blockedSplit)} is blocked",
                    reasonMsg = "Close split-screen or return to Focus Timer to continue.",
                    isHardBlock = true,
                    tryActivityRelaunch = false,
                    wasHome = false,
                )
                return
            }
            overlayManagerSafeHide()
            return
        }

        // Keyboards, permission dialogs & OEM game-booster/sidebar overlays are always allowed with zero shield
        if (primaryPkg in cachedImePackages || isPermissionController(primaryPkg) || isGameHelperOverlay(primaryPkg, className, snap.blockedPackages)) {
            if (snap.focusMode == FocusMode.BLOCK_SELECTED_APPS) {
                val otherBlocked = findBlockedVisiblePackage(visiblePkgs.drop(1), snap, "")
                if (otherBlocked == null) {
                    overlayManagerSafeHide()
                    return
                }
            } else {
                return
            }
        }

        // Camera bypass ONLY permits the camera app itself — leaving Camera for any other app
        // immediately falls through to blocking logic!
        if (snap.cameraBypassActive && isLikelyCameraPackage(primaryPkg)) {
            overlayManagerSafeHide()
            return
        }

        val isRecents = isRecentsWindow(primaryPkg, className)
        val isHome = isHomeLauncherPackage(primaryPkg)

        // During the brief Focus Timer handoff (GLOBAL_ACTION_HOME -> startActivity(FocusLockActivity)),
        // avoid flashing a shield over Home/Recents in either mode.
        if (now - lastFocusHandoffMs < 450L && (isHome || isRecents)) {
            return
        }

        // Brief launch grace while an allowed app launched from FocusLockActivity is starting up
        // (never exempts blocked apps, Settings, or Recents).
        if (snap.isInAllowedLaunchGrace(now) &&
            !isRecents &&
            !snap.blockedPackages.contains(primaryPkg) &&
            !(snap.blockSettingsDuringFocus && isCoreSettingsPackage(primaryPkg))
        ) {
            overlayManagerSafeHide()
            return
        }

        // Brief launch grace while the Dialer activity is transitioning onto screen
        // (Recents is never exempted so swiping into the app switcher immediately re-locks.)
        if (snap.callBypassActive && !isRecents && (isHome || isTransientHelperPackage(primaryPkg, className))) {
            return
        }

        // Check ALL visible app windows first so split-screen / floating-window bypasses can't slip through
        val blockedSplitOrForeground = findBlockedVisiblePackage(visiblePkgs, snap, className)
        if (blockedSplitOrForeground != null) {
            // The user left dialer/camera for a blocked app — kill any temporary bypass immediately
            if (snap.callBypassActive) VigilGuardBridge.clearCallBypass(this)
            if (snap.cameraBypassActive) VigilGuardBridge.clearCameraBypass(this)

            if (snap.blockSettingsDuringFocus && isSettingsPackage(blockedSplitOrForeground)) {
                showSteadyShield(
                    pkg = blockedSplitOrForeground,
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

            val label = InstalledAppsHelper.getAppLabel(this, blockedSplitOrForeground)
            showSteadyShield(
                pkg = blockedSplitOrForeground,
                snap = snap,
                now = now,
                reasonTitle = "$label is blocked",
                reasonMsg = "This app is blocked until your Focus timer ends. Tap \"Go Back Home\" to return.",
                isHardBlock = true,
                tryActivityRelaunch = snap.focusMode == FocusMode.STRICT_LOCKDOWN,
                wasHome = false,
            )
            return
        }

        // Ignore transient system windows (status bar, volume panel, autofill, etc.)
        if (!isRecents && !isHome && isTransientHelperPackage(primaryPkg, className)) {
            return
        }

        // BLOCK_SELECTED_APPS (Digital Wellbeing mode):
        // Home, Recents, Phone, and all unlocked apps are free once no blocked window is visible.
        if (snap.focusMode == FocusMode.BLOCK_SELECTED_APPS) {
            overlayManagerSafeHide()
            return
        }

        // STRICT_LOCKDOWN (Full Phone Lockdown):
        // User left Phone/Camera/FocusLockActivity for Home, Recents, or ANY other app!
        // Immediately revoke temporary dialer/camera bypasses and pull them back to FocusLockActivity.
        if (snap.callBypassActive) VigilGuardBridge.clearCallBypass(this)
        if (snap.cameraBypassActive) VigilGuardBridge.clearCameraBypass(this)

        val label = if (isHome || isRecents) "Stay in Focus Lock" else "${InstalledAppsHelper.getAppLabel(this, primaryPkg)} is locked"
        val msg = if (isHome || isRecents) {
            "Full Phone Lockdown is active until your Focus timer ends."
        } else {
            "Full Phone Lockdown is active. Phone calls are always allowed."
        }
        showSteadyShield(
            pkg = primaryPkg,
            snap = snap,
            now = now,
            reasonTitle = label,
            reasonMsg = msg,
            isHardBlock = !(isHome || isRecents),
            tryActivityRelaunch = true,
            wasHome = isHome || isRecents,
        )
    }

    private fun findBlockedVisiblePackage(
        visiblePkgs: List<String>,
        snap: VigilGuardBridge.Snapshot,
        primaryClassName: String,
    ): String? {
        for ((index, pkg) in visiblePkgs.withIndex()) {
            if (pkg == packageName || pkg == "com.example") continue
            if (isLikelyDialerPackage(pkg) || pkg in cachedImePackages || isPermissionController(pkg)) continue
            val cls = if (index == 0) primaryClassName else ""
            if (isGameHelperOverlay(pkg, cls, snap.blockedPackages)) continue
            if (snap.blockSettingsDuringFocus && isSettingsPackage(pkg)) {
                // Only block OEM security-center packages (which host Game Turbo / sidebar overlays)
                // when they are the actual foreground primary window and not a game overlay.
                if (isCoreSettingsPackage(pkg) || (index == 0 && !isGameOverlayClassName(cls))) {
                    return pkg
                }
                continue
            }
            if (snap.blockedPackages.contains(pkg)) return pkg
        }
        return null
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
        } else {
            overlayManager.show(
                blockedPackage = pkg,
                kicker = if (isHardBlock) "BLOCKED APP" else "FOCUS LOCK ACTIVE",
                title = reasonTitle,
                message = reasonMsg,
                remainingMillis = remaining,
                focusMode = snap.focusMode,
                isHardBlock = isHardBlock,
            )
        }

        // Fixed bug: previously checked `|| overlayManager.isShowing` right after `overlayManager.show()`,
        // which prevented STRICT_LOCKDOWN from EVER relaunching FocusLockActivity!
        if (!tryActivityRelaunch) {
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
     * Returns visible TYPE_APPLICATION window packages ordered from highest layer (topmost) down.
     * Filters out zero-size/invisible helper windows and stops at an opaque fullscreen active window
     * so stale/occluded background windows (e.g. a previous app behind an allowed game like Chess.com)
     * never cause false-positive blocks, while real split-screen and floating windows stay caught.
     */
    private fun detectVisibleApplicationPackages(): List<String> {
        val windowList = runCatching { windows }.getOrNull().orEmpty()
        val dm = resources.displayMetrics
        val screenW = dm.widthPixels.coerceAtLeast(1)
        val screenH = dm.heightPixels.coerceAtLeast(1)
        val rect = Rect()

        val orderedWindows = windowList
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .sortedWith(
                compareByDescending<AccessibilityWindowInfo> { it.isActive || it.isFocused }
                    .thenByDescending { it.layer }
            )

        val visiblePkgs = mutableListOf<String>()
        for (w in orderedWindows) {
            val pkg = runCatching { w.root?.packageName?.toString() }
                .getOrNull()
                ?.takeIf { it.isNotBlank() } ?: continue
            val hasBounds = runCatching {
                w.getBoundsInScreen(rect)
                rect.width() >= 60 && rect.height() >= 60
            }.getOrDefault(false)
            if (!hasBounds) continue

            if (pkg !in visiblePkgs) visiblePkgs.add(pkg)

            // If the topmost active/focused window fills the screen (>= 88% width & height),
            // ignore occluded windows strictly behind it (avoids false positives during app launches).
            val coversScreen = (w.isActive || w.isFocused) &&
                rect.width() >= (screenW * 0.88f) &&
                rect.height() >= (screenH * 0.88f)
            if (coversScreen && visiblePkgs.size == 1) {
                return visiblePkgs
            }
        }

        if (visiblePkgs.isNotEmpty()) return visiblePkgs

        // Only fall back to rootInActiveWindow when our overlay is NOT attached
        if (::overlayManager.isInitialized && overlayManager.isShowing) {
            return emptyList()
        }
        val fallback = runCatching { rootInActiveWindow?.packageName?.toString() }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
        return if (fallback != null) listOf(fallback) else emptyList()
    }

    private fun isVigilForegroundActivity(className: String): Boolean {
        if (className.isBlank()) return false
        return className.contains("FocusLockActivity", ignoreCase = true) ||
            className.contains("MainActivity", ignoreCase = true) ||
            className.contains("AlarmActivity", ignoreCase = true) ||
            className.contains("RescheduleDialogActivity", ignoreCase = true)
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
        VigilGuardBridge.isSettingsPackage(pkg)

    private fun isCoreSettingsPackage(pkg: String): Boolean =
        pkg == "com.android.settings" || pkg == "com.samsung.android.settings"

    private fun isGameOverlayClassName(className: String): Boolean {
        if (className.isBlank()) return false
        val lower = className.lowercase()
        return lower.contains("gameturbo") ||
            lower.contains("gamebooster") ||
            lower.contains("gamespace") ||
            lower.contains("gametools") ||
            lower.contains("gamedock") ||
            lower.contains("gamecenter") ||
            lower.contains("toolbox") ||
            lower.contains("sidebar") ||
            lower.contains("freeform") ||
            lower.contains("floatwin") ||
            lower.contains("floating")
    }

    private fun isGameHelperOverlay(pkg: String, className: String, blockedPackages: Set<String>): Boolean {
        if (pkg in GAME_HELPER_PACKAGES && pkg !in blockedPackages) return true
        if (pkg in SETTINGS_OVERLAY_HOSTS && isGameOverlayClassName(className)) return true
        return false
    }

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
        private const val WATCHDOG_INTERVAL_MS = 400L
        private const val REDIRECT_THROTTLE_MS = 650L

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

        private val SETTINGS_OVERLAY_HOSTS = setOf(
            "com.miui.securitycenter",
            "com.coloros.safecenter",
            "com.oppo.safe",
            "com.iqoo.secure",
            "com.huawei.systemmanager",
            "com.oneplus.security",
            "com.vivo.permissionmanager",
        )

        private val GAME_HELPER_PACKAGES = setOf(
            "com.samsung.android.game.gametools",
            "com.samsung.android.game.gos",
            "com.samsung.android.game.gamehome",
            "com.miui.gamebooster",
            "com.xiaomi.joyose",
            "com.oneplus.gamespace",
            "com.oplus.games",
            "com.coloros.gamespace",
            "com.google.android.play.games",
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
