package com.example.util

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import java.util.Locale

/**
 * Resolves OEM-specific Background Auto-Start / App Launch management screens so alarms,
 * persistent notifications, and Focus Lock stay alive after reboot or screen-off.
 *
 * Always checks intent resolvability before launching and gracefully falls back to
 * Android's Battery Optimization / App Info settings if the OEM activity is missing.
 */
object OemAutoStartHelper {

    data class AutoStartLaunchResult(
        val openedOemScreen: Boolean,
        val destinationLabel: String,
    )

    private data class OemTarget(
        val pkg: String,
        val cls: String,
        val label: String,
    )

    private val oemTargets: Map<String, List<OemTarget>> = mapOf(
        "xiaomi" to listOf(
            OemTarget(
                "com.miui.securitycenter",
                "com.miui.permcenter.autostart.AutoStartManagementActivity",
                "Xiaomi / HyperOS Auto-Start",
            ),
            OemTarget(
                "com.miui.securitycenter",
                "com.miui.powerkeeper.ui.HiddenAppsConfigActivity",
                "Xiaomi Battery Saver",
            ),
        ),
        "oppo" to listOf(
            OemTarget(
                "com.coloros.safecenter",
                "com.coloros.safecenter.permission.startup.StartupAppListActivity",
                "ColorOS Startup Manager",
            ),
            OemTarget(
                "com.coloros.safecenter",
                "com.coloros.safecenter.startupapp.StartupAppListActivity",
                "ColorOS Startup Manager",
            ),
            OemTarget(
                "com.oppo.safe",
                "com.oppo.safe.permission.startup.StartupAppListActivity",
                "OPPO Startup Manager",
            ),
            OemTarget(
                "com.oplus.battery",
                "com.oplus.powermanager.fuelgaue.PowerUsageModelActivity",
                "OPPO Background Activity",
            ),
        ),
        "realme" to listOf(
            OemTarget(
                "com.coloros.safecenter",
                "com.coloros.safecenter.permission.startup.StartupAppListActivity",
                "Realme Auto-Launch",
            ),
            OemTarget(
                "com.coloros.safecenter",
                "com.coloros.safecenter.startupapp.StartupAppListActivity",
                "Realme Auto-Launch",
            ),
            OemTarget(
                "com.oplus.battery",
                "com.oplus.powermanager.fuelgaue.PowerUsageModelActivity",
                "Realme Background Activity",
            ),
        ),
        "oneplus" to listOf(
            OemTarget(
                "com.oneplus.security",
                "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity",
                "OnePlus App Auto-Launch",
            ),
            OemTarget(
                "com.oplus.battery",
                "com.oplus.powermanager.fuelgaue.PowerUsageModelActivity",
                "OnePlus Background Activity",
            ),
            OemTarget(
                "com.coloros.safecenter",
                "com.coloros.safecenter.startupapp.StartupAppListActivity",
                "OnePlus Auto-Launch",
            ),
        ),
        "vivo" to listOf(
            OemTarget(
                "com.vivo.permissionmanager",
                "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
                "Vivo Background Auto-Start",
            ),
            OemTarget(
                "com.iqoo.secure",
                "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity",
                "iQOO / Vivo Auto-Start Whitelist",
            ),
            OemTarget(
                "com.iqoo.secure",
                "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager",
                "iQOO / Vivo Auto-Start",
            ),
        ),
        "huawei" to listOf(
            OemTarget(
                "com.huawei.systemmanager",
                "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
                "Huawei App Launch",
            ),
            OemTarget(
                "com.huawei.systemmanager",
                "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity",
                "Huawei Startup Control",
            ),
            OemTarget(
                "com.huawei.systemmanager",
                "com.huawei.systemmanager.optimize.process.ProtectActivity",
                "Huawei Protected Apps",
            ),
        ),
        "honor" to listOf(
            OemTarget(
                "com.hihonor.systemmanager",
                "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
                "Honor App Launch",
            ),
            OemTarget(
                "com.huawei.systemmanager",
                "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
                "Honor App Launch",
            ),
        ),
        "asus" to listOf(
            OemTarget(
                "com.asus.mobilemanager",
                "com.asus.mobilemanager.autostart.AutoStartActivity",
                "ASUS Auto-Start Manager",
            ),
            OemTarget(
                "com.asus.mobilemanager",
                "com.asus.mobilemanager.entry.FunctionActivity",
                "ASUS Mobile Manager",
            ),
        ),
        "samsung" to listOf(
            OemTarget(
                "com.samsung.android.lool",
                "com.samsung.android.sm.battery.ui.BatteryActivity",
                "Samsung Never Sleeping Apps",
            ),
            OemTarget(
                "com.samsung.android.sm",
                "com.samsung.android.sm.ui.battery.BatteryActivity",
                "Samsung Battery Settings",
            ),
            OemTarget(
                "com.samsung.android.lool",
                "com.samsung.android.sm.ui.battery.BatteryActivity",
                "Samsung Device Care",
            ),
        ),
        "meizu" to listOf(
            OemTarget(
                "com.meizu.safe",
                "com.meizu.safe.security.SHOW_APPSEC",
                "Meizu Background Startup",
            ),
        ),
        "letv" to listOf(
            OemTarget(
                "com.letv.android.letvsafe",
                "com.letv.android.letvsafe.AutobootManageActivity",
                "LeEco Autoboot Manager",
            ),
        ),
        "transsion" to listOf(
            OemTarget(
                "com.transsion.phonemaster",
                "com.cyin.himgr.autostart.AutoStartActivity",
                "Auto-Start Manager",
            ),
        ),
    )

