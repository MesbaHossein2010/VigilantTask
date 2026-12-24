package com.example.guard

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable

data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val isCommonDistraction: Boolean,
)

object InstalledAppsHelper {

    val commonDistractionPackages = setOf(
        "com.instagram.android",
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill",
        "com.google.android.youtube",
        "com.twitter.android",
        "com.reddit.frontpage",
        "com.facebook.katana",
        "com.facebook.orca",
        "com.snapchat.android",
        "com.discord",
        "com.instagram.barcelona",
        "tv.twitch.android.app",
        "com.netflix.mediaclient",
        "com.pinterest",
        "org.telegram.messenger",
        "com.whatsapp",
        "com.android.chrome",
        "com.spotify.music",
        "com.tiktok.lite",
    )

    fun loadLaunchableApps(context: Context): List<InstalledAppInfo> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        val myPkg = context.packageName
        return resolved
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == myPkg || pkg == "com.android.settings") return@mapNotNull null
                val label = info.loadLabel(pm)?.toString()?.trim().takeIf { !it.isNullOrBlank() } ?: pkg
                InstalledAppInfo(
                    packageName = pkg,
                    label = label,
                    isCommonDistraction = isLikelyDistraction(pkg, label),
                )
            }
            .distinctBy { it.packageName }
            .sortedWith(compareByDescending<InstalledAppInfo> { it.isCommonDistraction }.thenBy { it.label.lowercase() })
    }

    fun getAppLabel(context: Context, packageName: String): String {
        return runCatching {
            val pm = context.packageManager
            val appInfo = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(appInfo).toString()
        }.getOrElse { packageName.substringAfterLast('.') }
    }

    fun loadAppIconBitmap(context: Context, packageName: String, sizePx: Int = 96): Bitmap? {
        return runCatching {
            val drawable = context.packageManager.getApplicationIcon(packageName)
            drawableToBitmap(drawable, sizePx)
        }.getOrNull()
    }

    private fun drawableToBitmap(drawable: Drawable, sizePx: Int): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return drawable.bitmap
        }
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bmp
    }

    private fun isLikelyDistraction(pkg: String, label: String): Boolean {
        if (pkg in SYSTEM_GAME_HELPERS) return false
        if (pkg in commonDistractionPackages) return true
        val lower = "$pkg $label".lowercase()
        return listOf(
            "instagram", "tiktok", "youtube", "reddit", "twitter", "snapchat",
            "facebook", "discord", "twitch", "netflix", "threads", "pinterest",
            "chrome", "browser", "telegram", "whatsapp",
        ).any { lower.contains(it) } ||
            (lower.contains("game") && !lower.contains("play games") && !lower.contains("game booster") && !lower.contains("game tools") && !lower.contains("game space"))
    }

    private val SYSTEM_GAME_HELPERS = setOf(
        "com.samsung.android.game.gametools",
        "com.samsung.android.game.gos",
        "com.miui.gamebooster",
        "com.xiaomi.joyose",
        "com.oneplus.gamespace",
        "com.oplus.games",
        "com.coloros.gamespace",
        "com.google.android.play.games",
    )
}
