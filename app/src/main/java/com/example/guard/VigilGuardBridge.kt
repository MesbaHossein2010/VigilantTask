package com.example.guard

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import com.example.data.local.FocusMode
import com.example.data.local.FocusSessionState

/**
 * Synchronous SharedPreferences-backed bridge so VigilGuardAccessibilityService can inspect
 * active Alarm & Focus lock state immediately with zero DataStore latency, even after reboot.
 * Uses commit() on state transitions to eliminate cross-component race conditions.
 */
object VigilGuardBridge {
    private const val PREFS_NAME = "vigil_guard_bridge"

    private const val KEY_FOCUS_ACTIVE = "focus_active"
    private const val KEY_FOCUS_END_MS = "focus_end_ms"
    private const val KEY_FOCUS_MODE = "focus_mode"
    private const val KEY_FOCUS_BLOCKED_PKGS = "focus_blocked_pkgs"
    private const val KEY_FOCUS_BLOCK_SETTINGS = "focus_block_settings"
    private const val KEY_FOCUS_LABEL = "focus_label"
    private const val KEY_CAMERA_BYPASS_UNTIL = "camera_bypass_until"
    private const val KEY_CALL_BYPASS_UNTIL = "call_bypass_until"
    private const val KEY_ACTIVE_ALLOWED_PKG = "active_allowed_pkg"
    private const val KEY_ALLOWED_GRACE_UNTIL = "allowed_grace_until"

    private const val KEY_ALARM_ACTIVE = "alarm_active"
    private const val KEY_ALARM_STRICT = "alarm_strict"
    private const val KEY_GUARD_ALARM_ENABLED = "guard_alarm_enabled"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun syncFocusSession(context: Context, session: FocusSessionState) {
        val p = prefs(context)
        val blockedSet = session.blockedPackages.toSet()
        val currentAllowed = p.getString(KEY_ACTIVE_ALLOWED_PKG, null)
        val editor = p.edit()
            .putBoolean(KEY_FOCUS_ACTIVE, session.isActive)
            .putLong(KEY_FOCUS_END_MS, session.endTimeMillis)
            .putString(KEY_FOCUS_MODE, session.focusMode.name)
            .putStringSet(KEY_FOCUS_BLOCKED_PKGS, blockedSet)
            .putBoolean(KEY_FOCUS_BLOCK_SETTINGS, session.blockSettingsDuringFocus)
            .putString(KEY_FOCUS_LABEL, session.label)
        if (!session.isActive || (currentAllowed != null && blockedSet.contains(currentAllowed))) {
            editor.remove(KEY_ACTIVE_ALLOWED_PKG)
            editor.putLong(KEY_ALLOWED_GRACE_UNTIL, 0L)
        }
        editor.commit()
    }

    fun clearFocusSession(context: Context) {
        prefs(context).edit()
            .putBoolean(KEY_FOCUS_ACTIVE, false)
            .putLong(KEY_FOCUS_END_MS, 0L)
            .putLong(KEY_CAMERA_BYPASS_UNTIL, 0L)
            .putLong(KEY_CALL_BYPASS_UNTIL, 0L)
            .remove(KEY_ACTIVE_ALLOWED_PKG)
            .putLong(KEY_ALLOWED_GRACE_UNTIL, 0L)
            .commit()
    }

    fun setActiveAllowedApp(context: Context, packageName: String, graceMillis: Long = 1800L) {
        val graceUntil = System.currentTimeMillis() + graceMillis
        prefs(context).edit()
            .putString(KEY_ACTIVE_ALLOWED_PKG, packageName)
            .putLong(KEY_ALLOWED_GRACE_UNTIL, graceUntil)
            .commit()
    }

    fun clearActiveAllowedApp(context: Context) {
        prefs(context).edit()
            .remove(KEY_ACTIVE_ALLOWED_PKG)
            .putLong(KEY_ALLOWED_GRACE_UNTIL, 0L)
            .commit()
    }

    fun allowTemporaryCameraBypass(context: Context, durationMillis: Long = 120_000L) {
        prefs(context).edit()
            .putLong(KEY_CAMERA_BYPASS_UNTIL, System.currentTimeMillis() + durationMillis)
            .commit()
    }

    fun clearCameraBypass(context: Context) {
        prefs(context).edit()
            .putLong(KEY_CAMERA_BYPASS_UNTIL, 0L)
            .commit()
    }