    private fun normalizedManufacturer(): String {
        val m = (Build.MANUFACTURER ?: "").lowercase(Locale.US)
        val b = (Build.BRAND ?: "").lowercase(Locale.US)
        return when {
            m.contains("xiaomi") || m.contains("redmi") || m.contains("poco") || b.contains("poco") || b.contains("redmi") -> "xiaomi"
            m.contains("oneplus") || b.contains("oneplus") -> "oneplus"
            m.contains("realme") || b.contains("realme") -> "realme"
            m.contains("oppo") || b.contains("oppo") -> "oppo"
            m.contains("vivo") || m.contains("iqoo") || b.contains("iqoo") -> "vivo"
            m.contains("honor") || b.contains("honor") -> "honor"
            m.contains("huawei") || b.contains("huawei") -> "huawei"
            m.contains("samsung") || b.contains("samsung") -> "samsung"
            m.contains("asus") || b.contains("asus") -> "asus"
            m.contains("meizu") || b.contains("meizu") -> "meizu"
            m.contains("letv") || m.contains("leeco") -> "letv"
            m.contains("tecno") || m.contains("infinix") || m.contains("itel") -> "transsion"
            else -> "generic"
        }
    }

    fun deviceBrandLabel(): String {
        val raw = Build.MANUFACTURER?.takeIf { it.isNotBlank() } ?: "Android"
        return raw.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
    }

    fun manufacturerTip(): String = when (normalizedManufacturer()) {
        "xiaomi" -> "Detected ${deviceBrandLabel()} (MIUI/HyperOS): Enable \"Autostart\" and set Battery Saver to \"No restrictions\"."
        "samsung" -> "Detected Samsung (One UI): Add Vigil to \"Never sleeping apps\" and set Battery to \"Unrestricted\"."
        "oppo", "realme" -> "Detected ${deviceBrandLabel()} (ColorOS): Enable \"Allow auto-launch\" and \"Allow background activity\"."
        "oneplus" -> "Detected OnePlus (OxygenOS): Allow \"Auto-launch\" and disable background battery optimization."
        "vivo" -> "Detected ${deviceBrandLabel()} (Funtouch/OriginOS): Turn on \"Autostart\" and \"High background power consumption\"."
        "huawei", "honor" -> "Detected ${deviceBrandLabel()}: Set App Launch to \"Manage manually\" and enable Auto-launch + Run in background."
        "asus" -> "Detected ASUS: Allow Vigil inside Auto-start Manager so alarms survive standby."
        else -> "Detected ${deviceBrandLabel()}: Ensure background activity is set to Unrestricted in App Info / Battery settings."
    }

