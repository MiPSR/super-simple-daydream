package org.supersimpledaydream.app.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build

data class VrApp(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
    val launchIntent: Intent,
)

/**
 * Lists installed apps that are OpenXR clients.
 *
 * Android 11+ hides other packages unless a matching `<queries>` entry is
 * declared, so the manifest queries the launcher intent. No package names are
 * hardcoded: an app qualifies if it launches and requests the OpenXR
 * permission that runtimes declare.
 */
class VrAppCatalog(private val context: Context) {
    fun list(): List<VrApp> {
        val pm = context.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

        return pm.queryIntentActivities(launcherIntent, 0)
            .asSequence()
            .map { it.activityInfo.packageName }
            .distinct()
            .filter { it != context.packageName }
            .mapNotNull { packageName -> toVrApp(pm, packageName) }
            .sortedBy { it.label.lowercase() }
            .toList()
    }

    private fun toVrApp(pm: PackageManager, packageName: String): VrApp? {
        val info = packageInfo(pm, packageName) ?: return null
        if (info.requestedPermissions?.contains(OPENXR_PERMISSION) != true) return null

        val appInfo = info.applicationInfo ?: return null
        val launchIntent = pm.getLaunchIntentForPackage(packageName) ?: return null

        return VrApp(
            packageName = packageName,
            label = pm.getApplicationLabel(appInfo).toString(),
            icon = pm.getApplicationIcon(appInfo),
            launchIntent = launchIntent,
        )
    }

    private fun packageInfo(pm: PackageManager, packageName: String): PackageInfo? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS)
        }

    companion object {
        const val OPENXR_PERMISSION = "org.khronos.openxr.permission.OPENXR"
    }
}
