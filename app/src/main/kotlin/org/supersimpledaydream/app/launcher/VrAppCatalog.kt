package org.supersimpledaydream.app.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable

data class VrApp(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
    val launchIntent: Intent,
)

/**
 * Lists installed apps that are OpenXR clients (they request the OpenXR
 * permission declared by runtimes). This is how WiVRn shows up.
 */
class VrAppCatalog(private val context: Context) {
    @Suppress("DEPRECATION")
    fun list(): List<VrApp> {
        val pm = context.packageManager
        return pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
            .asSequence()
            .filter { it.packageName != context.packageName }
            .filter { pkg ->
                pkg.requestedPermissions?.contains(OPENXR_PERMISSION) == true
            }
            .mapNotNull { pkg ->
                val launchIntent = pm.getLaunchIntentForPackage(pkg.packageName)
                    ?: return@mapNotNull null
                val info = pkg.applicationInfo ?: return@mapNotNull null
                VrApp(
                    packageName = pkg.packageName,
                    label = pm.getApplicationLabel(info).toString(),
                    icon = pm.getApplicationIcon(info),
                    launchIntent = launchIntent,
                )
            }
            .sortedBy { it.label.lowercase() }
            .toList()
    }

    companion object {
        const val OPENXR_PERMISSION = "org.khronos.openxr.permission.OPENXR"
    }
}