    fun hasKnownOemAutoStartScreen(context: Context): Boolean {
        val key = normalizedManufacturer()
        val candidates = oemTargets[key].orEmpty()
        return candidates.any { target ->
            val intent = Intent().setComponent(ComponentName(target.pkg, target.cls))
            runCatching {
                context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null
            }.getOrDefault(false)
        }
    }

    fun openAutoStartSettings(context: Context): AutoStartLaunchResult {
        val key = normalizedManufacturer()
        val candidates = oemTargets[key].orEmpty()

        for (target in candidates) {
            val intent = Intent().apply {
                component = ComponentName(target.pkg, target.cls)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val started = runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (started) {
                return AutoStartLaunchResult(openedOemScreen = true, destinationLabel = target.label)
            }
        }

        // Fallback 1: System Battery Optimization list
        val batteryIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val openedBattery = runCatching {
            context.startActivity(batteryIntent)
            true
        }.getOrDefault(false)
        if (openedBattery) {
            return AutoStartLaunchResult(openedOemScreen = false, destinationLabel = "Battery Optimization")
        }

        // Fallback 2: Vigil App Details screen
        val detailsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(detailsIntent) }
        return AutoStartLaunchResult(openedOemScreen = false, destinationLabel = "App Info")
    }

    private const val UI_PREFS_NAME = "vigil_ui_prefs"
    private const val KEY_OEM_LOCKSCREEN_BANNER_DISMISSED = "oem_lockscreen_popup_banner_dismissed"

    /**
     * Phone brands that ship extra private toggles (e.g. "Show on Lock screen" /
     * "Display pop-up windows while running in background") beyond Android's standard
     * Full-Screen Alerts permission. Android does not let apps read those private toggles.
     */
    fun needsOemLockScreenPopupPermission(): Boolean = when (normalizedManufacturer()) {
        "xiaomi", "oppo", "realme", "oneplus", "vivo", "huawei", "honor", "transsion" -> true
        else -> false
    }

    fun oemLockScreenPopupSummary(): String = when (normalizedManufacturer()) {
        "xiaomi" -> "Required on MIUI/HyperOS so alarms appear over the lock screen"
        "vivo" -> "Allow lock-screen & background pop-ups on Funtouch/OriginOS"
        "oppo", "realme", "oneplus" -> "Allow lock-screen display & background pop-ups on ${deviceBrandLabel()}"
        else -> "Allow lock-screen display & background pop-ups on ${deviceBrandLabel()}"
    }

    fun oemLockScreenPopupSteps(): List<String> = when (normalizedManufacturer()) {
        "xiaomi" -> listOf(
            "Tap \"Open Settings\" below to open Vigil's Other permissions screen.",
            "Enable \"Show on Lock screen\".",
            "Enable \"Display pop-up windows while running in background\".",
            "If you see \"Display pop-up window\", enable that as well.",
        )
        "vivo" -> listOf(
            "Tap \"Open Settings\" below to open Vigil's App Info screen.",
            "Open \"Permissions\" (or \"Other permissions\").",
            "Enable \"Display pop-up windows while in background\" and \"Show on Lock screen\".",
        )
        "oppo", "realme", "oneplus" -> listOf(
            "Tap \"Open Settings\" below to open Vigil's App Info screen.",
            "Check \"Permissions\" / \"Battery usage\" and allow background activity.",
            "Enable lock-screen notifications and pop-up / floating window access if shown.",
        )
        "huawei", "honor" -> listOf(
            "Tap \"Open Settings\" below to open Vigil's App Info screen.",
            "Enable \"Display over other apps\" / \"Show on Lock screen\" if listed.",
            "Under \"Power usage details\" / \"App launch\", allow manual launch & background run.",
        )
        else -> listOf(
            "Tap \"Open Settings\" below to open Vigil's App Info screen.",
            "Open \"Permissions\" or \"Other permissions\".",
            "Allow \"Show on Lock screen\" and background pop-up windows so alarms appear without unlocking.",
        )
    }