    fun allowTemporaryCallBypass(context: Context, durationMillis: Long = 2_500L) {
        prefs(context).edit()
            .putLong(KEY_CALL_BYPASS_UNTIL, System.currentTimeMillis() + durationMillis)
            .commit()
    }

    fun clearCallBypass(context: Context) {
        prefs(context).edit()
            .putLong(KEY_CALL_BYPASS_UNTIL, 0L)
            .commit()
    }

    fun setAlarmRinging(context: Context, active: Boolean, strict: Boolean) {
        prefs(context).edit()
            .putBoolean(KEY_ALARM_ACTIVE, active)
            .putBoolean(KEY_ALARM_STRICT, strict)
            .commit()
    }

    fun setGuardAlarmSetting(context: Context, enabled: Boolean) {
        prefs(context).edit()
            .putBoolean(KEY_GUARD_ALARM_ENABLED, enabled)
            .commit()
    }

    data class Snapshot(
        val focusActive: Boolean,
        val focusEndMillis: Long,
        val focusMode: FocusMode,
        val blockedPackages: Set<String>,
        val blockSettingsDuringFocus: Boolean,
        val focusLabel: String,
        val cameraBypassActive: Boolean,
        val callBypassActive: Boolean,
        val activeAllowedPackage: String?,
        val allowedGraceUntilMillis: Long,
        val alarmActive: Boolean,
        val alarmStrict: Boolean,
    ) {
        fun isInAllowedLaunchGrace(nowMillis: Long): Boolean =
            activeAllowedPackage != null && nowMillis < allowedGraceUntilMillis
    }

    fun readSnapshot(context: Context, nowMillis: Long = System.currentTimeMillis()): Snapshot {
        val p = prefs(context)
        val focusEnd = p.getLong(KEY_FOCUS_END_MS, 0L)
        val focusFlag = p.getBoolean(KEY_FOCUS_ACTIVE, false)
        val focusStillActive = focusFlag && focusEnd > nowMillis
        val bypassUntil = p.getLong(KEY_CAMERA_BYPASS_UNTIL, 0L)
        val callBypassUntil = p.getLong(KEY_CALL_BYPASS_UNTIL, 0L)
        val activeAllowed = p.getString(KEY_ACTIVE_ALLOWED_PKG, null)?.takeIf { it.isNotBlank() }
        val allowedGraceUntil = p.getLong(KEY_ALLOWED_GRACE_UNTIL, 0L)
        return Snapshot(
            focusActive = focusStillActive,
            focusEndMillis = focusEnd,
            focusMode = FocusMode.fromName(
                p.getString(KEY_FOCUS_MODE, FocusMode.STRICT_LOCKDOWN.name) ?: FocusMode.STRICT_LOCKDOWN.name
            ),
            blockedPackages = p.getStringSet(KEY_FOCUS_BLOCKED_PKGS, emptySet())?.toSet() ?: emptySet(),
            blockSettingsDuringFocus = p.getBoolean(KEY_FOCUS_BLOCK_SETTINGS, true),
            focusLabel = p.getString(KEY_FOCUS_LABEL, "Deep Focus") ?: "Deep Focus",
            cameraBypassActive = bypassUntil > nowMillis,
            callBypassActive = callBypassUntil > nowMillis,
            activeAllowedPackage = activeAllowed,
            allowedGraceUntilMillis = allowedGraceUntil,
            alarmActive = p.getBoolean(KEY_ALARM_ACTIVE, false),
            alarmStrict = p.getBoolean(KEY_ALARM_STRICT, true) || p.getBoolean(KEY_GUARD_ALARM_ENABLED, true),
        )
    }

    fun isAccessibilityServiceEnabled(context: Context): Boolean {
        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager ?: return false
        val expected = ComponentName(context, VigilGuardAccessibilityService::class.java)
        val enabledServices = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        if (enabledServices.any {
                val si = it.resolveInfo?.serviceInfo ?: return@any false
                si.packageName == expected.packageName && si.name == expected.className
            }
        ) {
            return true
        }
        val flat = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
        val expectedShort = "${expected.packageName}/${expected.className}"
        val expectedCompact = "${expected.packageName}/.${expected.className.removePrefix(expected.packageName + ".")}"
        return flat.split(':').any { it.equals(expectedShort, ignoreCase = true) || it.equals(expectedCompact, ignoreCase = true) }
    }

    fun isSettingsPackage(pkg: String): Boolean = pkg in SETTINGS_PACKAGES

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

    fun accessibilitySettingsIntent(): Intent =
        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
}
