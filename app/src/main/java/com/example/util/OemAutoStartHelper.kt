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
}