    fun openOemLockScreenPopupSettings(context: Context): AutoStartLaunchResult {
        val candidates = when (normalizedManufacturer()) {
            "xiaomi" -> listOf(
                Intent("miui.intent.action.APP_PERM_EDITOR").apply {
                    setClassName(
                        "com.miui.securitycenter",
                        "com.miui.permcenter.permissions.PermissionsEditorActivity",
                    )
                    putExtra("extra_pkgname", context.packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                } to "Xiaomi / HyperOS Permissions",
                Intent("miui.intent.action.APP_PERM_EDITOR").apply {
                    setClassName(
                        "com.miui.securitycenter",
                        "com.miui.permcenter.permissions.AppPermissionsEditorActivity",
                    )
                    putExtra("extra_pkgname", context.packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                } to "Xiaomi App Permissions",
            )
            "vivo" -> listOf(
                Intent().apply {
                    component = ComponentName(
                        "com.vivo.permissionmanager",
                        "com.vivo.permissionmanager.activity.SoftPermissionDetailActivity",
                    )
                    putExtra("packagename", context.packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                } to "Vivo App Permissions",
            )
            else -> emptyList()
        }

        for ((intent, label) in candidates) {
            val started = runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (started) {
                return AutoStartLaunchResult(openedOemScreen = true, destinationLabel = label)
            }
        }

        val detailsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(detailsIntent) }
        return AutoStartLaunchResult(openedOemScreen = false, destinationLabel = "App Info")
    }

    fun isLockScreenBannerDismissed(context: Context): Boolean =
        context.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_OEM_LOCKSCREEN_BANNER_DISMISSED, false)

    fun setLockScreenBannerDismissed(context: Context, dismissed: Boolean) {
        context.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_OEM_LOCKSCREEN_BANNER_DISMISSED, dismissed)
            .apply()
    }

    /**
     * Returns true only on phone brands known to ship an extra Background Auto-Start /
     * Never-Sleeping-Apps killer on top of standard Android.
     */
    fun needsOemAutoStartPermission(): Boolean = normalizedManufacturer() != "generic"

    private const val KEY_OEM_LOCKSCREEN_CONFIRMED = "oem_lockscreen_popup_confirmed"
    private const val KEY_OEM_AUTOSTART_CONFIRMED = "oem_autostart_confirmed"
    private const val KEY_OEM_BATTERY_CONFIRMED = "oem_battery_no_restrictions_confirmed"

    fun isLockScreenConfirmed(context: Context): Boolean =
        context.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_OEM_LOCKSCREEN_CONFIRMED, false)

    fun setLockScreenConfirmed(context: Context, confirmed: Boolean) {
        context.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_OEM_LOCKSCREEN_CONFIRMED, confirmed)
            .apply()
    }

    fun isAutoStartConfirmed(context: Context): Boolean =
        context.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_OEM_AUTOSTART_CONFIRMED, false)

    fun setAutoStartConfirmed(context: Context, confirmed: Boolean) {
        context.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_OEM_AUTOSTART_CONFIRMED, confirmed)
            .apply()
    }

    fun isBatteryConfirmed(context: Context): Boolean =
        context.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_OEM_BATTERY_CONFIRMED, false)

    fun setBatteryConfirmed(context: Context, confirmed: Boolean) {
        context.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_OEM_BATTERY_CONFIRMED, confirmed)
            .apply()
    }
}
